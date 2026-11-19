package sscextras.items.morph;

import java.util.Set;
import java.util.List;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import sscextras.items.collar.AccessoryEquipment;
import sscextras.entities.player.PlayerMind;
import sscextras.entities.player.bodymorph.BodyMorphState;
import sscextras.entities.player.bodymorph.BodyMorphs;
import sscextras.entities.player.bodymorph.BodyParts;
import sscextras.entities.player.bodymorph.MoldedDrake;
import sscextras.entities.player.bodymorph.MorphArmor;
import sscextras.entities.player.bodymorph.MorphProgression;
import sscextras.entities.player.bodymorph.MorphRate;
import sscextras.entities.player.bodymorph.MorphShape;
import sscextras.entities.player.bodymorph.MorphTraining;

public final class Stretchers {
    public static final Identifier SNOUT_SHAPE = BodyParts.id("draconic_snout"), TAIL_SHAPE = BodyParts.id("draconic_tail");
    public static final Identifier NECK_SHAPE = BodyParts.id("draconic_neck");
    public static final SnoutStretcherItem SNOUT = new SnoutStretcherItem();
    public static final SpineStretcherItem SPINE = new SpineStretcherItem();
    public static final NeckStretcherItem NECK = new NeckStretcherItem();
    private Stretchers() { }
    private static boolean trainingPaws(PlayerEntity player) {
        return sscextras.entities.player.training.TrainerState.get(player).quad() > 0
                || (sscextras.items.trainer.QuadrupedalTrainer.equipment(player)
                    & (sscextras.items.trainer.QuadrupedalTrainer.HANDS | sscextras.items.trainer.QuadrupedalTrainer.FEET)) != 0;
    }
    public static MorphRate trainingRate(PlayerEntity player) {
        return trainingPaws(player) ? sscextras.items.trainer.QuadrupedalTrainer.MOLD.rate(player, 0) : new MorphRate(20,20);
    }
    public static int clockTicks(PlayerEntity player) {
        int ticks = MorphTraining.clockTicks(player);
        if (!trainingPaws(player)) return ticks;
        var base = trainingRate(player);
        var activity = sscextras.items.trainer.QuadrupedalTrainer.trainingRate(player);
        // Normalize the existing paw rate to one clock; movement changes retain unfinished work.
        return ticks * activity.units() * base.interval() / (activity.interval() * base.units());
    }
    public static boolean originalBody(PlayerEntity player) {
        var form = FormUtils.getPlayerForm(player);
        return form == RegPlayerForms.ORIGINAL_BEFORE_ENABLE || form == RegPlayerForms.ORIGINAL_SHIFTER
                || MoldedDrake.active(player);
    }
    public static boolean matureMuzzle(PlayerEntity player) {
        return BodyMorphState.get(player).progress(BodyParts.FACE, SNOUT_SHAPE) == BodyMorphState.MAX_PROGRESS;
    }
    /** The two braces may develop together; a completed muzzle no longer needs its brace. */
    public static boolean neckPrerequisite(PlayerEntity player) {
        return matureMuzzle(player) || !SNOUT.equipped(player).isEmpty();
    }
    private static String pantsRestriction(PlayerEntity player) {
        return BodyMorphs.visible(player, BodyParts.TAIL, TAIL_SHAPE)
                && BodyMorphState.get(player).progress(BodyParts.TAIL, TAIL_SHAPE) >= BodyMorphState.MAX_PROGRESS / 20
                ? "message.ssc-extras.body_morph.tail.pants" : null;
    }
    public static boolean rejectsPants(PlayerEntity player, net.minecraft.item.ItemStack stack) {
        return MorphArmor.rejects(stack, pantsRestriction(player));
    }
    /** Enforce the inclusive 5% tail threshold after the existing server anatomy update. */
    public static void refreshPants(net.minecraft.server.network.ServerPlayerEntity player) {
        MorphArmor.returnRejected(player, net.minecraft.entity.EquipmentSlot.LEGS, pantsRestriction(player));
    }
    public static void register() {
        var recovery = new MorphRate(20, 20);
        BodyMorphs.registerShape(new MorphShape(SNOUT_SHAPE, Set.of(BodyParts.FACE), Stretchers::originalBody, recovery, player -> false,
                MorphRate.NONE, progression("muzzle", 10000)));
        BodyMorphs.registerShape(new MorphShape(TAIL_SHAPE, Set.of(BodyParts.TAIL), Stretchers::originalBody, recovery, player -> false,
                MorphRate.NONE, progression("tail", 2500)));
        BodyMorphs.registerShape(new MorphShape(NECK_SHAPE, Set.of(BodyParts.NECK), Stretchers::originalBody, recovery, player -> false,
                MorphRate.NONE, progression("neck", 0), Stretchers::neckPrerequisite));
        Registry.register(Registries.ITEM, BodyParts.id("snout_stretcher"), SNOUT);
        Registry.register(Registries.ITEM, BodyParts.id("spine_stretcher"), SPINE);
        Registry.register(Registries.ITEM, BodyParts.id("draconic_neck_stretcher"), NECK);
        AccessoryEquipment.register(SNOUT);
        AccessoryEquipment.register(SPINE);
        AccessoryEquipment.register(NECK);
        sscextras.items.trainer.QuadrupedalTrainer.registerNeckSupport(NECK);
        BodyMorphs.registerMold(SNOUT); BodyMorphs.registerMold(SPINE);
        BodyMorphs.registerMold(NECK);
    }
    private static MorphProgression progression(String name, int fullLossHundredths) {
        String key = "message.ssc-extras.body_morph." + name + ".";
        // Preserve the original first/half/complete save bits; the two new hints use new bits.
        return new MorphProgression(List.of(
                new MorphProgression.Milestone(1200, 0, key + "5", false),
                new MorphProgression.Milestone(6000, 3, key + "25", false),
                new MorphProgression.Milestone(12000, 1, key + "50", false),
                new MorphProgression.Milestone(18000, 4, key + "75", false),
                new MorphProgression.Milestone(24000, 2, key + "100", false)), (player, part, before, after) -> {
                    // Cumulative hundredths telescope exactly, independent of step size or save/reload.
                    int loss = after * fullLossHundredths / BodyMorphState.MAX_PROGRESS
                            - before * fullLossHundredths / BodyMorphState.MAX_PROGRESS;
                    if (loss > 0) PlayerMind.losePoints(player, loss / 100d);
                });
    }
}
