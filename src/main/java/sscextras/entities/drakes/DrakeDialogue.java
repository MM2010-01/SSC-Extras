package sscextras.entities.drakes;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.text.MutableText;
import net.minecraft.util.Formatting;
import sscextras.structures.drakes.DrakeStableLayout;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.events.drakes.DrakeRoaming;

public final class DrakeDialogue {
    private DrakeDialogue() { }

    public static void say(LivingEntity mount, String line) {
        if (!(mount instanceof PlayerEntity player) || player.getWorld().isClient) return;
        var claim = DrakeOutpostOwnership.claim(player);
        String name = claim == null ? MountMerchantForms.name(player) : claim.name;
        String variant = sscextras.entities.player.bodymorph.MoldedDrake.active(player) ? switch (line) {
            case "stable_rules", "mount_guard", "mount_roam", "mount_battle", "mount_recall", "stable_arrived" -> "morph_" + line;
            default -> line;
        } : line;
        String key = "message.ssc-extras.drake.pillager." + variant;
        var text = line.equals("stable_rules") ? Text.translatable(key, name,
                claim == null ? DrakeRoaming.RANGE : DrakeStableLayout.roamRange(claim.stable)) : Text.translatable(key, name);
        chat(player, text);
    }

    /** Deliver attributed, localized speech to the recipient's normal chat, including farm perception styles. */
    public static void chat(PlayerEntity listener, MutableText line) {
        if (!listener.getWorld().isClient) listener.sendMessage(line.formatted(Formatting.GRAY), false);
    }

    public static boolean escaping(PlayerEntity player) {
        var claim = DrakeOutpostOwnership.claim(player);
        return claim != null && claim.tryingToEscape;
    }
}
