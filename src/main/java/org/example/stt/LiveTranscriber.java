package org.example.stt;

import org.vosk.Model;
import org.vosk.Recognizer;

import javax.sound.sampled.*;
import java.io.IOException;

/**
 * Offline live transcriber using Vosk speech recognition.
 * Requires a Vosk model directory (download from https://alphacephei.com/vosk/models).
 */
public class LiveTranscriber implements AutoCloseable {

    private static final float SAMPLE_RATE = 16000f;
    private static final int BUFFER_SIZE = 4096;

    public interface TranscriptListener {
        void onPartialResult(String partial);
        void onFinalResult(String text);
    }

    private final Model model;
    private volatile boolean running;

    public LiveTranscriber(String modelPath) throws IOException {
        // Import le model a partir du dossier
        // Le chemin est preciser dans l'argument de la commande a executer
        // Le model doit etre en dehors du projet parce qu'au building, on aura un jar
        // qui est un fichier compresser et on ne peut pas lire diretement dans les fichiers comressers
        this.model = new Model(modelPath);
    }

    public void start(TranscriptListener listener) throws LineUnavailableException, IOException {
        AudioFormat format = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);

        if (!AudioSystem.isLineSupported(info)) {
            throw new LineUnavailableException("Microphone input not supported on this system");
        }

        TargetDataLine microphone = (TargetDataLine) AudioSystem.getLine(info);
        microphone.open(format, BUFFER_SIZE * 2);
        microphone.start();

        running = true;
        byte[] buffer = new byte[BUFFER_SIZE];

        try (Recognizer recognizer = new Recognizer(model, SAMPLE_RATE)) {
            while (running) {
                int bytesRead = microphone.read(buffer, 0, buffer.length);
                if (bytesRead <= 0) continue;

                if (recognizer.acceptWaveForm(buffer, bytesRead)) {
                    String text = extractField(recognizer.getResult(), "text");
                    if (!text.isEmpty()) {
                        listener.onFinalResult(text);
                    }
                } else {
                    String partial = extractField(recognizer.getPartialResult(), "partial");
                    if (!partial.isEmpty()) {
                        listener.onPartialResult(partial);
                    }
                }
            }

            // flush any remaining audio
            String finalText = extractField(recognizer.getFinalResult(), "text");
            if (!finalText.isEmpty()) {
                listener.onFinalResult(finalText);
            }
        } finally {
            microphone.stop();
            microphone.close();
        }
    }

    public void stop() {
        running = false;
    }

    @Override
    public void close() {
        model.close();
    }

    /** Extracts a string value from Vosk's simple JSON: {"text": "hello"} */
    private static String extractField(String json, String field) {
        String key = "\"" + field + "\"";
        int keyIdx = json.indexOf(key);
        if (keyIdx == -1) return "";
        int colon = json.indexOf(':', keyIdx + key.length());
        if (colon == -1) return "";
        int open = json.indexOf('"', colon + 1);
        if (open == -1) return "";
        int close = json.indexOf('"', open + 1);
        if (close == -1) return "";
        return json.substring(open + 1, close);
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("Usage: LiveTranscriber <path-to-vosk-model>");
            System.err.println("Download a model from https://alphacephei.com/vosk/models");
            System.exit(1);
        }

        try (LiveTranscriber transcriber = new LiveTranscriber(args[0])) {
            System.out.println("Listening... Press Ctrl+C to stop.");

            Runtime.getRuntime().addShutdownHook(new Thread(transcriber::stop));

            transcriber.start(new TranscriptListener() {
                @Override
                public void onPartialResult(String partial) {
                    System.out.print("\r[partial] " + partial + "          ");
                    System.out.flush();
                }

                @Override
                public void onFinalResult(String text) {
                    System.out.println("\r[final]   " + text + "          ");
                }
            });
        }
    }
}