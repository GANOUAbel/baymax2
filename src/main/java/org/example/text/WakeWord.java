package org.example.text;

import java.util.regex.Pattern;

/**
 * Mot d'éveil reconnu dans le texte transcrit : Baymax ne répond que si on l'appelle.
 * La comparaison tolère les petites erreurs de transcription (« Bay Max », « Beymax »,
 * « Bémax »...) grâce à une distance d'édition.
 */
public final class WakeWord {

    private static final Pattern E_SOUNDS = Pattern.compile("ay|ai|ei|ey|ae");
    private static final Pattern O_SOUNDS = Pattern.compile("eau|au");

    private final String display;
    private final String word;
    private final int tolerance;

    private WakeWord(String word) {
        this.display = word.strip();
        this.word = phonetic(word);
        this.tolerance = this.word.length() <= 4 ? 0 : this.word.length() <= 6 ? 1 : 2;
    }

    /** Rapproche les graphies d'un même son : « Baymax », « Beymax », « Bémax » → « bemax ». */
    private static String phonetic(String text) {
        String normalized = SpeechText.normalize(text);
        return O_SOUNDS.matcher(E_SOUNDS.matcher(normalized).replaceAll("e")).replaceAll("o");
    }

    /** Mot d'éveil désactivé si {@code word} est vide : Baymax répond alors à tout. */
    public static WakeWord of(String word) {
        return word == null || word.isBlank() ? null : new WakeWord(word);
    }

    public boolean isIn(String heard) {
        String text = phonetic(heard);
        for (int start = 0; start < text.length(); start++) {
            for (int len = word.length() - tolerance; len <= word.length() + tolerance; len++) {
                if (len <= 0 || start + len > text.length()) continue;
                if (distance(text.substring(start, start + len), word) <= tolerance) return true;
            }
        }
        return false;
    }

    /** Distance de Levenshtein. */
    static int distance(String a, String b) {
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) previous[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int substitution = previous[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                current[j] = Math.min(substitution, Math.min(previous[j], current[j - 1]) + 1);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length()];
    }

    @Override
    public String toString() {
        return display;
    }
}
