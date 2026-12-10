package org.example.audio;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HighPassFilterTest {

    private static final int RATE = 16_000;

    private static float[] sine(double hz, double amplitude, double offset, int samples) {
        float[] x = new float[samples];
        for (int i = 0; i < samples; i++) x[i] = (float) (offset + amplitude * Math.sin(2 * Math.PI * hz * i / RATE));
        return x;
    }

    /** RMS de la seconde moitié, une fois le filtre stabilisé. */
    private static double steadyRms(float[] x) {
        return Pcm.rms(Arrays.copyOfRange(x, x.length / 2, x.length));
    }

    @Test
    void removesTheMicrophoneDcOffset() {
        float[] out = new HighPassFilter(80, RATE).process(sine(300, 0.1, 0.19, RATE));
        double mean = 0;
        for (int i = out.length / 2; i < out.length; i++) mean += out[i];
        assertEquals(0, mean / (out.length / 2.0), 1e-3);
    }

    @Test
    void keepsTheVoiceAndRemovesRumble() {
        double voice = steadyRms(new HighPassFilter(80, RATE).process(sine(300, 0.1, 0, RATE)));
        double rumble = steadyRms(new HighPassFilter(80, RATE).process(sine(20, 0.1, 0, RATE)));
        assertEquals(0.1 / Math.sqrt(2), voice, 0.005);           // la voix passe quasi intacte
        assertTrue(rumble < 0.1 / Math.sqrt(2) / 10, "20 Hz atténué d'au moins 20 dB");
    }

    @Test
    void doesNotClickWhenStartingOnAnOffset() {
        float[] out = new HighPassFilter(80, RATE).process(sine(0, 0, 0.2, 1600));
        for (float v : out) assertEquals(0, v, 1e-6);
    }

    @Test
    void stateCarriesAcrossChunks() {
        float[] signal = sine(200, 0.2, 0.1, 3200);
        float[] whole = new HighPassFilter(80, RATE).process(signal);
        HighPassFilter chunked = new HighPassFilter(80, RATE);
        float[] a = chunked.process(Arrays.copyOfRange(signal, 0, 1600));
        float[] b = chunked.process(Arrays.copyOfRange(signal, 1600, 3200));
        for (int i = 0; i < 1600; i++) {
            assertEquals(whole[i], a[i], 1e-6);
            assertEquals(whole[1600 + i], b[i], 1e-6);
        }
    }
}
