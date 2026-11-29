package sscextras.structures;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3i;
import net.minecraft.world.gen.chunk.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.gen.chunk.placement.StructurePlacement;
import net.minecraft.world.gen.chunk.placement.StructurePlacementCalculator;
import net.minecraft.world.gen.structure.Structure;

/** Reuses a source structure's seeded placement grid, including native locate support. */
public abstract class CompanionPlacement extends StructurePlacement {
    private final Predicate<RegistryEntry<Structure>> source;
    protected final int offsetX, offsetZ;
    protected CompanionPlacement(Predicate<RegistryEntry<Structure>> source, int offsetX, int offsetZ) {
        super(Vec3i.ZERO, FrequencyReductionMethod.DEFAULT, 1, 0, Optional.empty());
        this.source = source; this.offsetX = offsetX; this.offsetZ = offsetZ;
    }
    @Override protected boolean isStartChunk(StructurePlacementCalculator calculator, int x, int z) {
        return sourceChunk(calculator, x - offsetX, z - offsetZ);
    }
    public boolean sourceChunk(StructurePlacementCalculator calculator, int x, int z) {
        return calculator.getStructureSets().stream().anyMatch(set ->
                set.value().structures().stream().anyMatch(entry -> source.test(entry.structure()))
                        && set.value().placement().shouldGenerate(calculator, x, z));
    }
    public List<ChunkPos> sourceChunks(StructurePlacementCalculator calculator, ChunkPos center, int radius) {
        return sourceChunks(calculator, source, center, radius);
    }
    /** Bounded seeded candidates for consumers that have their own native placement grid. */
    public static List<ChunkPos> sourceChunks(StructurePlacementCalculator calculator,
            Predicate<RegistryEntry<Structure>> source, ChunkPos center, int radius) {
        return sourceChunks(calculator, source, center, -1, radius);
    }
    /** As above, omitting the square already searched through innerRadius. */
    public static List<ChunkPos> sourceChunks(StructurePlacementCalculator calculator,
            Predicate<RegistryEntry<Structure>> source, ChunkPos center, int innerRadius, int radius) {
        var chunks = new LinkedHashSet<ChunkPos>();
        for (var set : calculator.getStructureSets()) {
            if (set.value().structures().stream().noneMatch(entry -> source.test(entry.structure()))) continue;
            if (set.value().placement() instanceof CompanionPlacement companion) {
                for (var candidate : sourceChunks(calculator, companion.source,
                        new ChunkPos(center.x - companion.offsetX, center.z - companion.offsetZ), innerRadius, radius))
                    chunks.add(new ChunkPos(candidate.x + companion.offsetX, candidate.z + companion.offsetZ));
                continue;
            }
            if (!(set.value().placement() instanceof RandomSpreadStructurePlacement spread)) continue;
            int spacing = spread.getSpacing();
            for (int x = Math.floorDiv(center.x - radius, spacing); x <= Math.floorDiv(center.x + radius, spacing); x++)
                for (int z = Math.floorDiv(center.z - radius, spacing); z <= Math.floorDiv(center.z + radius, spacing); z++) {
                    if (innerRadius >= 0 && x * spacing >= center.x - innerRadius && (x + 1) * spacing - 1 <= center.x + innerRadius
                            && z * spacing >= center.z - innerRadius && (z + 1) * spacing - 1 <= center.z + innerRadius) {
                        z = Math.floorDiv(center.z + innerRadius + 1, spacing) - 1;
                        continue;
                    }
                    var candidate = spread.getStartChunk(calculator.getStructureSeed(), x * spacing, z * spacing);
                    int distance = Math.max(Math.abs(candidate.x - center.x), Math.abs(candidate.z - center.z));
                    if (distance > innerRadius && distance <= radius
                            && spread.shouldGenerate(calculator, candidate.x, candidate.z)) chunks.add(candidate);
                }
        }
        return List.copyOf(chunks);
    }
    public List<StructurePlacement> locatePlacements(StructurePlacementCalculator calculator) {
        var placements = new ArrayList<StructurePlacement>();
        for (var set : calculator.getStructureSets()) {
            if (!(set.value().placement() instanceof RandomSpreadStructurePlacement spread)
                    || set.value().structures().stream().noneMatch(entry -> source.test(entry.structure()))) continue;
            placements.add(new RandomSpreadStructurePlacement(spread.getSpacing(), spread.getSeparation(), spread.getSpreadType(), 0) {
                @Override public ChunkPos getStartChunk(long seed, int x, int z) {
                    var original = spread.getStartChunk(seed, x - offsetX, z - offsetZ);
                    return new ChunkPos(original.x + offsetX, original.z + offsetZ);
                }
            });
        }
        return placements;
    }
}
