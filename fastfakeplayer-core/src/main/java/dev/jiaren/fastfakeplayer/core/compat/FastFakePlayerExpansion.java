package dev.jiaren.fastfakeplayer.core.compat;

import dev.jiaren.fastfakeplayer.api.BotActionType;
import dev.jiaren.fastfakeplayer.core.FastFakePlayerPlugin;
import dev.jiaren.fastfakeplayer.core.bot.BotManager;
import dev.jiaren.fastfakeplayer.core.bot.FakePlayerInstance;
import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.stream.Collectors;

public final class FastFakePlayerExpansion extends PlaceholderExpansion {
    private final FastFakePlayerPlugin plugin;
    private final PluginConfig config;
    private final BotManager botManager;

    public FastFakePlayerExpansion(FastFakePlayerPlugin plugin, PluginConfig config, BotManager botManager) {
        this.plugin = plugin;
        this.config = config;
        this.botManager = botManager;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "ffp";
    }

    @Override
    public @NotNull String getAuthor() {
        return "JiarenDev";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onRequest(OfflinePlayer player, @NotNull String params) {
        String lower = params.toLowerCase(Locale.ROOT);
        switch (lower) {
            case "count" -> {
                return String.valueOf(botManager.getAllBots().size());
            }
            case "limit" -> {
                return String.valueOf(config.getMaxGlobal());
            }
            case "player_count" -> {
                if (player == null) {
                    return "0";
                }
                long owned = botManager.getAllBots().stream()
                    .filter(b -> player.getUniqueId().equals(b.getOwnerUuid()))
                    .count();
                return String.valueOf(owned);
            }
            case "player_limit" -> {
                return String.valueOf(config.getMaxPerPlayer());
            }
            case "is_bot" -> {
                return player != null && botManager.isFakePlayer(player.getUniqueId()) ? "true" : "false";
            }
            case "storage" -> {
                return plugin.getActiveStorageBackendName();
            }
            default -> {
            }
        }

        if (lower.startsWith("bot_online_")) {
            String name = params.substring("bot_online_".length());
            return botManager.getBotByName(name) != null ? "true" : "false";
        }
        if (lower.startsWith("bot_world_")) {
            FakePlayerInstance bot = botManager.getBotByName(params.substring("bot_world_".length()));
            Player bp = bot == null ? null : bot.getBukkitPlayer();
            if (bp == null || bp.getWorld() == null) return "";
            return bp.getWorld().getName();
        }
        if (lower.startsWith("bot_x_")) {
            FakePlayerInstance bot = botManager.getBotByName(params.substring("bot_x_".length()));
            Player bp = bot == null ? null : bot.getBukkitPlayer();
            return bp == null ? "0" : String.valueOf(bp.getLocation().getBlockX());
        }
        if (lower.startsWith("bot_y_")) {
            FakePlayerInstance bot = botManager.getBotByName(params.substring("bot_y_".length()));
            Player bp = bot == null ? null : bot.getBukkitPlayer();
            return bp == null ? "0" : String.valueOf(bp.getLocation().getBlockY());
        }
        if (lower.startsWith("bot_z_")) {
            FakePlayerInstance bot = botManager.getBotByName(params.substring("bot_z_".length()));
            Player bp = bot == null ? null : bot.getBukkitPlayer();
            return bp == null ? "0" : String.valueOf(bp.getLocation().getBlockZ());
        }
        if (lower.startsWith("bot_coords_")) {
            FakePlayerInstance bot = botManager.getBotByName(params.substring("bot_coords_".length()));
            Player bp = bot == null ? null : bot.getBukkitPlayer();
            if (bp == null) return "";
            Location loc = bp.getLocation();
            return loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ();
        }
        if (lower.startsWith("bot_health_")) {
            FakePlayerInstance bot = botManager.getBotByName(params.substring("bot_health_".length()));
            Player bp = bot == null ? null : bot.getBukkitPlayer();
            return bp == null ? "0.0" : String.format(Locale.ROOT, "%.1f", bp.getHealth());
        }
        if (lower.startsWith("bot_food_")) {
            FakePlayerInstance bot = botManager.getBotByName(params.substring("bot_food_".length()));
            Player bp = bot == null ? null : bot.getBukkitPlayer();
            return bp == null ? "0" : String.valueOf(bp.getFoodLevel());
        }
        if (lower.startsWith("bot_owner_")) {
            FakePlayerInstance bot = botManager.getBotByName(params.substring("bot_owner_".length()));
            return bot == null ? "" : bot.getOwnerName();
        }
        if (lower.startsWith("bot_actions_")) {
            FakePlayerInstance bot = botManager.getBotByName(params.substring("bot_actions_".length()));
            if (bot == null || bot.getActiveActions().isEmpty()) return "none";
            return bot.getActiveActions().keySet().stream()
                .map(BotActionType::getId)
                .collect(Collectors.joining(","));
        }
        if (lower.startsWith("bot_state_")) {
            FakePlayerInstance bot = botManager.getBotByName(params.substring("bot_state_".length()));
            return bot == null ? "离线" : bot.getCurrentTaskSummary();
        }
        if (lower.startsWith("bot_combat_")) {
            FakePlayerInstance bot = botManager.getBotByName(params.substring("bot_combat_".length()));
            return bot == null ? "none" : bot.getSettings().getCombatMode().getId();
        }
        if (lower.startsWith("bot_bound_chests_")) {
            FakePlayerInstance bot = botManager.getBotByName(params.substring("bot_bound_chests_".length()));
            return bot == null ? "0" : String.valueOf(bot.getBoundContainers().size());
        }
        if (lower.startsWith("bot_tool_threshold_")) {
            FakePlayerInstance bot = botManager.getBotByName(params.substring("bot_tool_threshold_".length()));
            return bot == null ? "0" : String.valueOf(bot.getSettings().getToolGuardThreshold());
        }
        return null;
    }
}
