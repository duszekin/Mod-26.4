package eldermod;

import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import net.neoforged.fml.loading.FMLPaths;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.libc.LibCStdlib;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;

/** Plays the player's own music files from config/minebounds-music. */
final class Music {
    private record Pcm(byte[] data, float rate, int channels) {}

    private final Settings settings;
    private final Path folder = FMLPaths.CONFIGDIR.get().resolve("minebounds-music");
    private List<String> songs = List.of();
    private long scanned;
    private String current = "";
    private volatile boolean paused;
    /** Raised to tell the running player thread to stop. */
    private volatile int session;
    private volatile boolean running;

    Music(Settings settings) {
        this.settings = settings;
    }

    List<String> songs() {
        if (System.currentTimeMillis() - scanned > 2000) {
            scanned = System.currentTimeMillis();
            try {
                Files.createDirectories(folder);
                try (Stream<Path> files = Files.list(folder)) {
                    songs = files.map(p -> p.getFileName().toString())
                        .filter(n -> n.toLowerCase(Locale.ROOT).matches(".*\\.(mp3|ogg|wav)"))
                        .sorted(String.CASE_INSENSITIVE_ORDER).toList();
                }
            } catch (IOException e) {
                songs = List.of();
            }
        }
        return songs;
    }

    String current() {
        return current;
    }

    String nowPlaying() {
        if (!running) return "";
        int dot = current.lastIndexOf('.');
        return (dot > 0 ? current.substring(0, dot) : current) + (paused ? " (paused)" : "");
    }

    boolean playing() {
        return running && !paused;
    }

    void openFolder() {
        songs();
        Util.getPlatform().openUri(folder.toUri());
    }

    void toggle() {
        if (running) paused = !paused;
        else if (!songs().isEmpty()) play(Math.max(0, songs().indexOf(current)));
    }

    void stop() {
        session++;
        running = false;
        paused = false;
    }

    void next() {
        skip(1);
    }

    void previous() {
        skip(-1);
    }

    private void skip(int by) {
        List<String> list = songs();
        if (list.isEmpty()) return;
        int index = list.indexOf(current) + by;
        if (by > 0 && settings.on("music.shuffle") && list.size() > 1) {
            do index = ThreadLocalRandom.current().nextInt(list.size());
            while (list.get(index).equals(current));
        }
        play(Math.floorMod(index, list.size()));
    }

    void play(int index) {
        List<String> list = songs();
        if (index < 0 || index >= list.size()) return;
        stop();
        current = list.get(index);
        running = true;
        int mine = session;
        Path file = folder.resolve(current);
        Thread thread = new Thread(() -> run(file, mine), "Minebounds music");
        thread.setDaemon(true);
        thread.start();
    }

    private void run(Path file, int mine) {
        try {
            Pcm pcm = decode(file);
            AudioFormat format = new AudioFormat(pcm.rate(), 16, pcm.channels(), true, false);
            try (SourceDataLine line = AudioSystem.getSourceDataLine(format)) {
                line.open(format, format.getFrameSize() * 4096);
                line.start();
                byte[] chunk = new byte[format.getFrameSize() * 1024];
                int at = 0;
                while (at < pcm.data().length && session == mine) {
                    if (paused) {
                        Thread.sleep(50);
                        continue;
                    }
                    int size = Math.min(chunk.length, pcm.data().length - at);
                    size -= size % format.getFrameSize();
                    if (size == 0) break;
                    float volume = settings.number("music.volume", 60) / 100f;
                    for (int i = 0; i + 1 < size; i += 2) {
                        short sample = (short) ((pcm.data()[at + i] & 0xFF) | pcm.data()[at + i + 1] << 8);
                        int quieter = (int) (sample * volume * volume);
                        chunk[i] = (byte) quieter;
                        chunk[i + 1] = (byte) (quieter >> 8);
                    }
                    line.write(chunk, 0, size);
                    at += size;
                }
                if (session == mine) line.drain();
            }
            if (session == mine) Minecraft.getInstance().execute(() -> {
                if (session != mine) return;
                running = false;
                next();
            });
        } catch (Throwable e) {
            e.printStackTrace();
            Minecraft.getInstance().execute(() -> {
                if (session != mine) return;
                running = false;
                ElderHelper.say("Could not play " + file.getFileName());
            });
        }
    }

    private static Pcm decode(Path file) throws Exception {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".mp3")) return mp3(file);
        if (name.endsWith(".ogg")) return ogg(file);
        try (AudioInputStream in = AudioSystem.getAudioInputStream(file.toFile())) {
            AudioFormat from = in.getFormat();
            AudioFormat to = new AudioFormat(from.getSampleRate(), 16, from.getChannels(), true, false);
            try (AudioInputStream converted = AudioSystem.getAudioInputStream(to, in)) {
                return new Pcm(converted.readAllBytes(), to.getSampleRate(), to.getChannels());
            }
        }
    }

    private static Pcm mp3(Path file) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        float rate = 44100;
        int channels = 2;
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            Bitstream stream = new Bitstream(in);
            Decoder decoder = new Decoder();
            Header header;
            while ((header = stream.readFrame()) != null) {
                SampleBuffer frame = (SampleBuffer) decoder.decodeFrame(header, stream);
                rate = frame.getSampleFrequency();
                channels = frame.getChannelCount();
                short[] samples = frame.getBuffer();
                for (int i = 0; i < frame.getBufferLength(); i++) {
                    out.write(samples[i]);
                    out.write(samples[i] >> 8);
                }
                stream.closeFrame();
            }
        }
        return new Pcm(out.toByteArray(), rate, channels);
    }

    private static Pcm ogg(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        ByteBuffer data = MemoryUtil.memAlloc(bytes.length);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            data.put(bytes).flip();
            IntBuffer channels = stack.mallocInt(1), rate = stack.mallocInt(1);
            ShortBuffer samples = STBVorbis.stb_vorbis_decode_memory(data, channels, rate);
            if (samples == null) throw new IOException("Not an OGG Vorbis file");
            try {
                byte[] out = new byte[samples.remaining() * 2];
                for (int i = 0; i < samples.remaining(); i++) {
                    out[i * 2] = (byte) samples.get(i);
                    out[i * 2 + 1] = (byte) (samples.get(i) >> 8);
                }
                return new Pcm(out, rate.get(0), channels.get(0));
            } finally {
                LibCStdlib.free(samples);
            }
        } finally {
            MemoryUtil.memFree(data);
        }
    }
}
