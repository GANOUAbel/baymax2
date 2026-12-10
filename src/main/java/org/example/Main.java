package org.example;

import org.example.BaymaxListener.State;
import org.example.audio.AudioLevels;
import org.example.audio.Microphone;
import org.example.brain.Brain;
import org.example.brain.Persona;
import org.example.config.BaymaxConfig;
import org.example.models.ModelFiles;
import org.example.stt.DebugRecorder;
import org.example.stt.SpeechRecognizer;
import org.example.text.WakeWord;
import org.example.tts.SpeechSynthesizer;
import org.example.tts.Voice;
import org.example.ui.BaymaxWindow;
import org.example.ui.ConsoleView;

import javax.sound.sampled.LineUnavailableException;
import java.awt.GraphicsEnvironment;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

/** Point d'entrée : {@code java -jar target/baymax.jar [options]}, voir {@link #printUsage()}. */
public final class Main {

    private static final Set<String> OPTIONS =
            Set.of("--console", "--text", "--mute", "--check", "--mic-test", "--help", "-h");

    public static void main(String[] args) {
        List<String> options = List.of(args);
        List<String> unknown = options.stream().filter(o -> !OPTIONS.contains(o)).toList();
        if (!unknown.isEmpty() || options.contains("--help") || options.contains("-h")) {
            if (!unknown.isEmpty()) System.err.println("Option inconnue : " + String.join(" ", unknown) + "\n");
            printUsage();
            System.exit(unknown.isEmpty() ? 0 : 2);
        }

        try {
            BaymaxConfig config = BaymaxConfig.load();
            if (options.contains("--check")) {
                System.exit(Diagnostics.run(config) ? 0 : 1);
            }
            if (options.contains("--mic-test")) {
                MicTest.run(config);
                System.exit(0);
            }
            boolean keyboard = options.contains("--text");
            boolean mute = options.contains("--mute");
            boolean window = !keyboard && !options.contains("--console") && !GraphicsEnvironment.isHeadless();
            if (window) {
                runWindow(config, mute);
            } else {
                runConsole(config, keyboard, mute);
            }
        } catch (IllegalArgumentException | ModelFiles.MissingModelException e) {
            System.err.println(e.getMessage());
            System.exit(1);
        } catch (LineUnavailableException e) {
            System.err.println("Micro indisponible : " + e.getMessage()
                    + "\n→ Vérifiez le micro, ou discutez au clavier avec --text.");
            System.exit(1);
        } catch (Exception e) {
            System.err.println("Erreur : " + e);
            System.exit(1);
        }
    }

    /** Fenêtre avec le visage animé : on peut parler au micro et écrire. */
    private static void runWindow(BaymaxConfig config, boolean mute) throws Exception {
        AudioLevels levels = new AudioLevels();
        BaymaxWindow window = BaymaxWindow.open(levels);
        window.onState(State.LOADING);
        try {
            Persona persona = Persona.forLanguage(config.language());
            Brain brain = new Brain(config, persona);
            brain.warmUp(); // le LLM se charge pendant qu'on charge la voix et les oreilles
            Voice voice = createVoice(config, mute, levels);

            Microphone mic = null;
            SpeechRecognizer ears = null;
            try {
                mic = new Microphone(100);
                ears = createEars(config);
            } catch (LineUnavailableException e) {
                window.onError("Micro indisponible (" + e.getMessage() + ") : vous pouvez écrire à Baymax.");
            }

            Baymax baymax = new Baymax(persona, brain, voice, WakeWord.of(config.wakeWord()), window, levels);
            window.onClose(() -> {
                baymax.stop();
                voice.shutUp();
                exitAfter(300);
            });
            window.connect(baymax, mic != null);
            baymax.run(mic, ears);
            exitAfter(2_500); // le temps de voir Baymax fermer les yeux
        } catch (ModelFiles.MissingModelException | IllegalArgumentException e) {
            window.onError(e.getMessage());
            window.onState(State.OFF);
        }
    }

    /** Terminal : à la voix, ou au clavier avec --text. */
    private static void runConsole(BaymaxConfig config, boolean keyboard, boolean mute) throws Exception {
        Persona persona = Persona.forLanguage(config.language());
        System.out.println("Baymax · langue " + config.language() + " · cerveau " + config.llmDescription());
        Brain brain = new Brain(config, persona);
        brain.warmUp();

        AudioLevels levels = new AudioLevels();
        if (!mute) System.out.println("Chargement de la voix…");
        try (Voice voice = createVoice(config, mute, levels)) {
            Baymax baymax = new Baymax(persona, brain, voice, WakeWord.of(config.wakeWord()),
                    new ConsoleView(keyboard), levels);
            if (keyboard) {
                Thread.ofPlatform().daemon().name("baymax-stdin").start(() -> readKeyboard(baymax));
                baymax.run(null, null);
                return;
            }
            System.out.println("Chargement de la reconnaissance vocale…");
            try (SpeechRecognizer ears = createEars(config);
                 Microphone mic = new Microphone(100)) {
                baymax.run(mic, ears);
            }
        }
    }

    private static Voice createVoice(BaymaxConfig config, boolean mute, AudioLevels levels) {
        return mute ? Voice.mute() : new SpeechSynthesizer(config.ttsModelDir(), config.language(),
                config.ttsSpeakerId(), config.ttsSpeed(), config.ttsSteps(), 2, levels);
    }

    private static SpeechRecognizer createEars(BaymaxConfig config) throws IOException {
        SpeechRecognizer ears = new SpeechRecognizer(config.vadModelPath(), config.asrModelDir(),
                config.denoiseModelPath(), config.threads());
        if (config.debugAudioPath() != null) {
            ears.enableDebugRecording(new DebugRecorder(config.debugAudioPath()));
            System.out.println("Les phrases entendues sont enregistrées dans " + config.debugAudioPath());
        }
        return ears;
    }

    private static void readKeyboard(Baymax baymax) {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) baymax.send(line);
        } catch (IOException ignored) {
            // fin de l'entrée standard
        }
        baymax.quit();
    }

    private static void exitAfter(long millis) {
        Thread.ofPlatform().daemon().start(() -> {
            try {
                Thread.sleep(millis);
            } catch (InterruptedException ignored) {
                // on quitte quand même
            }
            System.exit(0);
        });
    }

    private static void printUsage() {
        System.out.println("""
                Baymax, votre compagnon de santé personnel (assistant vocal hors ligne)

                Usage : java -jar target/baymax.jar [options]

                  (aucune)    fenêtre avec le visage de Baymax : parlez-lui ou écrivez-lui
                  --console   conversation à la voix dans le terminal, sans fenêtre
                  --text      conversation au clavier dans le terminal
                  --mute      sans synthèse vocale
                  --check     diagnostic : modèles, micro, haut-parleurs et LLM
                  --mic-test  enregistre votre voix et explique ce que Baymax en comprend
                  --help      cette aide

                Pour éteindre Baymax : dites « je suis satisfait de mes soins ».
                Configuration : fichier .env (voir .env.example).
                Premier lancement : ./scripts/setup.sh pour télécharger les modèles.
                """);
    }
}
