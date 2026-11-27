package sscextras.structures.farm;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.CropBlock;
import net.minecraft.block.FarmlandBlock;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import sscextras.events.farm.FarmPlots;

/** Authored crop routes. Old farms keep six fields; new farms unlock a six-column grid. */
public final class FarmFields {
    public record Workload(boolean ripe, int empty) { }
    public record Field(int x0, int z0, int x1, int z1, Item seed, Item produce) {
        public boolean contains(BlockPos local) {
            return local.getY() == 3 && local.getX() >= x0 && local.getX() <= x1 && local.getZ() >= z0 && local.getZ() <= z1;
        }
        private boolean enlarged() { return x1 - x0 == 23; }
        public double accessLane() { return enlarged() ? x0 - 3 : x0 == 18 ? 11.5 : x0 - 4.5; }
        public double northHeadland() { return z0 - (enlarged() ? 3 : 4.5); }
        public double southHeadland() { return z1 + (enlarged() ? 4 : x1 - x0 == 19 ? 4.5 : 6.5); }
        public boolean irrigation(int x) { return (x - x0) % 8 == 3; }
        public int plantingSpaces() {
            int columns = 0;
            for (int x = x0; x <= x1; x++) if (!irrigation(x)) columns++;
            return columns * (z1 - z0 + 1);
        }
        public Workload workload(ServerWorld world, FarmSite farm) {
            boolean ripe = false;
            int empty = 0;
            var min = farm.at(new BlockPos(x0, 2, z0));
            var max = farm.at(new BlockPos(x1, 2, z1));
            for (var soil : BlockPos.iterate(min, max)) {
                if (!world.isChunkLoaded(soil) || !(world.getBlockState(soil).getBlock() instanceof FarmlandBlock)) continue;
                var plant = world.getBlockState(soil.up());
                if (plant.isAir()) empty++;
                else if (plant.getBlock() instanceof CropBlock crop && crop.isMature(plant)) ripe = true;
            }
            return new Workload(ripe, empty);
        }
        /** Three-wide passes stay between the authored irrigation channels; turns use the headlands. */
        public List<Vec3d> route(FarmSite farm) {
            var columns = new ArrayList<Integer>();
            int start = x0;
            for (int water = x0 + 3; water <= x1 + 8; water += 8) {
                int end = Math.min(x1, water - 1);
                for (int center = start + 1; center <= end - 1; center += 3) columns.add(center);
                if (end - start >= 2 && (columns.isEmpty() || columns.get(columns.size() - 1) < end - 1)) columns.add(end - 1);
                start = water + 1;
                if (start > x1) break;
            }
            var result = new ArrayList<Vec3d>();
            double lane = accessLane();
            result.add(point(farm, lane, 47.5));
            result.add(point(farm, lane, northHeadland()));
            boolean south = true;
            for (int x : columns) {
                double from = south ? northHeadland() : southHeadland(), to = south ? southHeadland() : northHeadland();
                result.add(point(farm, x + .5, from));
                for (double z = from + (south ? 8 : -8); south ? z < to : z > to; z += south ? 8 : -8)
                    result.add(point(farm, x + .5, z));
                result.add(point(farm, x + .5, to));
                south = !south;
            }
            return List.copyOf(result);
        }
        /** Hauler targets for one saved route checkpoint. The cutter follows the row and turns on the headland. */
        public List<Vec3d> towingLeg(FarmSite farm, List<Vec3d> route, int waypoint, double tow, boolean rejoin) {
            var goal = route.get(waypoint);
            if (waypoint < 2) return List.of(goal);
            int entry = waypoint;
            while (entry > 2 && route.get(entry - 1).x == goal.x) entry--;
            int direction = route.get(entry + 1).z > route.get(entry).z ? 1 : -1;
            double north = farm.origin().getZ() + z0 - 1;
            double south = farm.origin().getZ() + z1 + 2;
            var leg = new ArrayList<Vec3d>();
            if (waypoint == entry || rejoin) {
                double edge = direction > 0 ? north : south;
                if (entry == 2 || rejoin) {
                    // A cart arriving from the access lane needs a straight lead-in before the first crop.
                    double radius = 2;
                    edge = route.get(entry).z - direction * .5;
                    double laneZ = edge - direction * radius;
                    if (rejoin) {
                        leg.add(route.get(0));
                        leg.add(new Vec3d(route.get(0).x, goal.y, laneZ));
                    }
                    leg.add(new Vec3d(goal.x - radius - tow, goal.y, laneZ));
                    addTurn(leg, goal.x - radius, goal.y, edge, radius, direction, tow, -Math.PI / 2);
                } else {
                    double previousX = route.get(entry - 1).x;
                    double radius = (goal.x - previousX) / 2;
                    addTurn(leg, previousX + radius, goal.y, edge, radius, direction, tow, -Math.PI);
                }
            }
            if (waypoint > entry) {
                double cutterZ = Math.max(north, Math.min(south, goal.z));
                leg.add(new Vec3d(goal.x, goal.y, cutterZ + direction * tow));
            }
            return List.copyOf(leg);
        }
        private static void addTurn(List<Vec3d> leg, double centerX, double y, double edge, double radius,
                                    int direction, double tow, double startAngle) {
            // At every point the shafts are tangent to the cutter's arc; a tight turn by the hauler alone leaves slack.
            int steps = (int)Math.round(-startAngle / (Math.PI / 12));
            for (int step = 0; step <= steps; step++) {
                double angle = startAngle * (1.0 - (double)step / steps);
                double cos = Math.cos(angle), sin = Math.sin(angle);
                leg.add(new Vec3d(centerX + radius * cos - tow * sin, y,
                        edge + direction * (radius * sin + tow * cos)));
            }
        }
    }
    public static final List<Field> FIELDS = List.of(
            new Field(18,56,65,103,Items.WHEAT_SEEDS,Items.WHEAT), new Field(18,114,65,161,Items.WHEAT_SEEDS,Items.WHEAT),
            new Field(76,56,123,103,Items.CARROT,Items.CARROT), new Field(76,114,123,161,Items.CARROT,Items.CARROT),
            new Field(134,56,181,103,Items.POTATO,Items.POTATO), new Field(134,114,181,161,Items.POTATO,Items.POTATO));
    public static final List<Field> EXPANSION_V2 = expansion(new int[]{18, 46, 76, 104, 134, 162}, new int[]{56, 84, 114, 142}, 20);
    public static final List<Field> EXPANSION = expansion(DrakeFarmLayout.PLOT_X, DrakeFarmLayout.PLOT_Z, DrakeFarmLayout.PLOT_SIZE);
    private static List<Field> expansion(int[] startsX, int[] startsZ, int size) {
        var fields = new ArrayList<Field>();
        for (int z : startsZ) for (int column = 0; column < startsX.length; column++) {
            int x = startsX[column];
            var seed = column % 3 == 0 ? Items.WHEAT_SEEDS : column % 3 == 1 ? Items.CARROT : Items.POTATO;
            fields.add(new Field(x, z, x + size - 1, z + size - 1, seed, column % 3 == 0 ? Items.WHEAT : seed));
        }
        return List.copyOf(fields);
    }
    private FarmFields() { }
    public static Vec3d point(FarmSite farm, double x, double z) { return Vec3d.of(farm.origin()).add(x, 3, z); }
    public static Field at(FarmSite farm, BlockPos crop) {
        var local = crop.subtract(farm.origin());
        return FIELDS.stream().filter(field -> field.contains(local)).findFirst().orElse(null);
    }
    public static List<Field> plots(int version) { return version >= 3 ? EXPANSION : version == 2 ? EXPANSION_V2 : FIELDS; }
    public static List<Field> plots(ServerWorld world, FarmSite farm) { return plots(FarmPlots.layoutVersion(world, farm)); }
    public static Field field(ServerWorld world, FarmSite farm, int index) {
        var fields = plots(world, farm); return fields.get(Math.floorMod(index, fields.size()));
    }
    public static Field at(ServerWorld world, FarmSite farm, BlockPos crop) {
        var local = crop.subtract(farm.origin());
        return plots(world, farm).subList(0, FarmPlots.unlocked(world, farm)).stream().filter(field -> field.contains(local)).findFirst().orElse(null);
    }
    /** Include the turning lane so a supervisor keeps watching from outside the crops. */
    public static Field nearPlot(ServerWorld world, FarmSite farm, Vec3d worker) {
        var local = worker.subtract(Vec3d.of(farm.origin()));
        double nearest = 49;
        Field result = null;
        for (var field : plots(world, farm).subList(0, FarmPlots.unlocked(world, farm))) {
            double dx = Math.max(0, Math.max(field.x0 - local.x, local.x - field.x1 - 1));
            double dz = Math.max(0, Math.max(field.z0 - local.z, local.z - field.z1 - 1));
            double distance = dx * dx + dz * dz;
            if (distance < nearest) { result = field; nearest = distance; }
            if (distance == 0) break;
        }
        return result;
    }
    public static BlockPos cartPark(ServerWorld world, FarmSite farm, int slot) {
        return FarmPlots.layoutVersion(world, farm) >= 4 ? FarmStalls.home(world, farm, slot).add(0, 0, 8)
                : farm.at(new BlockPos(44 + 6 * slot, 3, 42));
    }
    public static Vec3d cartPosition(ServerWorld world, FarmSite farm, int slot) {
        var park = cartPark(world, farm, slot);
        // Even-width pedestal/bay centers lie on the block edge, unlike the legacy outdoor parking cells.
        return Vec3d.ofBottomCenter(park).add(FarmPlots.layoutVersion(world, farm) >= 4 ? -.5 : 0, 0, 0);
    }
    public static Vec3d hitchPoint(ServerWorld world, FarmSite farm, int slot) {
        return cartPosition(world, farm, slot).add(0, 0, FarmPlots.layoutVersion(world, farm) >= 4 ? -4.15 : 4.15);
    }
    /** A manual turn-in includes the approach immediately in front of the worker's own cart bay. */
    public static boolean atBay(ServerWorld world, FarmSite farm, int slot, Vec3d cart) {
        var offset = cart.subtract(cartPosition(world, farm, slot));
        return stable(farm, cart) && Math.abs(offset.x) <= 3 && Math.abs(offset.y) < 3 && offset.z >= -4 && offset.z <= 12;
    }
    public static boolean stable(FarmSite farm, Vec3d position) {
        var at = position.subtract(Vec3d.of(farm.origin()));
        return at.x >= 38 && at.x <= 92 && at.z >= 18 && at.z <= 50 && Math.abs(at.y - 3) < 4;
    }
}
