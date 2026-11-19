package sscextras.blocks.trashcan;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.*;
import net.minecraft.registry.*;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.world.World;
import sscextras.entities.player.diet.DietConditioning;
import sscextras.entities.player.diet.DietFoods;

/** Registrations and intrinsic recipe values; conversion never depends on the viewer's diet. */
public final class Trashcan {
    public static final TrashcanBlock BLOCK = new TrashcanBlock(AbstractBlock.Settings.create().mapColor(MapColor.OAK_TAN)
            .strength(2.5f).sounds(BlockSoundGroup.WOOD).nonOpaque());
    public static final BlockItem ITEM = new BlockItem(BLOCK, new Item.Settings());
    public static final Item MUSH = new Item(new Item.Settings().food(mushFood()));
    public static final BlockEntityType<TrashcanEntity> ENTITY = FabricBlockEntityTypeBuilder.create(TrashcanEntity::new, BLOCK).build();
    public static final ScreenHandlerType<TrashcanScreenHandler> SCREEN = new ScreenHandlerType<>(TrashcanScreenHandler::new, FeatureFlags.VANILLA_FEATURES);
    private Trashcan() { }
    private static FoodComponent mushFood() {
        var food = new FoodComponent.Builder().hunger(4).saturationModifier(.125f);
        FoodComponents.ROTTEN_FLESH.getStatusEffects().forEach(effect ->
                food.statusEffect(new StatusEffectInstance(effect.getFirst()), effect.getSecond()));
        return food.build();
    }
    public static void register() {
        Registry.register(Registries.BLOCK, DietConditioning.id("trashcan"), BLOCK);
        Registry.register(Registries.ITEM, DietConditioning.id("trashcan"), ITEM);
        Registry.register(Registries.ITEM, DietConditioning.id("rotten_mush"), MUSH);
        Registry.register(Registries.BLOCK_ENTITY_TYPE, DietConditioning.id("trashcan"), ENTITY);
        Registry.register(Registries.SCREEN_HANDLER, DietConditioning.id("trashcan"), SCREEN);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(entries -> entries.add(ITEM));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FOOD_AND_DRINK).register(entries -> entries.add(MUSH));
    }
    public static boolean accepts(ItemStack stack) { return stack.isFood() || DietFoods.rough(stack); }
    public static Item output(ItemStack stack) { return DietFoods.meat(stack) || stack.isOf(Items.ROTTEN_FLESH) ? Items.ROTTEN_FLESH : MUSH; }
    public static int yield(World world, ItemStack stack) {
        if (output(stack) != Items.ROTTEN_FLESH || stack.isOf(Items.ROTTEN_FLESH)) return 1;
        // Normalize a raw/cooked pair to the same reference. Beef 12.8 / 6 -> 2, rabbit 6 / 6 -> 1.
        var cooked = DietFoods.cooked(world, stack);
        var food = (cooked.isEmpty() ? stack : cooked).getItem().getFoodComponent();
        return food == null ? 1 : Math.max(1, Math.round(food.getHunger() * food.getSaturationModifier() * 2 / 6));
    }
}
