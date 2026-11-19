package sscextras.blocks.fluids;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.block.*;
import net.minecraft.entity.*;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.fluid.*;
import net.minecraft.item.*;
import net.minecraft.recipe.*;
import net.minecraft.registry.*;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.StateManager;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import sscextras.items.potions.*;
import sscextras.entities.player.bodymorph.BodyParts;
import sscextras.entities.player.bodymorph.MorphTraining;

/** Water-speed, finite potion sources. Collision owns a bounded dose cadence; the native effect owns all persistence. */
public abstract class MorphableFluid extends PotionFluid {
    public static final int DOSE_INTERVAL = 100;
    private static final Family FAMILY = new Family(() -> MorphableFluid.STILL, () -> MorphableFluid.FLOWING,
            () -> MorphableFluid.BLOCK, () -> MorphableFluid.BUCKET, 4, 1, 5, SoundEvents.ITEM_BUCKET_FILL);
    public static final FlowableFluid STILL = new Still(), FLOWING = new Flowing();
    public static final Block BLOCK = new Liquid();
    public static final Item BUCKET = new BucketItem(STILL, new Item.Settings().recipeRemainder(Items.BUCKET).maxCount(1));
    public static final RecipeSerializer<PotionBucketRecipe> RECIPE = new SpecialRecipeSerializer<>((id, category) ->
            new PotionBucketRecipe(id, category, () -> MorphTraining.POTION, () -> BUCKET, () -> MorphableFluid.RECIPE));
    private static final Map<LivingEntity, Integer> NEXT_DOSE = new WeakHashMap<>();
    protected MorphableFluid() { super(FAMILY); }
    public static void register() {
        Registry.register(Registries.FLUID, BodyParts.id("morphable"), STILL);
        Registry.register(Registries.FLUID, BodyParts.id("flowing_morphable"), FLOWING);
        Registry.register(Registries.BLOCK, BodyParts.id("morphable"), BLOCK);
        Registry.register(Registries.ITEM, BodyParts.id("morphable_bucket"), BUCKET);
        Registry.register(Registries.RECIPE_SERIALIZER, BodyParts.id("morphable_bucket"), RECIPE);
        net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(entries -> entries.add(BUCKET));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> NEXT_DOSE.clear());
    }
    public static void touch(LivingEntity entity) {
        if (entity.getWorld().isClient || !entity.isAlive() || entity.isSpectator()
                || entity.age < NEXT_DOSE.getOrDefault(entity, Integer.MIN_VALUE)) return;
        NEXT_DOSE.put(entity, entity.age + DOSE_INTERVAL);
        entity.addStatusEffect(new StatusEffectInstance(MorphTraining.MORPHABLE, MorphTraining.POTION_DURATION));
    }
    public static final class Still extends MorphableFluid {
        @Override public boolean isStill(FluidState state) { return true; }
        @Override public int getLevel(FluidState state) { return 8; }
    }
    public static final class Flowing extends MorphableFluid {
        @Override protected void appendProperties(StateManager.Builder<Fluid, FluidState> builder) { super.appendProperties(builder); builder.add(LEVEL); }
        @Override public boolean isStill(FluidState state) { return false; }
        @Override public int getLevel(FluidState state) { return state.get(LEVEL); }
    }
    private static final class Liquid extends FluidBlock {
        private Liquid() { super(STILL, AbstractBlock.Settings.copy(Blocks.WATER)); }
        @Override public void onEntityCollision(BlockState state, World world, BlockPos pos, Entity entity) {
            if (entity instanceof LivingEntity living
                    && entity.getBoundingBox().minY < pos.getY() + state.getFluidState().getHeight(world, pos)) touch(living);
        }
    }
}
