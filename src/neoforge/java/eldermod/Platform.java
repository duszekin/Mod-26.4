package eldermod;

import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Path;

final class Platform {
    static Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }
}
