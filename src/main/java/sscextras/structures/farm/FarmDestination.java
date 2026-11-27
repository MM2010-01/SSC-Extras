package sscextras.structures.farm;

import java.util.ArrayList;
import java.util.Comparator;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.StructurePresence;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.dimension.DimensionType;
import net.minecraft.world.gen.structure.Structure;
import org.jetbrains.annotations.Nullable;
import sscextras.entities.golem.DrakeGolem;
import sscextras.structures.CompanionPlacement;

/** A farm entrance resolved on demand for a farmer's explorer map or a travel ticket. */
public record FarmDestination(ServerWorld world, BlockPos gate) {
    private static final RegistryKey<Structure> FARM = RegistryKey.of(RegistryKeys.STRUCTURE, DrakeGolem.id("drake_farm"));
    private static final int EXPLORER_SEARCH_RADIUS = 100;
    private static final int REFERENCE_CHUNKS = 8;

    @Nullable
    public static FarmDestination nearest(ServerWorld world, BlockPos from) {
        var gate = nearestGate(world, from);
        if (gate != null) return new FarmDestination(world, gate);
        var overworld = world.getServer().getOverworld();
        if (world == overworld) return null;
        double scale = DimensionType.getCoordinateScaleFactor(world.getDimension(), overworld.getDimension());
        var projected = overworld.getWorldBorder().clamp(from.getX() * scale, from.getY(), from.getZ() * scale);
        gate = nearestGate(overworld, projected);
        return gate == null ? null : new FarmDestination(overworld, gate);
    }

    private static double distanceSquared(BlockPos from, BlockPos gate) {
        return gate.getSquaredDistance(from.getX(), gate.getY(), from.getZ());
    }

    private static int startRadius(BlockPos from, BlockPos gate) {
        // Every tile, including the entrance, lies within eight chunks of its native start.
        return (int)Math.ceil(Math.sqrt(distanceSquared(from, gate)) / 16) + REFERENCE_CHUNKS;
    }

    private static double minimumGateDistanceSquared(BlockPos from, ChunkPos start) {
        int margin = REFERENCE_CHUNKS * 16;
        int x = MathHelper.clamp(from.getX(), start.getStartX() - margin, start.getEndX() + margin);
        int z = MathHelper.clamp(from.getZ(), start.getStartZ() - margin, start.getEndZ() + margin);
        return from.getSquaredDistance(x, from.getY(), z);
    }

    private static BlockPos nearestGate(ServerWorld world, BlockPos from) {
        var byDistance = Comparator.comparingDouble((BlockPos gate) -> distanceSquared(from, gate));
        var best = FarmSite.registered(world).map(FarmSite::frontGate).min(byDistance).orElse(null);
        var accessor = world.getStructureAccessor();
        var entry = world.getRegistryManager().get(RegistryKeys.STRUCTURE).getEntry(FARM).orElse(null);
        if (entry == null || !accessor.shouldGenerateStructures()) return best;

        var chunks = world.getChunkManager();
        if (best == null || startRadius(from, best) > DrakeFarmPlacement.SPACING) {
            var found = chunks.getChunkGenerator().locateStructure(world, RegistryEntryList.of(entry), from,
                    EXPLORER_SEARCH_RADIUS, false);
            if (found == null) return best;
            var gate = gateAtStart(world, entry.value(), new ChunkPos(found.getFirst()));
            if (gate == null) return best;
            if (best == null || byDistance.compare(gate, best) < 0) best = gate;
        }

        // Vanilla returns the first start on a square ring. A different start can have a closer gate.
        var candidates = new ArrayList<>(CompanionPlacement.sourceChunks(chunks.getStructurePlacementCalculator(),
                entry::equals, new ChunkPos(from), startRadius(from, best)));
        candidates.sort(Comparator.comparingDouble(chunk -> minimumGateDistanceSquared(from, chunk)));
        for (var candidate : candidates) {
            if (minimumGateDistanceSquared(from, candidate) >= distanceSquared(from, best)) break;
            if (accessor.getStructurePresence(candidate, entry.value(), false) == StructurePresence.START_NOT_PRESENT) continue;
            var gate = gateAtStart(world, entry.value(), candidate);
            if (gate != null && byDistance.compare(gate, best) < 0) best = gate;
        }
        return best;
    }

    private static BlockPos gateAtStart(ServerWorld world, Structure structure, ChunkPos chunk) {
        var start = world.getChunk(chunk.x, chunk.z, ChunkStatus.STRUCTURE_STARTS).getStructureStart(structure);
        var farm = FarmSite.fromStart(start);
        return farm == null ? null : farm.frontGate();
    }
}
