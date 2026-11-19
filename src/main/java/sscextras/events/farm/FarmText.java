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
        return Text.translatable("message.ssc-extras.farm." + key
                        + (voice == Voice.NORMAL ? "" : "." + voice.name().toLowerCase(Locale.ROOT)), spoken)
                .styled(style -> style.withInsertion("ssc-extras:mental_hint"));
    }

    /** Null leaves the native item-name policy in charge, including other forms and higher INT. */
    public static Text itemName(PlayerEntity player, ItemStack stack) {
        if (!stack.isOf(Items.EMERALD) || !DrakeGolem.is(player) || player.isCreative() || player.isSpectator()) return null;
        boolean low = DrakeFeralization.mindRestricted(player)
                || PlayerMind.enabled(player) && PlayerMind.effectiveInt(player) == IntLevel.DUMB;
        if (!low) return null;
        return Text.translatable("item.ssc-extras.farm_goodies" + (voice(player) == Voice.DRONE ? ".drone" : ""))
                .styled(style -> style.withInsertion("ssc-extras:mental_hint"));
    }
}
