package org.example;

/**
 * Ce que Baymax raconte à son affichage (fenêtre ou terminal). Toutes les méthodes sont
 * appelées depuis les threads du moteur : une interface graphique doit repasser sur son
 * propre thread pour se mettre à jour.
 */
public interface BaymaxListener {

    enum State {
        /** Les modèles se chargent. */
        LOADING,
        /** En attente : Baymax écoute. */
        LISTENING,
        /** L'utilisateur est en train de parler. */
        HEARING,
        /** Le LLM prépare la réponse (Baymax peut déjà parler en même temps). */
        THINKING,
        /** Le micro est coupé : on ne peut parler à Baymax qu'au clavier. */
        MIC_OFF,
        /** Baymax s'est éteint. */
        OFF
    }

    default void onState(State state) {
    }

    /** Une phrase de l'utilisateur, dite au micro ({@code spoken}) ou tapée au clavier. */
    default void onUserMessage(String text, boolean spoken) {
    }

    /** Une phrase entendue mais ignorée, faute de mot d'éveil. */
    default void onIgnored(String text) {
    }

    /** Début d'une réponse de Baymax. */
    default void onAnswerStart() {
    }

    /** Un morceau de la réponse en cours. */
    default void onAnswerToken(String token) {
    }

    /** Fin de la réponse en cours. */
    default void onAnswerEnd() {
    }

    /** Information pour l'utilisateur (chargement, conseils...). */
    default void onInfo(String message) {
    }

    default void onError(String message) {
    }
}
