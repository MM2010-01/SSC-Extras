package sscextras;

import net.fabricmc.api.ModInitializer;

public final class SscExtras implements ModInitializer {
    @Override
    public void onInitialize() {
        sscextras.collar.AccessoryEquipment.requireBackend();
        SscExtrasConfig.load();
        SscExtrasGameRules.register();
        sscextras.player.TrackedComponentSync.register();
        sscextras.player.FormLifecycle.register();
        sscextras.player.EmptySlot.register();
        ConfiguredLootChance.register();
        sscextras.drake.EarthenDrake.register();
        // Explicit block interactions precede the empty-hand infused-tool fallback.
        sscextras.drake.DrakeHaySleep.register();
        sscextras.effigy.FeralEffigy.register();
        sscextras.collar.Collars.register();
        sscextras.goggles.HypnoGoggles.register();
        sscextras.cuffs.MetalCuffs.register();
        sscextras.drake.DrakeEquipment.register();
        sscextras.drake.DrakeStable.register();
        sscextras.cart.Carts.register();
        sscextras.drake.MountMerchants.register();
        sscextras.drake.DrakeOutpostOwnership.register();
        sscextras.drake.DrakeRitualCommands.register();
        sscextras.guardian.RuneboundGuardian.register();
        sscextras.golem.DrakeGolem.register();
        sscextras.farm.DrakeFarms.register();
        sscextras.golem.GolemStatues.register();
        sscextras.golem.RuneBatteryItem.register();
        sscextras.player.PlayerAspects.register();
        sscextras.diet.ConditionerItem.register();
        sscextras.diet.Trashcan.register();
        sscextras.player.PlayerDebug.register();
        sscextras.bodymorph.BodyMorphs.register();
        sscextras.bodymorph.MorphTraining.register();
        sscextras.trainer.QuadrupedalTrainer.register();
        sscextras.bodymorph.Stretchers.register();
        sscextras.bodymorph.MoldedDrake.register();
        sscextras.bodymorph.MagicBeans.register();
        sscextras.bodymorph.Clawthorn.register();
        sscextras.bodymorph.BodyMorphScroll.register();
        sscextras.trainer.EnchantedTrainingSet.register();
        sscextras.petrification.Petrification.register();
        sscextras.statue.StatueCrates.register();
    }

    public static float instinctPerHit() {
        return SscExtrasConfig.instinctPerHit();
    }

    public static float instinctPerPotion() {
        return SscExtrasConfig.instinctPerPotion();
    }
}
