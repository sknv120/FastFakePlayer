package dev.jiaren.fastfakeplayer.core.restock;

import dev.jiaren.fastfakeplayer.api.BoundContainer;
import dev.jiaren.fastfakeplayer.core.bot.BotManager;
import dev.jiaren.fastfakeplayer.core.bot.FakePlayerInstance;
import dev.jiaren.fastfakeplayer.core.config.MessageService;
import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ContainerBindManager {
    private static final long SESSION_TTL_MS = 30_000L;

    private final PluginConfig config;
    private final MessageService messages;
    private final Map<UUID, BindSession> sessions = new ConcurrentHashMap<>();

    public ContainerBindManager(PluginConfig config, MessageService messages) {
        this.config = config;
        this.messages = messages;
    }

    public void startSession(Player player, FakePlayerInstance bot, BoundContainer.Role role) {
        if (player == null || bot == null) {
            return;
        }
        BoundContainer.Role safeRole = role == null ? BoundContainer.Role.BOTH : role;
        sessions.put(
            player.getUniqueId(),
            new BindSession(bot.getUniqueId(), safeRole, System.currentTimeMillis() + SESSION_TTL_MS)
        );
        messages.send(player, "info.bind-prompt", Map.of(
            "name", bot.getName(),
            "role", safeRole.getDisplayName()
        ));
    }

    public boolean hasActiveSession(UUID playerUuid) {
        if (playerUuid == null) {
            return false;
        }
        BindSession session = sessions.get(playerUuid);
        if (session == null) {
            return false;
        }
        if (System.currentTimeMillis() > session.expiresAtMillis) {
            sessions.remove(playerUuid, session);
            return false;
        }
        return true;
    }

    public boolean cancelSession(Player player) {
        if (player == null) {
            return false;
        }
        BindSession removed = sessions.remove(player.getUniqueId());
        if (removed != null) {
            messages.send(player, "info.bind-cancelled");
            return true;
        }
        return false;
    }

    public void clearPlayer(UUID playerUuid) {
        if (playerUuid != null) {
            sessions.remove(playerUuid);
        }
    }

    public boolean handleInteract(PlayerInteractEvent event, BotManager botManager) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return false;
        }
        Player player = event.getPlayer();
        BindSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            return false;
        }
        if (System.currentTimeMillis() > session.expiresAtMillis) {
            sessions.remove(player.getUniqueId(), session);
            return false;
        }

        Block block = event.getClickedBlock();
        if (block == null) {
            return false;
        }

        event.setCancelled(true);

        FakePlayerInstance bot = botManager.getBotByUuid(session.botUuid);
        if (bot == null || !bot.isOnline()) {
            sessions.remove(player.getUniqueId(), session);
            messages.send(player, "error.bot-not-found", Map.of("name", "bot"));
            return true;
        }
        if (!botManager.canManage(player, bot)) {
            sessions.remove(player.getUniqueId(), session);
            messages.send(player, "error.not-owner", Map.of("name", bot.getName(), "owner", bot.getOwnerName()));
            return true;
        }
        if (!ContainerRestockService.isAllowedContainerType(block.getType())) {
            messages.send(player, "error.invalid-container");
            return true;
        }
        if (bot.getBukkitPlayer().getWorld() == null || !bot.getBukkitPlayer().getWorld().equals(block.getWorld())) {
            messages.send(player, "error.different-world", Map.of("name", bot.getName()));
            return true;
        }

        Location canonical = ContainerRestockService.resolveCanonicalBlockLocation(block);
        String worldName = canonical.getWorld().getName();
        int bx = canonical.getBlockX();
        int by = canonical.getBlockY();
        int bz = canonical.getBlockZ();

        sessions.remove(player.getUniqueId(), session);

        if (player.isSneaking()) {
            boolean removed = bot.unbindContainer(worldName, bx, by, bz);
            if (!removed) {
                removed = bot.unbindContainer(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
            }
            if (removed) {
                messages.send(player, "info.unbind-success", Map.of(
                    "name", bot.getName(),
                    "coords", worldName + " (" + bx + ", " + by + ", " + bz + ")"
                ));
                player.spawnParticle(Particle.CLOUD, block.getLocation().add(0.5, 1.0, 0.5), 10, 0.25, 0.2, 0.25, 0.02);
                player.playSound(block.getLocation(), "block.wooden_button.click_off", 0.8f, 1.0f);
            } else {
                messages.send(player, "info.bind-cancelled");
            }
            return true;
        }

        BoundContainer bc = new BoundContainer(worldName, bx, by, bz, session.role);
        int limit = config.getRestockMaxBoundContainers();
        if (!bot.bindContainer(bc, limit)) {
            messages.send(player, "error.bind-limit-reached", Map.of(
                "name", bot.getName(),
                "limit", String.valueOf(limit)
            ));
            return true;
        }

        messages.send(player, "info.bind-success", Map.of(
            "name", bot.getName(),
            "coords", bc.formatCoords(),
            "role", bc.role().getDisplayName(),
            "count", String.valueOf(bot.getBoundContainers().size()),
            "limit", String.valueOf(limit)
        ));
        player.spawnParticle(Particle.HAPPY_VILLAGER, block.getLocation().add(0.5, 1.1, 0.5), 14, 0.35, 0.25, 0.35, 0.02);
        player.playSound(block.getLocation(), "entity.experience_orb.pickup", 0.8f, 1.25f);
        return true;
    }

    private record BindSession(UUID botUuid, BoundContainer.Role role, long expiresAtMillis) {
    }
}
