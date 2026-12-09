package dev.jiaren.fastfakeplayer.core.bot;

import dev.jiaren.fastfakeplayer.api.BotCombatMode;
import dev.jiaren.fastfakeplayer.api.BotSettings;
import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.Animals;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Damageable;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.util.Vector;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CombatService {
    private static final Map<String, EntityType> CHINESE_ALIASES = Map.ofEntries(
        Map.entry("僵尸", EntityType.ZOMBIE),
        Map.entry("骷髅", EntityType.SKELETON),
        Map.entry("小白", EntityType.SKELETON),
        Map.entry("苦力怕", EntityType.CREEPER),
        Map.entry("爬行者", EntityType.CREEPER),
        Map.entry("末影人", EntityType.ENDERMAN),
        Map.entry("小黑", EntityType.ENDERMAN),
        Map.entry("烈焰人", EntityType.BLAZE),
        Map.entry("僵尸猪灵", EntityType.ZOMBIFIED_PIGLIN),
        Map.entry("猪人", EntityType.ZOMBIFIED_PIGLIN),
        Map.entry("猪灵", EntityType.PIGLIN),
        Map.entry("猪灵蛮兵", EntityType.PIGLIN_BRUTE),
        Map.entry("凋灵骷髅", EntityType.WITHER_SKELETON),
        Map.entry("恶魂", EntityType.GHAST),
        Map.entry("史莱姆", EntityType.SLIME),
        Map.entry("岩浆怪", EntityType.MAGMA_CUBE),
        Map.entry("蜘蛛", EntityType.SPIDER),
        Map.entry("洞穴蜘蛛", EntityType.CAVE_SPIDER),
        Map.entry("女巫", EntityType.WITCH),
        Map.entry("溺尸", EntityType.DROWNED),
        Map.entry("尸壳", EntityType.HUSK),
        Map.entry("流浪者", EntityType.STRAY),
        Map.entry("沼骸", EntityType.BOGGED),
        Map.entry("潜影贝", EntityType.SHULKER),
        Map.entry("守卫者", EntityType.GUARDIAN),
        Map.entry("远古守卫者", EntityType.ELDER_GUARDIAN),
        Map.entry("幻翼", EntityType.PHANTOM),
        Map.entry("掠夺者", EntityType.PILLAGER),
        Map.entry("卫道士", EntityType.VINDICATOR),
        Map.entry("唤魔者", EntityType.EVOKER),
        Map.entry("劫掠兽", EntityType.RAVAGER),
        Map.entry("恼鬼", EntityType.VEX),
        Map.entry("监守者", EntityType.WARDEN),
        Map.entry("疣猪兽", EntityType.HOGLIN),
        Map.entry("僵尸疣猪兽", EntityType.ZOGLIN),
        Map.entry("旋风人", EntityType.BREEZE),
        Map.entry("蠹虫", EntityType.SILVERFISH),
        Map.entry("末影螨", EntityType.ENDERMITE),
        Map.entry("牛", EntityType.COW),
        Map.entry("猪", EntityType.PIG),
        Map.entry("羊", EntityType.SHEEP),
        Map.entry("鸡", EntityType.CHICKEN),
        Map.entry("兔子", EntityType.RABBIT),
        Map.entry("铁傀儡", EntityType.IRON_GOLEM),
        Map.entry("村民", EntityType.VILLAGER),
        Map.entry("流浪商人", EntityType.WANDERING_TRADER),
        Map.entry("狼", EntityType.WOLF),
        Map.entry("猫", EntityType.CAT),
        Map.entry("马", EntityType.HORSE),
        Map.entry("狐狸", EntityType.FOX),
        Map.entry("山羊", EntityType.GOAT),
        Map.entry("熊猫", EntityType.PANDA),
        Map.entry("蜜蜂", EntityType.BEE),
        Map.entry("鱿鱼", EntityType.SQUID)
    );

    private final PluginConfig config;
    private final Map<UUID, CachedTarget> cachedTargets = new ConcurrentHashMap<>();

    public CombatService(PluginConfig config) {
        this.config = config;
    }

    public boolean isSmartCombatEnabled(FakePlayerInstance bot) {
        return bot != null && bot.getSettings().getCombatMode() != BotCombatMode.NONE;
    }

    public boolean aimAtBestTarget(FakePlayerInstance bot) {
        if (!isSmartCombatEnabled(bot)) {
            return false;
        }
        Player botPlayer = bot.getBukkitPlayer();
        if (botPlayer == null || botPlayer.isDead()) {
            return false;
        }

        double maxRadius = Math.min(config.getCombatSearchRadius(), config.getInteractionReach());
        double maxDistSq = maxRadius * maxRadius;
        long nowTick = Bukkit.getCurrentTick();

        LivingEntity target = resolveCachedTarget(bot, botPlayer, maxDistSq);
        if (target == null) {
            CachedTarget prev = cachedTargets.get(bot.getUniqueId());
            if (prev != null && nowTick - prev.lastScanTick < config.getCombatScanIntervalTicks()) {
                return false;
            }
            target = scanBestTarget(bot, botPlayer, maxRadius, maxDistSq);
            cachedTargets.put(
                bot.getUniqueId(),
                new CachedTarget(target == null ? null : target.getUniqueId(), nowTick)
            );
        }

        if (target == null) {
            return false;
        }

        aimAtEntity(bot, botPlayer, target);
        return true;
    }

    private LivingEntity resolveCachedTarget(FakePlayerInstance bot, Player botPlayer, double maxDistSq) {
        CachedTarget cached = cachedTargets.get(bot.getUniqueId());
        if (cached == null || cached.entityUuid == null) {
            return null;
        }
        Entity entity = Bukkit.getEntity(cached.entityUuid);
        if (!(entity instanceof LivingEntity living)) {
            return null;
        }
        if (!living.isValid() || living.isDead() || !living.getWorld().equals(botPlayer.getWorld())) {
            return null;
        }
        if (living.getLocation().distanceSquared(botPlayer.getLocation()) > maxDistSq) {
            return null;
        }
        if (!isValidTarget(bot, living) || !botPlayer.hasLineOfSight(living)) {
            return null;
        }
        return living;
    }

    private LivingEntity scanBestTarget(FakePlayerInstance bot, Player botPlayer, double radius, double maxDistSq) {
        Location botLoc = botPlayer.getLocation();
        LivingEntity best = null;
        double bestDistSq = Double.MAX_VALUE;

        for (Entity entity : botPlayer.getNearbyEntities(radius, radius, radius)) {
            if (!(entity instanceof LivingEntity living)) {
                continue;
            }
            if (!isValidTarget(bot, living)) {
                continue;
            }
            double distSq = living.getLocation().distanceSquared(botLoc);
            if (distSq > maxDistSq || distSq >= bestDistSq) {
                continue;
            }
            if (!botPlayer.hasLineOfSight(living)) {
                continue;
            }
            bestDistSq = distSq;
            best = living;
        }
        return best;
    }

    public boolean isValidTarget(FakePlayerInstance bot, LivingEntity living) {
        if (living == null || living.isDead() || !living.isValid()) {
            return false;
        }
        if (living.getUniqueId().equals(bot.getUniqueId())) {
            return false;
        }
        if (!(living instanceof Damageable)) {
            return false;
        }
        // Hard-protected targets: real players, fake players, and armor stands are never auto-targeted.
        if (living instanceof Player || living instanceof ArmorStand) {
            return false;
        }

        BotSettings s = bot.getSettings();
        if (s.isProtectVillagers() && living instanceof AbstractVillager) {
            return false;
        }
        if (s.isProtectIronGolem() && living instanceof IronGolem) {
            return false;
        }
        if (s.isProtectTamed() && living instanceof Tameable tameable && tameable.isTamed()) {
            return false;
        }
        if (s.isProtectNamedMobs() && living.customName() != null) {
            return false;
        }

        EntityType type = living.getType();
        if (bot.getCombatBlacklist().contains(type)) {
            return false;
        }

        return switch (s.getCombatMode()) {
            case NONE -> false;
            case HOSTILE -> living instanceof Enemy;
            case ANIMALS -> living instanceof Animals;
            case ALL_MOBS -> living instanceof Mob;
            case WHITELIST -> bot.getCombatWhitelist().contains(type);
        };
    }

    private static void aimAtEntity(FakePlayerInstance bot, Player botPlayer, LivingEntity target) {
        Location eye = botPlayer.getEyeLocation();
        Vector center = target.getBoundingBox().getCenter();
        Vector dir = center.subtract(eye.toVector());
        if (dir.lengthSquared() < 1.0e-5) {
            return;
        }
        Location calc = eye.clone().setDirection(dir);
        bot.getBridge().setRotation(calc.getYaw(), calc.getPitch());
    }

    public static Optional<EntityType> parseEntityType(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String trimmed = raw.trim();
        EntityType chinese = CHINESE_ALIASES.get(trimmed);
        if (chinese != null) {
            return isConfigurableMobType(chinese) ? Optional.of(chinese) : Optional.empty();
        }
        String normalized = trimmed.toUpperCase(Locale.ROOT)
            .replace("MINECRAFT:", "")
            .replace('-', '_')
            .replace(' ', '_');
        try {
            EntityType parsed = EntityType.valueOf(normalized);
            return isConfigurableMobType(parsed) ? Optional.of(parsed) : Optional.empty();
        } catch (IllegalArgumentException ignored) {
            return Optional.empty();
        }
    }

    private static boolean isConfigurableMobType(EntityType type) {
        if (type == null || !type.isAlive()) {
            return false;
        }
        return type != EntityType.PLAYER && type != EntityType.ARMOR_STAND;
    }

    public void removeBot(UUID botUuid) {
        if (botUuid != null) {
            cachedTargets.remove(botUuid);
        }
    }

    private record CachedTarget(UUID entityUuid, long lastScanTick) {
    }
}
