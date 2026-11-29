package pantalla;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import javafx.application.Platform;
import pantalla.ddc.DdcException;
import pantalla.ddc.DdcMonitor;

/**
 * Runs all DDC/CI traffic on one background thread (monitors handle one request at a
 * time, and each takes ~50–100 ms). Slider writes are coalesced: while a write for a
 * feature is queued, newer values replace it, so dragging a slider never builds a backlog.
 */
final class DdcWorker {

    interface Task<T> {
        T run() throws Exception;
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ddc");
        t.setDaemon(true);
        return t;
    });
    private final Map<Integer, Integer> pendingWrites = new ConcurrentHashMap<>();
    private final AtomicInteger queued = new AtomicInteger();
    private final Consumer<Throwable> onError;
    private volatile long lastWriteNanos;

    DdcWorker(Consumer<Throwable> onError) {
        this.onError = onError;
    }

    /** Runs {@code task} in the background and hands its result to {@code then} on the FX thread. */
    <T> void submit(Task<T> task, Consumer<T> then) {
        execute(() -> {
            try {
                T result = task.run();
                Platform.runLater(() -> then.accept(result));
            } catch (Throwable t) {
                Platform.runLater(() -> onError.accept(t));
            }
        });
    }

    /** Queues a write; if one for the same feature is still waiting, only the newest value is sent. */
    void write(DdcMonitor monitor, int code, int value) {
        if (pendingWrites.put(code, value) != null) {
            return; // the already-queued task will pick up the new value
        }
        execute(() -> {
            Integer latest = pendingWrites.remove(code);
            if (latest == null) {
                return;
            }
            try {
                monitor.set(code, latest);
                lastWriteNanos = System.nanoTime();
            } catch (DdcException e) {
                Platform.runLater(() -> onError.accept(e));
            }
        });
    }

    /** True when nothing is queued or running. */
    boolean idle() {
        return queued.get() == 0;
    }

    /** {@link System#nanoTime()} of this app's last successful write, or 0 if none yet. */
    long lastWriteNanos() {
        return lastWriteNanos;
    }

    private void execute(Runnable r) {
        queued.incrementAndGet();
        executor.execute(() -> {
            try {
                r.run();
            } finally {
                queued.decrementAndGet();
            }
        });
    }

    void shutdown(Runnable last) {
        executor.execute(last);
        executor.shutdown();
    }
}
