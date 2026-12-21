package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPOutputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

public final class LevelSave {
    public static void write(CompoundTag tag, File file) throws IOException {
        boolean parallel = Boolean.getBoolean("forgescale.parallelSave");
        long start = System.nanoTime();
        if (!parallel) {
            NbtIo.m_128944_(tag, file);
        } else {
            try (var output = new FileOutputStream(file)) {
                encode(tag, output);
            }
        }
        LogUtils.getLogger().info("ForgeScale level.dat write (us): {} parallelSave={}",
            (System.nanoTime() - start) / 1000, parallel);
    }

    static void encode(CompoundTag tag, OutputStream output) throws IOException {
        try (var gzip = new GZIPOutputStream(output, 32768);
             var pipeline = new Pipeline(gzip)) {
            var data = new DataOutputStream(new BufferedOutputStream(pipeline, 65536));
            NbtIo.m_128941_(tag, data);
            data.flush();
        }
    }

    // Only one detached byte batch may be in flight. Never hand the worker a live tag.
    private static final class Pipeline extends OutputStream {
        private final OutputStream sink;
        private final ExecutorService worker = Executors.newSingleThreadExecutor(
            task -> new Thread(task, "ForgeScale level save"));
        private CompletableFuture<Void> pending;

        Pipeline(OutputStream sink) {
            this.sink = sink;
        }

        @Override public void write(int value) throws IOException {
            write(new byte[]{(byte) value}, 0, 1);
        }

        @Override public void write(byte[] bytes, int offset, int length) throws IOException {
            while (length > 0) {
                int size = Math.min(length, 65536);
                submit(bytes, offset, size);
                offset += size;
                length -= size;
            }
        }

        private void submit(byte[] bytes, int offset, int length) throws IOException {
            drain();
            byte[] batch = Arrays.copyOfRange(bytes, offset, offset + length);
            pending = CompletableFuture.runAsync(() -> {
                try {
                    sink.write(batch);
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
            }, worker);
        }

        private void drain() throws IOException {
            if (pending == null) return;
            try {
                pending.join();
            } catch (CompletionException failure) {
                if (failure.getCause() instanceof UncheckedIOException io) throw io.getCause();
                throw failure;
            } finally {
                pending = null;
            }
        }

        @Override public void close() throws IOException {
            worker.shutdown();
            drain();
        }
    }
}
