package org.example.audio;

/**
 * Filtre passe-haut Butterworth d'ordre 2. Il retire le décalage continu du micro et les
 * grondements graves (sous 80 Hz : vibrations, ventilation, bourdonnement), où se trouvaient
 * les deux tiers du bruit mesuré sur le micro intégré, sans toucher à la voix.
 */
public final class HighPassFilter {

    private final double b0, b1, b2, a1, a2;
    private double x1, x2, y1, y2;
    private boolean primed;

    public HighPassFilter(double cutoffHz, int sampleRate) {
        double w0 = 2 * Math.PI * cutoffHz / sampleRate;
        double alpha = Math.sin(w0) / (2 * Math.sqrt(0.5));
        double cos = Math.cos(w0);
        double a0 = 1 + alpha;
        b0 = (1 + cos) / 2 / a0;
        b1 = -(1 + cos) / a0;
        b2 = b0;
        a1 = -2 * cos / a0;
        a2 = (1 - alpha) / a0;
    }

    /** Filtre un bloc et renvoie un nouveau tableau. L'état est conservé d'un bloc à l'autre. */
    public float[] process(float[] in) {
        float[] out = new float[in.length];
        if (in.length == 0) return out;
        if (!primed) {
            // Démarre comme si le signal avait toujours valu son premier échantillon :
            // pas de « claquement » dû au décalage continu.
            x1 = x2 = in[0];
            y1 = y2 = 0;
            primed = true;
        }
        for (int i = 0; i < in.length; i++) {
            double y = b0 * in[i] + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1;
            x1 = in[i];
            y2 = y1;
            y1 = y;
            out[i] = (float) y;
        }
        return out;
    }

    public void reset() {
        primed = false;
    }
}
