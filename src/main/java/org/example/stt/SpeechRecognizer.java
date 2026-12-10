package org.example.stt;

import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineStream;
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig;
import com.k2fsa.sherpa.onnx.SileroVadModelConfig;
import com.k2fsa.sherpa.onnx.SpeechSegment;
import com.k2fsa.sherpa.onnx.Vad;
import com.k2fsa.sherpa.onnx.VadModelConfig;
import org.example.audio.HighPassFilter;
import org.example.audio.Microphone;
import org.example.audio.Pcm;
import org.example.models.ModelFiles;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Les oreilles de Baymax : du son brut du micro au texte.
 * <pre>
 *  micro ─► passe-haut 80 Hz ─┬─────────────────────────────► mémoire ─► Parakeet ─► texte
 *                             └─► débruiteur GTCRN ─► VAD ──(début/fin de phrase)─┘
 * </pre>
 * <ol>
 *   <li><b>Passe-haut</b> : retire le décalage continu et les grondements du micro.</li>
 *   <li><b>Débruiteur GTCRN</b> : nettoie le son, uniquement pour la détection de parole.</li>
 *   <li><b>Silero VAD</b> : repère le début et la fin de chaque phrase sur le son débruité.</li>
 *   <li><b>Parakeet TDT 0.6B v3</b> : transcrit la phrase à partir du son filtré mais non
 *       débruité (mesuré : le débruitage fait perdre des mots à la reconnaissance).
 *       25 langues européennes, langue détectée automatiquement.</li>
 * </ol>
 * Tout tourne hors ligne via sherpa-onnx (ONNX Runtime).
 */
public final class SpeechRecognizer implements AutoCloseable {

    private static final double HIGH_PASS_HZ = 80;
    private static final int HISTORY_SECONDS = 30;

    private final HighPassFilter highPass = new HighPassFilter(HIGH_PASS_HZ, Microphone.SAMPLE_RATE);
    private final Denoiser denoiser;            // null : détection sur le son filtré seulement
    private final Vad vad;
    private final OfflineRecognizer recognizer;
    private final AudioHistory history = new AudioHistory(HISTORY_SECONDS * Microphone.SAMPLE_RATE);
    private DebugRecorder debug;
    private volatile double level;

    /**
     * @param denoiserModel modèle GTCRN, ou null pour détecter la parole sans débruitage
     */
    public SpeechRecognizer(Path vadModel, Path asrModelDir, Path denoiserModel, int threads) {
        denoiser = denoiserModel == null ? null : new Denoiser(denoiserModel);

        SileroVadModelConfig silero = SileroVadModelConfig.builder()
                .setModel(ModelFiles.requireFile(vadModel).toString())
                .setThreshold(0.5f)
                .setMinSilenceDuration(0.8f)  // fin de phrase après 0,8 s de silence (laisse le temps d'hésiter)
                .setMinSpeechDuration(0.25f)  // ignore les bruits très brefs
                .setMaxSpeechDuration(20f)    // coupe les monologues trop longs
                .setWindowSize(512)
                .build();
        vad = new Vad(VadModelConfig.builder()
                .setSileroVadModelConfig(silero)
                .setSampleRate(Microphone.SAMPLE_RATE)
                .setNumThreads(1)
                .setDebug(false)
                .build());

        OfflineTransducerModelConfig transducer = OfflineTransducerModelConfig.builder()
                .setEncoder(ModelFiles.findOnnx(asrModelDir, "encoder").toString())
                .setDecoder(ModelFiles.findOnnx(asrModelDir, "decoder").toString())
                .setJoiner(ModelFiles.findOnnx(asrModelDir, "joiner").toString())
                .build();
        OfflineModelConfig model = OfflineModelConfig.builder()
                .setTransducer(transducer)
                .setTokens(ModelFiles.requireFile(asrModelDir.resolve("tokens.txt")).toString())
                .setModelType("nemo_transducer")
                .setNumThreads(threads)
                .setDebug(false)
                .build();
        recognizer = new OfflineRecognizer(OfflineRecognizerConfig.builder()
                .setOfflineModelConfig(model)
                .setDecodingMethod("greedy_search")
                .build());
    }

    /** Enregistre chaque phrase entendue et sa transcription dans {@code dir}. */
    public void enableDebugRecording(DebugRecorder recorder) {
        this.debug = recorder;
    }

    public boolean denoises() {
        return denoiser != null;
    }

    /**
     * Donne un bloc brut du micro (16 kHz). Renvoie le texte des phrases qui viennent de
     * se terminer, ou une liste vide si l'utilisateur parle encore ou se tait.
     */
    public List<String> accept(float[] raw) {
        float[] filtered = highPass.process(raw);
        level = Pcm.rms(filtered);
        history.append(filtered);

        float[] forDetection = denoiser == null ? filtered : denoiser.process(filtered);
        if (forDetection.length > 0) vad.acceptWaveform(forDetection);

        List<String> sentences = new ArrayList<>();
        while (!vad.empty()) {
            SpeechSegment segment = vad.front();
            vad.pop();
            // Même position dans le son original : le débruiteur ne décale pas le signal.
            float[] original = history.slice(segment.getStart(), segment.getSamples().length);
            String text = transcribe(original, Microphone.SAMPLE_RATE);
            if (debug != null) debug.save(original, text);
            if (!text.isBlank()) sentences.add(text);
        }
        return sentences;
    }

    /** Vrai pendant que l'utilisateur est en train de parler. */
    public boolean hearsSpeech() {
        return vad.isSpeechDetected();
    }

    /** Niveau (RMS) du dernier bloc après filtrage, de 0 à 1. */
    public double level() {
        return level;
    }

    /** Transcrit un enregistrement complet. Les fréquences autres que 16 kHz sont rééchantillonnées. */
    public String transcribe(float[] samples, int sampleRate) {
        // Un audio vide ou une fréquence nulle fait planter le code natif (et toute la JVM avec).
        if (samples == null || samples.length == 0 || sampleRate <= 0) return "";
        OfflineStream stream = recognizer.createStream();
        try {
            stream.acceptWaveform(samples, sampleRate);
            recognizer.decode(stream);
            return recognizer.getResult(stream).getText().trim();
        } finally {
            stream.release();
        }
    }

    /** Oublie l'audio en cours, par exemple après que Baymax a parlé. */
    public void reset() {
        vad.clear();
        vad.reset();          // les positions de la VAD repartent de zéro...
        history.reset();      // ...celles de la mémoire aussi, pour rester alignées
        highPass.reset();
        if (denoiser != null) denoiser.reset();
        level = 0;
    }

    @Override
    public void close() {
        vad.release();
        recognizer.release();
        if (denoiser != null) denoiser.close();
    }
}
