package dev.jiaren.fastfakeplayer.core.nms;

import dev.jiaren.fastfakeplayer.api.NmsBotAdapter;
import org.bukkit.Bukkit;

import java.util.logging.Logger;

public final class NmsVersionRouter {
    private static final String BASE_PACKAGE = "dev.jiaren.fastfakeplayer.nms.";

    private NmsVersionRouter() {
    }

    public static NmsBotAdapter loadAdapter(Logger logger) {
        String mcVersion = Bukkit.getMinecraftVersion();
        String adapterClassName = resolveAdapterClassName(mcVersion, logger);
        if (adapterClassName == null) {
            throw new UnsupportedOperationException(
                "Unsupported Minecraft version: " + mcVersion
                    + ". FastFakePlayer supports Paper 1.21.x (primary targets: 1.21.1, 1.21.4, 1.21.8, 1.21.11)."
            );
        }

        try {
            Class<?> clazz = Class.forName(adapterClassName);
            Object instance = clazz.getDeclaredConstructor().newInstance();
            if (!(instance instanceof NmsBotAdapter adapter)) {
                throw new IllegalStateException("Adapter class does not implement NmsBotAdapter: " + adapterClassName);
            }
            logger.info("Loaded NMS adapter [" + adapter.getTargetVersion() + "] for Minecraft " + mcVersion);
            return adapter;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to instantiate NMS adapter: " + adapterClassName, e);
        }
    }

    private static String resolveAdapterClassName(String mcVersion, Logger logger) {
        return switch (mcVersion) {
            case "1.21", "1.21.1" -> BASE_PACKAGE + "v1_21_1.NmsAdapterV1_21_1";
            case "1.21.4" -> BASE_PACKAGE + "v1_21_4.NmsAdapterV1_21_4";
            case "1.21.2", "1.21.3" -> {
                logger.warning("Minecraft " + mcVersion + " is using fallback adapter v1_21_4.");
                yield BASE_PACKAGE + "v1_21_4.NmsAdapterV1_21_4";
            }
            case "1.21.8" -> BASE_PACKAGE + "v1_21_8.NmsAdapterV1_21_8";
            case "1.21.5", "1.21.6", "1.21.7" -> {
                logger.warning("Minecraft " + mcVersion + " is using fallback adapter v1_21_8.");
                yield BASE_PACKAGE + "v1_21_8.NmsAdapterV1_21_8";
            }
            case "1.21.11" -> BASE_PACKAGE + "v1_21_11.NmsAdapterV1_21_11";
            case "1.21.9", "1.21.10" -> {
                logger.warning("Minecraft " + mcVersion + " is using fallback adapter v1_21_11.");
                yield BASE_PACKAGE + "v1_21_11.NmsAdapterV1_21_11";
            }
            default -> null;
        };
    }
}
