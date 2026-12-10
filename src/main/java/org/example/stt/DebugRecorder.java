package org.example.stt;

import org.example.audio.Microphone;
import org.example.audio.Pcm;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Enregistre chaque phrase entendue (le WAV exact donné à la reconnaissance) et sa
 * transcription, pour comprendre pourquoi une phrase a été mal reconnue.
 * Activé par {@code BAYMAX_DEBUG_AUDIO=<dossier>}.
 */
public final class DebugRecorder {

    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    private final Path dir;

    public DebugRecorder(Path dir) throws IOException {
        this.dir = Files.createDirectories(dir);
    }

    public void save(float[] samples, String transcription) {
        String name = LocalDateTime.now().format(NAME);
        try {
            writeWav(dir.resolve(name + ".wav"), samples, Microphone.SAMPLE_RATE);
            Files.writeString(dir.resolve("transcriptions.txt"), name + ".wav\t" + transcription + "\n",
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            System.err.println("[debug audio] " + e.getMessage());
        }
    }

    public static void writeWav(Path file, float[] samples, int sampleRate) throws IOException {
        byte[] pcm = Pcm.toBytes(samples);
        AudioFormat format = new AudioFormat(sampleRate, 16, 1, true, false);
        try (AudioInputStream in = new AudioInputStream(new ByteArrayInputStream(pcm), format, samples.length)) {
            AudioSystem.write(in, AudioFileFormat.Type.WAVE, file.toFile());
        }
    }
}
