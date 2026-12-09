package dev.jiaren.fastfakeplayer.core.gui;

import dev.jiaren.fastfakeplayer.core.bot.BotManager;
import dev.jiaren.fastfakeplayer.core.bot.CombatService;
import dev.jiaren.fastfakeplayer.core.bot.FakePlayerInstance;
import dev.jiaren.fastfakeplayer.core.config.MessageService;
import dev.jiaren.fastfakeplayer.core.restock.ContainerBindManager;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ChatInputManager {
    private static final long PROMPT_TTL_MS = 30_000L;

    public enum PromptKind {
        TOOL_GUARD_THRESHOLD,
        COMBAT_WHITELIST,
        COMBAT_BLACKLIST
    }

    private final JavaPlugin plugin;
    private final MessageService messages;
    private final Map<UUID, PendingPrompt> prompts = new ConcurrentHashMap<>();

    public ChatInputManager(JavaPlugin plugin, MessageService messages) {
        this.plugin = plugin;
        this.messages = messages;
    }

    public void requestToolGuardThreshold(Player player, FakePlayerInstance bot, Runnable onComplete) {
        prompts.put(
            player.getUniqueId(),
            new PendingPrompt(bot.getUniqueId(), PromptKind.TOOL_GUARD_THRESHOLD, System.currentTimeMillis() + PROMPT_TTL_MS, onComplete)
        );
        messages.send(player, "info.chat-input-threshold-prompt", Map.of("name", bot.getName()));
    }

    public void requestCombatEntityInput(Player player, FakePlayerInstance bot, boolean whitelist, Runnable onComplete) {
        PromptKind kind = whitelist ? PromptKind.COMBAT_WHITELIST : PromptKind.COMBAT_BLACKLIST;
        prompts.put(
            player.getUniqueId(),
            new PendingPrompt(bot.getUniqueId(), kind, System.currentTimeMillis() + PROMPT_TTL_MS, onComplete)
        );
        messages.send(player, "info.chat-input-entity-prompt", Map.of(
            "name", bot.getName(),
            "list", whitelist ? "白名单" : "黑名单"
        ));
    }

    public void clearPlayer(UUID playerUuid) {
        if (playerUuid != null) {
            prompts.remove(playerUuid);
        }
    }

    public boolean handleAsyncChat(
        AsyncChatEvent event,
        BotManager botManager,
        ContainerBindManager bindManager
    ) {
        Player player = event.getPlayer();
        UUID playerUuid = player.getUniqueId();
        String plain = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();

        PendingPrompt prompt = prompts.get(playerUuid);
        if (prompt == null) {
            // Also allow typing "cancel" / "取消" to exit container bind mode gracefully.
            if (bindManager != null && bindManager.hasActiveSession(playerUuid)
                && ("cancel".equalsIgnoreCase(plain) || "取消".equals(plain))) {
                event.setCancelled(true);
                if (plugin.isEnabled()) {
                    Bukkit.getScheduler().runTask(plugin, () -> bindManager.cancelSession(player));
                }
                return true;
            }
            return false;
        }

        if (System.currentTimeMillis() > prompt.expiresAtMillis) {
            prompts.remove(playerUuid, prompt);
            return false;
        }

        event.setCancelled(true);
        prompts.remove(playerUuid, prompt);

        if (!plugin.isEnabled()) {
            return true;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!plugin.isEnabled() || !player.isOnline()) {
                return;
            }
            processPromptOnMainThread(player, prompt, plain, botManager);
        });
        return true;
    }

    private void processPromptOnMainThread(
        Player player,
        PendingPrompt prompt,
        String input,
        BotManager botManager
    ) {
        if ("cancel".equalsIgnoreCase(input) || "取消".equals(input)) {
            messages.send(player, "info.chat-input-cancelled");
            if (prompt.onComplete != null) {
                prompt.onComplete.run();
            }
            return;
        }

        FakePlayerInstance bot = botManager.getBotByUuid(prompt.botUuid);
        if (bot == null || !bot.isOnline()) {
            messages.send(player, "error.bot-not-found", Map.of("name", "bot"));
            return;
        }
        if (!botManager.canManage(player, bot)) {
            messages.send(player, "error.not-owner", Map.of("name", bot.getName(), "owner", bot.getOwnerName()));
            return;
        }

        switch (prompt.kind) {
            case TOOL_GUARD_THRESHOLD -> handleThresholdInput(player, bot, input, prompt.onComplete);
            case COMBAT_WHITELIST -> handleEntityFilterInput(player, bot, input, true, prompt.onComplete);
            case COMBAT_BLACKLIST -> handleEntityFilterInput(player, bot, input, false, prompt.onComplete);
        }
    }

    private void handleThresholdInput(Player player, FakePlayerInstance bot, String input, Runnable onComplete) {
        try {
            int val = Integer.parseInt(input.trim());
            if (val < 1 || val > 500) {
                messages.send(player, "error.invalid-number", Map.of("min", "1", "max", "500"));
                requestToolGuardThreshold(player, bot, onComplete);
                return;
            }
            bot.getSettings().setToolGuardThreshold(val);
            messages.send(player, "info.tool-guard-threshold-updated", Map.of(
                "name", bot.getName(),
                "threshold", String.valueOf(val)
            ));
            if (onComplete != null) {
                onComplete.run();
            }
        } catch (NumberFormatException e) {
            messages.send(player, "error.invalid-number", Map.of("min", "1", "max", "500"));
            requestToolGuardThreshold(player, bot, onComplete);
        }
    }

    private void handleEntityFilterInput(
        Player player,
        FakePlayerInstance bot,
        String input,
        boolean whitelist,
        Runnable onComplete
    ) {
        String listName = whitelist ? "白名单" : "黑名单";
        if ("clear".equalsIgnoreCase(input) || "清空".equals(input)) {
            if (whitelist) {
                bot.getCombatWhitelist().clear();
            } else {
                bot.getCombatBlacklist().clear();
            }
            messages.send(player, "info.combat-filter-cleared", Map.of("name", bot.getName(), "list", listName));
            if (onComplete != null) {
                onComplete.run();
            }
            return;
        }

        String[] tokens = input.split("[,，\\s]+");
        List<String> addedNames = new ArrayList<>();
        List<String> invalidTokens = new ArrayList<>();

        for (String token : tokens) {
            if (token.isBlank()) {
                continue;
            }
            Optional<EntityType> parsed = CombatService.parseEntityType(token);
            if (parsed.isEmpty()) {
                invalidTokens.add(token);
                continue;
            }
            EntityType type = parsed.get();
            if (whitelist) {
                bot.getCombatWhitelist().add(type);
            } else {
                bot.getCombatBlacklist().add(type);
            }
            addedNames.add(type.name());
        }

        if (!invalidTokens.isEmpty()) {
            messages.send(player, "error.invalid-entity-type", Map.of("input", String.join(", ", invalidTokens)));
        }
        if (!addedNames.isEmpty()) {
            messages.send(player, "info.combat-filter-updated", Map.of(
                "name", bot.getName(),
                "list", listName,
                "entities", String.join(", ", addedNames)
            ));
        }
        if (onComplete != null) {
            onComplete.run();
        }
    }

    private record PendingPrompt(UUID botUuid, PromptKind kind, long expiresAtMillis, Runnable onComplete) {
    }
}
