package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

final class Scheduler implements AutoCloseable {
    enum Priority { URGENT, NORMAL, BACKGROUND }

    // Only detached data belongs here. Live state stays in the owner-side callbacks.
    interface Snapshot<T> {
        T compute() throws Exception;
    }

    interface Ticket {
        void cancel();
    }

    private static final class Job<T> extends FutureTask<T> implements Comparable<Job<?>> {
        private final Priority priority;
        private final long sequence;

        Job(Priority priority, long sequence, Snapshot<T> input) {
            super(input::compute);
            this.priority = priority;
            this.sequence = sequence;
        }

        @Override public int compareTo(Job<?> other) {
            int order = priority.compareTo(other.priority);
            return order == 0 ? Long.compare(sequence, other.sequence) : order;
        }
    }

    private final Thread owner = Thread.currentThread();
    private final ThreadPoolExecutor workers;
    private final int capacity;
    private final TreeMap<Job<?>, Runnable> pending = new TreeMap<>();
    private long sequence;

    Scheduler(int threads, int capacity) {
        if (capacity < threads) throw new IllegalArgumentException("Capacity below worker count");
        this.capacity = capacity;
        var ids = new AtomicInteger();
        workers = new ThreadPoolExecutor(threads, threads, 0, TimeUnit.SECONDS,
            new PriorityBlockingQueue<>(), task -> {
                Thread thread = new Thread(task, "ForgeScale worker " + ids.incrementAndGet());
                thread.setDaemon(true);
                return thread;
            });
    }

    private void checkOwner() {
        if (Thread.currentThread() != owner)
            throw new IllegalStateException("ForgeScale scheduling requires the server thread");
    }

    <T> Ticket submit(Priority priority, Snapshot<T> input, BooleanSupplier valid, Consumer<T> apply) {
        checkOwner();
        // Single-producer admission bounds queued, running and undelivered work together.
        if (pending.size() >= capacity) throw new RejectedExecutionException("ForgeScale capacity reached");
        Job<T> job = new Job<>(priority, sequence++, input);
        workers.execute(job);
        pending.put(job, () -> {
            try {
                T result = job.get();
                if (valid.getAsBoolean()) apply.accept(result);
            } catch (ExecutionException failure) {
                LogUtils.getLogger().error("ForgeScale worker failed", failure.getCause());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted receiving ForgeScale result", interrupted);
            }
        });
        return () -> {
            checkOwner();
            if (pending.remove(job) != null) {
                workers.remove(job);
                job.cancel(true);
            }
        };
    }

    void drain(int limit) {
        checkOwner();
        while (limit-- > 0 && !pending.isEmpty()) {
            Job<?> ready = null;
            for (Job<?> job : pending.keySet()) {
                if (job.isDone()) {
                    ready = job;
                    break;
                }
            }
            if (ready == null) break;
            pending.remove(ready).run();
        }
    }

    @Override public void close() {
        checkOwner();
        workers.shutdownNow();
        for (Job<?> job : pending.keySet()) job.cancel(true);
        pending.clear();
        try {
            if (!workers.awaitTermination(2, TimeUnit.SECONDS))
                LogUtils.getLogger().error("ForgeScale workers did not stop within two seconds");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            LogUtils.getLogger().warn("Interrupted stopping ForgeScale workers", interrupted);
        }
    }
}
