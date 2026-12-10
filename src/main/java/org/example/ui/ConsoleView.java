package org.example.ui;

import org.example.BaymaxListener;

/** Affichage dans le terminal. */
public final class ConsoleView implements BaymaxListener {

    private final boolean keyboard;
    private boolean announcedListening;

    /** @param keyboard vrai si l'utilisateur tape ses messages : on lui affiche une invite. */
    public ConsoleView(boolean keyboard) {
        this.keyboard = keyboard;
    }

    @Override
    public void onState(State state) {
        if (state == State.LISTENING && !keyboard && !announcedListening) {
            System.out.println("\n🎤 Je vous écoute. (Ctrl+C pour quitter)\n");
            announcedListening = true;
        }
    }

    @Override
    public void onUserMessage(String text, boolean spoken) {
        if (spoken) System.out.println("Vous   › " + text);
    }

    @Override
    public void onIgnored(String text) {
        System.out.println("   (ignoré : « " + text + " »)");
    }

    @Override
    public void onAnswerStart() {
        System.out.print("Baymax › ");
    }

    @Override
    public void onAnswerToken(String token) {
        System.out.print(token);
        System.out.flush();
    }

    @Override
    public void onAnswerEnd() {
        System.out.println();
        if (keyboard) {
            System.out.print("Vous   › ");
            System.out.flush();
        }
    }

    @Override
    public void onInfo(String message) {
        System.out.println("   (" + message + ")");
    }

    @Override
    public void onError(String message) {
        System.err.println("   ↳ " + message);
    }
}
