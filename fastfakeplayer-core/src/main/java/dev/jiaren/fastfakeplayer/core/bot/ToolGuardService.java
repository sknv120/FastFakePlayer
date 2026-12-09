package dev.jiaren.fastfakeplayer.core.bot;

import dev.jiaren.fastfakeplayer.api.BotActionType;
import dev.jiaren.fastfakeplayer.core.config.MessageService;
import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import dev.jiaren.fastfakeplayer.core.restock.ContainerRestockService;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.RayTraceResult;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ToolGuardService {
    public enum GuardOutcome {
        PROCEED,
        WAITING_RESTOCK,
        STOP_ACTION
    }

    private static final long ALERT_COOLDOWN_MS = 10_000L;
    private static final Enchantment EFFICIENCY_ENCHANT = Registry.ENCHANTMENT.get(NamespacedKey.minecraft("efficiency"));

    private final PluginConfig config;
    private final MessageService messages;
    private final ContainerRestockService restockService;
    private final Map<UUID, Long> lastAlertMillis = new ConcurrentHashMap<>();
    private final Map<UUID, Material> lastEvaluatedBlock = new ConcurrentHashMap<>();
    private InventoryGuiManager guiManager;

    public ToolGuardService(
        PluginConfig config,
        MessageService messages,
        ContainerRestockService restockService
    ) {
        this.config = config;
        this.messages = messages;
        this.restockService = restockService;
    }

    public void setGuiManager(InventoryGuiManager guiManager) {
        this.guiManager = guiManager;
    }

    public GuardOutcome checkBeforeAction(FakePlayerInstance bot, BotActionType action) {
        if (bot == null || !bot.getSettings().isToolGuard()) {
            return GuardOutcome.PROCEED;
        }
        Player player = bot.getBukkitPlayer();
        if (player == null || player.isDead()) {
            return GuardOutcome.PROCEED;
        }

        PlayerInventory inv = player.getInventory();
        ItemStack main = inv.getItemInMainHand();
        int threshold = bot.getSettings().getToolGuardThreshold();
        int remaining = getRemainingDurability(main);
        if (remaining < 0 || remaining > threshold) {
            return GuardOutcome.PROCEED;
        }

        // 1. Try swapping to a healthy backup tool of the same material inside bot's inventory.
        int replacementSlot = findSafeReplacementSlot(inv, main.getType(), inv.getHeldItemSlot(), threshold);
        if (replacementSlot >= 0) {
            equipSlotToMainHand(bot, inv, replacementSlot);
            return GuardOutcome.PROCEED;
        }

        // 2. Try pulling a healthy backup from bound/nearby containers if container restock is enabled.
        if (bot.getSettings().isContainerRestock()
            && restockService.requestImmediateMaterial(bot, main.getType(), 1)) {
            int postRestockSlot = findSafeReplacementSlot(inv, main.getType(), inv.getHeldItemSlot(), threshold);
            if (postRestockSlot >= 0) {
                equipSlotToMainHand(bot, inv, postRestockSlot);
                return GuardOutcome.PROCEED;
            }
            return GuardOutcome.WAITING_RESTOCK;
        }

        // 3. No backup found: halt destructive action immediately and alert online owner.
        notifyOwnerLowDurability(bot, main.getType(), remaining, threshold);
        return GuardOutcome.STOP_ACTION;
    }

    public void selectBestToolForMining(FakePlayerInstance bot) {
        if (bot == null || !bot.getSettings().isAutoTool()) {
            return;
        }
        Player player = bot.getBukkitPlayer();
        if (player == null || player.isDead()) {
            return;
        }

        RayTraceResult hit = player.rayTraceBlocks(config.getInteractionReach(), FluidCollisionMode.NEVER);
        if (hit == null || hit.getHitBlock() == null || hit.getHitBlock().getType().isAir()) {
            return;
        }

        Block block = hit.getHitBlock();
        Material blockType = block.getType();
        PlayerInventory inv = player.getInventory();
        ItemStack currentMain = inv.getItemInMainHand();
        boolean guardOn = bot.getSettings().isToolGuard();
        int threshold = bot.getSettings().getToolGuardThreshold();

        Material prevBlock = lastEvaluatedBlock.get(bot.getUniqueId());
        boolean currentLow = guardOn && isLowDurability(currentMain, threshold);
        if (prevBlock == blockType && !currentLow && !currentMain.getType().isAir()) {
            return;
        }
        lastEvaluatedBlock.put(bot.getUniqueId(), blockType);

        int heldSlot = inv.getHeldItemSlot();
        int bestSlot = -1;
        int bestScore = 0;

        for (int slot = 0; slot < 36; slot++) {
            ItemStack candidate = inv.getItem(slot);
            if (candidate == null || candidate.getType().isAir()) {
                continue;
            }
            if (guardOn && isLowDurability(candidate, threshold)) {
                continue;
            }
            int score = scoreToolForBlock(block, candidate, slot < 9);
            if (score > bestScore || (score == bestScore && slot == heldSlot && score > 0)) {
                bestScore = score;
                bestSlot = slot;
            }
        }

        if (bestSlot >= 0 && bestSlot != heldSlot) {
            equipSlotToMainHand(bot, inv, bestSlot);
        }
    }

    public static boolean isLowDurability(ItemStack stack, int threshold) {
        int remaining = getRemainingDurability(stack);
        return remaining >= 0 && remaining <= threshold;
    }

    public static int getRemainingDurability(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return -1;
        }
        int maxDur = stack.getType().getMaxDurability();
        if (maxDur <= 0) {
            return -1;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null || meta.isUnbreakable() || !(meta instanceof Damageable dmg)) {
            return -1;
        }
        return Math.max(0, maxDur - dmg.getDamage());
    }

    private int findSafeReplacementSlot(PlayerInventory inv, Material targetMaterial, int excludedSlot, int threshold) {
        int bestSlot = -1;
        int bestRemaining = -1;
        for (int slot = 0; slot < 36; slot++) {
            if (slot == excludedSlot) {
                continue;
            }
            ItemStack stack = inv.getItem(slot);
            if (stack == null || stack.getType() != targetMaterial) {
                continue;
            }
            int remaining = getRemainingDurability(stack);
            if (remaining < 0) {
                // Unbreakable tool is always best.
                return slot;
            }
            if (remaining > threshold) {
                int weighted = remaining + (slot < 9 ? 20 : 0);
                if (weighted > bestRemaining) {
                    bestRemaining = weighted;
                    bestSlot = slot;
                }
            }
        }
        return bestSlot;
    }

    private void equipSlotToMainHand(FakePlayerInstance bot, PlayerInventory inv, int targetSlot) {
        if (targetSlot < 9) {
            bot.getBridge().setHeldSlot(targetSlot);
            return;
        }
        int heldSlot = inv.getHeldItemSlot();
        ItemStack current = inv.getItem(heldSlot);
        ItemStack replacement = inv.getItem(targetSlot);
        inv.setItem(heldSlot, replacement == null ? null : replacement.clone());
        inv.setItem(targetSlot, current == null ? null : current.clone());
        if (guiManager != null) {
            guiManager.notifyExternalInventoryChange(bot.getUniqueId());
        }
    }

    private void notifyOwnerLowDurability(FakePlayerInstance bot, Material itemType, int remaining, int threshold) {
        long now = System.currentTimeMillis();
        Long last = lastAlertMillis.get(bot.getUniqueId());
        if (last != null && now - last < ALERT_COOLDOWN_MS) {
            return;
        }
        lastAlertMillis.put(bot.getUniqueId(), now);

        UUID ownerUuid = bot.getOwnerUuid();
        if (ownerUuid == null) {
            return;
        }
        Player owner = Bukkit.getPlayer(ownerUuid);
        if (owner != null && owner.isOnline()) {
            messages.send(owner, "info.tool-guard-stopped", Map.of(
                "name", bot.getName(),
                "item", itemType.name(),
                "remain", String.valueOf(remaining),
                "threshold", String.valueOf(threshold)
            ));
        }
    }

    private static int scoreToolForBlock(Block block, ItemStack stack, boolean inHotbar) {
        Material blockType = block.getType();
        Material toolType = stack.getType();
        String toolName = toolType.name();

        boolean categoryMatch = false;
        int base = 0;

        if (Tag.MINEABLE_PICKAXE.isTagged(blockType) && toolName.endsWith("_PICKAXE")) {
            categoryMatch = block.isPreferredTool(stack);
            base = categoryMatch ? 220 : 120;
        } else if (Tag.MINEABLE_AXE.isTagged(blockType) && toolName.endsWith("_AXE")) {
            categoryMatch = true;
            base = 220;
        } else if (Tag.MINEABLE_SHOVEL.isTagged(blockType) && toolName.endsWith("_SHOVEL")) {
            categoryMatch = true;
            base = 220;
        } else if (Tag.MINEABLE_HOE.isTagged(blockType) && toolName.endsWith("_HOE")) {
            categoryMatch = true;
            base = 220;
        } else if ((Tag.LEAVES.isTagged(blockType) || Tag.WOOL.isTagged(blockType)
            || blockType == Material.COBWEB || blockType == Material.VINE)
            && toolType == Material.SHEARS) {
            categoryMatch = true;
            base = 250;
        } else if ((blockType == Material.COBWEB || blockType == Material.BAMBOO) && toolName.endsWith("_SWORD")) {
            categoryMatch = true;
            base = 230;
        }

        if (!categoryMatch && base == 0) {
            return 0;
        }

        int tierBonus = toolTierScore(toolName);
        int effLevel = EFFICIENCY_ENCHANT != null ? stack.getEnchantmentLevel(EFFICIENCY_ENCHANT) : 0;
        return base + tierBonus + (effLevel * 15) + (inHotbar ? 5 : 0);
    }

    private static int toolTierScore(String toolName) {
        if (toolName.startsWith("NETHERITE_")) return 60;
        if (toolName.startsWith("DIAMOND_")) return 50;
        if (toolName.startsWith("GOLDEN_")) return 45;
        if (toolName.startsWith("IRON_")) return 35;
        if (toolName.startsWith("STONE_")) return 20;
        if (toolName.startsWith("WOODEN_")) return 10;
        return 15;
    }

    public void removeBot(UUID botUuid) {
        if (botUuid != null) {
            lastAlertMillis.remove(botUuid);
            lastEvaluatedBlock.remove(botUuid);
        }
    }
}
