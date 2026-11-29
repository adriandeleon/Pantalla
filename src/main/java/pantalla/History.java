package pantalla;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Snapshots of a monitor's settings over time, so changes can be undone. Stored one per
 * line, oldest first, in {@code history.tsv} next to the profiles:
 * {@code <epoch millis> TAB <monitor> TAB <reason> TAB <HEX>=<value>,<HEX>=<value>…}
 */
final class History {

    /** Oldest snapshots are dropped beyond this. */
    static final int LIMIT = 100;

    record Snapshot(Instant time, String monitor, String reason, Map<Integer, Integer> values) {

        /** "Today 11:52 · Opened the app", "Nov 28 09:10 · Before applying Night". */
        String label() {
            var local = time.atZone(ZoneId.systemDefault());
            String day = local.toLocalDate().equals(LocalDate.now())
                    ? "Today"
                    : local.format(DateTimeFormatter.ofPattern("MMM d"));
            return day + " " + local.format(DateTimeFormatter.ofPattern("HH:mm:ss")) + " · " + reason;
        }

        @Override
        public String toString() {
            return label();
        }
    }

    private final Path file;
    private final List<Snapshot> snapshots = new ArrayList<>();

    History() {
        this(Profiles.configDir().resolve("history.tsv"));
    }

    History(Path file) {
        this.file = file;
        load();
    }

    Path file() {
        return file;
    }

    /** This monitor's snapshots, newest first. */
    List<Snapshot> forMonitor(String monitor) {
        return snapshots.reversed().stream().filter(s -> s.monitor().equals(monitor)).toList();
    }

    /**
     * Records a snapshot, unless the values equal this monitor's most recent one (nothing
     * changed, so there is nothing new to go back to). Returns the snapshot that now holds
     * these values: the new one, or the existing one.
     */
    Snapshot add(String monitor, String reason, Map<Integer, Integer> values) throws IOException {
        Map<Integer, Integer> kept = Profiles.keep(values);
        List<Snapshot> mine = forMonitor(monitor);
        if (!mine.isEmpty() && mine.getFirst().values().equals(kept)) {
            return mine.getFirst();
        }
        Snapshot s = new Snapshot(Instant.now(), monitor, reason, kept);
        snapshots.add(s);
        while (snapshots.size() > LIMIT) {
            snapshots.removeFirst();
        }
        save();
        return s;
    }

    void remove(Snapshot s) throws IOException {
        snapshots.remove(s);
        save();
    }

    private void load() {
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String[] f = line.split("\t", -1);
                if (f.length != 4) {
                    continue;
                }
                try {
                    Map<Integer, Integer> values = new LinkedHashMap<>();
                    for (String pair : f[3].split(",")) {
                        int eq = pair.indexOf('=');
                        if (eq > 0) {
                            values.put(Integer.parseInt(pair.substring(0, eq), 16),
                                    Integer.parseInt(pair.substring(eq + 1)));
                        }
                    }
                    snapshots.add(new Snapshot(Instant.ofEpochMilli(Long.parseLong(f[0])), f[1], f[2],
                            Profiles.keep(values)));
                } catch (NumberFormatException ignored) {
                    // skip malformed lines
                }
            }
        } catch (IOException e) {
            // unreadable history: start empty
        }
    }

    private void save() throws IOException {
        Files.createDirectories(file.getParent());
        StringBuilder sb = new StringBuilder();
        for (Snapshot s : snapshots) {
            StringBuilder values = new StringBuilder();
            s.values().forEach((code, value) -> {
                if (!values.isEmpty()) {
                    values.append(',');
                }
                values.append("%02X=%d".formatted(code, value));
            });
            sb.append(s.time().toEpochMilli()).append('\t')
                    .append(clean(s.monitor())).append('\t')
                    .append(clean(s.reason())).append('\t')
                    .append(values).append('\n');
        }
        Files.writeString(file, sb, StandardCharsets.UTF_8);
    }

    private static String clean(String s) {
        return s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
    }
}
