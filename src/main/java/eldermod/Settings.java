package eldermod;

import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Everything the player can change, saved in config/elderhelper.properties. */
final class Settings {
    final Properties data = new Properties();
    private final Path file = FMLPaths.CONFIGDIR.get().resolve("elderhelper.properties");
    private boolean dirty;
    private int ticks;

    Settings() {
        if (Files.exists(file)) {
            try (Reader r = Files.newBufferedReader(file)) {
                data.load(r);
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    String get(String key, String fallback) {
        return data.getProperty(key, fallback);
    }

    int number(String key, int fallback) {
        try {
            return Integer.parseInt(data.getProperty(key, String.valueOf(fallback)));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    boolean on(String key) {
        return !"false".equals(data.getProperty(key));
    }

    void set(String key, Object value) {
        data.setProperty(key, String.valueOf(value));
        dirty = true;
    }

    void toggle(String key) {
        set(key, !on(key));
    }

    void remove(String key) {
        data.remove(key);
        dirty = true;
    }

    void tick() {
        if (dirty && ++ticks % 100 == 0) save();
    }

    void save() {
        if (!dirty) return;
        try (Writer w = Files.newBufferedWriter(file)) {
            data.store(w, "Elder Helper");
            dirty = false;
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
