package sscextras.events.farm;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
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
    private static final String PREFIX = "message.ssc-extras.farm.";
    private static final Set<String> LINES = loadLines();
    private FarmText() { }

    /** A voice only receives lines written for it. The packaged catalog is also available on dedicated servers. */
    private static Set<String> loadLines() {
        try (var reader = new InputStreamReader(Objects.requireNonNull(FarmText.class.getResourceAsStream(
                "/assets/ssc-extras/lang/en_us.json")), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject().keySet().stream()
                    .filter(key -> key.startsWith(PREFIX)).collect(Collectors.toUnmodifiableSet());
        } catch (IOException error) { throw new UncheckedIOException(error); }
    }

    public static Voice voice(PlayerEntity player) {
        if (player.isCreative() || player.isSpectator() || FarmCommands.clarity(player)) return Voice.NORMAL;
        if (DrakeGolem.is(player) && FarmCommands.automatic(player)) return Voice.DRONE;
        return DrakeFeralization.mindRestricted(player)
                || PlayerMind.enabled(player) && PlayerMind.effectiveInt(player) == IntLevel.DUMB ? Voice.DUMB : Voice.NORMAL;
    }

    public static MutableText text(PlayerEntity player, String key, Object... args) {
        var voice = voice(player);
        if (voice == Voice.DRONE && key.startsWith("shop_")) voice = Voice.NORMAL;
        String translation = PREFIX + key + (voice == Voice.NORMAL ? "" : "." + voice.name().toLowerCase(Locale.ROOT));
        if (!LINES.contains(translation)) return Text.empty();
        if (voice == Voice.DRONE) {
            args = args.clone();
            for (int i = 0; i < args.length; i++)
                if (args[i] instanceof String value) args[i] = value.toUpperCase(Locale.ROOT);
        }
        return readable(Text.translatable(translation, args));
    }

    static MutableText readable(MutableText text) {
        return text.styled(style -> style.withInsertion("ssc-extras:mental_hint"));
    }

    /** Commands heard as Drone readouts are already localized for that mind; only actual speakers get a name. */
    public static void chat(PlayerEntity player, String key, Object... args) {
        var line = text(player, key, args);
        if (!(line.getContent() instanceof TranslatableTextContent)) return;
        boolean spoken = switch (key) {
            case "fitting_smart", "fitting_simple", "fitting_visor_blocked", "fitting_potion",
                    "stall", "command_warning", "report_to_cart", "plot_assignment",
                    "return_with_harvest", "return_to_pedestal", "purpose", "already_requested",
                    "cannot_afford", "market_nearby", "command_bought", "blinding_bought", "freedom" -> voice(player) != Voice.DRONE;
            case "discipline_warning" -> voice(player) == Voice.DUMB;
            default -> false;
        };
        if (spoken) sendSpoken(player, Text.translatable("entity.minecraft.villager.farmer"), line);
        else player.sendMessage(line, false);
    }
    public static void say(PlayerEntity player, Text speaker, String key, Object... args) {
        var line = text(player, key, args);
        if (line.getContent() instanceof TranslatableTextContent) sendSpoken(player, speaker, line);
    }
    private static void sendSpoken(PlayerEntity player, Text speaker, Text line) {
        sscextras.entities.drakes.DrakeDialogue.chat(player,
                readable(Text.translatable("chat.ssc-extras.speaker", speaker, line)));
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
