package sscextras;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sscextras.config.SscExtrasConfig;
import sscextras.config.SscExtrasGameRules;
import sscextras.items.loot.ConfiguredLootChance;

public final class SscExtras implements ModInitializer {
    private static final Logger log = LoggerFactory.getLogger(SscExtras.class);
    public static boolean UseTrinkets = false;
    @Override
    public void onInitialize() {
        try {
            if (FabricLoader.getInstance().isModLoaded("trinkets") && (FabricLoader.getInstance().getModContainer("trinkets").get().getMetadata().getVersion().compareTo(Version.parse("3.8.0")) < 0)) {UseTrinkets = true;}
        } catch (Exception ignored) {}
        sscextras.items.collar.AccessoryEquipment.requireBackend();
        SscExtrasConfig.load();
        SscExtrasGameRules.register();
        sscextras.entities.player.TrackedComponentSync.register();
        sscextras.entities.player.FormLifecycle.register();
        sscextras.items.inventory.EmptySlot.register();
        ConfiguredLootChance.register();
        sscextras.entities.drakes.EarthenDrake.register();
        // Explicit block interactions precede the empty-hand infused-tool fallback.
        sscextras.entities.drakes.DrakeHaySleep.register();
        sscextras.blocks.effigy.FeralEffigy.register();
        sscextras.items.collar.Collars.register();
        sscextras.items.goggles.HypnoGoggles.register();
        sscextras.items.cuffs.MetalCuffs.register();
        sscextras.items.drakes.DrakeEquipment.register();
        sscextras.structures.drakes.DrakeStable.register();
        sscextras.entities.cart.Carts.register();
        sscextras.entities.drakes.MountMerchants.register();
        sscextras.events.drakes.DrakeOutpostOwnership.register();
        sscextras.events.drakes.DrakeRitualCommands.register();
        sscextras.entities.guardian.RuneboundGuardian.register();
        sscextras.entities.golem.DrakeGolem.register();
        sscextras.structures.farm.DrakeFarms.register();
        sscextras.entities.golem.GolemStatues.register();
        sscextras.items.golem.RuneBatteryItem.register();
        sscextras.entities.player.PlayerAspects.register();
        sscextras.items.diet.ConditionerItem.register();
        sscextras.blocks.trashcan.Trashcan.register();
        sscextras.entities.player.PlayerDebug.register();
        sscextras.entities.player.bodymorph.BodyMorphs.register();
        sscextras.entities.player.bodymorph.MorphTraining.register();
        sscextras.items.potions.SizePotion.register();
        sscextras.items.trainer.QuadrupedalTrainer.register();
        sscextras.items.morph.Stretchers.register();
        sscextras.entities.player.bodymorph.MoldedDrake.register();
        sscextras.entities.kobold.KoboldMorph.register();
        sscextras.entities.kobold.KoboldEntity.register();
        sscextras.blocks.warren.HumanityTable.register();
        sscextras.items.morph.MagicBeans.register();
        sscextras.items.morph.Clawthorn.register();
        sscextras.items.morph.BodyMorphScroll.register();
        sscextras.entities.trainer.EnchantedTrainingSet.register();
        sscextras.entities.petrification.Petrification.register();
        sscextras.items.statue.StatueCrates.register();
    }

    public static float instinctPerHit() {
        return SscExtrasConfig.instinctPerHit();
    }

    public static float instinctPerPotion() {
        return SscExtrasConfig.instinctPerPotion();
    }
}
