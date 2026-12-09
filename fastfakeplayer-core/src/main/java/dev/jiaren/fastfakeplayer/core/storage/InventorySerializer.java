package dev.jiaren.fastfakeplayer.core.storage;

import org.bukkit.inventory.ItemStack;

import java.util.Base64;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class InventorySerializer {
    private static final Logger LOGGER = Logger.getLogger("FastFakePlayer");

    private InventorySerializer() {
    }

    public static String serializeArray(ItemStack[] items) {
        if (items == null || items.length == 0) {
            return "";
        }
        byte[] bytes = ItemStack.serializeItemsAsBytes(items);
        return Base64.getEncoder().encodeToString(bytes);
    }

    public static ItemStack[] deserializeArray(String base64, int expectedSize) {
        ItemStack[] result = new ItemStack[expectedSize];
        if (base64 == null || base64.isBlank()) {
            return result;
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(base64);
            ItemStack[] decoded = ItemStack.deserializeItemsFromBytes(bytes);
            int copyLen = Math.min(expectedSize, decoded.length);
            System.arraycopy(decoded, 0, result, 0, copyLen);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Failed to deserialize bot inventory array", e);
            return new ItemStack[expectedSize];
        }
        return result;
    }

    public static String serializeSingle(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return "";
        }
        return Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    public static ItemStack deserializeSingle(String base64) {
        if (base64 == null || base64.isBlank()) {
            return null;
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(base64);
            return ItemStack.deserializeBytes(bytes);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Failed to deserialize bot offhand item", e);
            return null;
        }
    }
}
