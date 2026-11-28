package sscextras.structures.drakes;

import net.minecraft.block.Blocks;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.structure.StructureContext;
import net.minecraft.structure.StructurePiece;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import sscextras.entities.drakes.MountMarket;
import sscextras.entities.drakes.MountMerchants;

public final class MountMerchantPiece extends StructurePiece {
    private DrakeStablePiece stable;
    private boolean spawned;
    public MountMerchantPiece(BlockPos pos, DrakeStablePiece stable) {
        super(MountMerchants.PIECE, 0, MountMerchantMaintenance.bounds(pos));
        this.stable = stable; setOrientation(Direction.SOUTH);
    }
    public MountMerchantPiece(NbtCompound tag) {
        super(MountMerchants.PIECE, tag);
        stable = MountMarket.readStable(tag.getCompound("Destination")); spawned = tag.getBoolean("MerchantSpawned");
    }
    @Override protected void writeNbt(StructureContext context, NbtCompound tag) {
        tag.put("Destination", MountMarket.writeStable(stable)); tag.putBoolean("MerchantSpawned", spawned);
    }
    @Override public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator,
            Random random, BlockBox chunkBox, ChunkPos chunk, BlockPos pivot) {
        for (var local : BlockPos.iterate(BlockPos.ORIGIN, MountMerchantMaintenance.LAST_BLOCK)) {
            int x = local.getX(), y = local.getY(), z = local.getZ();
            if (y == 0) fillDownwards(world, Blocks.COBBLESTONE.getDefaultState(), x, -1, z, chunkBox);
            var state = MountMerchantMaintenance.structureBlock(local);
            addBlock(world, state.isAir() ? AIR : state, x, y, z, chunkBox);
        }
        BlockPos pos = new BlockPos(boundingBox.getMinX() + 3, boundingBox.getMinY() + 1, boundingBox.getMinZ() + 2);
        if (!spawned && chunkBox.contains(pos)) {
            var merchant = MountMerchants.MERCHANT.create(world.toServerWorld());
            if (merchant != null) {
                merchant.refreshPositionAndAngles(pos, 180, 0);
                merchant.setSite(new BlockPos(boundingBox.getMinX(), boundingBox.getMinY(), boundingBox.getMinZ()), stable);
                spawned = world.spawnEntity(merchant);
            }
        }
    }
}
