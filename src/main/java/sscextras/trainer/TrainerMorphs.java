package sscextras.trainer;

import java.util.Set;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import sscextras.bodymorph.*;

/** Quad's anatomy adapter. QUAD gait still belongs to TrainerState; every actual shape lives in BodyMorphState. */
public final class TrainerMorphs {
    public static final Identifier SHAPE = BodyParts.id("quadrupedal_limbs");
    public static final AbstractMoldItem.Location HANDS = new AbstractMoldItem.Location("hand", "glove", "hands", "hands");
    public static final AbstractMoldItem.Location FEET = new AbstractMoldItem.Location("feet", "shoes", "feet", "feet");
    public static final AbstractMoldItem.Location NECK = new AbstractMoldItem.Location("chest", "necklace", "necklace", "necklace");
    private TrainerMorphs() { }
    public static void register() {
        BodyMorphs.registerShape(new MorphShape(SHAPE,
                Set.of(BodyParts.LEFT_ARM, BodyParts.RIGHT_ARM, BodyParts.LEFT_LEG, BodyParts.RIGHT_LEG),
                player -> !QuadrupedalTrainer.nativeDigitigrade(player)
                        && QuadrupedalTrainer.fit(player) != QuadrupedalTrainer.Fit.FRAME
                        && QuadrupedalTrainer.fit(player) != QuadrupedalTrainer.Fit.EXOTIC,
                MorphRate.NONE, player -> player.getWorld().getGameRules().getBoolean(sscextras.SscExtrasGameRules.RESPAWN_RESET_QUAD)));
        BodyMorphs.registerMold(QuadrupedalTrainer.MOLD);
        BodyAnatomy.register(BodyParts.id("trained_limbs"), player -> {
            var result = new java.util.LinkedHashMap<Identifier, BodyAnatomy.NativePart>();
            for (int i = 0; i < 4; i++) {
                var limb = i < 2 ? BodyParts.ARMS.get(i) : BodyParts.LEGS.get(i - 2);
                if (!BodyMorphs.visible(player, limb, SHAPE)) continue;
                var paw = BodyParts.PAWS.get(i); float progress = BodyMorphs.progress(player, limb, SHAPE);
                result.put(paw, new BodyAnatomy.NativePart(SHAPE, progress, 1, new BodyPart.Attachment("ssc_trainer_paw")));
                result.put(BodyParts.pads(paw), new BodyAnatomy.NativePart(SHAPE, progress, progress, new BodyPart.Attachment("ssc_trainer_pad")));
                for (int digit = 0; digit < 3; digit++) result.put(BodyParts.digit(paw, digit),
                        new BodyAnatomy.NativePart(SHAPE, progress, 1, new BodyPart.Attachment("ssc_trainer_toe" + digit)));
            }
            return result;
        });
    }
    public static int units(PlayerEntity player, boolean arms) {
        var parts = arms ? BodyParts.ARMS : BodyParts.LEGS;
        return (BodyMorphState.get(player).progress(parts.get(0), SHAPE)
                + BodyMorphState.get(player).progress(parts.get(1), SHAPE)) / 2;
    }
    public static int tracked(PlayerEntity player, boolean arms) {
        int value = units(player, arms);
        return value == BodyMorphState.MAX_PROGRESS ? 1200 : Math.min(1199, (value + 19) / 20);
    }
    public static void set(PlayerEntity player, int hands, int feet) {
        QuadrupedalTrainer.MOLD.morph(player, HANDS, hands, true);
        QuadrupedalTrainer.MOLD.morph(player, FEET, feet, true);
    }

    /** Worn foot molds, visible foot claws, or the exact unmolded hind-limb threshold require open footwear. */
    public static boolean rejectsBoots(PlayerEntity player, net.minecraft.item.ItemStack stack) {
        if(stack.isEmpty()||sscextras.player.MentalRequirements.morphscaleArmor(stack))return false;
        return bootRestriction(player)!=null;
    }
    private static String bootRestriction(PlayerEntity player) {
        if((QuadrupedalTrainer.equipment(player)&QuadrupedalTrainer.FEET)!=0)return "message.ssc-extras.trainer.mold_boots";
        if(Claws.hasFootAdditions(player))return "message.ssc-extras.clawthorn.boots";
        return BodyParts.LEGS.stream().anyMatch(part->BodyMorphs.visible(player,part,SHAPE)
                &&BodyMorphState.get(player).progress(part,SHAPE)>BodyMorphState.MAX_PROGRESS/2)
                ?"message.ssc-extras.trainer.boots":null;
    }
    /** Reuse the trainer's authoritative refresh; native inventory routing preserves the complete stack/NBT. */
    public static void refreshBoots(net.minecraft.server.network.ServerPlayerEntity player) {
        if(!player.isAlive()||player.isSpectator())return;
        var boots=player.getEquippedStack(net.minecraft.entity.EquipmentSlot.FEET);
        if(!rejectsBoots(player,boots))return;
        player.equipStack(net.minecraft.entity.EquipmentSlot.FEET,net.minecraft.item.ItemStack.EMPTY);
        player.getInventory().offerOrDrop(boots);
        player.currentScreenHandler.sendContentUpdates();
        player.sendMessage(net.minecraft.text.Text.translatable(bootRestriction(player)),false);
    }
}
