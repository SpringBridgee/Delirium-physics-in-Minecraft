package dev.ragdoll.forge.body;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Parallelizes independent native body steps across worker threads while keeping Minecraft world access on the server thread.
 */
final class PhysicsExecutor {
    private static final int PARALLEL_THRESHOLD = 4;
    // The caller runs one slice. Bound the rest to the same worker count for the pool's lifetime.
    private static final int PARALLELISM = Math.max(2, Math.min(8, Runtime.getRuntime().availableProcessors() - 1));
    private static ExecutorService pool;

    private PhysicsExecutor() {}

    private static synchronized ExecutorService pool() {
        if (pool == null || pool.isShutdown()) {
            AtomicInteger id = new AtomicInteger(1);
            pool = Executors.newFixedThreadPool(PARALLELISM - 1, task -> {
                Thread thread = new Thread(task, "ActiveRagdoll-Physics-" + id.getAndIncrement());
                thread.setDaemon(true);
                return thread;
            });
        }
        return pool;
    }

    static void stepAll(List<Runnable> tasks) {
        int count = tasks.size();
        if (count < PARALLEL_THRESHOLD) {
            for (int i = 0; i < count; i++) tasks.get(i).run();
            return;
        }
        ExecutorService exec = pool();
        int slices = Math.min(PARALLELISM, count);
        List<Future<?>> futures = new ArrayList<>(slices - 1);
        Throwable failure = null;
        try {
            for (int s = 1; s < slices; s++) {
                int from = s * count / slices;
                int to = (s + 1) * count / slices;
                futures.add(exec.submit(() -> runRange(tasks, from, to)));
            }
            runRange(tasks, 0, count / slices);
        } catch (RuntimeException | Error ex) {
            failure = ex;
        }
        awaitWorkers(futures, failure);
    }

    // Once stepAll returns, level cleanup may immediately destroy every native handle.
    // Even interruption or a failed submission must drain all work already handed out.
    private static void awaitWorkers(List<Future<?>> futures, Throwable failure) {
        InterruptedException interrupted = null;
        for (int i = 0; i < futures.size();) {
            try {
                futures.get(i).get();
            } catch (InterruptedException e) {
                interrupted = e;
                continue;
            } catch (ExecutionException e) {
                if (failure == null) failure = e.getCause();
                else if (failure != e.getCause()) failure.addSuppressed(e.getCause());
            }
            i++;
        }
        if (interrupted != null) {
            Thread.currentThread().interrupt();
            if (failure == null) throw new IllegalStateException("Interrupted during parallel physics step", interrupted);
            failure.addSuppressed(interrupted);
        }
        if (failure instanceof Error error) throw error;
        if (failure instanceof RuntimeException runtime) throw runtime;
        if (failure != null) throw new IllegalStateException("Parallel physics step failed", failure);
    }

    private static void runRange(List<Runnable> tasks, int from, int to) {
        for (int i = from; i < to; i++) tasks.get(i).run();
    }

    static synchronized void shutdown() {
        if (pool != null) {
            // Queued tasks have futures the server may still be waiting for.
            pool.shutdown();
            pool = null;
        }
    }
}
