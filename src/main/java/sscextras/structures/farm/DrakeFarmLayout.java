package sscextras.structures.farm;

import net.minecraft.util.math.BlockPos;

/** Native landmarks shared with the community importer and expand_stalls.py. */
public final class DrakeFarmLayout {
    private DrakeFarmLayout() { }
    public static final int WIDTH = 194, HEIGHT = 31, DEPTH = 176;
    public static final int VERSION = 6, CORELESS_STALL = 6, PLOT_SIZE = 24;
    public static final BlockPos FARMHOUSE_DOOR = new BlockPos(171, 3, 22);
    // Imported community house: ground rooms/doorway, south room and upper floors; excludes yards and porches.
    public static final net.minecraft.util.math.Box[] FARMHOUSE_INTERIORS = {
        new net.minecraft.util.math.Box(165, 3, 13, 177, 8, 22),
        new net.minecraft.util.math.Box(165, 3, 22, 168, 7, 27),
        new net.minecraft.util.math.Box(170, 3, 22, 173, 6, 23),
        new net.minecraft.util.math.Box(165, 8, 12, 176, 17, 23)
    };
    public static final int[] PLOT_X = {10, 40, 70, 100, 130, 160};
    public static final int[] PLOT_Z = {52, 82, 112, 142};
    public static final BlockPos[] GUARDIAN_HOMES = {new BlockPos(18, 3, 39), new BlockPos(29, 3, 39), new BlockPos(121, 3, 37), new BlockPos(132, 3, 37)};
    public static final BlockPos[] WORKER_HOMES = {new BlockPos(45, 3, 22), new BlockPos(52, 3, 22), new BlockPos(59, 3, 22), new BlockPos(66, 3, 22), new BlockPos(73, 3, 22), new BlockPos(80, 3, 22), new BlockPos(87, 3, 22)};
    public static final BlockPos[] V4_WORKER_HOMES = {new BlockPos(44, 3, 22), new BlockPos(51, 3, 22), new BlockPos(59, 3, 22), new BlockPos(67, 3, 22), new BlockPos(75, 3, 22), new BlockPos(83, 3, 22), new BlockPos(91, 3, 22)};
    public static final BlockPos[] COMPACT_WORKER_HOMES = {new BlockPos(42, 3, 22), new BlockPos(45, 3, 22), new BlockPos(48, 3, 22), new BlockPos(51, 3, 22), new BlockPos(54, 3, 22), new BlockPos(57, 3, 22), new BlockPos(60, 3, 22)};
    public static BlockPos workerHome(int version, int stall) {
        return (version >= 5 ? WORKER_HOMES : version == 4 ? V4_WORKER_HOMES : COMPACT_WORKER_HOMES)[stall];
    }
    public static String template(int version, int x, int z) {
        boolean oldStable = version < 5 && x >= 2 && x <= 5 && z >= 1 && z <= 2;
        return (oldStable ? version < 4 ? "drake_farm_compact/" : "drake_farm_cart_v4/" : "drake_farm/") + x + "_" + z;
    }
    public static final BlockPos[] BEDS = {new BlockPos(174, 3, 21), new BlockPos(176, 3, 13), new BlockPos(170, 8, 22), new BlockPos(175, 8, 13), new BlockPos(175, 8, 16), new BlockPos(175, 8, 18), new BlockPos(168, 13, 23)};
    public static final BlockPos[] WORKSTATIONS = {};
    public static final BlockPos[] FARMERS = {new BlockPos(189, 3, 10), new BlockPos(189, 3, 14), new BlockPos(189, 3, 18), new BlockPos(189, 3, 22), new BlockPos(189, 3, 26), new BlockPos(189, 3, 30), new BlockPos(189, 3, 34)};
    public static final BlockPos[] CHESTS = {new BlockPos(175, 3, 21), new BlockPos(175, 3, 13), new BlockPos(175, 8, 19), new BlockPos(175, 8, 14), new BlockPos(175, 8, 15), new BlockPos(175, 8, 19), new BlockPos(175, 13, 20)};
    public static final BlockPos[] LEGACY_BEDS = {new BlockPos(165, 3, 12), new BlockPos(165, 9, 12), new BlockPos(165, 9, 27), new BlockPos(183, 3, 12), new BlockPos(183, 3, 27), new BlockPos(183, 9, 12), new BlockPos(180, 9, 27)};
    public static final BlockPos[] LEGACY_FARMERS = {new BlockPos(166, 3, 13), new BlockPos(166, 9, 13), new BlockPos(166, 9, 26), new BlockPos(182, 3, 13), new BlockPos(182, 3, 26), new BlockPos(182, 9, 13), new BlockPos(179, 9, 26)};
    public static final BlockPos[] LEGACY_WORKSTATIONS = {new BlockPos(168, 3, 12), new BlockPos(168, 9, 12), new BlockPos(168, 9, 27), new BlockPos(177, 9, 27), new BlockPos(180, 3, 12), new BlockPos(180, 3, 27), new BlockPos(180, 9, 12)};
    public static final BlockPos WAITING_MIN = new BlockPos(96, 2, 20);
    public static final BlockPos WAITING_MAX = new BlockPos(104, 2, 35);
}
