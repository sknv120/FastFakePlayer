package dev.jiaren.fastfakeplayer.core.nav;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Openable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

public final class AStarPathfinder {
    private static final int[][] CARDINAL_DIRS = {
        {1, 0}, {-1, 0}, {0, 1}, {0, -1}
    };
    private static final int[][] DIAGONAL_DIRS = {
        {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    private AStarPathfinder() {
    }

    public static List<Location> findPath(
        Location start,
        Location goal,
        double arrivalDistance,
        int maxNodes,
        int maxDistance,
        boolean allowDiagonal
    ) {
        if (start == null || goal == null || start.getWorld() == null || !start.getWorld().equals(goal.getWorld())) {
            return List.of();
        }
        if (start.distance(goal) > maxDistance) {
            return List.of();
        }

        World world = start.getWorld();
        int sx = start.getBlockX();
        int sy = start.getBlockY();
        int sz = start.getBlockZ();

        int gx = goal.getBlockX();
        int gy = goal.getBlockY();
        int gz = goal.getBlockZ();

        if (!isStandable(world, sx, sy, sz)) {
            if (isStandable(world, sx, sy + 1, sz)) {
                sy += 1;
            } else if (isStandable(world, sx, sy - 1, sz)) {
                sy -= 1;
            }
        }

        double arrivalSq = Math.max(0.5, arrivalDistance) * Math.max(0.5, arrivalDistance);
        long startKey = pack(sx, sy, sz);

        PriorityQueue<Node> openSet = new PriorityQueue<>(Comparator.comparingDouble(n -> n.fCost));
        Map<Long, Double> bestG = new HashMap<>();
        Map<Long, Long> cameFrom = new HashMap<>();
        Set<Long> closed = new HashSet<>();

        double startH = heuristic(sx, sy, sz, gx, gy, gz);
        openSet.add(new Node(startKey, sx, sy, sz, 0.0, startH));
        bestG.put(startKey, 0.0);

        int expanded = 0;
        boolean found = false;
        long bestReachedKey = 0L;

        while (!openSet.isEmpty() && expanded < maxNodes) {
            Node current = openSet.poll();
            if (!closed.add(current.key)) {
                continue;
            }
            expanded++;

            double distSq = horizontalDistSq(current.x, current.z, gx, gz);
            if (distSq <= arrivalSq && Math.abs(current.y - gy) <= 2) {
                bestReachedKey = current.key;
                found = true;
                break;
            }

            expandNeighbors(world, current, gx, gy, gz, false, CARDINAL_DIRS, openSet, bestG, cameFrom, closed);
            if (allowDiagonal) {
                expandNeighbors(world, current, gx, gy, gz, true, DIAGONAL_DIRS, openSet, bestG, cameFrom, closed);
            }
        }

        if (!found) {
            return List.of();
        }

        List<Location> path = new ArrayList<>();
        long cursor = bestReachedKey;
        while (cursor != startKey) {
            path.add(new Location(world, unpackX(cursor) + 0.5, unpackY(cursor), unpackZ(cursor) + 0.5));
            Long prev = cameFrom.get(cursor);
            if (prev == null) {
                break;
            }
            cursor = prev;
        }
        Collections.reverse(path);
        return path;
    }

    private static void expandNeighbors(
        World world,
        Node current,
        int gx,
        int gy,
        int gz,
        boolean diagonal,
        int[][] dirs,
        PriorityQueue<Node> openSet,
        Map<Long, Double> bestG,
        Map<Long, Long> cameFrom,
        Set<Long> closed
    ) {
        double baseStepCost = diagonal ? 1.414 : 1.0;

        for (int[] dir : dirs) {
            int nx = current.x + dir[0];
            int nz = current.z + dir[1];

            if (!world.isChunkLoaded(nx >> 4, nz >> 4)) {
                continue;
            }

            int resolvedY = resolveNextY(world, current.x, current.y, current.z, nx, nz);
            if (resolvedY == Integer.MIN_VALUE) {
                continue;
            }

            if (diagonal) {
                if (!isPassableColumn(world, current.x + dir[0], current.y, current.z)
                    || !isPassableColumn(world, current.x, current.y, current.z + dir[1])) {
                    continue;
                }
                if (resolvedY != current.y) {
                    int checkY = Math.max(current.y, resolvedY);
                    if (!isPassableColumn(world, current.x + dir[0], checkY, current.z)
                        || !isPassableColumn(world, current.x, checkY, current.z + dir[1])) {
                        continue;
                    }
                }
            }

            long nKey = pack(nx, resolvedY, nz);
            if (closed.contains(nKey)) {
                continue;
            }

            double extraCost = 0.0;
            if (resolvedY > current.y) {
                extraCost += 0.45;
            } else if (resolvedY < current.y) {
                extraCost += 0.15 * (current.y - resolvedY);
            }
            if (world.getBlockAt(nx, resolvedY, nz).getType() == Material.WATER) {
                extraCost += 0.8;
            }

            double tentativeG = current.gCost + baseStepCost + extraCost;
            Double prevBest = bestG.get(nKey);
            if (prevBest != null && tentativeG >= prevBest) {
                continue;
            }

            bestG.put(nKey, tentativeG);
            cameFrom.put(nKey, current.key);
            double fCost = tentativeG + heuristic(nx, resolvedY, nz, gx, gy, gz);
            openSet.add(new Node(nKey, nx, resolvedY, nz, tentativeG, fCost));
        }
    }

    private static int resolveNextY(World world, int cx, int cy, int cz, int nx, int nz) {
        if (isStandable(world, nx, cy, nz)) {
            return cy;
        }
        if (isPassable(world.getBlockAt(cx, cy + 2, cz)) && isStandable(world, nx, cy + 1, nz)) {
            return cy + 1;
        }
        for (int drop = 1; drop <= 3; drop++) {
            int testY = cy - drop;
            if (!isPassable(world.getBlockAt(nx, testY + 1, nz))) {
                break;
            }
            if (isStandable(world, nx, testY, nz)) {
                return testY;
            }
        }
        return Integer.MIN_VALUE;
    }

    public static boolean isStandable(World world, int x, int y, int z) {
        if (y <= world.getMinHeight() + 1 || y >= world.getMaxHeight() - 2) {
            return false;
        }
        Block below = world.getBlockAt(x, y - 1, z);
        Block feet = world.getBlockAt(x, y, z);
        Block head = world.getBlockAt(x, y + 1, z);

        if (isHazardous(below.getType()) || isHazardous(feet.getType()) || isHazardous(head.getType())) {
            return false;
        }
        boolean solidSupport = below.isSolid() || below.getType() == Material.WATER;
        return solidSupport && isPassable(feet) && isPassable(head);
    }

    public static boolean isManuallyOpenable(Block block) {
        if (block == null || !(block.getBlockData() instanceof Openable)) {
            return false;
        }
        Material type = block.getType();
        return Tag.WOODEN_DOORS.isTagged(type)
            || Tag.WOODEN_TRAPDOORS.isTagged(type)
            || Tag.FENCE_GATES.isTagged(type);
    }

    private static boolean isPassableColumn(World world, int x, int y, int z) {
        Block feet = world.getBlockAt(x, y, z);
        Block head = world.getBlockAt(x, y + 1, z);
        return !isHazardous(feet.getType()) && !isHazardous(head.getType()) && isPassable(feet) && isPassable(head);
    }

    private static boolean isPassable(Block block) {
        Material type = block.getType();
        if (isHazardous(type)) {
            return false;
        }
        if (block.isPassable() || type == Material.WATER) {
            return true;
        }
        if (block.getBlockData() instanceof Openable openable) {
            return openable.isOpen() || isManuallyOpenable(block);
        }
        return false;
    }

    private static boolean isHazardous(Material type) {
        return switch (type) {
            case LAVA, FIRE, SOUL_FIRE, MAGMA_BLOCK, CACTUS, SWEET_BERRY_BUSH,
                 WITHER_ROSE, CAMPFIRE, SOUL_CAMPFIRE, POWDER_SNOW, COBWEB -> true;
            default -> false;
        };
    }

    private static double heuristic(int x, int y, int z, int gx, int gy, int gz) {
        int dx = Math.abs(x - gx);
        int dy = Math.abs(y - gy);
        int dz = Math.abs(z - gz);
        return Math.sqrt(dx * dx + dz * dz) + dy * 1.25;
    }

    private static double horizontalDistSq(int x, int z, int gx, int gz) {
        double dx = x - gx;
        double dz = z - gz;
        return dx * dx + dz * dz;
    }

    private static long pack(int x, int y, int z) {
        return (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12) | ((long) y & 0xFFFL);
    }

    private static int unpackX(long key) {
        return (int) (key >> 38);
    }

    private static int unpackY(long key) {
        return (int) ((key << 52) >> 52);
    }

    private static int unpackZ(long key) {
        return (int) ((key << 26) >> 38);
    }

    private record Node(long key, int x, int y, int z, double gCost, double fCost) {
    }
}
