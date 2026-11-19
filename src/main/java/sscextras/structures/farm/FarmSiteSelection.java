package sscextras.structures.farm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.structure.Structure;

/** Farm-only biome/water/obstruction policy. Slopes are cleared during native piece placement. */
final class FarmSiteSelection {
    static final TagKey<Biome> PLAINS = TagKey.of(RegistryKeys.BIOME, new Identifier("ssc-extras:drake_farm_plains"));
    static final TagKey<Biome> BIOMES = TagKey.of(RegistryKeys.BIOME, new Identifier("ssc-extras:has_structure/drake_farm"));
    private final Structure.Context context;
    private final Map<Long, Integer> surfaces = new HashMap<>();
    private final Map<Long, Boolean> dry = new HashMap<>();
    FarmSiteSelection(Structure.Context context) { this.context = context; }

    static List<BlockPos> centers(ChunkPos chunk) {
        var offsets = new ArrayList<BlockPos>();
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) offsets.add(new BlockPos(dx * 16, 0, dz * 16));
        offsets.sort(Comparator.comparingDouble(pos -> pos.getSquaredDistance(BlockPos.ORIGIN)));
        var anchor = new BlockPos(chunk.getStartX() + DrakeFarmLayout.WIDTH / 2 % 16, 0,
                chunk.getStartZ() + DrakeFarmLayout.DEPTH / 2 % 16);
        return offsets.stream().map(anchor::add).toList();
    }
    BlockPos choose(Predicate<BlockPos> midpoint, Supplier<List<BlockBox>> obstacles) {
        List<BlockBox> occupied = null;
        for (var horizontal : centers(context.chunkPos())) {
            if (!midpoint.test(horizontal)) continue;
            var center = horizontal.withY(surface(horizontal.getX(), horizontal.getZ()));
            if (!biomes(center) || !dry(center.getX(), center.getZ())) continue;
            var origin = center.add(-DrakeFarmLayout.WIDTH / 2, -3, -DrakeFarmLayout.DEPTH / 2);
            if (occupied == null) occupied = obstacles.get();
            var bounds = new FarmSite(origin).bounds();
            if (occupied.stream().anyMatch(box -> box.intersectsXZ(bounds.getMinX(), bounds.getMinZ(), bounds.getMaxX(), bounds.getMaxZ()))) continue;
            if (!dryArea(origin)) continue;
            // Cut the farm into the land instead of balancing its entire footprint on the center hill.
            int ground = center.getY();
            for (int dx : samples(DrakeFarmLayout.WIDTH, 16)) for (int dz : samples(DrakeFarmLayout.DEPTH, 16))
                ground = Math.min(ground, surface(origin.getX() + dx, origin.getZ() + dz));
            origin = origin.withY(ground - 3); // Authored ground is local Y=2; feet stand at Y=3.
            if (origin.getY() < context.world().getBottomY() || origin.getY() + DrakeFarmLayout.HEIGHT >= context.world().getTopY()) continue;
            return origin;
        }
        return null;
    }
    /** All sampled farm biomes must be eligible, with actual plains in or beside the site. */
    boolean biomes(BlockPos center) {
        int minX = center.getX() - DrakeFarmLayout.WIDTH / 2, minZ = center.getZ() - DrakeFarmLayout.DEPTH / 2;
        boolean plains = false;
        for (int dx : samples(DrakeFarmLayout.WIDTH, 16)) for (int dz : samples(DrakeFarmLayout.DEPTH, 16)) {
            var biome = context.biomeSource().getBiome((minX + dx) >> 2, center.getY() >> 2, (minZ + dz) >> 2,
                    context.noiseConfig().getMultiNoiseSampler());
            if (!biome.isIn(BIOMES)) return false;
            plains |= biome.isIn(PLAINS);
        }
        if (plains) return true;
        for (int dx = -256; dx <= 256; dx += 64) for (int dz = -256; dz <= 256; dz += 64) {
            if (dx * dx + dz * dz > 256 * 256) continue;
            if (context.biomeSource().getBiome((center.getX() + dx) >> 2, center.getY() >> 2, (center.getZ() + dz) >> 2,
                    context.noiseConfig().getMultiNoiseSampler()).isIn(PLAINS)) return true;
        }
        return false;
    }
    boolean dryArea(BlockPos origin) {
        for (int dx : samples(DrakeFarmLayout.WIDTH, 32)) for (int dz : samples(DrakeFarmLayout.DEPTH, 32))
            if (!dry(origin.getX() + dx, origin.getZ() + dz)) return false;
        return true;
    }
    private int surface(int x, int z) {
        return surfaces.computeIfAbsent(ChunkPos.toLong(x, z), ignored -> context.chunkGenerator().getHeight(x, z,
                Heightmap.Type.WORLD_SURFACE_WG, context.world(), context.noiseConfig()));
    }
    private boolean dry(int x, int z) {
        return dry.computeIfAbsent(ChunkPos.toLong(x, z), ignored -> surface(x, z) == context.chunkGenerator().getHeight(x, z,
                Heightmap.Type.OCEAN_FLOOR_WG, context.world(), context.noiseConfig()));
    }
    private static List<Integer> samples(int size, int step) {
        var values = new ArrayList<Integer>();
        for (int p = 0; p < size - 1; p += step) values.add(p);
        values.add(size - 1);
        return values;
    }
}
