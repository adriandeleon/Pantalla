package pantalla;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pantalla.ddc.Vcp;

class HistoryTest {

    @TempDir
    Path dir;

    private Path file() {
        return dir.resolve("history.tsv");
    }

    @Test
    void newestFirstAndPerMonitor() throws IOException {
        History h = new History(file());
        h.add("A", "first", Map.of(Vcp.BRIGHTNESS, 10));
        h.add("B", "other monitor", Map.of(Vcp.BRIGHTNESS, 20));
        h.add("A", "second", Map.of(Vcp.BRIGHTNESS, 30));
        assertEquals(List.of("second", "first"), h.forMonitor("A").stream().map(History.Snapshot::reason).toList());
        assertEquals(1, h.forMonitor("B").size());
    }

    @Test
    void unchangedValuesDontMakeANewSnapshot() throws IOException {
        History h = new History(file());
        History.Snapshot first = h.add("A", "opened", Map.of(Vcp.BRIGHTNESS, 40));
        History.Snapshot again = h.add("A", "opened again", Map.of(Vcp.BRIGHTNESS, 40));
        assertSame(first, again);
        assertEquals(1, h.forMonitor("A").size());
    }

    @Test
    void keepsTheNewestHundred() throws IOException {
        History h = new History(file());
        for (int i = 0; i < History.LIMIT + 5; i++) {
            h.add("A", "n" + i, Map.of(Vcp.BRIGHTNESS, i));
        }
        List<History.Snapshot> all = h.forMonitor("A");
        assertEquals(History.LIMIT, all.size());
        assertEquals("n" + (History.LIMIT + 4), all.getFirst().reason());
        assertEquals("n5", all.getLast().reason());
    }

    @Test
    void survivesARoundTripWithTabsInTheText() throws IOException {
        History h = new History(file());
        h.add("Mon\titor", "before\ttrying\nHDR", Map.of(Vcp.BRIGHTNESS, 40, Vcp.GB_PICTURE_MODE, 7));
        History again = new History(file());
        History.Snapshot s = again.forMonitor("Mon itor").getFirst();
        assertEquals("before trying HDR", s.reason());
        assertEquals(Map.of(Vcp.GB_PICTURE_MODE, 7, Vcp.BRIGHTNESS, 40), s.values());
    }

    @Test
    void removeAndMalformedLines() throws IOException {
        History h = new History(file());
        History.Snapshot s = h.add("A", "x", Map.of(Vcp.BRIGHTNESS, 1));
        h.remove(s);
        Files.writeString(file(), "garbage\n1\tA\tok\t10=5\nnot-a-number\tA\tbad\t10=5\n");
        assertEquals(List.of("ok"), new History(file()).forMonitor("A").stream().map(History.Snapshot::reason).toList());
    }
}
