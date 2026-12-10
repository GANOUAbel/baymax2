package org.example.text;

import java.util.function.Consumer;

/**
 * Reçoit le texte du LLM morceau par morceau et le rend phrase par phrase, pour que la
 * synthèse vocale commence à parler dès la première phrase terminée.
 * <p>
 * Les phrases trop courtes (« Bonjour ! ») sont regroupées avec la suivante : une voix
 * neuronale a une meilleure intonation sur une vraie phrase que sur un mot isolé.
 */
public final class SentenceSplitter {

    private static final int MIN_LENGTH = 20;
    private static final String END_OF_SENTENCE = ".!?…";

    private final StringBuilder buffer = new StringBuilder();
    private final Consumer<String> onSentence;

    public SentenceSplitter(Consumer<String> onSentence) {
        this.onSentence = onSentence;
    }

    public void accept(String token) {
        buffer.append(token);
        int cut;
        while ((cut = nextBoundary()) > 0) {
            emit(buffer.substring(0, cut));
            buffer.delete(0, cut);
        }
    }

    /** Rend ce qui reste à la fin de la réponse. */
    public void flush() {
        emit(buffer.toString());
        buffer.setLength(0);
    }

    /** Position juste après la fin de la première phrase complète, ou -1. */
    private int nextBoundary() {
        for (int i = 0; i < buffer.length() - 1; i++) {
            char c = buffer.charAt(i);
            boolean followedBySpace = Character.isWhitespace(buffer.charAt(i + 1));
            if (c == '\n' && !buffer.substring(0, i).isBlank()) {
                return i + 1;
            }
            // « 3.5 » ou « ... » collés au mot suivant ne terminent pas la phrase
            if (END_OF_SENTENCE.indexOf(c) >= 0 && followedBySpace && i + 1 >= MIN_LENGTH) {
                return i + 1;
            }
        }
        return -1;
    }

    private void emit(String sentence) {
        String trimmed = sentence.strip();
        if (!trimmed.isEmpty()) onSentence.accept(trimmed);
    }
}
