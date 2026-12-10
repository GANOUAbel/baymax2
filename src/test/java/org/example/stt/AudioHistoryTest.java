package org.example.stt;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class AudioHistoryTest {

    private static float[] range(int from, int to) {
        float[] x = new float[to - from];
        for (int i = 0; i < x.length; i++) x[i] = from + i;
        return x;
    }

    @Test
    void returnsTheRequestedSlice() {
        AudioHistory history = new AudioHistory(100);
        history.append(range(0, 30));
        history.append(range(30, 60));
        assertArrayEquals(range(25, 40), history.slice(25, 15));
    }

    @Test
    void forgetsWhatIsOlderThanItsCapacity() {
        AudioHistory history = new AudioHistory(50);
        history.append(range(0, 120));
        assertArrayEquals(range(70, 80), history.slice(60, 20));   // 60..69 n'est plus en mémoire
        assertEquals(0, history.slice(200, 10).length);            // pas encore enregistré
    }

    @Test
    void positionsRestartAfterReset() {
        AudioHistory history = new AudioHistory(100);
        history.append(range(0, 40));
        history.reset();
        history.append(range(500, 520));
        assertArrayEquals(range(505, 510), history.slice(5, 5));
    }
}
