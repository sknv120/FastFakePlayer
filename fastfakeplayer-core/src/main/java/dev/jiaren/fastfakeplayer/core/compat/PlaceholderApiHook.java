package dev.jiaren.fastfakeplayer.core.compat;

import dev.jiaren.fastfakeplayer.core.FastFakePlayerPlugin;
import dev.jiaren.fastfakeplayer.core.bot.BotManager;
import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.logging.Logger;

public final class PlaceholderApiHook {
    private final Logger logger;
    private boolean enabled;
    private Object registeredExpansion;

    public PlaceholderApiHook(Logger logger) {
        this.logger = logger;
    }

    public void registerIfAvailable(FastFakePlayerPlugin plugin, PluginConfig config, BotManager botManager) {
        if (!Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            this.enabled = false;
            return;
        }
        try {
            Object expansion = Class.forName("dev.jiaren.fastfakeplayer.core.compat.FastFakePlayerExpansion")
                .getConstructor(FastFakePlayerPlugin.class, PluginConfig.class, BotManager.class)
                .newInstance(plugin, config, botManager);
            boolean ok = Boolean.TRUE.equals(expansion.getClass().getMethod("register").invoke(expansion));
            if (ok) {
                this.registeredExpansion = expansion;
                this.enabled = true;
                logger.info("Registered PlaceholderAPI expansion: %ffp_*%");
            }
        } catch (Throwable t) {
            this.enabled = false;
            logger.warning("Failed to hook PlaceholderAPI: " + t.getMessage());
        }
    }

    public void unregister() {
        if (this.registeredExpansion != null) {
            try {
                this.registeredExpansion.getClass().getMethod("unregister").invoke(this.registeredExpansion);
            } catch (Throwable ignored) {
            }
            this.registeredExpansion = null;
        }
        this.enabled = false;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String parsePlaceholders(Player player, String input) {
        if (!enabled || input == null || input.isEmpty() || !input.contains("%")) {
            return input;
        }
        try {
            Class<?> papiClass = Class.forName("me.clip.placeholderapi.PlaceholderAPI");
            Object result = papiClass.getMethod("setPlaceholders", Player.class, String.class).invoke(null, player, input);
            return result instanceof String s ? s : input;
        } catch (Throwable ignored) {
            return input;
        }
    }
}
