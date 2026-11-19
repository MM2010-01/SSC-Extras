package sscextras.items.potions;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.InstantStatusEffect;
import net.minecraft.entity.effect.StatusEffectCategory;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionUtil;
import net.minecraft.recipe.BrewingRecipeRegistry;
import net.minecraft.registry.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import sscextras.entities.player.bodymorph.MorphTraining;
import virtuoel.pehkui.api.*;

/** One bottle starts a native Pehkui transition on a scale owned only by these potions. */
public enum SizePotion {
    ENLARGING("enlarging", 1.1f, 0xe99b41),
    SHRINKING("shrinking", .9f, 0x41bbc4);

    private static final Identifier SIZE_ID = new Identifier("ssc-extras", "potion_size");
    private static ScaleType size;
    private final Identifier id;
    private final InstantStatusEffect effect;
    private final Potion potion;

    SizePotion(String name, float factor, int color) {
        id = new Identifier("ssc-extras", name);
        effect = new InstantStatusEffect(StatusEffectCategory.NEUTRAL, color) {
            @Override public void applyUpdateEffect(LivingEntity entity, int amplifier) {
                if (!(entity instanceof ServerPlayerEntity player)) return;
                var data = size.getScaleData(player);
                float target = data.getTargetScale() * factor;
                // A second dose during a transition starts at the visible size and retains both doses.
                data.setScale(data.getBaseScale());
                data.setTargetScale(target);
            }
        };
        potion = new Potion("ssc_extras_" + name, new StatusEffectInstance(effect, 1));
    }

    public static void register() {
        var multiplier = ScaleRegistries.register(ScaleRegistries.SCALE_MODIFIERS, SIZE_ID,
                new TypedScaleModifier(() -> size));
        size = ScaleRegistries.register(ScaleRegistries.SCALE_TYPES, SIZE_ID, ScaleType.Builder.create()
                .defaultTickDelay(20).defaultPersistence(true).addDependentModifier(multiplier).build());
        ScaleTypes.WIDTH.getDefaultBaseValueModifiers().add(multiplier);
        ScaleTypes.HEIGHT.getDefaultBaseValueModifiers().add(multiplier);
        for (var dose : values()) {
            Registry.register(Registries.STATUS_EFFECT, dose.id, dose.effect);
            Registry.register(Registries.POTION, dose.id, dose.potion);
        }
        BrewingRecipeRegistry.registerPotionRecipe(MorphTraining.POTION, Items.RED_MUSHROOM, ENLARGING.potion);
        BrewingRecipeRegistry.registerPotionRecipe(ENLARGING.potion, Items.FERMENTED_SPIDER_EYE, SHRINKING.potion);
        ItemGroupEvents.modifyEntriesEvent(RegistryKey.of(RegistryKeys.ITEM_GROUP, new Identifier("ssc-extras", "main")))
                .register(entries -> { for (var dose : values()) entries.add(dose.bottle()); });
    }

    public ItemStack bottle() { return PotionUtil.setPotion(new ItemStack(Items.POTION), potion); }
    public int color() { return effect.getColor(); }

    public static boolean changing(PlayerEntity player) {
        var data = size.getScaleData(player);
        return data.getBaseScale() != data.getTargetScale();
    }

    /** Compare standing-pose height so sneaking or swimming cannot trigger extra servings. */
    public static SizePotion towardHeight(PlayerEntity player, float height) {
        float actual = player.getDimensions(EntityPose.STANDING).height;
        if (actual <= height * .9f) return ENLARGING;
        if (actual >= height * 1.1f) return SHRINKING;
        return null;
    }

    public static void reset(PlayerEntity player) {
        if (!(player instanceof ServerPlayerEntity)) return;
        var data = size.getScaleData(player);
        if (data.getBaseScale() != 1 || data.getTargetScale() != 1) data.resetScale();
    }
}
