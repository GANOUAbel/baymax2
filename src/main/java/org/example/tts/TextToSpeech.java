package org.example.tts;

import marytts.LocalMaryInterface;
import marytts.MaryInterface;
import marytts.exceptions.MaryConfigurationException;
import marytts.exceptions.SynthesisException;

import javax.sound.sampled.*;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Offline text-to-speech using MaryTTS.
 * Default voice: cmu-slt-hsmm (US English female).
 * Other voices: https://github.com/marytts/marytts/wiki/Voice-building
 */
public class TextToSpeech implements AutoCloseable {

    private static final String DEFAULT_VOICE = "cmu-slt-hsmm";
    private static final int BUFFER_SIZE = 4096;

    private final MaryInterface mary;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "tts-worker");
        t.setDaemon(true);
        return t;
    });

    private volatile SourceDataLine activeLine;
    private volatile Future<?> activeFuture;

    public TextToSpeech() throws MaryConfigurationException {
        this(DEFAULT_VOICE);
    }

    /**
     * @param voice MaryTTS voice name, e.g. "cmu-slt-hsmm" (US female), "cmu-bdl-hsmm" (US male)
     */
    public TextToSpeech(String voice) throws MaryConfigurationException {
        mary = new LocalMaryInterface();
        mary.setVoice(voice);
    }

    /** Synthesizes and plays {@code text}, blocking until playback finishes. */
    public void speak(String text) throws SynthesisException, LineUnavailableException, IOException {
        stop();
        playAudio(mary.generateAudio(text));
    }

    /** Synthesizes and plays {@code text} without blocking. Cancels any ongoing speech. */
    public void speakAsync(String text) {
        Future<?> prev = activeFuture;
        if (prev != null) prev.cancel(true);
        activeFuture = executor.submit(() -> {
            try {
                speak(text);
            } catch (Exception ignored) {}
        });
    }

    /** Synthesizes {@code text} and writes it to a WAV file instead of playing. */
    public void saveToWav(String text, String outputPath) throws SynthesisException, IOException {
        AudioInputStream audio = mary.generateAudio(text);
        AudioSystem.write(audio, AudioFileFormat.Type.WAVE, new File(outputPath));
    }

    /** Stops any currently playing speech immediately. */
    public void stop() {
        Future<?> f = activeFuture;
        if (f != null) f.cancel(true);
        SourceDataLine line = activeLine;
        if (line != null && line.isOpen()) {
            line.stop();
            line.close();
        }
        activeLine = null;
    }

    @Override
    public void close() {
        stop();
        executor.shutdownNow();
    }

    private void playAudio(AudioInputStream audio) throws LineUnavailableException, IOException {
        AudioFormat format = audio.getFormat();
        SourceDataLine line = (SourceDataLine) AudioSystem.getLine(
                new DataLine.Info(SourceDataLine.class, format));
        line.open(format);
        activeLine = line;
        line.start();


        byte[] buffer = new byte[BUFFER_SIZE];
        int bytesRead;
        try {
            while (!Thread.currentThread().isInterrupted()
                    && (bytesRead = audio.read(buffer)) != -1) {
                line.write(buffer, 0, bytesRead);
            }
            line.drain();
        } finally {
            line.stop();
            line.close();
            activeLine = null;
        }
    }

    public static void main(String[] args) throws Exception {
        String text = args.length > 0
                ? String.join(" ", args)
                : "Hello, I am Baymax, your personal healthcare companion.";

        try (TextToSpeech tts = new TextToSpeech()) {
            System.out.println("Speaking: " + text);
            tts.speak(text);
        }
    }
}
