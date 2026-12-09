package dev.jiaren.fastfakeplayer.core.bot;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

public final class AutoReplenishService {
    private InventoryGuiManager guiManager;

    public void setGuiManager(InventoryGuiManager guiManager) {
        this.guiManager = guiManager;
    }

    public void replenishIfNeeded(FakePlayerInstance instance, ItemStack previousMain, ItemStack previousOff) {
        if (!instance.getSettings().isAutoReplenish()) {
            return;
        }
        Player player = instance.getBukkitPlayer();
        if (player == null) {
            return;
        }
        PlayerInventory inv = player.getInventory();
        boolean changed = false;

        if (previousMain != null && !previousMain.getType().isAir()) {
            ItemStack currentMain = inv.getItemInMainHand();
            if (currentMain.getType().isAir() || currentMain.getAmount() <= 0) {
                int sourceSlot = findReplacementSlot(inv, previousMain, inv.getHeldItemSlot());
                if (sourceSlot >= 0) {
                    ItemStack replacement = inv.getItem(sourceSlot);
                    if (replacement != null) {
                        inv.setItem(sourceSlot, null);
                        inv.setItemInMainHand(replacement.clone());
                        changed = true;
                    }
                }
            }
        }

        if (previousOff != null && !previousOff.getType().isAir()) {
            ItemStack currentOff = inv.getItemInOffHand();
            if (currentOff.getType().isAir() || currentOff.getAmount() <= 0) {
                int sourceSlot = findReplacementSlot(inv, previousOff, -1);
                if (sourceSlot >= 0) {
                    ItemStack replacement = inv.getItem(sourceSlot);
                    if (replacement != null) {
                        inv.setItem(sourceSlot, null);
                        inv.setItemInOffHand(replacement.clone());
                        changed = true;
                    }
                }
            }
        }

        if (changed && guiManager != null) {
            guiManager.notifyExternalInventoryChange(instance.getUniqueId());
        }
    }

    private int findReplacementSlot(PlayerInventory inv, ItemStack template, int excludedSlot) {
        // First pass: prefer exact isSimilar match (preserves enchants, potions, custom meta).
        int similar = scanSlots(inv, template, excludedSlot, true);
        if (similar >= 0) {
            return similar;
        }
        // Second pass: fall back to matching Material.
        return scanSlots(inv, template, excludedSlot, false);
    }

    private static int scanSlots(PlayerInventory inv, ItemStack template, int excludedSlot, boolean requireSimilar) {
        Material targetMaterial = template.getType();
        for (int slot = 9; slot < 36; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (matches(stack, template, targetMaterial, requireSimilar)) {
                return slot;
            }
        }
        for (int slot = 0; slot < 9; slot++) {
            if (slot == excludedSlot) {
                continue;
            }
            ItemStack stack = inv.getItem(slot);
            if (matches(stack, template, targetMaterial, requireSimilar)) {
                return slot;
            }
        }
        return -1;
    }

    private static boolean matches(ItemStack candidate, ItemStack template, Material targetMaterial, boolean requireSimilar) {
        if (candidate == null || candidate.getAmount() <= 0 || candidate.getType() != targetMaterial) {
            return false;
        }
        return !requireSimilar || candidate.isSimilar(template);
    }
}
