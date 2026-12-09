package dev.jiaren.fastfakeplayer.core.nav;

import dev.jiaren.fastfakeplayer.core.bot.FakePlayerInstance;
import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class FollowService {
    private final PluginConfig config;
    private final NavigationService navigationService;
    private final Map<UUID, UUID> followTargets = new ConcurrentHashMap<>();
    private long tickCounter;

    public FollowService(PluginConfig config, NavigationService navigationService) {
        this.config = config;
        this.navigationService = navigationService;
    }

    public void startFollowing(FakePlayerInstance bot, Player target) {
        if (bot == null || target == null) {
            return;
        }
        navigationService.stopPatrol(bot);
        followTargets.put(bot.getUniqueId(), target.getUniqueId());
        bot.setCurrentTaskLabel("跟随 " + target.getName());
    }

    public boolean stopFollowing(FakePlayerInstance bot) {
        if (bot == null) {
            return false;
        }
        boolean removed = followTargets.remove(bot.getUniqueId()) != null;
        if (removed) {
            if (navigationService.isKind(bot.getUniqueId(), NavigationService.NavKind.FOLLOW)) {
                navigationService.stopNavigation(bot, false);
            }
            bot.setCurrentTaskLabel("");
        }
        return removed;
    }

    public void removeBot(UUID botUuid) {
        if (botUuid != null) {
            followTargets.remove(botUuid);
        }
    }

    public boolean isFollowing(UUID botUuid) {
        return botUuid != null && followTargets.containsKey(botUuid);
    }

    public String getTargetName(UUID botUuid) {
        UUID targetId = botUuid == null ? null : followTargets.get(botUuid);
        if (targetId == null) {
            return "";
        }
        Player target = Bukkit.getPlayer(targetId);
        return target == null ? "" : target.getName();
    }

    public void tick(Collection<FakePlayerInstance> bots) {
        tickCounter++;
        if (followTargets.isEmpty() || tickCounter % config.getFollowCheckIntervalTicks() != 0) {
            return;
        }

        double startDist = config.getFollowStartDistance();
        double stopDist = config.getFollowStopDistance();
        double maxDist = config.getNavMaxSearchDistance();

        for (FakePlayerInstance bot : bots) {
            UUID targetId = followTargets.get(bot.getUniqueId());
            if (targetId == null) {
                continue;
            }
            if (!bot.isOnline()) {
                followTargets.remove(bot.getUniqueId());
                continue;
            }
            Player target = Bukkit.getPlayer(targetId);
            if (target == null || !target.isOnline()) {
                stopFollowing(bot);
                continue;
            }
            if (bot.isActionsPaused() || navigationService.isBusyWithLogistics(bot.getUniqueId())) {
                continue;
            }

            Player bp = bot.getBukkitPlayer();
            if (bp == null || bp.isDead()) {
                continue;
            }

            Location botLoc = bp.getLocation();
            Location targetLoc = target.getLocation();
            if (botLoc.getWorld() == null || !botLoc.getWorld().equals(targetLoc.getWorld())) {
                if (navigationService.isKind(bot.getUniqueId(), NavigationService.NavKind.FOLLOW)) {
                    navigationService.stopNavigation(bot, false);
                }
                continue;
            }

            double dist = botLoc.distance(targetLoc);
            if (dist <= stopDist) {
                if (navigationService.isKind(bot.getUniqueId(), NavigationService.NavKind.FOLLOW)) {
                    navigationService.stopNavigation(bot, false);
                }
                lookAtTarget(bot, bp, target);
                bot.setCurrentTaskLabel("跟随 " + target.getName());
                continue;
            }

            if (dist > startDist && dist <= maxDist) {
                Location activeGoal = navigationService.getActiveGoal(bot.getUniqueId());
                boolean needsRepath = !navigationService.isKind(bot.getUniqueId(), NavigationService.NavKind.FOLLOW)
                    || activeGoal == null
                    || !activeGoal.getWorld().equals(targetLoc.getWorld())
                    || activeGoal.distanceSquared(targetLoc) > 6.25;
                if (needsRepath) {
                    navigationService.navigateTo(
                        bot,
                        targetLoc,
                        stopDist,
                        NavigationService.NavKind.FOLLOW,
                        () -> bot.setCurrentTaskLabel("跟随 " + target.getName()),
                        () -> bot.setCurrentTaskLabel("跟随 " + target.getName())
                    );
                }
            }
        }
    }

    private static void lookAtTarget(FakePlayerInstance bot, Player bp, Player target) {
        Location botEye = bp.getEyeLocation();
        Vector dir = target.getEyeLocation().toVector().subtract(botEye.toVector());
        if (dir.lengthSquared() < 1.0e-5) {
            return;
        }
        Location calc = botEye.clone().setDirection(dir);
        bot.getBridge().setRotation(calc.getYaw(), calc.getPitch());
    }
}
