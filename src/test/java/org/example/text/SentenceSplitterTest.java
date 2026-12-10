package org.example.text;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SentenceSplitterTest {

    private static List<String> split(String... tokens) {
        List<String> sentences = new ArrayList<>();
        SentenceSplitter splitter = new SentenceSplitter(sentences::add);
        for (String token : tokens) splitter.accept(token);
        splitter.flush();
        return sentences;
    }

    @Test
    void splitsStreamedTokensIntoSentences() {
        assertEquals(
                List.of("Je suis Baymax, votre compagnon.", "Comment évaluez-vous votre douleur ?"),
                split("Je suis Bay", "max, votre compa", "gnon. Comment évaluez", "-vous votre douleur ?"));
    }

    @Test
    void mergesSentencesThatAreTooShort() {
        assertEquals(List.of("Bonjour ! Je suis Baymax, ravi de vous voir."),
                split("Bonjour ! Je suis Baymax, ravi de vous voir."));
    }

    @Test
    void doesNotSplitDecimalNumbers() {
        assertEquals(List.of("Votre température est de 38.5 degrés, c'est de la fièvre."),
                split("Votre température est de 38.5 degrés, c'est de la fièvre."));
    }

    @Test
    void splitsOnNewLines() {
        assertEquals(List.of("Buvez de l'eau", "Reposez-vous"), split("Buvez de l'eau\nReposez-vous"));
    }

    @Test
    void ignoresEmptyOutput() {
        assertEquals(List.of(), split("  ", "\n"));
    }
}
