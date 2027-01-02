package dev.ragdoll.forge.body;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class PhysicsExecutorTest {
    @AfterEach void stop() { PhysicsExecutor.shutdown(); }

    @Test void callerFailureWaitsForNativeWorkers() throws Exception {
        verifyBarrier(false);
    }

    @Test void interruptionWaitsForNativeWorkersAndRestoresTheFlag() throws Exception {
        verifyBarrier(true);
    }

    private static void verifyBarrier(boolean interrupt) throws Exception {
        var running = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var failing = new CountDownLatch(1);
        var completed = new AtomicBoolean();
        var caller = Executors.newSingleThreadExecutor();
        var failure = new IllegalArgumentException("caller");
        Runnable first = () -> {
            await(running);
            failing.countDown();
            if (interrupt) Thread.currentThread().interrupt();
            else throw failure;
        };
        Runnable last = () -> {
            running.countDown();
            await(release);
            completed.set(true);
        };
        try {
            var result = caller.submit(() -> {
                RuntimeException ex = assertThrows(RuntimeException.class,
                        () -> PhysicsExecutor.stepAll(List.of(first, () -> {}, () -> {}, last)));
                assertTrue(completed.get(), "native task is still using the body");
                if (interrupt) {
                    assertInstanceOf(InterruptedException.class, ex.getCause());
                    assertTrue(Thread.currentThread().isInterrupted());
                } else assertSame(failure, ex);
            });
            assertTrue(failing.await(5, TimeUnit.SECONDS));
            assertThrows(TimeoutException.class, () -> result.get(150, TimeUnit.MILLISECONDS));
            release.countDown();
            result.get(5, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            caller.shutdown();
            assertTrue(caller.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test void workerFailureKeepsTheOriginalCause() {
        var failure = new IllegalStateException("worker");
        assertSame(failure, assertThrows(IllegalStateException.class, () ->
                PhysicsExecutor.stepAll(List.of(() -> {}, () -> {}, () -> {}, () -> { throw failure; }))));
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(5, TimeUnit.SECONDS));
        } catch (InterruptedException ex) {
            throw new AssertionError(ex);
        }
    }
}
