package org.example.audio;

/** Conversions entre PCM 16 bits little-endian et échantillons float dans [-1, 1]. */
public final class Pcm {

    private Pcm() {
    }

    public static float[] toFloats(byte[] pcm, int length) {
        float[] samples = new float[length / 2];
        for (int i = 0; i < samples.length; i++) {
            int lo = pcm[2 * i] & 0xFF;
            int hi = pcm[2 * i + 1];
            samples[i] = (short) ((hi << 8) | lo) / 32768f;
        }
        return samples;
    }

    public static byte[] toBytes(float[] samples) {
        byte[] pcm = new byte[samples.length * 2];
        for (int i = 0; i < samples.length; i++) {
            int value = Math.round(Math.clamp(samples[i], -1f, 1f) * 32767f);
            pcm[2 * i] = (byte) value;
            pcm[2 * i + 1] = (byte) (value >> 8);
        }
        return pcm;
    }

    /** Niveau moyen (RMS) d'un bloc, utile pour vérifier qu'un micro capte quelque chose. */
    public static double rms(float[] samples) {
        double sum = 0;
        for (float s : samples) sum += s * s;
        return samples.length == 0 ? 0 : Math.sqrt(sum / samples.length);
    }
}
