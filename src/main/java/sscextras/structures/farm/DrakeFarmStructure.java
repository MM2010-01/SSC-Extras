package sscextras.structures.farm;

import com.mojang.serialization.Codec;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructurePiecesList;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.gen.chunk.placement.StructurePlacementCalculator;
import net.minecraft.world.gen.structure.Structure;
import net.minecraft.world.gen.structure.StructureType;
import sscextras.structures.CompanionPlacement;

/** One inhabited farm on suitable land near the midpoint of neighboring villages. */
public final class DrakeFarmStructure extends Structure {
    public static final Codec<DrakeFarmStructure> CODEC = createCodec(DrakeFarmStructure::new);
    private record VillageKey(net.minecraft.world.gen.noise.NoiseConfig noise,
            net.minecraft.world.gen.chunk.ChunkGenerator generator, long seed, long chunk) { }
    private final Cache<VillageKey, Optional<Village>> villagePositions = CacheBuilder.newBuilder().maximumSize(4096).build();
    private final Cache<VillageKey, List<BlockBox>> structureBounds = CacheBuilder.newBuilder().maximumSize(1024).build();
    public DrakeFarmStructure(Config config) { super(config); }
    public void clearPlacementCaches() { villagePositions.invalidateAll(); structureBounds.invalidateAll(); }
    private static java.util.List<StructurePiece> pieces(net.minecraft.structure.StructureTemplateManager templates, BlockPos origin) {
        var pieces = new ArrayList<StructurePiece>();
        for (int x = 0; x < DrakeFarmLayout.WIDTH; x += 16)
            for (int z = 0; z < DrakeFarmLayout.DEPTH; z += 16)
                pieces.add(new DrakeFarmPiece(templates, origin, x / 16, z / 16));
        return pieces;
    }
    public StructureStart commandStart(net.minecraft.server.world.ServerWorld world, BlockPos origin) {
        return new StructureStart(this, new ChunkPos(origin.add(DrakeFarmLayout.WIDTH / 2, 0, DrakeFarmLayout.DEPTH / 2)), 0,
                new StructurePiecesList(pieces(world.getStructureTemplateManager(), origin)));
    }
    private static boolean village(RegistryEntry<Structure> entry) {
        return entry.getKey().map(key -> key.getValue().getNamespace().equals("minecraft")
                && key.getValue().getPath().startsWith("village_")).orElse(false);
    }
    record Village(Structure structure, ChunkPos chunk, BlockPos center) { }
    /** Native biome-valid jigsaw positions; defer expanding entire villages until a farm qualifies. */
    List<Village> villages(Context context) {
        var sets = context.dynamicRegistryManager().get(RegistryKeys.STRUCTURE_SET);
        var calculator = StructurePlacementCalculator.create(context.noiseConfig(), context.seed(), context.biomeSource(),
                sets.streamEntries().map(entry -> (RegistryEntry<net.minecraft.structure.StructureSet>)entry));
        var starts = new ArrayList<Village>();
        for (var candidate : CompanionPlacement.sourceChunks(calculator, DrakeFarmStructure::village,
                context.chunkPos(), DrakeFarmPlacement.VILLAGE_RADIUS_CHUNKS)) {
            var key = new VillageKey(context.noiseConfig(), context.chunkGenerator(), context.seed(), candidate.toLong());
            villagePositions.asMap().computeIfAbsent(key, ignored -> village(context, calculator, candidate)).ifPresent(starts::add);
        }
        return starts;
    }
    private static Optional<Village> village(Context context, StructurePlacementCalculator calculator, ChunkPos candidate) {
        for (var set : calculator.getStructureSets()) {
            if (set.value().structures().stream().noneMatch(entry -> village(entry.structure()))
                    || !set.value().placement().shouldGenerate(calculator, candidate.x, candidate.z)) continue;
            for (var entry : set.value().structures()) {
                if (!village(entry.structure())) continue;
                var structure = entry.structure().value();
                var position = structure.getValidStructurePosition(new Context(context.dynamicRegistryManager(), context.chunkGenerator(), context.biomeSource(),
                        context.noiseConfig(), context.structureTemplateManager(), context.seed(), candidate, context.world(), structure.getValidBiomes()::contains));
                if (position.isPresent()) return Optional.of(new Village(structure, candidate, position.get().position()));
            }
        }
        return Optional.empty();
    }
    static boolean nearMidpoint(BlockPos center, List<Village> villages) {
        var nearest = villages.stream().map(Village::center)
                .filter(pos -> horizontalDistanceSquared(center, pos) <= Math.pow(DrakeFarmPlacement.VILLAGE_RADIUS_CHUNKS * 16, 2))
                .sorted(Comparator.comparingDouble(pos -> horizontalDistanceSquared(center, pos))).limit(4).toList();
        long x = 0, z = 0;
        for (int i = 0; i < nearest.size(); i++) {
            x += nearest.get(i).getX(); z += nearest.get(i).getZ();
            int count = i + 1;
            if (count < 2) continue;
            double dx = (double)x / count - center.getX(), dz = (double)z / count - center.getZ();
            if (dx * dx + dz * dz <= DrakeFarmPlacement.MIDPOINT_TOLERANCE * DrakeFarmPlacement.MIDPOINT_TOLERANCE) return true;
        }
        return false;
    }
    private static double horizontalDistanceSquared(BlockPos a, BlockPos b) {
        return Math.pow((double)a.getX() - b.getX(), 2) + Math.pow((double)a.getZ() - b.getZ(), 2);
    }
    private static boolean surfaceStructure(RegistryEntry<Structure> entry) {
        return !(entry.value() instanceof DrakeFarmStructure)
                && entry.value().getFeatureGenerationStep() == net.minecraft.world.gen.GenerationStep.Feature.SURFACE_STRUCTURES;
    }
    /** Conservative native bounds, including merchant companions; no chunk loading or recursive farm prediction. */
    List<BlockBox> obstructions(Context context) {
        var sets = context.dynamicRegistryManager().get(RegistryKeys.STRUCTURE_SET);
        var calculator = StructurePlacementCalculator.create(context.noiseConfig(), context.seed(), context.biomeSource(),
                sets.streamEntries().map(entry -> (RegistryEntry<net.minecraft.structure.StructureSet>)entry));
        var result = new ArrayList<BlockBox>();
        for (var candidate : CompanionPlacement.sourceChunks(calculator, DrakeFarmStructure::surfaceStructure, context.chunkPos(), 24)) {
            var key = new VillageKey(context.noiseConfig(), context.chunkGenerator(), context.seed(), candidate.toLong());
            result.addAll(structureBounds.asMap().computeIfAbsent(key, ignored -> {
                var boxes = new ArrayList<BlockBox>();
                for (var set : calculator.getStructureSets()) {
                    if (set.value().structures().stream().noneMatch(entry -> surfaceStructure(entry.structure()))
                            || !set.value().placement().shouldGenerate(calculator, candidate.x, candidate.z)) continue;
                    for (var entry : set.value().structures()) {
                        if (!surfaceStructure(entry.structure())) continue;
                        var structure = entry.structure().value();
                        var start = structure.createStructureStart(context.dynamicRegistryManager(), context.chunkGenerator(), context.biomeSource(),
                                context.noiseConfig(), context.structureTemplateManager(), context.seed(), candidate, 0, context.world(), structure.getValidBiomes()::contains);
                        if (start.hasChildren()) boxes.add(start.getBoundingBox());
                    }
                }
                return List.copyOf(boxes);
            }));
        }
        return result;
    }
    @Override protected Optional<StructurePosition> getStructurePosition(Context context) {
        // Keep tiles chunk-aligned and the entire farm inside the native eight-chunk reference radius.
        int x = context.chunkPos().getStartX() + DrakeFarmLayout.WIDTH / 2 % 16;
        int z = context.chunkPos().getStartZ() + DrakeFarmLayout.DEPTH / 2 % 16;
        int y = context.chunkGenerator().getHeight(x, z, Heightmap.Type.WORLD_SURFACE_WG, context.world(), context.noiseConfig());
        if (FarmSiteSelection.centers(context.chunkPos()).stream().noneMatch(pos -> context.biomeSource().getBiome(
                pos.getX() >> 2, y >> 2, pos.getZ() >> 2, context.noiseConfig().getMultiNoiseSampler()).isIn(FarmSiteSelection.BIOMES))) return Optional.empty();
        var villages = villages(context);
        var origin = new FarmSiteSelection(context).choose(center -> nearMidpoint(center, villages), () -> obstructions(context));
        if (origin == null) return Optional.empty();
        var position = origin.add(DrakeFarmLayout.WIDTH / 2, 3, DrakeFarmLayout.DEPTH / 2);
        return Optional.of(new StructurePosition(position, collector -> pieces(context.structureTemplateManager(), origin).forEach(collector::addPiece)));
    }
    @Override public StructureType<?> getType() { return DrakeFarms.STRUCTURE; }
}
