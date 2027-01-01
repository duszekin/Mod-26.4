package eldermod;

import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;

final class Platform {
    static Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }
}
