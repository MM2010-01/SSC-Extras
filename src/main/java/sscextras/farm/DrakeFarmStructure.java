package sscextras.farm;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Optional;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructurePiecesList;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.gen.chunk.placement.StructurePlacementCalculator;
import net.minecraft.world.gen.structure.Structure;
import net.minecraft.world.gen.structure.StructureType;

/** One inhabited farm beside a plains village; adjacent eligible villages share its site. */
public final class DrakeFarmStructure extends Structure {
    public static final Codec<DrakeFarmStructure> CODEC = createCodec(DrakeFarmStructure::new);
    public DrakeFarmStructure(Config config) { super(config); }
    private static java.util.List<StructurePiece> pieces(net.minecraft.structure.StructureTemplateManager templates, BlockPos origin) {
        var pieces = new ArrayList<StructurePiece>();
        for (int x = 0; x < DrakeFarmLayout.WIDTH; x += 16)
            for (int z = 0; z < DrakeFarmLayout.DEPTH; z += 16)
                pieces.add(new DrakeFarmPiece(templates, origin, x / 16, z / 16));
        return pieces;
    }
    public StructureStart commandStart(net.minecraft.server.world.ServerWorld world, BlockPos origin) {
        return new StructureStart(this, new ChunkPos(origin.add(96, 0, 80)), 0,
                new StructurePiecesList(pieces(world.getStructureTemplateManager(), origin)));
    }
    private StructureStart village(Context context, ChunkPos source) {
        var plains = context.dynamicRegistryManager().get(RegistryKeys.STRUCTURE).get(new Identifier("minecraft:village_plains"));
        if (plains == null) return StructureStart.DEFAULT;
        return plains.createStructureStart(context.dynamicRegistryManager(), context.chunkGenerator(), context.biomeSource(),
                context.noiseConfig(), context.structureTemplateManager(), context.seed(), source, 0, context.world(), plains.getValidBiomes()::contains);
    }
    private BlockPos site(Context context, ChunkPos source, StructureStart village) {
        if (!village.hasChildren()) return null;
        int x = (source.x + DrakeFarmPlacement.OFFSET_CHUNKS) * 16 - 96, z = source.z * 16 - 80;
        var heights = new ArrayList<Integer>();
        for (int dx = 0; dx < DrakeFarmLayout.WIDTH; dx += 16) for (int dz = 0; dz < DrakeFarmLayout.DEPTH; dz += 16) {
            int y = context.chunkGenerator().getHeight(x + dx, z + dz, Heightmap.Type.WORLD_SURFACE_WG, context.world(), context.noiseConfig());
            if (y <= context.chunkGenerator().getSeaLevel()
                    || !context.chunkGenerator().getColumnSample(x + dx, z + dz, context.world(), context.noiseConfig()).getState(y - 1).getFluidState().isEmpty()) return null;
            heights.add(y);
        }
        heights.sort(Integer::compare);
        if (heights.get(heights.size() - 1) - heights.get(0) > 12) return null;
        var origin = new BlockPos(x, heights.get(heights.size() / 2) - 3, z);
        if (origin.getY() + DrakeFarmLayout.HEIGHT >= context.world().getTopY()) return null;
        return new FarmSite(origin).bounds().intersects(village.getBoundingBox()) ? null : origin;
    }
    @Override protected Optional<StructurePosition> getStructurePosition(Context context) {
        var sets = context.dynamicRegistryManager().get(RegistryKeys.STRUCTURE_SET);
        var calculator = StructurePlacementCalculator.create(context.noiseConfig(), context.seed(), context.biomeSource(),
                sets.streamEntries().map(entry -> (net.minecraft.registry.entry.RegistryEntry<net.minecraft.structure.StructureSet>)entry));
        var placement = new DrakeFarmPlacement();
        var source = new ChunkPos(context.chunkPos().x - DrakeFarmPlacement.OFFSET_CHUNKS, context.chunkPos().z);
        if (!placement.sourceChunk(calculator, source.x, source.z)) return Optional.empty();
        var sourceVillage = village(context, source);
        var origin = site(context, source, sourceVillage);
        if (origin == null) return Optional.empty();
        var farm = new FarmSite(origin);
        for (var neighbor : placement.sourceChunks(calculator, source, DrakeFarmPlacement.SHARING_RADIUS_CHUNKS)) {
            if (neighbor.equals(source)) continue;
            var otherVillage = village(context, neighbor);
            if (!otherVillage.hasChildren()) continue;
            if (farm.bounds().intersects(otherVillage.getBoundingBox())) return Optional.empty();
            // Seeded village candidates with unsuitable terrain do not suppress a usable farm.
            if ((neighbor.x < source.x || neighbor.x == source.x && neighbor.z < source.z)
                    && site(context, neighbor, otherVillage) != null) return Optional.empty();
        }
        var position = origin.add(96, 3, 80);
        return Optional.of(new StructurePosition(position, collector -> pieces(context.structureTemplateManager(), origin).forEach(collector::addPiece)));
    }
    @Override public StructureType<?> getType() { return DrakeFarms.STRUCTURE; }
}
