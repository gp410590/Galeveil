package dev.galeveil.qa;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.lwjgl.opengl.GL32.*;

/**
 * Optional QA movie. Only the game's main color texture is ever read. The render
 * thread checks GPU fences without waiting and never writes to the encoder pipe.
 * At 1600x900 the pool holds 33 MiB of heap pixels and 17 MiB of GPU staging data.
 */
final class PreviewMovie implements AutoCloseable {
    private static final int RATE = 30, TICKS = 50 + 20 + 88;
    private static final int LENGTH = 2 * TICKS * RATE / 20; // 474 frames, 15.8 seconds.
    private static final int POOL = 6;
    private static final String NAME = "galeveil-preview.mp4";
    private record Pixels(int slot, byte[] data) {}
    private record Transfer(int buffer, int slot, long fence) {}

    private final int width, height, bytes;
    private final ArrayDeque<Integer> free = new ArrayDeque<>();
    private final ArrayDeque<Transfer> waiting = new ArrayDeque<>();
    private final ArrayBlockingQueue<byte[]> arrays = new ArrayBlockingQueue<>(POOL);
    private final ArrayBlockingQueue<Pixels> queue = new ArrayBlockingQueue<>(POOL + 1);
    private final Process process;
    private final Thread writer;
    private final Path file;
    private int last = -1, unique, submitted;
    private volatile boolean failed;

    static PreviewMovie start(RenderTarget image, Path directory) {
        try {
            return new PreviewMovie(image, directory);
        } catch (IOException ex) {
            System.err.println("[GaleveilQA] movie disabled: " + ex);
            return null;
        }
    }

    private PreviewMovie(RenderTarget image, Path directory) throws IOException {
        width = image.width;
        height = image.height;
        file = directory.resolve(NAME);
        if (width < 100 || height < 100 || (width | height) % 2 != 0 ||
                (long)width * height > 4_000_000 || Files.isSymbolicLink(file)) {
            throw new IOException("Invalid capture target " + width + "x" + height + " or output path");
        }
        bytes = width * height * 4;
        process = new ProcessBuilder("ffmpeg.exe", "-hide_banner", "-loglevel", "error", "-nostdin", "-y",
                "-f", "rawvideo", "-pixel_format", "bgra", "-video_size", width + "x" + height,
                "-framerate", Integer.toString(RATE), "-i", "pipe:0", "-an",
                "-vf", "vflip,scale=in_range=full:out_range=limited:out_color_matrix=bt709,format=yuv420p",
                "-c:v", "libx264", "-preset", "veryfast", "-crf", "16", "-threads", "3",
                "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
                "-maxrate", "36M", "-bufsize", "45M", "-movflags", "+faststart", "-fs", "160M", NAME)
                .directory(directory.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        for (int i = 0; i < POOL; i++) arrays.add(new byte[bytes]);
        int bound = glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);
        for (int i = 0; i < 3; i++) {
            int id = glGenBuffers();
            glBindBuffer(GL_PIXEL_PACK_BUFFER, id);
            glBufferData(GL_PIXEL_PACK_BUFFER, bytes, GL_STREAM_READ);
            free.add(id);
        }
        glBindBuffer(GL_PIXEL_PACK_BUFFER, bound);
        writer = new Thread(this::writeFrames, "Galeveil movie encoder");
        writer.setDaemon(true);
        writer.start();
        System.out.println("[GaleveilQA] movie armed " + width + "x" + height + " at " + RATE + " fps");
    }

    // Day portrait, alternate angle (night for powered), then one continuous
    // wide shot from before ignition through the blast and intact surroundings.
    private int slot(boolean charged, int frame, int scene, float partial) {
        int cut = charged ? 241 : 196;
        int tick;
        if (frame >= 184 && frame < 234) tick = frame - 184;
        else if (scene >= cut && scene < cut + 20) tick = 50 + scene - cut;
        else if (scene >= 286 && scene < 374) tick = 70 + scene - 286;
        else return -1;
        return (int) (((charged ? TICKS : 0) + tick + Math.max(0, Math.min(.999f, partial))) * RATE / 20f);
    }

    void sample(RenderTarget image, boolean charged, int frame, int scene, float partial) {
        if (failed) return;
        int slot = slot(charged, frame, scene, partial);
        if (slot <= last && waiting.isEmpty()) return;
        int bound = glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);
        try {
            while (!waiting.isEmpty() && !arrays.isEmpty()) {
                Transfer t = waiting.peek();
                int status = glClientWaitSync(t.fence(), 0, 0L);
                if (status == GL_TIMEOUT_EXPIRED) break;
                if (status == GL_WAIT_FAILED) { failed = true; break; }
                waiting.remove();
                glDeleteSync(t.fence());
                free.add(t.buffer());
                glBindBuffer(GL_PIXEL_PACK_BUFFER, t.buffer());
                ByteBuffer data = glMapBuffer(GL_PIXEL_PACK_BUFFER, GL_READ_ONLY, bytes, null);
                if (data == null) { failed = true; break; }
                byte[] pixels = arrays.remove();
                data.get(pixels);
                if (!glUnmapBuffer(GL_PIXEL_PACK_BUFFER)) { failed = true; break; }
                queue.add(new Pixels(t.slot(), pixels));
            }
            if (failed || slot <= last || slot >= LENGTH || free.isEmpty() ||
                    image.width != width || image.height != height) return;
            int id = free.remove();
            glBindBuffer(GL_PIXEL_PACK_BUFFER, id);
            int texture = glGetInteger(GL_TEXTURE_BINDING_2D);
            int stride = glGetInteger(GL_PACK_ROW_LENGTH);
            int rows = glGetInteger(GL_PACK_SKIP_ROWS);
            int cols = glGetInteger(GL_PACK_SKIP_PIXELS);
            try {
                image.bindRead();
                glPixelStorei(GL_PACK_ROW_LENGTH, 0);
                glPixelStorei(GL_PACK_SKIP_ROWS, 0);
                glPixelStorei(GL_PACK_SKIP_PIXELS, 0);
                glGetTexImage(GL_TEXTURE_2D, 0, GL_BGRA, GL_UNSIGNED_BYTE, 0L);
                waiting.add(new Transfer(id, slot, glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0)));
                last = slot;
                submitted++;
            } finally {
                glPixelStorei(GL_PACK_ROW_LENGTH, stride);
                glPixelStorei(GL_PACK_SKIP_ROWS, rows);
                glPixelStorei(GL_PACK_SKIP_PIXELS, cols);
                GlStateManager._bindTexture(texture);
            }
        } finally {
            glBindBuffer(GL_PIXEL_PACK_BUFFER, bound);
        }
    }

    private void writeFrames() {
        int next = 0;
        byte[] previous = null;
        try (OutputStream pipe = process.getOutputStream()) {
            while (true) {
                Pixels item = queue.take();
                if (previous == null && item.data() == null) break;
                // Preserve game time across an occasional missed render tick.
                while (next < item.slot()) {
                    pipe.write(previous == null ? item.data() : previous);
                    next++;
                }
                if (item.data() == null) break;
                if (previous != null) arrays.add(previous);
                pipe.write(item.data());
                previous = item.data();
                unique++;
                next++;
            }
        } catch (IOException | InterruptedException ex) {
            failed = true;
            System.err.println("[GaleveilQA] movie write error: " + ex);
        }
    }

    @Override public void close() {
        for (Transfer t : waiting) {
            glDeleteSync(t.fence());
            free.add(t.buffer());
        }
        for (int id : free) glDeleteBuffers(id);
        queue.add(new Pixels(LENGTH, null));
        try {
            writer.join(12_000);
            if (writer.isAlive() || !process.waitFor(10, TimeUnit.SECONDS)) {
                failed = true;
                process.destroyForcibly();
            } else if (process.exitValue() != 0 || unique == 0) failed = true;
        } catch (InterruptedException ex) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            failed = true;
        }
        System.out.println("[GaleveilQA] movie " + (failed ? "FAILED " : "saved ") + file +
                ", sampled=" + submitted + ", encoded=" + unique + ", held=" + (LENGTH - unique));
    }
}
