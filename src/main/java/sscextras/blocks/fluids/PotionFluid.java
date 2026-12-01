package sscextras.blocks.fluids;

import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.block.*;
import net.minecraft.fluid.*;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import net.minecraft.world.*;
import sscextras.mixin.DispenserBlockInvoker;

/** Shared finite potion-fluid transport; each potion owns its exposure policy and native registrations. */
public abstract class PotionFluid extends FlowableFluid {
    public record Family(Supplier<Fluid> still, Supplier<Fluid> flowing, Supplier<Block> block, Supplier<Item> bucket,
                         int flowSpeed, int levelDecrease, int tickRate, SoundEvent fillSound) { }
    private final Family family;
    protected PotionFluid(Family family) { this.family = family; }

    public static void registerBucket(Identifier id, Item bucket) {
        Registry.register(Registries.ITEM, id, bucket);
        var dispenser = (DispenserBlockInvoker) Blocks.DISPENSER;
        DispenserBlock.registerBehavior(bucket, dispenser.sscExtras$getBehaviorForItem(Items.WATER_BUCKET.getDefaultStack()));
    }

    @Override public Fluid getFlowing() { return family.flowing().get(); }
    @Override public Fluid getStill() { return family.still().get(); }
    @Override public Item getBucketItem() { return family.bucket().get(); }
    @Override protected boolean isInfinite(World world) { return false; }
    @Override protected void beforeBreakingBlock(WorldAccess world, BlockPos pos, BlockState state) {
        Block.dropStacks(state, world, pos, state.hasBlockEntity() ? world.getBlockEntity(pos) : null);
    }
    @Override protected int getFlowSpeed(WorldView world) { return family.flowSpeed(); }
    @Override protected int getLevelDecreasePerBlock(WorldView world) { return family.levelDecrease(); }
    @Override public int getTickRate(WorldView world) { return family.tickRate(); }
    @Override protected float getBlastResistance() { return 100; }
    @Override public BlockState toBlockState(FluidState state) { return family.block().get().getDefaultState().with(FluidBlock.LEVEL, getBlockStateLevel(state)); }
    @Override public boolean matchesType(Fluid fluid) { return fluid == getStill() || fluid == getFlowing(); }
    @Override public boolean canBeReplacedWith(FluidState state, BlockView world, BlockPos pos, Fluid fluid, Direction direction) {
        return direction == Direction.DOWN && !matchesType(fluid);
    }
    @Override public Optional<SoundEvent> getBucketFillSound() { return Optional.of(family.fillSound()); }
}
