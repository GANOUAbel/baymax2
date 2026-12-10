package org.example.config;

import io.github.cdimascio.dotenv.Dotenv;

import java.nio.file.Path;
import java.util.Locale;

/**
 * Toute la configuration de Baymax. Chaque valeur se lit, par ordre de priorité, dans
 * les variables d'environnement, puis dans le fichier {@code .env}, puis prend sa valeur
 * par défaut. Voir {@code .env.example} pour la liste complète.
 */
public record BaymaxConfig(
        String language,
        Path modelsDir,
        String asrModel,
        String denoiseModel,
        String ttsModel,
        float ttsSpeed,
        int ttsSpeakerId,
        int ttsSteps,
        String llmBackend,
        String ollamaUrl,
        String ollamaModel,
        String hfApiKey,
        String hfBaseUrl,
        String hfModel,
        String wakeWord,
        String debugAudioDir,
        int threads) {

    public static final String OLLAMA = "ollama";
    public static final String HUGGING_FACE = "huggingface";

    /**
     * Voix Supertonic par défaut. Mesures de hauteur (F0) : 0 à 4 sont des voix féminines
     * (174 à 206 Hz), 5 à 9 masculines (96 à 140 Hz). La 5 est une voix d'homme douce, comme Baymax.
     */
    private static final int DEFAULT_SPEAKER = 5;

    public static BaymaxConfig load() {
        Dotenv env = Dotenv.configure().ignoreIfMissing().ignoreIfMalformed().load();

        String language = get(env, "BAYMAX_LANG", "fr").toLowerCase(Locale.ROOT);
        if (!language.equals("fr") && !language.equals("en")) {
            throw new IllegalArgumentException("BAYMAX_LANG doit valoir fr ou en, pas : " + language);
        }
        String backend = get(env, "BAYMAX_LLM", OLLAMA).toLowerCase(Locale.ROOT);
        if (!backend.equals(OLLAMA) && !backend.equals(HUGGING_FACE)) {
            throw new IllegalArgumentException("BAYMAX_LLM doit valoir ollama ou huggingface, pas : " + backend);
        }
        String hfKey = get(env, "HF_API_KEY", "");
        if (backend.equals(HUGGING_FACE) && hfKey.isBlank()) {
            throw new IllegalArgumentException("BAYMAX_LLM=huggingface demande une clé HF_API_KEY (dans .env)");
        }

        int defaultThreads = Math.clamp(Runtime.getRuntime().availableProcessors() / 2, 1, 4);

        return new BaymaxConfig(
                language,
                Path.of(get(env, "BAYMAX_MODELS_DIR", "models")).toAbsolutePath(),
                get(env, "BAYMAX_ASR_MODEL", "sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8"),
                env.get("BAYMAX_DENOISE_MODEL") == null ? "gtcrn_simple.onnx" : env.get("BAYMAX_DENOISE_MODEL").trim(),
                get(env, "BAYMAX_TTS_MODEL", "sherpa-onnx-supertonic-3-tts-int8-2026-05-11"),
                Float.parseFloat(get(env, "BAYMAX_TTS_SPEED", "1.0")),
                Integer.parseInt(get(env, "BAYMAX_TTS_SPEAKER", String.valueOf(DEFAULT_SPEAKER))),
                Integer.parseInt(get(env, "BAYMAX_TTS_STEPS", "8")),
                backend,
                get(env, "OLLAMA_URL", "http://localhost:11434"),
                get(env, "OLLAMA_MODEL", "gemma3:latest"),
                hfKey,
                get(env, "HF_BASE_URL", "https://router.huggingface.co/v1"),
                get(env, "HF_MODEL", "meta-llama/Llama-3.3-70B-Instruct"),
                get(env, "BAYMAX_WAKE_WORD", "").trim(),
                get(env, "BAYMAX_DEBUG_AUDIO", ""),
                Integer.parseInt(get(env, "BAYMAX_THREADS", String.valueOf(defaultThreads))));
    }

    public Path vadModelPath() {
        return modelsDir.resolve("silero_vad.onnx");
    }

    public Path asrModelDir() {
        return modelsDir.resolve(asrModel);
    }

    /** Modèle de débruitage, ou null si BAYMAX_DENOISE_MODEL est vide (débruitage désactivé). */
    public Path denoiseModelPath() {
        return denoiseModel.isEmpty() ? null : modelsDir.resolve(denoiseModel);
    }

    /** Dossier où enregistrer ce que Baymax entend, ou null. */
    public Path debugAudioPath() {
        return debugAudioDir.isEmpty() ? null : Path.of(debugAudioDir).toAbsolutePath();
    }

    public Path ttsModelDir() {
        return modelsDir.resolve(ttsModel);
    }

    /** Nom lisible du LLM utilisé, sans jamais afficher la clé d'API. */
    public String llmDescription() {
        return llmBackend.equals(OLLAMA)
                ? "Ollama " + ollamaModel + " (" + ollamaUrl + ")"
                : "Hugging Face " + hfModel;
    }

    private static String get(Dotenv env, String key, String defaultValue) {
        String value = env.get(key);
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }
}
