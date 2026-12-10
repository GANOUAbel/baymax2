package org.example.stt;

/**
 * Mémoire circulaire des dernières secondes d'audio, repérées par leur position depuis le
 * dernier {@link #reset()}. Permet de récupérer l'audio original d'une phrase dont la
 * détection de parole a donné le début et la longueur.
 */
final class AudioHistory {

    private final float[] ring;
    private long written;

    AudioHistory(int capacity) {
        ring = new float[capacity];
    }

    void append(float[] samples) {
        for (float s : samples) {
            ring[(int) (written % ring.length)] = s;
            written++;
        }
    }

    /** L'audio de [start, start + length), réduit à ce qui est encore en mémoire. */
    float[] slice(long start, int length) {
        long from = Math.max(start, Math.max(0, written - ring.length));
        long to = Math.min(start + length, written);
        if (to <= from) return new float[0];
        float[] out = new float[(int) (to - from)];
        for (int i = 0; i < out.length; i++) {
            out[i] = ring[(int) ((from + i) % ring.length)];
        }
        return out;
    }

    long written() {
        return written;
    }

    void reset() {
        written = 0;
    }
}
