package org.example.text;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WakeWordTest {

    private final WakeWord baymax = WakeWord.of("Baymax");

    @Test
    void matchesCommonTranscriptionVariants() {
        assertTrue(baymax.isIn("Baymax, quelle heure est-il ?"));
        assertTrue(baymax.isIn("Dis Bay Max, j'ai mal à la tête"));
        assertTrue(baymax.isIn("Beymax tu m'entends ?"));
        assertTrue(baymax.isIn("Bémax, bonjour"));
        assertTrue(baymax.isIn("Beau Max, ça va ?"));
    }

    @Test
    void ignoresUnrelatedSentences() {
        assertFalse(baymax.isIn("Tu peux me passer le sel ?"));
        assertFalse(baymax.isIn("On regarde un film ce soir"));
    }

    @Test
    void emptyWakeWordMeansAlwaysListening() {
        assertNull(WakeWord.of(""));
        assertNull(WakeWord.of(null));
    }

    @Test
    void levenshteinDistance() {
        assertEquals(0, WakeWord.distance("baymax", "baymax"));
        assertEquals(1, WakeWord.distance("beymax", "baymax"));
        assertEquals(3, WakeWord.distance("", "abc"));
    }
}
