package org.example.tts;

import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.GenerationConfig;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig;
import org.example.audio.AudioLevels;
import org.example.audio.AudioPlayer;
import org.example.models.ModelFiles;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Synthèse vocale neuronale hors ligne avec <b>Supertonic 3</b>, exécuté par sherpa-onnx.
 * Un seul modèle parle 31 langues (dont le français et l'anglais) avec 10 voix au choix,
 * directement à partir du texte, sans phonémiseur externe.
 * <p>
 * Un thread dédié synthétise puis joue les phrases l'une après l'autre.
 */
public final class SpeechSynthesizer implements Voice {

    private final OfflineTts tts;
    private final GenerationConfig generation = new GenerationConfig();
    private final AudioLevels levels;
    private final AudioPlayer player;

    private final BlockingQueue<String> queue = new LinkedBlockingQueue<>();
    private final Object lock = new Object();
    private int pending; // phrases reçues mais pas encore jouées, protégé par lock
    private final Thread worker;

    /**
     * @param modelDir  dossier du modèle Supertonic 3
     * @param language  code de langue : fr, en, de, es...
     * @param speakerId voix, de 0 à 9
     * @param speed     1.0 = normal, 0.9 = plus lent, 1.2 = plus rapide
     * @param steps     étapes de génération : plus = meilleure qualité mais plus lent (5 à 10)
     * @param levels    où publier le niveau de la voix (pour l'animation du visage)
     */
    public SpeechSynthesizer(Path modelDir, String language, int speakerId, float speed, int steps, int threads,
                             AudioLevels levels) {
        this.levels = levels;
        this.player = new AudioPlayer(levels);
        OfflineTtsSupertonicModelConfig supertonic = OfflineTtsSupertonicModelConfig.builder()
                .setDurationPredictor(ModelFiles.findOnnx(modelDir, "duration_predictor").toString())
                .setTextEncoder(ModelFiles.findOnnx(modelDir, "text_encoder").toString())
                .setVectorEstimator(ModelFiles.findOnnx(modelDir, "vector_estimator").toString())
                .setVocoder(ModelFiles.findOnnx(modelDir, "vocoder").toString())
                .setTtsJson(ModelFiles.requireFile(modelDir.resolve("tts.json")).toString())
                .setUnicodeIndexer(ModelFiles.requireFile(modelDir.resolve("unicode_indexer.bin")).toString())
                .setVoiceStyle(ModelFiles.requireFile(modelDir.resolve("voice.bin")).toString())
                .build();
        tts = new OfflineTts(OfflineTtsConfig.builder()
                .setModel(OfflineTtsModelConfig.builder()
                        .setSupertonic(supertonic)
                        .setNumThreads(threads)
                        .setDebug(false)
                        .build())
                .build());

        generation.setSid(speakerId);
        generation.setSpeed(speed);
        generation.setNumSteps(steps);
        generation.setExtra(Map.of("lang", language));

        worker = Thread.ofPlatform().name("baymax-voice").daemon().start(this::speakLoop);
    }

    /** Synthétise sans jouer : utilisé par le diagnostic et pour écrire des fichiers WAV. */
    public GeneratedAudio synthesize(String text) {
        return tts.generateWithConfig(text, generation);
    }

    @Override
    public void say(String sentence) {
        if (sentence == null || sentence.isBlank()) return;
        synchronized (lock) {
            pending++;
        }
        queue.add(sentence);
    }

    @Override
    public void awaitSilence() throws InterruptedException {
        synchronized (lock) {
            while (pending > 0) lock.wait();
        }
        player.drain();
    }

    @Override
    public void shutUp() {
        List<String> dropped = new ArrayList<>();
        queue.drainTo(dropped);
        finished(dropped.size());
        player.cancel();
        levels.setSpeaking(false);
    }

    @Override
    public void close() {
        shutUp();
        worker.interrupt();
        try {
            worker.join(5_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        player.close();
        if (!worker.isAlive()) tts.release(); // ne jamais libérer le modèle pendant qu'il sert
    }

    private void speakLoop() {
        while (true) {
            String sentence;
            try {
                sentence = queue.take();
            } catch (InterruptedException e) {
                return;
            }
            try {
                GeneratedAudio audio = synthesize(sentence);
                if (audio.getSampleRate() > 0 && audio.getSamples().length > 0) {
                    levels.setSpeaking(true);
                    player.play(audio.getSamples(), audio.getSampleRate());
                } else {
                    System.err.println("[voix] synthèse vide pour « " + sentence + " »");
                }
            } catch (Exception e) {
                System.err.println("[voix] impossible de dire « " + sentence + " » : " + e.getMessage());
            } finally {
                if (queue.isEmpty()) levels.setSpeaking(false);
                finished(1);
            }
        }
    }

    private void finished(int count) {
        if (count == 0) return;
        synchronized (lock) {
            pending -= count;
            lock.notifyAll();
        }
    }
}
