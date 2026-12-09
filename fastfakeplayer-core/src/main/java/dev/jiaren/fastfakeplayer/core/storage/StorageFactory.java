package dev.jiaren.fastfakeplayer.core.storage;

import dev.jiaren.fastfakeplayer.core.config.PluginConfig;

import java.nio.file.Path;

public final class StorageFactory {
    private StorageFactory() {
    }

    public static BotStorage create(Path dataFolder, PluginConfig config) {
        return switch (config.getStorageType()) {
            case YAML -> new YamlBotStorage(dataFolder.resolve(config.getYamlDirectory()));
            case JSON -> new JsonBotStorage(dataFolder.resolve(config.getJsonDirectory()));
            case SQLITE -> new SqliteBotStorage(dataFolder.resolve(config.getSqliteFile()));
        };
    }
}
