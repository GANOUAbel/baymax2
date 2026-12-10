package org.example;

import com.k2fsa.sherpa.onnx.GeneratedAudio;
import org.example.audio.AudioLevels;
import org.example.audio.HighPassFilter;
import org.example.audio.Microphone;
import org.example.audio.Pcm;
import org.example.brain.Brain;
import org.example.brain.Persona;
import org.example.config.BaymaxConfig;
import org.example.stt.SpeechRecognizer;
import org.example.text.SpeechText;
import org.example.tts.SpeechSynthesizer;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * {@code --check} : vérifie chaque maillon de la chaîne sans rien jouer à voix haute.
 * La voix synthétise une phrase, la reconnaissance vocale la retranscrit (aller-retour),
 * puis on teste le micro, la sortie audio et le LLM.
 */
final class Diagnostics {

    private Diagnostics() {
    }

    static boolean run(BaymaxConfig config) {
        System.out.println("Diagnostic de Baymax\n");
        System.out.println("  Langue        " + config.language());
        System.out.println("  Modèles       " + config.modelsDir());
        System.out.println("  Cerveau       " + config.llmDescription());
        System.out.println("  Mot d'éveil   " + (config.wakeWord().isEmpty() ? "(aucun, répond à tout)" : config.wakeWord()));
        System.out.println("  Threads       " + config.threads() + "\n");

        Persona persona = Persona.forLanguage(config.language());
        Brain brain = new Brain(config, persona);
        brain.warmUp(); // charge le LLM pendant les autres tests, pour mesurer la latence réelle

        boolean ok = true;
        String sentence = config.language().equals("fr")
                ? "Bonjour, je suis Baymax. Sur une échelle de un à dix, comment évaluez-vous votre douleur ?"
                : "Hello, I am Baymax. On a scale of one to ten, how would you rate your pain?";

        GeneratedAudio audio = null;
        try {
            long t0 = System.nanoTime();
            SpeechSynthesizer voice = new SpeechSynthesizer(config.ttsModelDir(), config.language(),
                    config.ttsSpeakerId(), config.ttsSpeed(), config.ttsSteps(), 2, new AudioLevels());
            long loaded = millisSince(t0);
            t0 = System.nanoTime();
            GeneratedAudio generated = voice.synthesize(sentence);
            long elapsed = millisSince(t0);
            voice.close();
            if (generated.getSampleRate() <= 0 || generated.getSamples().length == 0) {
                throw new IllegalStateException("la synthèse n'a produit aucun son");
            }
            audio = generated;
            double seconds = audio.getSamples().length / (double) audio.getSampleRate();
            pass("Voix", "%s (voix %d) chargée en %d ms ; %.1f s d'audio synthétisées en %d ms",
                    config.ttsModel(), config.ttsSpeakerId(), loaded, seconds, elapsed);
        } catch (Exception e) {
            ok = fail("Voix", e);
        }

        try {
            long t0 = System.nanoTime();
            SpeechRecognizer ears = new SpeechRecognizer(config.vadModelPath(), config.asrModelDir(),
                    config.denoiseModelPath(), config.threads());
            long loaded = millisSince(t0);
            pass("Nettoyage", "passe-haut 80 Hz + %s",
                    ears.denoises() ? "débruiteur " + config.denoiseModel() + " pour la détection de parole" : "sans débruiteur");
            if (audio != null) {
                t0 = System.nanoTime();
                String heard = ears.transcribe(audio.getSamples(), audio.getSampleRate());
                pass("Oreilles", "%s chargé en %d ms ; aller-retour voix → texte en %d ms (%d %% de mots justes) :\n"
                                + "                « %s »",
                        config.asrModel(), loaded, millisSince(t0), wordAccuracy(sentence, heard), heard);
            } else {
                pass("Oreilles", "%s chargé en %d ms", config.asrModel(), loaded);
            }
            ears.close();
        } catch (Exception e) {
            ok = fail("Oreilles", e);
        }

        try (Microphone mic = new Microphone(100)) {
            mic.start();
            HighPassFilter filter = new HighPassFilter(80, Microphone.SAMPLE_RATE);
            double offset = 0;
            double noise = 0;
            for (int i = 0; i < 10; i++) {
                float[] raw = mic.read();
                double mean = 0;
                for (float v : raw) mean += v;
                offset += mean / Math.max(1, raw.length) / 10;
                noise = Math.max(noise, Pcm.rms(filter.process(raw)));
            }
            if (noise == 0) {
                warn("Micro", "ouvert, mais ne capte qu'un silence parfait : est-il coupé ?");
            } else {
                pass("Micro", "bruit de fond %.0f dBFS%s ; pour tester votre voix : --mic-test",
                        20 * Math.log10(noise),
                        Math.abs(offset) > 0.02 ? ", décalage continu %.2f (corrigé par le filtre)".formatted(offset) : "");
            }
        } catch (Exception e) {
            ok = fail("Micro", e);
        }

        try {
            AudioFormat format = new AudioFormat(44_100, 16, 1, true, false);
            try (SourceDataLine line = AudioSystem.getSourceDataLine(format)) {
                line.open(format);
            }
            pass("Haut-parleurs", "sortie audio disponible");
        } catch (Exception e) {
            ok = fail("Haut-parleurs", e);
        }

        try {
            long t0 = System.nanoTime();
            long[] firstToken = {-1};
            String answer = brain.ask(config.language().equals("fr")
                            ? "Présente-toi en une phrase."
                            : "Introduce yourself in one sentence.",
                    token -> {
                        if (firstToken[0] < 0) firstToken[0] = millisSince(t0);
                    });
            pass("Cerveau", "premier mot après %d ms, réponse complète en %d ms :\n                « %s »",
                    firstToken[0], millisSince(t0), SpeechText.forSpeech(answer));
        } catch (Exception e) {
            ok = fail("Cerveau", e);
        }

        System.out.println(ok
                ? "\nTout fonctionne. Lancez Baymax sans option pour lui parler."
                : "\nAu moins un maillon ne fonctionne pas : voir ci-dessus.");
        return ok;
    }

    /** Part des mots attendus retrouvés dans la transcription. */
    private static int wordAccuracy(String expected, String heard) {
        Set<String> heardWords = words(heard);
        Set<String> expectedWords = words(expected);
        long found = expectedWords.stream().filter(heardWords::contains).count();
        return (int) Math.round(100.0 * found / Math.max(1, expectedWords.size()));
    }

    private static Set<String> words(String text) {
        return Arrays.stream(text.split("[\\s'’-]+"))
                .map(SpeechText::normalize)
                .filter(w -> !w.isEmpty())
                .collect(Collectors.toSet());
    }

    private static long millisSince(long t0) {
        return (System.nanoTime() - t0) / 1_000_000;
    }

    private static void pass(String step, String format, Object... args) {
        System.out.printf("  ✔ %-13s %s%n", step, format.formatted(args));
    }

    private static void warn(String step, String message) {
        System.out.printf("  ! %-13s %s%n", step, message);
    }

    private static boolean fail(String step, Exception e) {
        System.out.printf("  ✘ %-13s %s%n", step, e.getMessage() == null ? e : e.getMessage());
        return false;
    }
}
