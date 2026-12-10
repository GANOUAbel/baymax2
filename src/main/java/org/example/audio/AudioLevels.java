package org.example.audio;

/**
 * Niveaux sonores du moment, partagés entre le moteur audio et l'interface (qui anime le
 * visage de Baymax avec). Écrit par les threads audio, lu par l'interface : tout est volatile.
 */
public final class AudioLevels {

    private volatile float input;
    private volatile float output;
    private volatile boolean speaking;

    /** Niveau du micro après nettoyage (RMS, 0 à 1). */
    public float input() {
        return input;
    }

    public void setInput(double rms) {
        input = (float) rms;
    }

    /** Niveau de la voix de Baymax en cours de lecture (RMS, 0 à 1). */
    public float output() {
        return output;
    }

    public void setOutput(double rms) {
        output = (float) rms;
    }

    /** Vrai pendant que Baymax parle à voix haute. */
    public boolean speaking() {
        return speaking;
    }

    public void setSpeaking(boolean value) {
        speaking = value;
        if (!value) output = 0;
    }
}
