package dev.jiaren.fastfakeplayer.core.nav;

import dev.jiaren.fastfakeplayer.api.BotMoveDirection;
import dev.jiaren.fastfakeplayer.core.bot.FakePlayerInstance;
import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.data.Openable;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class NavigationService {
    public enum NavKind {
        GOTO("寻路中"),
        PATROL("巡逻中"),
        FOLLOW("跟随中"),
        RESTOCK_TO_CONTAINER("容器补货中"),
        RESTOCK_RETURN("补货返岗中"),
        STORE_TO_CONTAINER("自动存箱中"),
        STORE_RETURN("存箱返岗中");

        private final String displayLabel;

        NavKind(String displayLabel) {
            this.displayLabel = displayLabel;
        }

        public String getDisplayLabel() {
            return displayLabel;
        }
    }

    private final PluginConfig config;
    private final Map<UUID, ActiveNavTask> activeTasks = new ConcurrentHashMap<>();
    private final Map<UUID, PatrolState> patrolStates = new ConcurrentHashMap<>();

    public NavigationService(PluginConfig config) {
        this.config = config;
    }

    public int navigateTo(
        FakePlayerInstance bot,
        Location target,
        double arrivalDistance,
        NavKind kind,
        Runnable onArrived,
        Runnable onFailed
    ) {
        Player player = bot.getBukkitPlayer();
        if (player == null || target == null || target.getWorld() == null) {
            if (onFailed != null) {
                onFailed.run();
            }
            return -1;
        }

        // Release any displaced active navigation task so its pause locks are never leaked.
        ActiveNavTask displaced = activeTasks.remove(bot.getUniqueId());
        if (displaced != null && displaced.onFailed != null) {
            displaced.onFailed.run();
        }

        Location start = player.getLocation();
        if (start.getWorld() != null && start.getWorld().equals(target.getWorld())
            && horizontalDistance(start, target) <= Math.max(0.75, arrivalDistance)
            && Math.abs(start.getY() - target.getY()) <= 2.0) {
            bot.getBridge().setMoveInput(0.0f, 0.0f);
            if (onArrived != null) {
                onArrived.run();
            }
            return 0;
        }

        List<Location> path = AStarPathfinder.findPath(
            start,
            target,
            arrivalDistance,
            config.getNavMaxAstarNodes(),
            config.getNavMaxSearchDistance(),
            config.isNavAllowDiagonal()
        );
        if (path.isEmpty()) {
            if (onFailed != null) {
                onFailed.run();
            }
            return -1;
        }

        ActiveNavTask task = new ActiveNavTask(
            kind,
            target.clone(),
            arrivalDistance,
            path,
            start.clone(),
            onArrived,
            onFailed
        );
        activeTasks.put(bot.getUniqueId(), task);
        bot.setCurrentTaskLabel(kind.getDisplayLabel());
        return path.size();
    }

    public boolean isNavigating(UUID botUuid) {
        return activeTasks.containsKey(botUuid);
    }

    public boolean isKind(UUID botUuid, NavKind kind) {
        ActiveNavTask task = activeTasks.get(botUuid);
        return task != null && task.kind == kind;
    }

    public Location getActiveGoal(UUID botUuid) {
        ActiveNavTask task = activeTasks.get(botUuid);
        return task == null ? null : task.finalGoal;
    }

    public boolean isBusyWithLogistics(UUID botUuid) {
        ActiveNavTask task = activeTasks.get(botUuid);
        if (task == null) {
            return false;
        }
        return task.kind == NavKind.RESTOCK_TO_CONTAINER
            || task.kind == NavKind.RESTOCK_RETURN
            || task.kind == NavKind.STORE_TO_CONTAINER
            || task.kind == NavKind.STORE_RETURN;
    }

    public void stopNavigation(FakePlayerInstance bot, boolean stopPatrol) {
        if (bot == null) {
            return;
        }
        ActiveNavTask displaced = activeTasks.remove(bot.getUniqueId());
        if (stopPatrol) {
            bot.setPatrolling(false);
            patrolStates.remove(bot.getUniqueId());
        }
        bot.setMoveDirection(BotMoveDirection.NONE);
        bot.setCurrentTaskLabel("");
        if (displaced != null && displaced.onFailed != null) {
            displaced.onFailed.run();
        }
    }

    public boolean startPatrol(FakePlayerInstance bot) {
        if (bot.getPatrolWaypoints().isEmpty()) {
            return false;
        }
        bot.setPatrolling(true);
        patrolStates.put(bot.getUniqueId(), new PatrolState(0, 0));
        return true;
    }

    public void stopPatrol(FakePlayerInstance bot) {
        bot.setPatrolling(false);
        patrolStates.remove(bot.getUniqueId());
        ActiveNavTask task = activeTasks.get(bot.getUniqueId());
        if (task != null && task.kind == NavKind.PATROL) {
            activeTasks.remove(bot.getUniqueId());
            bot.setMoveDirection(BotMoveDirection.NONE);
            bot.setCurrentTaskLabel("");
        }
    }

    public void removeBot(UUID botUuid) {
        activeTasks.remove(botUuid);
        patrolStates.remove(botUuid);
    }

    public void tick(Collection<FakePlayerInstance> bots) {
        for (FakePlayerInstance bot : bots) {
            if (!bot.isOnline()) {
                removeBot(bot.getUniqueId());
                continue;
            }
            ActiveNavTask task = activeTasks.get(bot.getUniqueId());
            if (task != null) {
                tickNavTask(bot, task);
            } else if (bot.isPatrolling() && !bot.isActionsPaused()) {
                tickPatrolIdle(bot);
            }
        }
    }

    private void tickNavTask(FakePlayerInstance bot, ActiveNavTask task) {
        Player player = bot.getBukkitPlayer();
        if (player == null || player.isDead()) {
            finishTaskFailed(bot, task);
            return;
        }

        Location current = player.getLocation();
        if (current.getWorld() == null || !current.getWorld().equals(task.finalGoal.getWorld())) {
            finishTaskFailed(bot, task);
            return;
        }

        if (horizontalDistance(current, task.finalGoal) <= Math.max(0.65, task.arrivalDistance)
            && Math.abs(current.getY() - task.finalGoal.getY()) <= 2.0) {
            finishTaskArrived(bot, task);
            return;
        }

        while (task.index < task.path.size()) {
            Location wp = task.path.get(task.index);
            if (horizontalDistance(current, wp) <= 0.55 && Math.abs(current.getY() - wp.getY()) <= 1.2) {
                task.index++;
            } else {
                break;
            }
        }

        if (task.index >= task.path.size()) {
            finishTaskArrived(bot, task);
            return;
        }

        Location next = task.path.get(task.index);
        openDoorIfNeeded(next.getBlock());
        openDoorIfNeeded(next.clone().add(0, 1, 0).getBlock());

        double dx = next.getX() - current.getX();
        double dz = next.getZ() - current.getZ();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        bot.getBridge().setRotation(yaw, 0.0f);
        bot.getBridge().setMoveInput(1.0f, 0.0f);

        if (next.getY() > current.getY() + 0.35) {
            bot.getBridge().jump();
        }

        if (horizontalDistance(current, task.lastProgressPos) >= 0.2 || Math.abs(current.getY() - task.lastProgressPos.getY()) >= 0.4) {
            task.lastProgressPos = current.clone();
            task.stuckTicks = 0;
        } else {
            task.stuckTicks++;
            if (task.stuckTicks == 12) {
                bot.getBridge().jump();
            }
            if (task.stuckTicks >= config.getNavStuckTimeoutTicks()) {
                if (task.repathAttempts < 2) {
                    task.repathAttempts++;
                    task.stuckTicks = 0;
                    List<Location> repath = AStarPathfinder.findPath(
                        current,
                        task.finalGoal,
                        task.arrivalDistance,
                        config.getNavMaxAstarNodes(),
                        config.getNavMaxSearchDistance(),
                        config.isNavAllowDiagonal()
                    );
                    if (!repath.isEmpty()) {
                        task.path = repath;
                        task.index = 0;
                        task.lastProgressPos = current.clone();
                        return;
                    }
                }
                finishTaskFailed(bot, task);
            }
        }
    }

    private void tickPatrolIdle(FakePlayerInstance bot) {
        List<Location> waypoints = bot.getPatrolWaypoints();
        if (waypoints.isEmpty()) {
            bot.setPatrolling(false);
            return;
        }
        PatrolState state = patrolStates.computeIfAbsent(bot.getUniqueId(), k -> new PatrolState(0, 0));
        if (state.waitTicks > 0) {
            state.waitTicks--;
            return;
        }
        if (state.nextIndex >= waypoints.size()) {
            state.nextIndex = 0;
        }
        Location target = waypoints.get(state.nextIndex);
        int currentTargetIndex = state.nextIndex;
        int steps = navigateTo(
            bot,
            target,
            1.1,
            NavKind.PATROL,
            () -> {
                state.nextIndex = (currentTargetIndex + 1) % waypoints.size();
                state.waitTicks = config.getNavPatrolWaitTicks();
            },
            () -> {
                state.nextIndex = (currentTargetIndex + 1) % waypoints.size();
                state.waitTicks = Math.max(20, config.getNavPatrolWaitTicks());
            }
        );
        if (steps < 0) {
            state.nextIndex = (currentTargetIndex + 1) % waypoints.size();
            state.waitTicks = 40;
        }
    }

    private void finishTaskArrived(FakePlayerInstance bot, ActiveNavTask task) {
        activeTasks.remove(bot.getUniqueId(), task);
        bot.getBridge().setMoveInput(0.0f, 0.0f);
        bot.setCurrentTaskLabel("");
        if (task.onArrived != null) {
            task.onArrived.run();
        }
    }

    private void finishTaskFailed(FakePlayerInstance bot, ActiveNavTask task) {
        activeTasks.remove(bot.getUniqueId(), task);
        bot.getBridge().setMoveInput(0.0f, 0.0f);
        bot.setCurrentTaskLabel("");
        if (task.onFailed != null) {
            task.onFailed.run();
        }
    }

    private static void openDoorIfNeeded(Block block) {
        if (AStarPathfinder.isManuallyOpenable(block)
            && block.getBlockData() instanceof Openable openable
            && !openable.isOpen()) {
            openable.setOpen(true);
            block.setBlockData(openable, true);
        }
    }

    private static double horizontalDistance(Location a, Location b) {
        double dx = a.getX() - b.getX();
        double dz = a.getZ() - b.getZ();
        return Math.hypot(dx, dz);
    }

    private static final class ActiveNavTask {
        final NavKind kind;
        final Location finalGoal;
        final double arrivalDistance;
        List<Location> path;
        int index;
        Location lastProgressPos;
        int stuckTicks;
        int repathAttempts;
        final Runnable onArrived;
        final Runnable onFailed;

        ActiveNavTask(
            NavKind kind,
            Location finalGoal,
            double arrivalDistance,
            List<Location> path,
            Location lastProgressPos,
            Runnable onArrived,
            Runnable onFailed
        ) {
            this.kind = kind;
            this.finalGoal = finalGoal;
            this.arrivalDistance = arrivalDistance;
            this.path = path;
            this.index = 0;
            this.lastProgressPos = lastProgressPos;
            this.onArrived = onArrived;
            this.onFailed = onFailed;
        }
    }

    private static final class PatrolState {
        int nextIndex;
        int waitTicks;

        PatrolState(int nextIndex, int waitTicks) {
            this.nextIndex = nextIndex;
            this.waitTicks = waitTicks;
        }
    }
}
