package sscextras.structures.drakes;

import com.mojang.serialization.Codec;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.gen.chunk.placement.StructurePlacementCalculator;
import net.minecraft.world.gen.structure.Structure;
import net.minecraft.world.gen.structure.StructureType;
import java.util.Optional;
import sscextras.events.drakes.DrakeCaptureGoal;
import sscextras.entities.drakes.MountMerchants;

public final class MountMerchantStructure extends Structure {
    public static final Codec<MountMerchantStructure> CODEC = createCodec(MountMerchantStructure::new);
    public MountMerchantStructure(Config config) { super(config); }
    public net.minecraft.structure.StructureStart commandStart(net.minecraft.server.world.ServerWorld world, BlockPos pos) {
        var stable = DrakeCaptureGoal.findStable(world, pos, MountMerchants.STABLE_RANGE);
        return new net.minecraft.structure.StructureStart(this, new ChunkPos(pos), 0,
                new net.minecraft.structure.StructurePiecesList(java.util.List.of(new MountMerchantPiece(pos, stable))));
    }
    @Override protected Optional<StructurePosition> getStructurePosition(Context context) {
        var sourceChunk = new ChunkPos(context.chunkPos().x - MountMerchantPlacement.OFFSET_CHUNKS, context.chunkPos().z);
        var sets = context.dynamicRegistryManager().get(RegistryKeys.STRUCTURE_SET);
        var calculator = StructurePlacementCalculator.create(context.noiseConfig(), context.seed(), context.biomeSource(),
                sets.streamEntries().map(entry -> (net.minecraft.registry.entry.RegistryEntry<net.minecraft.structure.StructureSet>)entry));
        for (var set : sets) {
            if (set.structures().stream().noneMatch(entry -> MountMerchantPlacement.source(entry.structure()))
                    || !set.placement().shouldGenerate(calculator, sourceChunk.x, sourceChunk.z)) continue;
            for (var entry : set.structures()) {
                if (!MountMerchantPlacement.source(entry.structure())) continue;
                var source = entry.structure().value();
                var start = source.createStructureStart(context.dynamicRegistryManager(), context.chunkGenerator(), context.biomeSource(),
                        context.noiseConfig(), context.structureTemplateManager(), context.seed(), sourceChunk, 0, context.world(), source.getValidBiomes()::contains);
                for (var piece : start.getChildren()) if (piece instanceof DrakeStablePiece stable) {
                    int x = context.chunkPos().getStartX() + 2, z = context.chunkPos().getStartZ() + 2;
                    var last = MountMerchantMaintenance.LAST_BLOCK;
                    int y = height(context, x + last.getX() / 2, z + last.getZ() / 2);
                    if (y <= context.chunkGenerator().getSeaLevel()) return Optional.empty();
                    for (int dx : new int[]{0, last.getX()}) for (int dz : new int[]{0, last.getZ()})
                        if (Math.abs(height(context, x + dx, z + dz) - y) > 3) return Optional.empty();
                    var pos = new BlockPos(x, y, z);
                    return Optional.of(new StructurePosition(pos, collector -> collector.addPiece(new MountMerchantPiece(pos, stable))));
                }
            }
        }
        return Optional.empty();
    }
    private static int height(Context context, int x, int z) {
        return context.chunkGenerator().getHeight(x, z, Heightmap.Type.WORLD_SURFACE_WG, context.world(), context.noiseConfig()) - 1;
    }
    @Override public StructureType<?> getType() { return MountMerchants.STRUCTURE; }
}
