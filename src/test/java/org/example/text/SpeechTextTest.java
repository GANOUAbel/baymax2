package org.example.text;

import org.example.brain.Persona;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpeechTextTest {

    @Test
    void removesMarkdownEmojiAndLinks() {
        assertEquals("Buvez beaucoup d'eau et reposez-vous.",
                SpeechText.forSpeech("**Buvez** beaucoup d'eau 💧 et _reposez-vous_. https://exemple.fr"));
        assertEquals("Premier conseil", SpeechText.forSpeech("- Premier conseil"));
        assertEquals("Deuxième conseil", SpeechText.forSpeech("2. Deuxième conseil"));
    }

    @Test
    void keepsNormalPunctuationAndNumbers() {
        assertEquals("Sur une échelle de 1 à 10, combien ?",
                SpeechText.forSpeech("Sur une échelle de 1 à 10, combien ?"));
    }

    @Test
    void normalizesForComparison() {
        assertEquals("baymax", SpeechText.normalize("Bay-Max !"));
        assertEquals("ecoute", SpeechText.normalize("Écoute"));
    }

    @Test
    void detectsWhetherTranscriptionHasWords() {
        assertTrue(SpeechText.hasWords("Oui."));
        assertFalse(SpeechText.hasWords("."));
        assertFalse(SpeechText.hasWords(""));
    }

    @Test
    void recognizesShutdownPhrase() {
        Persona french = Persona.forLanguage("fr");
        assertTrue(french.isShutdown("Je suis satisfait de mes soins."));
        assertTrue(french.isShutdown("Au revoir, Baymax !"));
        assertFalse(french.isShutdown("Je ne suis pas sûr de mes soins de la peau"));
        assertTrue(Persona.forLanguage("en").isShutdown("I am satisfied with my care"));
    }
}
