package org.example;

import org.example.BaymaxListener.State;
import org.example.audio.AudioLevels;
import org.example.audio.Microphone;
import org.example.brain.Brain;
import org.example.brain.Persona;
import org.example.stt.SpeechRecognizer;
import org.example.text.SentenceSplitter;
import org.example.text.SpeechText;
import org.example.text.WakeWord;
import org.example.tts.Voice;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Le chef d'orchestre : écoute → comprend → répond → parle.
 * <pre>
 *   micro ─► oreilles (nettoyage, VAD, Parakeet) ─► texte ─► cerveau (LLM) ─► phrases ─► voix
 *   clavier ───────────────────────────────────────┘
 * </pre>
 * On peut lui parler au micro ou lui écrire ({@link #send}). La conversation est en
 * semi-duplex : le micro est coupé pendant que Baymax parle, pour qu'il ne s'entende pas
 * lui-même et ne se réponde pas. Ce qu'il fait est raconté à un {@link BaymaxListener}.
 */
public final class Baymax {

    /** Après une réponse, on peut enchaîner sans redire le mot d'éveil pendant ce délai. */
    private static final Duration FOLLOW_UP = Duration.ofSeconds(20);
    private static final String QUIT = "\u0000quit";

    private final Persona persona;
    private final Brain brain;
    private final Voice voice;
    private final WakeWord wakeWord; // null : Baymax répond à tout ce qu'il entend
    private final BaymaxListener listener;
    private final AudioLevels levels;

    private final BlockingQueue<String> inbox = new LinkedBlockingQueue<>();
    private volatile boolean micWanted = true;
    private volatile boolean running = true;

    private Microphone mic;
    private SpeechRecognizer ears;
    private boolean micOn;
    private State state;

    public Baymax(Persona persona, Brain brain, Voice voice, WakeWord wakeWord,
                  BaymaxListener listener, AudioLevels levels) {
        this.persona = persona;
        this.brain = brain;
        this.voice = voice;
        this.wakeWord = wakeWord;
        this.listener = listener;
        this.levels = levels;
    }

    /** Envoie un message tapé au clavier. {@code /reset} efface la mémoire, {@code /quit} éteint Baymax. */
    public void send(String text) {
        inbox.add(text);
    }

    /** Éteint Baymax après avoir traité les messages déjà envoyés. */
    public void quit() {
        inbox.add(QUIT);
    }

    /** Éteint Baymax au plus vite, sans traiter les messages en attente. */
    public void stop() {
        running = false;
        inbox.add(QUIT);
    }

    /** Coupe ou rallume le micro (appelable depuis n'importe quel thread). */
    public void setMicEnabled(boolean enabled) {
        micWanted = enabled;
    }

    /** Coupe la parole à Baymax. */
    public void shutUp() {
        voice.shutUp();
    }

    /**
     * La boucle de conversation, jusqu'à {@link #quit()} ou la phrase d'arrêt.
     *
     * @param microphone null pour une conversation au clavier uniquement
     * @param recognizer null si {@code microphone} est null
     */
    public void run(Microphone microphone, SpeechRecognizer recognizer) throws InterruptedException {
        this.mic = microphone;
        this.ears = recognizer;
        say(persona.greeting());
        if (mic != null && wakeWord != null) {
            listener.onInfo("Commencez vos phrases par « " + wakeWord + " ».");
        }

        long followUpUntil = 0;
        while (running) {
            String typed = inbox.poll();
            if (typed != null) {
                if (!handleTyped(typed)) break;
                continue;
            }

            if (mic == null || !micWanted) {
                stopListening();
                setState(mic == null ? State.LISTENING : State.MIC_OFF);
                typed = inbox.poll(100, TimeUnit.MILLISECONDS);
                if (typed != null && !handleTyped(typed)) break;
                continue;
            }

            startListening();
            List<String> sentences = ears.accept(mic.read());
            levels.setInput(ears.level());
            setState(ears.hearsSpeech() ? State.HEARING : State.LISTENING);
            if (sentences.isEmpty()) continue;

            String heard = String.join(" ", sentences);
            if (!SpeechText.hasWords(heard)) continue;
            boolean addressed = wakeWord == null || wakeWord.isIn(heard) || System.nanoTime() < followUpUntil;
            if (!addressed) {
                listener.onIgnored(heard);
                continue;
            }
            listener.onUserMessage(heard, true);
            if (!converse(heard)) break;
            followUpUntil = System.nanoTime() + FOLLOW_UP.toNanos();
        }
        stopListening();
        setState(State.OFF);
    }

    private boolean handleTyped(String text) throws InterruptedException {
        if (text.equals(QUIT)) return false;
        String line = text.strip();
        if (line.isEmpty()) return true;
        switch (line) {
            case "/quit", "/exit" -> {
                return false;
            }
            case "/reset" -> {
                brain.forget();
                listener.onInfo("Mémoire effacée.");
                return true;
            }
            default -> {
                listener.onUserMessage(line, false);
                return converse(line);
            }
        }
    }

    /** Répond avec le micro coupé, puis le rallume. Renvoie false pour s'éteindre. */
    private boolean converse(String userText) throws InterruptedException {
        stopListening();
        boolean keepGoing = respond(userText);
        return keepGoing && running;
    }

    /**
     * Répond à une phrase de l'utilisateur. La réponse s'affiche et se prononce au fil de
     * l'eau ; la méthode rend la main quand Baymax a fini de parler.
     *
     * @return false si l'utilisateur a demandé à Baymax de s'éteindre
     */
    private boolean respond(String userText) throws InterruptedException {
        if (persona.isShutdown(userText)) {
            say(persona.goodbye());
            return false;
        }

        setState(State.THINKING);
        listener.onAnswerStart();
        SentenceSplitter splitter = new SentenceSplitter(sentence -> voice.say(SpeechText.forSpeech(sentence)));
        try {
            brain.ask(userText, token -> {
                listener.onAnswerToken(token);
                splitter.accept(token);
            });
            splitter.flush();
            listener.onAnswerEnd();
        } catch (Brain.BrainException e) {
            listener.onAnswerToken(persona.brainUnavailable());
            listener.onAnswerEnd();
            listener.onError(e.getMessage());
            voice.say(persona.brainUnavailable());
        }
        voice.awaitSilence();
        return true;
    }

    private void say(String text) throws InterruptedException {
        listener.onAnswerStart();
        listener.onAnswerToken(text);
        listener.onAnswerEnd();
        voice.say(text);
        voice.awaitSilence();
    }

    private void startListening() {
        if (micOn) return;
        ears.reset();
        mic.start();
        micOn = true;
    }

    private void stopListening() {
        if (!micOn) return;
        mic.pause();
        micOn = false;
        levels.setInput(0);
    }

    private void setState(State newState) {
        if (newState == state) return;
        state = newState;
        listener.onState(newState);
    }
}
