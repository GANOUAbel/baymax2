package org.example.brain;

import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.ollama.OllamaChatRequestParameters;
import dev.langchain4j.model.ollama.OllamaStreamingChatModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.TokenStream;
import org.example.config.BaymaxConfig;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/**
 * Le cerveau de Baymax : un LLM piloté par LangChain4j, avec la mémoire de la conversation
 * et la réponse en streaming (on peut commencer à parler avant la fin de la réponse).
 * <ul>
 *   <li>{@code ollama} (défaut) : modèle local, gratuit et privé (gemma3, gemma4, qwen3, ...)</li>
 *   <li>{@code huggingface} : modèles hébergés via l'API compatible OpenAI de Hugging Face</li>
 * </ul>
 */
public final class Brain {

    /** Nombre de messages gardés en mémoire : assez pour suivre la conversation, pas trop pour rester rapide. */
    private static final int MEMORY_MESSAGES = 20;

    /**
     * Ollama décharge un modèle après 5 minutes d'inactivité, et le recharger prend plusieurs
     * secondes sur CPU. On le garde en mémoire 30 minutes après chaque échange.
     */
    private static final Duration KEEP_ALIVE = Duration.ofMinutes(30);

    interface Assistant {
        TokenStream chat(String userMessage);
    }

    private final BaymaxConfig config;
    private final Persona persona;
    private final Assistant assistant;
    private final ChatMemory memory = MessageWindowChatMemory.withMaxMessages(MEMORY_MESSAGES);

    public Brain(BaymaxConfig config, Persona persona) {
        this.config = config;
        this.persona = persona;
        assistant = AiServices.builder(Assistant.class)
                .streamingChatModel(createModel(config))
                .chatMemory(memory)
                .systemMessageProvider(memoryId -> persona.systemPrompt(LocalDate.now()))
                .build();
    }

    /**
     * Pose une question et attend la réponse complète.
     *
     * @param onToken reçoit chaque morceau de texte dès que le modèle le produit
     * @return la réponse entière
     */
    public String ask(String question, Consumer<String> onToken) throws BrainException {
        CompletableFuture<String> answer = new CompletableFuture<>();
        assistant.chat(persona.withTime(question, LocalTime.now()))
                .onPartialResponse(onToken)
                .onCompleteResponse(response -> answer.complete(response.aiMessage().text()))
                .onError(answer::completeExceptionally)
                .start();
        try {
            return answer.get();
        } catch (ExecutionException e) {
            throw new BrainException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BrainException(e);
        }
    }

    /**
     * Prépare Ollama en arrière-plan : charge le modèle en mémoire et lui fait lire le prompt
     * système, qu'il garde en cache. La première vraie question est alors traitée en environ
     * une seconde au lieu de cinq à dix. Sans effet avec Hugging Face. Les erreurs sont
     * ignorées : si Ollama ne répond pas, la première question le signalera.
     */
    public void warmUp() {
        if (!config.llmBackend().equals(BaymaxConfig.OLLAMA)) return;
        String body = """
                {"model": %s, "stream": false, "keep_alive": "%ds", "options": {"num_predict": 1},
                 "messages": [{"role": "system", "content": %s}]}"""
                .formatted(json(config.ollamaModel()), KEEP_ALIVE.toSeconds(), json(persona.systemPrompt(LocalDate.now())));
        HttpRequest request = HttpRequest.newBuilder(URI.create(config.ollamaUrl() + "/api/chat"))
                .header("Content-Type", "application/json")
                .timeout(Duration.ofMinutes(2))
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpClient.newHttpClient().sendAsync(request, HttpResponse.BodyHandlers.discarding());
    }

    private static String json(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) out.append("\\u%04x".formatted((int) c));
                    else out.append(c);
                }
            }
        }
        return out.append('"').toString();
    }

    /** Efface la mémoire de la conversation. */
    public void forget() {
        memory.clear();
    }

    private static StreamingChatModel createModel(BaymaxConfig config) {
        return switch (config.llmBackend()) {
            case BaymaxConfig.OLLAMA -> OllamaStreamingChatModel.builder()
                    .baseUrl(config.ollamaUrl())
                    .modelName(config.ollamaModel())
                    .temperature(0.5)
                    .timeout(Duration.ofMinutes(3))
                    .defaultRequestParameters(OllamaChatRequestParameters.builder()
                            .keepAlive((int) KEEP_ALIVE.toSeconds())
                            .build())
                    .build();
            case BaymaxConfig.HUGGING_FACE -> OpenAiStreamingChatModel.builder()
                    .baseUrl(config.hfBaseUrl())
                    .apiKey(config.hfApiKey())
                    .modelName(config.hfModel())
                    .temperature(0.5)
                    .timeout(Duration.ofMinutes(2))
                    .build();
            default -> throw new IllegalArgumentException("LLM inconnu : " + config.llmBackend());
        };
    }

    public static final class BrainException extends Exception {
        BrainException(Throwable cause) {
            super(describe(cause), cause);
        }

        private static String describe(Throwable cause) {
            String message = cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
            if (message.contains("Connection refused") || cause instanceof java.net.ConnectException) {
                return "Ollama ne répond pas. Lancez-le avec : ollama serve";
            }
            if (message.contains("not found") && message.contains("model")) {
                return message + " → téléchargez-le avec : ollama pull <modèle>";
            }
            return message;
        }
    }
}
