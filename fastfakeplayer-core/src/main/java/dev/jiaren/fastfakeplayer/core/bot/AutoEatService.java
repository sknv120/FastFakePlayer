package dev.jiaren.fastfakeplayer.core.bot;

import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import dev.jiaren.fastfakeplayer.core.nav.NavigationService;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class AutoEatService {
    private static final Set<Material> UNSAFE_FOODS = Set.of(
        Material.ROTTEN_FLESH,
        Material.SPIDER_EYE,
        Material.POISONOUS_POTATO,
        Material.PUFFERFISH,
        Material.CHICKEN,
        Material.CHORUS_FRUIT,
        Material.SUSPICIOUS_STEW
    );

    private static final Map<Material, Integer> FOOD_PRIORITY = Map.ofEntries(
        Map.entry(Material.ENCHANTED_GOLDEN_APPLE, 100),
        Map.entry(Material.GOLDEN_APPLE, 95),
        Map.entry(Material.GOLDEN_CARROT, 90),
        Map.entry(Material.COOKED_BEEF, 85),
        Map.entry(Material.COOKED_PORKCHOP, 85),
        Map.entry(Material.COOKED_MUTTON, 80),
        Map.entry(Material.COOKED_SALMON, 78),
        Map.entry(Material.COOKED_CHICKEN, 75),
        Map.entry(Material.COOKED_RABBIT, 72),
        Map.entry(Material.BAKED_POTATO, 70),
        Map.entry(Material.BREAD, 68),
        Map.entry(Material.COOKED_COD, 65),
        Map.entry(Material.PUMPKIN_PIE, 62),
        Map.entry(Material.APPLE, 55),
        Map.entry(Material.CARROT, 52),
        Map.entry(Material.MELON_SLICE, 45),
        Map.entry(Material.SWEET_BERRIES, 40),
        Map.entry(Material.GLOW_BERRIES, 40),
        Map.entry(Material.COOKIE, 38),
        Map.entry(Material.DRIED_KELP, 35)
    );

    private final PluginConfig config;
    private final NavigationService navigationService;
    private final Map<UUID, EatSession> activeSessions = new ConcurrentHashMap<>();
    private long tickCounter;

    public AutoEatService(PluginConfig config, NavigationService navigationService) {
        this.config = config;
        this.navigationService = navigationService;
    }

    public boolean isEating(UUID botUuid) {
        return activeSessions.containsKey(botUuid);
    }

    public boolean tryStartEating(FakePlayerInstance bot, boolean forceEvenIfFull) {
        if (bot == null || !bot.isOnline()) {
            return false;
        }
        if (activeSessions.containsKey(bot.getUniqueId())) {
            return true;
        }
        Player player = bot.getBukkitPlayer();
        if (player == null || player.isDead()) {
            return false;
        }
        if (!forceEvenIfFull && !needsFood(player)) {
            return false;
        }

        PlayerInventory inv = player.getInventory();
        int foodSlot = findBestFoodSlot(inv);
        if (foodSlot < 0) {
            return false;
        }

        int previousHeldSlot = inv.getHeldItemSlot();
        int swappedFromSlot = -1;

        if (foodSlot < 9) {
            bot.getBridge().setHeldSlot(foodSlot);
        } else {
            ItemStack oldHeld = inv.getItem(previousHeldSlot);
            ItemStack foodStack = inv.getItem(foodSlot);
            inv.setItem(previousHeldSlot, foodStack);
            inv.setItem(foodSlot, oldHeld);
            swappedFromSlot = foodSlot;
        }

        boolean wasPausedBefore = bot.isActionsPaused();
        bot.setActionsPaused(true);
        bot.setCurrentTaskLabel("进食中");
        boolean started = bot.getBridge().useMainHandItem();
        if (!started && !bot.getBridge().isUsingItem()) {
            restoreInventorySlot(bot, previousHeldSlot, swappedFromSlot);
            if (!wasPausedBefore) {
                bot.setActionsPaused(false);
            }
            bot.setCurrentTaskLabel("");
            return false;
        }

        activeSessions.put(
            bot.getUniqueId(),
            new EatSession(previousHeldSlot, swappedFromSlot, wasPausedBefore, tickCounter)
        );
        return true;
    }

    public void tick(Collection<FakePlayerInstance> bots) {
        tickCounter++;
        for (FakePlayerInstance bot : bots) {
            if (!bot.isOnline()) {
                activeSessions.remove(bot.getUniqueId());
                continue;
            }
            EatSession session = activeSessions.get(bot.getUniqueId());
            if (session != null) {
                tickEatingSession(bot, session);
                continue;
            }

            if (tickCounter % config.getAutoEatCheckIntervalTicks() != 0) {
                continue;
            }
            if (!bot.getSettings().isAutoEat()) {
                continue;
            }
            if (navigationService.isBusyWithLogistics(bot.getUniqueId()) || bot.isActionsPaused()) {
                continue;
            }
            tryStartEating(bot, false);
        }
    }

    private void tickEatingSession(FakePlayerInstance bot, EatSession session) {
        Player player = bot.getBukkitPlayer();
        long elapsed = tickCounter - session.startTick;

        if (player == null || player.isDead() || elapsed >= 65) {
            finishSession(bot, session);
            return;
        }

        if (!bot.getBridge().isUsingItem()) {
            if (elapsed >= 3 && needsFood(player) && hasSafeFoodInMainHand(player.getInventory())) {
                if (bot.getBridge().useMainHandItem()) {
                    session.startTick = tickCounter;
                    return;
                }
            }
            if (elapsed >= 2) {
                finishSession(bot, session);
            }
        }
    }

    private void finishSession(FakePlayerInstance bot, EatSession session) {
        activeSessions.remove(bot.getUniqueId());
        bot.getBridge().stopUsingItem();
        restoreInventorySlot(bot, session.previousHeldSlot, session.swappedFromSlot);
        if (!session.wasPausedBefore) {
            bot.setActionsPaused(false);
        }
        bot.setCurrentTaskLabel("");
    }

    private void restoreInventorySlot(FakePlayerInstance bot, int previousHeldSlot, int swappedFromSlot) {
        Player player = bot.getBukkitPlayer();
        if (player == null) {
            return;
        }
        PlayerInventory inv = player.getInventory();
        if (swappedFromSlot >= 9 && swappedFromSlot < 36) {
            ItemStack currentHeld = inv.getItem(previousHeldSlot);
            ItemStack stashed = inv.getItem(swappedFromSlot);
            inv.setItem(previousHeldSlot, stashed);
            inv.setItem(swappedFromSlot, currentHeld);
        }
        bot.getBridge().setHeldSlot(previousHeldSlot);
    }

    private static final Attribute MAX_HEALTH_ATTRIBUTE = resolveMaxHealthAttribute();

    private static Attribute resolveMaxHealthAttribute() {
        Attribute modern = Registry.ATTRIBUTE.get(NamespacedKey.minecraft("max_health"));
        if (modern != null) {
            return modern;
        }
        return Registry.ATTRIBUTE.get(NamespacedKey.minecraft("generic.max_health"));
    }

    private boolean needsFood(Player player) {
        int food = player.getFoodLevel();
        if (food <= config.getAutoEatFoodThreshold()) {
            return true;
        }
        if (config.isAutoEatToHeal() && food < 20) {
            AttributeInstance maxHealthAttr = MAX_HEALTH_ATTRIBUTE == null
                ? null
                : player.getAttribute(MAX_HEALTH_ATTRIBUTE);
            double maxHealth = maxHealthAttr != null ? maxHealthAttr.getValue() : 20.0;
            return player.getHealth() < maxHealth - 1.0;
        }
        return false;
    }

    private static boolean hasSafeFoodInMainHand(PlayerInventory inv) {
        ItemStack stack = inv.getItemInMainHand();
        return !stack.getType().isAir() && isSafeEdible(stack.getType());
    }

    private static int findBestFoodSlot(PlayerInventory inv) {
        int bestSlot = -1;
        int bestScore = -1;
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (stack == null || stack.getType().isAir()) {
                continue;
            }
            Material mat = stack.getType();
            if (!isSafeEdible(mat)) {
                continue;
            }
            int score = FOOD_PRIORITY.getOrDefault(mat, 50);
            if (score > bestScore) {
                bestScore = score;
                bestSlot = slot;
            }
        }
        return bestSlot;
    }

    private static boolean isSafeEdible(Material mat) {
        return mat.isEdible() && !UNSAFE_FOODS.contains(mat);
    }

    public void removeBot(UUID botUuid) {
        activeSessions.remove(botUuid);
    }

    private static final class EatSession {
        final int previousHeldSlot;
        final int swappedFromSlot;
        final boolean wasPausedBefore;
        long startTick;

        EatSession(int previousHeldSlot, int swappedFromSlot, boolean wasPausedBefore, long startTick) {
            this.previousHeldSlot = previousHeldSlot;
            this.swappedFromSlot = swappedFromSlot;
            this.wasPausedBefore = wasPausedBefore;
            this.startTick = startTick;
        }
    }
}
