package org.example;

import org.example.audio.HighPassFilter;
import org.example.audio.Microphone;
import org.example.audio.Pcm;
import org.example.config.BaymaxConfig;
import org.example.stt.DebugRecorder;
import org.example.stt.SpeechRecognizer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * {@code --mic-test} : enregistre quelques secondes de votre voix et explique ce que Baymax
 * en comprend (niveau, saturation, bruit, phrases détectées, transcription). C'est l'outil à
 * lancer quand Baymax « entend mal ».
 */
final class MicTest {

    private static final int SECONDS = 6;
    private static final int RATE = Microphone.SAMPLE_RATE;

    private MicTest() {
    }

    static void run(BaymaxConfig config) throws Exception {
        System.out.println("Test du micro\n");
        System.out.println("Chargement des oreilles…");
        SpeechRecognizer withDenoiser = new SpeechRecognizer(config.vadModelPath(), config.asrModelDir(),
                config.denoiseModelPath(), config.threads());
        SpeechRecognizer withoutDenoiser = new SpeechRecognizer(config.vadModelPath(), config.asrModelDir(),
                null, config.threads());

        float[] raw;
        try (Microphone mic = new Microphone(100)) {
            System.out.println("\nDans 2 secondes, dites par exemple, à votre distance habituelle :");
            System.out.println("   « Bonjour Baymax, j'ai mal à la tête depuis ce matin. »\n");
            Thread.sleep(2000);
            mic.start();
            System.out.print("🎤 Enregistrement");
            List<float[]> chunks = new ArrayList<>();
            for (int i = 0; i < SECONDS * 10; i++) {
                chunks.add(mic.read());
                if (i % 10 == 9) System.out.print(" " + (SECONDS - i / 10 - 1));
                System.out.flush();
            }
            System.out.println(" ✓\n");
            raw = concat(chunks);
        }

        Path wav = Files.createTempFile("baymax-mic-test-", ".wav");
        DebugRecorder.writeWav(wav, raw, RATE);

        // --- Mesures sur le signal ---
        double offset = Arrays.stream(toDoubles(raw)).average().orElse(0);
        double peak = 0;
        int clipped = 0;
        for (float v : raw) {
            peak = Math.max(peak, Math.abs(v));
            if (Math.abs(v) >= 0.99f) clipped++;
        }
        float[] filtered = new HighPassFilter(80, RATE).process(raw);
        double[] blocks = new double[filtered.length / 1600];
        for (int i = 0; i < blocks.length; i++) {
            blocks[i] = Pcm.rms(Arrays.copyOfRange(filtered, i * 1600, (i + 1) * 1600));
        }
        double[] sorted = blocks.clone();
        Arrays.sort(sorted);
        double noise = dbfs(sorted[(int) (sorted.length * 0.1)]);
        double voice = dbfs(sorted[(int) (sorted.length * 0.95)]);

        System.out.printf("  Décalage continu   %+.2f %s%n", offset, Math.abs(offset) > 0.02 ? "(corrigé par le filtre passe-haut)" : "");
        System.out.printf("  Crête              %.2f %s%n", peak, clipped > 0 ? "— %d échantillons saturés".formatted(clipped) : "");
        System.out.printf("  Bruit de fond      %.0f dBFS%n", noise);
        System.out.printf("  Votre voix         %.0f dBFS (écart avec le bruit : %.0f dB)%n%n", voice, voice - noise);

        // --- Ce que Baymax en comprend ---
        float[] withTail = appendSilence(raw, offset);
        System.out.println("  Phrases détectées, avec débruiteur (réglage de Baymax) :");
        printSentences(withDenoiser, withTail);
        System.out.println("  Phrases détectées, sans débruiteur :");
        printSentences(withoutDenoiser, withTail);
        System.out.println("  Transcription de tout l'enregistrement, sans découpage :");
        System.out.println("     « " + withDenoiser.transcribe(filtered, RATE) + " »\n");

        // --- Verdict ---
        List<String> advice = new ArrayList<>();
        if (clipped > raw.length / 1000) {
            advice.add("Le micro sature : baissez le volume d'entrée (Paramètres > Son > Entrée, ou pavucontrol) vers 60-70 %.");
        }
        if (voice < -40) {
            advice.add("Votre voix arrive très faible : rapprochez-vous du micro ou montez le volume d'entrée.");
        }
        if (voice - noise < 12) {
            advice.add("Votre voix se distingue mal du bruit : réduisez le bruit ambiant ou utilisez un micro-casque.");
        }
        if (advice.isEmpty()) advice.add("Le signal est bon. Si une phrase est mal comprise, activez BAYMAX_DEBUG_AUDIO pour la réécouter.");
        System.out.println("  Conseils :");
        advice.forEach(a -> System.out.println("   • " + a));
        System.out.println("\n  Enregistrement brut : " + wav);

        withDenoiser.close();
        withoutDenoiser.close();
    }

    private static void printSentences(SpeechRecognizer ears, float[] audio) {
        ears.reset();
        int count = 0;
        for (int off = 0; off < audio.length; off += 1600) {
            for (String sentence : ears.accept(Arrays.copyOfRange(audio, off, Math.min(audio.length, off + 1600)))) {
                System.out.println("     « " + sentence + " »");
                count++;
            }
        }
        if (count == 0) System.out.println("     (aucune)");
    }

    /** Ajoute 1,5 s de « silence » au niveau du décalage du micro, pour que la dernière phrase se termine. */
    private static float[] appendSilence(float[] raw, double offset) {
        float[] out = Arrays.copyOf(raw, raw.length + RATE * 3 / 2);
        Arrays.fill(out, raw.length, out.length, (float) offset);
        return out;
    }

    private static float[] concat(List<float[]> chunks) {
        float[] out = new float[chunks.stream().mapToInt(c -> c.length).sum()];
        int pos = 0;
        for (float[] c : chunks) {
            System.arraycopy(c, 0, out, pos, c.length);
            pos += c.length;
        }
        return out;
    }

    private static double[] toDoubles(float[] x) {
        double[] out = new double[x.length];
        for (int i = 0; i < x.length; i++) out[i] = x[i];
        return out;
    }

    private static double dbfs(double rms) {
        return 20 * Math.log10(Math.max(rms, 1e-6));
    }
}
