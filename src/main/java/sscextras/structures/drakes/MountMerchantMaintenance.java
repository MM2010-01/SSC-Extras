package sscextras.structures.drakes;

import net.minecraft.block.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import sscextras.entities.drakes.MountMerchantEntity;
import java.util.List;

public final class MountMerchantMaintenance {
    static final BlockPos LAST_BLOCK = new BlockPos(12, 6, 10);
    private static final BlockBox LOCAL_BOUNDS = BlockBox.create(BlockPos.ORIGIN, LAST_BLOCK);
    private static final BlockPos GATE = new BlockPos(8, 1, 3);
    private static final BlockPos TIE = new BlockPos(6, 1, 7);
    private static final List<Integer> SIGN_COLUMNS = List.of(6, 10, 11);
    private static final int SIGN_Y = 1, SIGN_Z = 2;
    private MountMerchantMaintenance() { }

    public static BlockPos farCorner(BlockPos site) { return site.add(LAST_BLOCK); }
    public static BlockBox bounds(BlockPos site) { return BlockBox.create(site, farCorner(site)); }
    public static BlockPos gate(BlockPos site) { return site.add(GATE); }
    public static BlockPos tie(BlockPos site) { return site.add(TIE); }
    public static Box pen(BlockPos site) {
        return new Box(site.add(0, GATE.getY(), GATE.getZ()), site.add(LAST_BLOCK.getX() + 1, 5, LAST_BLOCK.getZ() + 1)).contract(.625, 0, .625);
    }
    public static int signCount() { return SIGN_COLUMNS.size(); }
    public static BlockPos sign(BlockPos site, int slot) { return site.add(SIGN_COLUMNS.get(slot), SIGN_Y, SIGN_Z); }
    public static BlockState signState() { return Blocks.DARK_OAK_SIGN.getDefaultState().with(SignBlock.ROTATION, 8); }

    public static BlockState expected(BlockPos site, BlockPos pos) {
        var local = pos.subtract(site);
        if (!LOCAL_BOUNDS.contains(local)) return null;
        if (local.getY() == SIGN_Y && local.getZ() == SIGN_Z && SIGN_COLUMNS.contains(local.getX())) return signState();
        return structureBlock(local);
    }

    /** Signs are installed by the merchant when it displays its offerings. */
    static BlockState structureBlock(BlockPos local) {
        int x = local.getX(), y = local.getY(), z = local.getZ();
        if (y == 0) return (x >= 1 && x <= 11 && z >= 5 && z <= 9 ? Blocks.HAY_BLOCK : Blocks.COBBLESTONE).getDefaultState();
        if (y >= 1 && y <= 4 && (x == 0 || x == 5) && (z == 0 || z == 3)) return Blocks.DARK_OAK_LOG.getDefaultState();
        if (y == 5 && x <= 5 && z <= 4) return Blocks.BROWN_WOOL.getDefaultState();
        if (y == 1 && x >= 1 && x <= 4 && z == 0) return Blocks.DARK_OAK_SLAB.getDefaultState();
        if (x == 2 && y == 4 && z == 1) return Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true);
        if (x == 11 && y == 1 && z == 9) return Blocks.WATER_CAULDRON.getDefaultState();
        boolean gateColumn = x == GATE.getX() || x == GATE.getX() + 1;
        if (y == GATE.getY() && z == GATE.getZ() && gateColumn)
            return Blocks.DARK_OAK_FENCE_GATE.getDefaultState().with(FenceGateBlock.FACING, Direction.SOUTH);
        if (local.equals(TIE) || y >= 1 && y <= 2 && (z == LAST_BLOCK.getZ() || z == GATE.getZ() && !gateColumn
                || (x == 0 || x == LAST_BLOCK.getX()) && z >= GATE.getZ())) return Blocks.DARK_OAK_FENCE.getDefaultState();
        return Blocks.AIR.getDefaultState();
    }

    public static boolean repair(ServerWorld world, MountMerchantEntity merchant, BlockPos pos) {
        if (!DrakeStableMaintenance.repair(world, pos, expected(merchant.site(), pos), merchant)) return false;
        merchant.updateSigns();
        return true;
    }
}
