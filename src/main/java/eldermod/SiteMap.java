package eldermod;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The terrain of the world map on minebounds.com/worldmap. It is downloaded once from the website,
 * kept in the config folder and drawn with the same light from the north-west.
 */
final class SiteMap {
    private static final String SITE = "https://minebounds.com";

    private record Image(int columns, int rows, int x, int z, int[] pixels) {}

    private volatile Image image;
    private volatile String status = "";
    private boolean started;
    private TextureResources texture;
    private Identifier id;

    private static Path cache() {
        return Platform.configDir().resolve("minebounds-sitemap.bin");
    }

    boolean ready() {
        return image != null;
    }

    String status() {
        return status;
    }

    /** Downloads the map again, for when the server has changed its world. */
    void refresh() {
        try {
            Files.deleteIfExists(cache());
        } catch (IOException e) {
            e.printStackTrace();
        }
        release();
        image = null;
        started = false;
    }

    private void release() {
        if (texture == null) return;
        Minecraft.getInstance().getTextureManager().release(id);
        texture.close();
        texture = null;
    }

    private void start() {
        if (started) return;
        started = true;
        status = "Loading the website map";
        Thread worker = new Thread(() -> {
            try {
                if (!Files.exists(cache())) download();
                load();
                status = "";
            } catch (Exception e) {
                e.printStackTrace();
                status = "Could not load the website map";
            }
        }, "project-elder-map");
        worker.setDaemon(true);
        worker.start();
    }

    private static String text(HttpClient http, String url) throws Exception {
        var response = http.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofString());
        return response.body();
    }

    /** The file names change when the site is rebuilt, so they are looked up on the map page each time. */
    private void download() throws Exception {
        HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
        Set<String> scripts = new LinkedHashSet<>();
        Matcher script = Pattern.compile("/_nuxt/[\\w.-]+\\.js").matcher(text(http, SITE + "/worldmap"));
        while (script.find()) scripts.add(script.group());
        Pattern file = Pattern.compile("ground\\.[\\w-]+\\.bin");
        Pattern size = Pattern.compile("columns:(\\d+),rows:(\\d+),x:(-?\\d+),z:(-?\\d+)");
        String name = null;
        int[] dims = null;
        for (String path : scripts) {
            String code = text(http, SITE + path);
            Matcher f = file.matcher(code);
            if (f.find()) name = f.group();
            Matcher d = size.matcher(code);
            if (d.find()) {
                dims = new int[] {Integer.parseInt(d.group(1)), Integer.parseInt(d.group(2)),
                    Integer.parseInt(d.group(3)), Integer.parseInt(d.group(4))};
            }
        }
        if (name == null || dims == null) throw new IOException("Map not found on the website");
        var response = http.send(HttpRequest.newBuilder(URI.create(SITE + "/_nuxt/" + name)).build(),
            HttpResponse.BodyHandlers.ofByteArray());
        byte[] data;
        try (var in = new GZIPInputStream(new ByteArrayInputStream(response.body()))) {
            data = in.readAllBytes();
        }
        int count = dims[0] * dims[1];
        if (dims[0] > 4096 || dims[1] > 4096 || data.length < count * 6) throw new IOException("Unexpected map size");
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(cache())))) {
            for (int v : dims) out.writeInt(v);
            out.write(data, 0, count * 6);
        }
    }

    /** Each column is 2 by 2 blocks: three bytes of height and flags, then three bytes of colour. */
    private void load() throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(cache())))) {
            int columns = in.readInt(), rows = in.readInt(), x = in.readInt(), z = in.readInt();
            int count = columns * rows;
            byte[] meta = in.readNBytes(count * 3), colour = in.readNBytes(count * 3);
            int[] heights = new int[count];
            for (int i = 0; i < count; i++) heights[i] = (meta[i * 3] & 255) | (meta[i * 3 + 1] & 3) << 8;
            int[] pixels = new int[count];
            for (int row = 0; row < rows; row++) {
                for (int col = 0; col < columns; col++) {
                    int i = row * columns + col;
                    if (heights[i] == 0) {
                        pixels[i] = 0xFF101218;
                        continue;
                    }
                    double light = 1;
                    if ((meta[i * 3 + 1] & 4) == 0 && col > 0 && row > 0) {
                        int slope = heights[i] - heights[i - 1] + heights[i] - heights[i - columns];
                        light = Math.max(0.65, Math.min(1.3, 1 + slope * 0.035));
                    }
                    int r = Math.min(255, (int) ((colour[i * 3] & 255) * light));
                    int g = Math.min(255, (int) ((colour[i * 3 + 1] & 255) * light));
                    int b = Math.min(255, (int) ((colour[i * 3 + 2] & 255) * light));
                    pixels[i] = 0xFF000000 | r << 16 | g << 8 | b;
                }
            }
            image = new Image(columns, rows, x, z, pixels);
        }
    }

    /** Draws at one screen pixel per block, around the caller's transform. Returns false until it is loaded. */
    boolean draw(GuiGraphicsExtractor g) {
        start();
        Image map = image;
        if (map == null) return false;
        if (texture == null) {
            GpuDevice device = RenderSystem.getDevice();
            id = Identifier.fromNamespaceAndPath("elderhelper", "sitemap");
            GpuTexture gpu = device.createTexture(() -> "elderhelper sitemap", 5, GpuFormat.RGBA8_UNORM,
                map.columns(), map.rows(), 1, 1);
            texture = new TextureResources(gpu, device.createTextureView(gpu),
                RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST));
            Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(texture));
            try (NativeImage pixels = new NativeImage(map.columns(), map.rows(), true)) {
                for (int y = 0; y < map.rows(); y++) {
                    for (int x = 0; x < map.columns(); x++) pixels.setPixel(x, y, map.pixels()[y * map.columns() + x]);
                }
                pixels.writeToGpuTexture(device.createCommandEncoder(), texture.texture());
            }
        }
        g.pose().pushMatrix();
        g.pose().translate(map.x(), map.z());
        g.pose().scale(2, 2);
        g.blit(GuiPipeline.TEXTURED, id, 0, 0, 0, 0, map.columns(), map.rows(), map.columns(), map.rows());
        g.pose().popMatrix();
        return true;
    }
}
