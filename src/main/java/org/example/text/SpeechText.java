package org.example.text;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Petits outils de texte entre la reconnaissance vocale, le LLM et la synthèse vocale. */
public final class SpeechText {

    private static final Pattern URL = Pattern.compile("https?://\\S+");
    private static final Pattern MARKDOWN = Pattern.compile("[*_#`~>|]+");
    private static final Pattern LIST_BULLET = Pattern.compile("(?m)^\\s*(?:[-•]|\\d+[.)])\\s+");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern ACCENTS = Pattern.compile("\\p{M}+");
    private static final Pattern NOT_LETTER_OR_DIGIT = Pattern.compile("[^\\p{L}\\p{N}]+");

    private SpeechText() {
    }

    /**
     * Prépare une phrase du LLM pour la synthèse vocale : enlève le markdown, les puces,
     * les liens et les emoji, que la voix lirait mot à mot ou prononcerait mal.
     */
    public static String forSpeech(String text) {
        String cleaned = URL.matcher(text).replaceAll("");
        cleaned = LIST_BULLET.matcher(cleaned).replaceAll("");
        cleaned = MARKDOWN.matcher(cleaned).replaceAll("");
        cleaned = removeEmoji(cleaned);
        return SPACES.matcher(cleaned).replaceAll(" ").strip();
    }

    /** Vrai si le texte contient au moins un mot (la reconnaissance renvoie parfois juste « . »). */
    public static boolean hasWords(String text) {
        return text != null && text.codePoints().filter(Character::isLetter).count() >= 2;
    }

    /** Minuscules, sans accents ni ponctuation ni espaces : « Bay-Max ! » → « baymax ». */
    public static String normalize(String text) {
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD);
        String noAccents = ACCENTS.matcher(decomposed).replaceAll("");
        return NOT_LETTER_OR_DIGIT.matcher(noAccents.toLowerCase(Locale.ROOT)).replaceAll("");
    }

    private static String removeEmoji(String text) {
        StringBuilder out = new StringBuilder(text.length());
        text.codePoints()
                .filter(cp -> !(cp >= 0x1F000                       // emoji, pictogrammes
                        || (cp >= 0x2600 && cp <= 0x27BF)           // symboles divers, dingbats
                        || cp == 0xFE0F || cp == 0x200D))           // sélecteurs de variante, ZWJ
                .forEach(out::appendCodePoint);
        return out.toString();
    }
}
