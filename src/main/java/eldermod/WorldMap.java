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
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.Heightmap;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Draws its own map from the ground around you. It records terrain only, never players or mobs. */
final class WorldMap {
    private static final int SIZE = 256, REACH = 8;

    private static final class Region {
        final int[] pixels = new int[SIZE * SIZE];
        TextureResources texture;
        Identifier id;
        boolean changed, unsaved;
        long uploaded;
    }

    private final Map<Long, Region> regions = new HashMap<>();
    final SiteMap site = new SiteMap();
    private String world = "";
    private int step, ticks, made;

    private static long key(int rx, int rz) {
        return (long) rx << 32 | rz & 0xFFFFFFFFL;
    }

    private Path folder() {
        return Platform.configDir().resolve("minebounds-map").resolve(world);
    }

    private Region region(int rx, int rz, boolean create) {
        Region r = regions.get(key(rx, rz));
        if (r != null) return r;
        Path file = folder().resolve("r." + rx + "." + rz + ".bin");
        if (!Files.exists(file) && !create) return null;
        r = new Region();
        if (Files.exists(file)) {
            try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(file)))) {
                for (int i = 0; i < r.pixels.length; i++) r.pixels[i] = in.readInt();
                r.changed = true;
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        regions.put(key(rx, rz), r);
        return r;
    }

    void save() {
        regions.forEach((k, r) -> {
            if (!r.unsaved) return;
            try {
                Files.createDirectories(folder());
                Path file = folder().resolve("r." + (int) (k >> 32) + "." + (int) (long) k + ".bin");
                try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(file)))) {
                    for (int p : r.pixels) out.writeInt(p);
                }
                r.unsaved = false;
            } catch (IOException e) {
                e.printStackTrace();
            }
        });
    }

    void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            if (!regions.isEmpty()) save();
            return;
        }
        String server = mc.getCurrentServer() == null ? "singleplayer" : mc.getCurrentServer().ip;
        String now = (server + "_" + mc.level.dimension().identifier()).replaceAll("[^A-Za-z0-9._-]", "_");
        if (!now.equals(world)) {
            save();
            for (Region r : regions.values()) {
                if (r.id == null) continue;
                mc.getTextureManager().release(r.id);
                r.texture.close();
            }
            regions.clear();
            world = now;
        }
        if (++ticks % 600 == 0) save();
        if (!ElderHelper.settings.on("map.record")) return;
        // work through the chunks around the player a few at a time
        int side = REACH * 2 + 1;
        for (int i = 0; i < 4; i++) {
            step = (step + 1) % (side * side);
            record(mc, (mc.player.getBlockX() >> 4) + step % side - REACH, (mc.player.getBlockZ() >> 4) + step / side - REACH);
        }
    }

    private void record(Minecraft mc, int cx, int cz) {
        var level = mc.level;
        if (!level.getChunkSource().hasChunk(cx, cz)) return;
        Region r = region(cx >> 4, cz >> 4, true);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = 0; dx < 16; dx++) {
            int last = Integer.MIN_VALUE;
            for (int dz = 0; dz < 16; dz++) {
                int x = (cx << 4) + dx, z = (cz << 4) + dz;
                int height = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
                pos.set(x, height, z);
                int colour = level.getBlockState(pos).getMapColor(level, pos).col;
                if (colour != 0) {
                    // higher than the block to the north is lighter, lower is darker
                    double shade = last == Integer.MIN_VALUE || height == last ? 0.88 : height > last ? 1.05 : 0.7;
                    int argb = 0xFF000000 | channel(colour >> 16, shade) << 16 | channel(colour >> 8, shade) << 8
                        | channel(colour, shade);
                    int at = (z & SIZE - 1) * SIZE + (x & SIZE - 1);
                    if (r.pixels[at] != argb) {
                        r.pixels[at] = argb;
                        r.changed = r.unsaved = true;
                    }
                }
                last = height;
            }
        }
    }

    private static int channel(int value, double shade) {
        return Math.min(255, (int) ((value & 255) * shade));
    }

    private void upload(Region r) {
        long now = System.currentTimeMillis();
        if (r.texture != null && (!r.changed || now - r.uploaded < 1000)) return;
        GpuDevice device = RenderSystem.getDevice();
        if (r.texture == null) {
            r.id = Identifier.fromNamespaceAndPath("elderhelper", "map/" + made++);
            String name = r.id.toString();
            // 5: can be written to and drawn from, the same as the game's own map items
            GpuTexture texture = device.createTexture(() -> name, 5, GpuFormat.RGBA8_UNORM, SIZE, SIZE, 1, 1);
            r.texture = new TextureResources(texture, device.createTextureView(texture),
                RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST));
            Minecraft.getInstance().getTextureManager().registerProvider(r.id, new ExternalTextureProvider(r.texture));
        }
        try (NativeImage image = new NativeImage(SIZE, SIZE, true)) {
            for (int y = 0; y < SIZE; y++) {
                for (int x = 0; x < SIZE; x++) image.setPixel(x, y, r.pixels[y * SIZE + x]);
            }
            image.writeToGpuTexture(device.createCommandEncoder(), r.texture.texture());
        }
        r.changed = false;
        r.uploaded = now;
    }

    /** Fills the rectangle with the map, centred on a world position, at zoom screen pixels per block. */
    void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, double centreX, double centreZ, double zoom) {
        g.fill(x, y, x + w, y + h, 0xFF101218);
        boolean website = ElderHelper.settings.on("map.website");
        if (world.isEmpty() && !website) return;
        g.enableScissor(x, y, x + w, y + h);
        g.pose().pushMatrix();
        g.pose().translate(x + w / 2f, y + h / 2f);
        g.pose().scale((float) zoom, (float) zoom);
        g.pose().translate((float) -centreX, (float) -centreZ);
        if (website && site.draw(g)) {
            g.pose().popMatrix();
            g.disableScissor();
            return;
        }
        int fromX = (int) Math.floor((centreX - w / 2.0 / zoom) / SIZE), toX = (int) Math.floor((centreX + w / 2.0 / zoom) / SIZE);
        int fromZ = (int) Math.floor((centreZ - h / 2.0 / zoom) / SIZE), toZ = (int) Math.floor((centreZ + h / 2.0 / zoom) / SIZE);
        for (int rx = fromX; rx <= toX; rx++) {
            for (int rz = fromZ; rz <= toZ; rz++) {
                Region r = region(rx, rz, false);
                if (r == null) continue;
                upload(r);
                g.blit(GuiPipeline.TEXTURED, r.id, rx * SIZE, rz * SIZE, 0, 0, SIZE, SIZE, SIZE, SIZE);
            }
        }
        g.pose().popMatrix();
        g.disableScissor();
    }

    /** A dot with a short line showing where you look. */
    static void arrow(GuiGraphicsExtractor g, int x, int y, float yaw) {
        double rad = Math.toRadians(yaw);
        for (int i = 3; i <= 7; i++) {
            int px = x + (int) Math.round(-Math.sin(rad) * i), py = y + (int) Math.round(Math.cos(rad) * i);
            g.fill(px, py, px + 1, py + 1, 0xFFFFFFFF);
        }
        g.fill(x - 2, y - 2, x + 3, y + 3, 0xFF000000);
        g.fill(x - 1, y - 1, x + 2, y + 2, 0xFFFFFFFF);
    }

    /** A waypoint marker in the chosen shape, outlined in black. */
    static void marker(GuiGraphicsExtractor g, int x, int y, int colour, int r, int shape) {
        shape(g, x, y, 0xFF000000, r + 1, shape);
        shape(g, x, y, 0xFF000000 | colour, r, shape);
    }

    private static void shape(GuiGraphicsExtractor g, int x, int y, int colour, int r, int shape) {
        switch (shape) {
            case 1 -> {
                for (int i = -r - 1; i <= r + 1; i++) {
                    int half = r + 1 - Math.abs(i);
                    g.fill(x - half, y + i, x + half + 1, y + i + 1, colour);
                }
            }
            case 2 -> {
                for (int i = -r; i <= r; i++) {
                    g.fill(x + i, y + i, x + i + 2, y + i + 1, colour);
                    g.fill(x - i - 1, y + i, x - i + 1, y + i + 1, colour);
                }
            }
            case 3 -> {
                g.fill(x - r, y - r - 1, x + r + 1, y - r + 1, colour);
                g.fill(x - r, y + r, x + r + 1, y + r + 2, colour);
                g.fill(x - r - 1, y - r, x - r + 1, y + r + 1, colour);
                g.fill(x + r, y - r, x + r + 2, y + r + 1, colour);
            }
            case 4 -> {
                g.fill(x - 1, y - r * 2, x, y + 2, colour);
                g.fill(x, y - r * 2, x + r + 2, y - r / 2, colour);
            }
            default -> g.fill(x - r, y - r, x + r + 1, y + r + 1, colour);
        }
    }

    static void pin(GuiGraphicsExtractor g, int x, int y, int colour, int r) {
        g.fill(x - r - 1, y - r - 1, x + r + 2, y + r + 2, 0xFF000000);
        g.fill(x - r, y - r, x + r + 1, y + r + 1, 0xFF000000 | colour);
    }
}
