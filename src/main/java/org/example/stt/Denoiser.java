package org.example.stt;

import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserGtcrnModelConfig;
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserModelConfig;
import com.k2fsa.sherpa.onnx.OnlineSpeechDenoiser;
import com.k2fsa.sherpa.onnx.OnlineSpeechDenoiserConfig;
import org.example.audio.Microphone;
import org.example.models.ModelFiles;

import java.nio.file.Path;

/**
 * Débruiteur neuronal en temps réel (<b>GTCRN</b>, 0,5 Mo) exécuté par sherpa-onnx.
 * <p>
 * Il ne sert qu'à la <i>détection</i> de parole : mesuré sur ce projet, il permet de trouver
 * toutes les phrases même quand la voix est faible ou le bruit fort. En revanche, la
 * reconnaissance (Parakeet) est meilleure sur l'audio non débruité : les artefacts du
 * débruitage lui font perdre des mots. Le texte est donc toujours reconnu sur l'audio original.
 * <p>
 * La sortie est alignée sur l'entrée (l'échantillon n de la sortie correspond à l'échantillon n
 * de l'entrée) mais arrive avec un léger retard, de moins de 512 échantillons.
 */
public final class Denoiser implements AutoCloseable {

    private final OnlineSpeechDenoiser denoiser;

    public Denoiser(Path model) {
        denoiser = new OnlineSpeechDenoiser(OnlineSpeechDenoiserConfig.builder()
                .setModel(OfflineSpeechDenoiserModelConfig.builder()
                        .setGtcrn(OfflineSpeechDenoiserGtcrnModelConfig.builder()
                                .setModel(ModelFiles.requireFile(model).toString())
                                .build())
                        .setNumThreads(1)
                        .setDebug(false)
                        .build())
                .build());
    }

    public float[] process(float[] samples) {
        if (samples.length == 0) return samples;
        return denoiser.run(samples, Microphone.SAMPLE_RATE).getSamples();
    }

    public void reset() {
        denoiser.reset();
    }

    @Override
    public void close() {
        denoiser.release();
    }
}
