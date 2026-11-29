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
import sscextras.entities.player.Announce;
import sscextras.entities.player.IntLevel;
import sscextras.entities.player.PlayerMind;

/** Recipient-specific farm language. Never stores a perceived name or changes an item's identity. */
public final class FarmText {
    public enum Voice { NORMAL, DUMB, DRONE }
    private static final String PREFIX = "message.ssc-extras.farm.";
    private static final Text FARMER = Text.translatable("entity.minecraft.villager.farmer");
    private static final Set<String> FORM_CHANGES = Set.of("pedestal_hold", "molds", "mud_training", "pedestal_tail_wag",
            "petrify", "drain", "extract", "carve", "activate", "release", "activated", "model_chisel", "model_switched",
            "prepare_eyes", "seal_eyes", "smooth_eyes", "eyes_sealed", "command_fitted");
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
        return Announce.readable(Text.translatable(translation, args));
    }

    /** Commands heard as Drone readouts are already localized for that mind; only actual speakers get a name. */
    public static void chat(PlayerEntity player, String key, Object... args) {
        var line = text(player, key, args);
        if (!(line.getContent() instanceof TranslatableTextContent)) return;
        boolean spoken = switch (key) {
            case "fitting_smart", "fitting_simple", "fitting_visor_blocked", "pedestal_praise", "core_rescue", "core_found" -> true;
            case "stall", "return_to_pedestal", "command_bought", "blinding_bought" -> voice(player) == Voice.NORMAL;
            case "command_warning", "plot_assignment", "cannot_afford", "market_nearby" -> voice(player) != Voice.DRONE;
            case "discipline_warning" -> voice(player) == Voice.DUMB;
            default -> false;
        };
        if (spoken) Announce.dialogue(player, FARMER, line);
        else if (key.startsWith("fitting_") || key.startsWith("stone_") || FORM_CHANGES.contains(key))
            Announce.formChange(player, line);
        else Announce.notice(player, line);
    }
    public static void say(PlayerEntity player, Text speaker, String key, Object... args) {
        var line = text(player, key, args);
        if (line.getContent() instanceof TranslatableTextContent) Announce.dialogue(player, speaker, line);
    }
    static void feedingDialogue(PlayerEntity player, String key) {
        Announce.dialogue(player, FARMER, Announce.readable(Text.translatable(PREFIX + key)));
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
        return reading == null ? null : reading.nameText(stack);
    }
}
