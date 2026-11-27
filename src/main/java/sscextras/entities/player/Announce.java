package sscextras.entities.player;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** Private player messages. The caller chooses what happened and whether INT affects its readability. */
public final class Announce {
    private Announce() {}

    public static MutableText readable(MutableText line) {
        return line.styled(style -> style.withInsertion("ssc-extras:mental_hint"));
    }

    public static void notice(PlayerEntity player, Text line) {
        if (!player.getWorld().isClient) player.sendMessage(line, false);
    }

    public static void formChange(PlayerEntity player, Text line) {
        notice(player, line.copy().formatted(Formatting.LIGHT_PURPLE));
    }

    public static void formChangeIgnoreInt(PlayerEntity player, Text line) {
        formChange(player, readable(line.copy()));
    }

    public static void dialogue(PlayerEntity player, Text attributedLine) {
        notice(player, attributedLine.copy().formatted(Formatting.GRAY));
    }

    public static void dialogue(PlayerEntity player, Text speaker, Text words) {
        dialogue(player, Text.translatable("chat.ssc-extras.speaker", speaker, words).setStyle(words.getStyle()));
    }

    public static void status(PlayerEntity player, Text line) {
        if (!player.getWorld().isClient) player.sendMessage(line, true);
    }
}
