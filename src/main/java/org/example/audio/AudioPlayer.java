package org.example.audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;

/**
 * Joue des échantillons float sur la sortie audio par défaut. La ligne reste ouverte d'une
 * phrase à l'autre pour éviter les coupures et les clics entre deux phrases. Le niveau de ce
 * qui est joué est publié dans {@link AudioLevels} pour animer le visage de Baymax.
 */
public final class AudioPlayer implements AutoCloseable {

    /** ~23 ms à 44,1 kHz : assez fin pour que l'animation suive la voix. */
    private static final int CHUNK_SAMPLES = 1024;
    /** Tampon de la carte son : court, pour que l'animation ne soit pas en retard sur le son. */
    private static final double BUFFER_SECONDS = 0.2;

    private final AudioLevels levels;
    private SourceDataLine line;
    private int sampleRate;
    private volatile boolean cancelled;

    public AudioPlayer(AudioLevels levels) {
        this.levels = levels;
    }

    /** Joue les échantillons et rend la main quand ils sont dans le tampon de la carte son. */
    public synchronized void play(float[] samples, int rate) throws LineUnavailableException {
        cancelled = false;
        ensureOpen(rate);
        for (int off = 0; off < samples.length && !cancelled; off += CHUNK_SAMPLES) {
            int length = Math.min(CHUNK_SAMPLES, samples.length - off);
            float[] chunk = new float[length];
            System.arraycopy(samples, off, chunk, 0, length);
            levels.setOutput(Pcm.rms(chunk));
            byte[] pcm = Pcm.toBytes(chunk);
            line.write(pcm, 0, pcm.length);
        }
        levels.setOutput(0);
    }

    /** Attend que tout ce qui a été écrit soit réellement sorti des haut-parleurs. */
    public synchronized void drain() {
        if (line != null && !cancelled) line.drain();
    }

    /** Coupe immédiatement la lecture en cours. Appelable depuis n'importe quel thread. */
    public void cancel() {
        cancelled = true;
        SourceDataLine current = line;
        if (current != null) current.flush();
    }

    private void ensureOpen(int rate) throws LineUnavailableException {
        if (line != null && sampleRate == rate) return;
        if (line != null) {
            line.drain();
            line.close();
        }
        AudioFormat format = new AudioFormat(rate, 16, 1, true, false);
        line = AudioSystem.getSourceDataLine(format);
        line.open(format, (int) (rate * BUFFER_SECONDS) * 2);
        line.start();
        sampleRate = rate;
    }

    @Override
    public synchronized void close() {
        if (line != null) {
            line.stop();
            line.close();
            line = null;
        }
    }
}
