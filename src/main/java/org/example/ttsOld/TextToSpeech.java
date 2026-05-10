package org.example.ttsOld;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Offline text-to-speech using espeak-ng.
 * Requires espeak-ng installed on the system (sudo dnf install espeak-ng).
 */
public class TextToSpeech implements AutoCloseable {

    private static final String ENGINE = "espeak-ng";

    private final String voice;
    private final int speed;
    private final int pitch;

    private volatile Process activeProcess;

    public TextToSpeech() {
        this("en", 150, 50);
    }

    /**
     * @param voice  espeak-ng voice name (e.g. "en", "en-us", "fr", "es")
     * @param speed  words per minute (80–450, default 175)
     * @param pitch  voice pitch 0–99 (default 50)
     */
    public TextToSpeech(String voice, int speed, int pitch) {
        this.voice = voice;
        this.speed = speed;
        this.pitch = pitch;
    }

    /** Speaks the text and blocks until playback finishes. */
    public void speak(String text) throws IOException, InterruptedException {
        stop();
        Process p = build(text, null).start();
        activeProcess = p;
        p.waitFor();
        activeProcess = null;
    }

    /** Speaks the text without blocking. Returns immediately. */
    public void speakAsync(String text) throws IOException {
        stop();
        activeProcess = build(text, null).start();
    }

    /** Synthesizes text and writes it to a WAV file instead of playing it. */
    public void saveToWav(String text, String outputPath) throws IOException, InterruptedException {
        build(text, outputPath).start().waitFor();
    }

    /** Stops any currently playing speech. */
    public void stop() {
        Process p = activeProcess;
        if (p != null && p.isAlive()) {
            p.destroy();
        }
        activeProcess = null;
    }

    @Override
    public void close() {
        stop();
    }

    private ProcessBuilder build(String text, String wavOutputPath) {
        List<String> cmd = new ArrayList<>();
        cmd.add(ENGINE);
        cmd.add("-v"); cmd.add(voice);
        cmd.add("-s"); cmd.add(String.valueOf(speed));
        cmd.add("-p"); cmd.add(String.valueOf(pitch));
        if (wavOutputPath != null) {
            cmd.add("-w"); cmd.add(wavOutputPath);
        }
        cmd.add(text);
        return new ProcessBuilder(cmd).redirectErrorStream(true);
    }

    public static void main(String[] args) throws Exception {
        String text = args.length > 0 ? String.join(" ", args) : "Hello, I am Baymax, your personal healthcare companion.";

        try (TextToSpeech tts = new TextToSpeech()) {
            System.out.println("Speaking: " + text);
            tts.speak(text);
        }
    }
}