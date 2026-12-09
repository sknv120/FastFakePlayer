package dev.jiaren.fastfakeplayer.core.storage;

import dev.jiaren.fastfakeplayer.core.config.PluginConfig;

import java.nio.file.Path;
import java.util.logging.Logger;

public final class StorageFactory {
    private StorageFactory() {
    }

    public static BotStorage create(Path dataFolder, PluginConfig config, Logger logger) {
        return switch (config.getStorageType()) {
            case YAML -> new YamlBotStorage(dataFolder.resolve(config.getYamlDirectory()), logger);
            case JSON -> new JsonBotStorage(dataFolder.resolve(config.getJsonDirectory()), logger);
            case SQLITE -> new SqliteBotStorage(dataFolder.resolve(config.getSqliteFile()));
        };
    }
}
