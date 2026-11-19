package sscextras.entities.player.bodymorph;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectCategory;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionUtil;
import net.minecraft.recipe.BrewingRecipeRegistry;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import sscextras.blocks.fluids.MorphableFluid;

/** Shared timing policy; native effects own duration and existing feature clocks own earned work. */
public final class MorphTraining {
    public static final int TIME_MULTIPLIER = 5;
    public static final int MORPHABLE_MULTIPLIER = 10;
    public static final int MAX_AMPLIFIER = 2;
    public static final int CLOCK_SCALE = 10;
    public static final int POTION_DURATION = 3 * 60 * 20;
    public static final StatusEffect MORPHABLE = new StatusEffect(StatusEffectCategory.BENEFICIAL, 0xb58be8) { };
    public static final Potion POTION = new Potion("ssc_extras_morph_flexibility",
            new StatusEffectInstance(MORPHABLE, POTION_DURATION));

    private MorphTraining() { }

    /** Positive timed progression only. Recovery, explicit doses and operator assignments keep their units. */
    public static MorphRate rate(MorphRate base) {
        return new MorphRate(base.units(), base.interval() * TIME_MULTIPLIER * CLOCK_SCALE);
    }

    /** Tenths of a training tick; multiplicative buffs/debuffs never round small rates down to zero. */
    public static int clockTicks(LivingEntity entity) {
        int ticks = sscextras.entities.petrification.Petrification.stone(entity) ? 1
                : sscextras.entities.petrification.Petrification.frozen(entity) ? 5
                    : sscextras.entities.drakes.DrakeInstinct.mudTraining(entity) ? 12 : CLOCK_SCALE;
        var effect = entity.getStatusEffect(MORPHABLE);
        return effect == null ? ticks : ticks * MORPHABLE_MULTIPLIER * (1 << Math.max(0, Math.min(MAX_AMPLIFIER, effect.getAmplifier())));
    }

    /** Every native application is one dose. Keep the longer duration so an upgrade never falls back a tier. */
    public static StatusEffectInstance dose(LivingEntity entity, StatusEffectInstance incoming) {
        if (entity.getWorld().isClient || incoming.getEffectType() != MORPHABLE) return incoming;
        var current = entity.getStatusEffect(MORPHABLE);
        int amplifier = Math.max(0, incoming.getAmplifier());
        int duration = incoming.getDuration();
        if (current != null) {
            amplifier = Math.max(amplifier, current.getAmplifier() + 1);
            duration = current.isInfinite() || incoming.isInfinite() ? StatusEffectInstance.INFINITE
                    : Math.max(duration, current.getDuration());
        }
        return new StatusEffectInstance(MORPHABLE, duration, Math.min(MAX_AMPLIFIER, amplifier),
                incoming.isAmbient(), incoming.shouldShowParticles(), incoming.shouldShowIcon());
    }

    public static ItemStack potion(Item container) {
        return PotionUtil.setPotion(new ItemStack(container), POTION);
    }

    public static void register() {
        Registry.register(Registries.STATUS_EFFECT, BodyParts.id("morphable"), MORPHABLE);
        Registry.register(Registries.POTION, BodyParts.id("morph_flexibility"), POTION);
        MorphableFluid.register();
        BrewingRecipeRegistry.registerPotionRecipe(
                net.onixary.shapeShifterCurseFabric.items.RegCustomPotions.MOONDUST_POTION, Items.SLIME_BALL, POTION);
        for (var group : java.util.List.of(ItemGroups.FOOD_AND_DRINK, net.minecraft.registry.RegistryKey.of(
                net.minecraft.registry.RegistryKeys.ITEM_GROUP, BodyParts.id("main")))) {
            ItemGroupEvents.modifyEntriesEvent(group).register(entries -> {
                entries.add(potion(Items.POTION));
                entries.add(potion(Items.SPLASH_POTION));
                entries.add(potion(Items.LINGERING_POTION));
            });
        }
    }
}
