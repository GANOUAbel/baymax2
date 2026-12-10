package org.example.tts;

/**
 * La bouche de Baymax. Les phrases sont mises en file d'attente et prononcées dans l'ordre,
 * pendant que le LLM continue d'écrire la suite.
 */
public interface Voice extends AutoCloseable {

    /** Ajoute une phrase à dire. Ne bloque pas. */
    void say(String sentence);

    /** Bloque jusqu'à ce que toutes les phrases en attente aient été prononcées. */
    void awaitSilence() throws InterruptedException;

    /** Coupe la parole immédiatement et vide la file d'attente. */
    void shutUp();

    @Override
    void close();

    /** Une voix muette, pour le mode texte sans son. */
    static Voice mute() {
        return new Voice() {
            @Override public void say(String sentence) { }
            @Override public void awaitSilence() { }
            @Override public void shutUp() { }
            @Override public void close() { }
        };
    }
}
