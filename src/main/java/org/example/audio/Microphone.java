package org.example.audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;

/**
 * Capture du micro en 16 kHz mono, le format attendu par la détection et la reconnaissance
 * de parole. Les échantillons sont rendus bruts, en float dans [-1, 1] : le nettoyage est fait
 * ensuite par {@link org.example.stt.SpeechRecognizer}.
 */
public final class Microphone implements AutoCloseable {

    public static final int SAMPLE_RATE = 16_000;

    private final TargetDataLine line;
    private final byte[] buffer;
    private int chunksToSkip;

    /** @param chunkMillis durée de chaque bloc renvoyé par {@link #read()} */
    public Microphone(int chunkMillis) throws LineUnavailableException {
        AudioFormat format = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
        line = AudioSystem.getTargetDataLine(format);
        line.open(format, SAMPLE_RATE * 2); // une seconde de tampon
        buffer = new byte[SAMPLE_RATE * chunkMillis / 1000 * 2];
    }

    /** Démarre (ou reprend) la capture en jetant l'audio resté en tampon. */
    public void start() {
        line.flush();
        line.start();
        chunksToSkip = 1; // le tout premier bloc contient un claquement de démarrage
    }

    /** Coupe la capture : ce qui est dit pendant la pause n'est jamais entendu. */
    public void pause() {
        line.stop();
        line.flush();
    }

    /** Bloque jusqu'au prochain bloc d'audio. La capture doit être démarrée. */
    public float[] read() {
        for (; chunksToSkip > 0; chunksToSkip--) {
            line.read(buffer, 0, buffer.length);
        }
        int bytes = line.read(buffer, 0, buffer.length);
        return Pcm.toFloats(buffer, bytes);
    }

    @Override
    public void close() {
        line.stop();
        line.close();
    }
}
