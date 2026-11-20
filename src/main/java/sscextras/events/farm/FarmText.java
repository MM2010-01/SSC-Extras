package sscextras.events.farm;

import java.util.Locale;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import sscextras.events.drakes.DrakeFeralization;
import sscextras.entities.golem.DrakeGolem;
import sscextras.entities.player.IntLevel;
import sscextras.entities.player.PlayerMind;

/** Recipient-specific farm language. Never stores a perceived name or changes an item's identity. */
public final class FarmText {
    public enum Voice { NORMAL, DUMB, DRONE }
    private FarmText() { }

    public static Voice voice(PlayerEntity player) {
        if (player.isCreative() || player.isSpectator() || FarmCommands.clarity(player)) return Voice.NORMAL;
        if (DrakeGolem.is(player) && FarmCommands.automatic(player)) return Voice.DRONE;
        return DrakeFeralization.mindRestricted(player)
                || PlayerMind.enabled(player) && PlayerMind.effectiveInt(player) == IntLevel.DUMB ? Voice.DUMB : Voice.NORMAL;
    }

    public static MutableText text(PlayerEntity player, String key, Object... args) {
        var voice = voice(player);
        if (voice == Voice.DRONE && key.startsWith("shop_")) voice = Voice.NORMAL;
        var spoken = args.clone();
        if (voice == Voice.DRONE) for (int i = 0; i < spoken.length; i++) {
            // Crop arguments remain localized. Do not resolve a client's language on the server.
            if (spoken[i] instanceof Text text && text.getContent() instanceof TranslatableTextContent translated
                    && switch (translated.getKey()) {
                        case "item.minecraft.wheat_seeds", "item.minecraft.carrot", "item.minecraft.potato" -> true;
                        default -> false;
                    }) spoken[i] = Text.translatable(translated.getKey() + ".ssc_extras_drone");
            else if (spoken[i] instanceof String value) spoken[i] = value.toUpperCase(Locale.ROOT);
        }
        return readable(Text.translatable("message.ssc-extras.farm." + key
                        + (voice == Voice.NORMAL ? "" : "." + voice.name().toLowerCase(Locale.ROOT)), spoken));
    }

    static MutableText readable(MutableText text) {
        return text.styled(style -> style.withInsertion("ssc-extras:mental_hint"));
    }

    /** Clarity releases body control. The Drone's underlying mind still recognizes its tools and supplies. */
    public static FarmItemReading itemReading(PlayerEntity player, ItemStack stack) {
        if (stack.isEmpty() || player.isCreative() || player.isSpectator()) return null;
        if (FarmCommands.droneMind(player)) return FarmItemReading.drone(player, stack);
        if (stack.isOf(Items.EMERALD) && DrakeGolem.is(player) && PlayerMind.enabled(player)
                && PlayerMind.effectiveInt(player) == IntLevel.DUMB)
            return voice(player) == Voice.DRONE ? FarmItemReading.CREDIT : FarmItemReading.GOODIES;
        return null;
    }

    public static Text itemName(PlayerEntity player, ItemStack stack) {
        var reading = itemReading(player, stack);
        return reading == null ? null : reading.nameText();
    }
}
