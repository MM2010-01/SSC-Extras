package sscextras.entities.player.bodymorph;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;

/** Explicit, source-authored form bindings. These describe existing anatomy without storing a second copy. */
public final class NativeBodyParts {
    private static final Map<Identifier, Map<Identifier, BodyPart.Attachment>> FORMS = new LinkedHashMap<>();
    private NativeBodyParts() { }
    public static void registerForm(Identifier form, Map<Identifier, BodyPart.Attachment> parts) {
        if (parts.keySet().stream().anyMatch(part -> BodyParts.get(part) == null)) throw new IllegalArgumentException("Unregistered anatomy site");
        if (FORMS.putIfAbsent(form, Map.copyOf(parts)) != null) throw new IllegalArgumentException("Duplicate native anatomy: " + form);
    }
    public static void register() {
        try (var stream = NativeBodyParts.class.getResourceAsStream("/data/ssc-extras/body_parts/forms.json")) {
            if (stream == null) throw new IllegalStateException("Missing body-part bindings");
            var data = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            for (var form : data.entrySet()) {
                var parts = new LinkedHashMap<Identifier, BodyPart.Attachment>();
                for (var entry : form.getValue().getAsJsonObject().entrySet()) {
                    var value = entry.getValue().getAsJsonObject(); var at = value.getAsJsonArray("offset");
                    parts.put(new Identifier(entry.getKey()), new BodyPart.Attachment(value.get("joint").getAsString(),
                            at == null ? 0 : at.get(0).getAsFloat(), at == null ? 0 : at.get(1).getAsFloat(), at == null ? 0 : at.get(2).getAsFloat()));
                }
                registerForm(new Identifier(form.getKey()), parts);
            }
        } catch (IOException exception) { throw new IllegalStateException("Cannot load body-part bindings", exception); }
        BodyAnatomy.register(BodyParts.id("native_forms"), NativeBodyParts::parts);
    }
    private static Map<Identifier, BodyAnatomy.NativePart> parts(PlayerEntity player) {
        var form = FormUtils.getPlayerForm(player); var bindings = FORMS.get(form.getFormID());
        var result = new LinkedHashMap<Identifier, BodyAnatomy.NativePart>();
        // The vanilla body is also a provider; add-on rigs should explicitly register their extra anatomy.
        for (var part : List.of(BodyParts.BODY, BodyParts.HEAD, BodyParts.FACE, BodyParts.LEFT_ARM, BodyParts.RIGHT_ARM,
                BodyParts.LEFT_LEG, BodyParts.RIGHT_LEG, BodyParts.LEFT_HAND, BodyParts.RIGHT_HAND, BodyParts.LEFT_FOOT, BodyParts.RIGHT_FOOT))
            result.put(part, new BodyAnatomy.NativePart(form.getFormID(), 1, 1, BodyParts.get(part).attachment()));
        if (bindings != null) bindings.forEach((part, attachment) -> result.put(part, new BodyAnatomy.NativePart(form.getFormID(), 1, 1, attachment)));
        return result;
    }
}
