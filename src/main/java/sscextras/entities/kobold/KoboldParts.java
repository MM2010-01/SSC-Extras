package sscextras.entities.kobold;

import java.util.*;
import net.minecraft.util.Identifier;
import sscextras.entities.player.bodymorph.*;

/** Body sites edited together by a slider. Digits and claws follow the authored paw counts. */
public final class KoboldParts {
    public static final Identifier SHAPE = BodyParts.id("kobold");
    private static final Map<String, Map<Identifier, Identifier>> ROWS = new LinkedHashMap<>();
    public static final Map<Identifier, Identifier> ALL;
    static {
        bind("head", List.of(BodyParts.HEAD, BodyParts.FACE, BodyParts.HORNS.get(0), BodyParts.HORNS.get(1)));
        for (String id : List.of("neck", "arms", "legs", "tail")) bind(id, BodyMorphGauges.BINDINGS.get(id).sites());
        var claws = new ArrayList<Identifier>();
        for (String id : List.of("hands", "feet")) {
            var paws = BodyMorphGauges.BINDINGS.get(id).sites();
            var parts = new ArrayList<>(paws);
            for (var paw : paws) for (int i = 0; i < (id.equals("hands") ? 4 : 3); i++) {
                parts.add(BodyParts.digit(paw, i));
                claws.add(BodyParts.claw(paw, i));
            }
            bind(id, parts);
        }
        bind("nails", claws);
        bind("pads", BodyParts.PADS);
        bind("torso", List.of(BodyParts.BODY));
        var all = new LinkedHashMap<Identifier, Identifier>();
        ROWS.values().forEach(all::putAll);
        ALL = Map.copyOf(all);
    }
    private KoboldParts() {}
    private static void bind(String id, List<Identifier> sites) { ROWS.put(id, BodyMorphs.targets(sites, SHAPE)); }
    /** A native selection can supply a visible part while a foreign saved shape retains that site. */
    public static int units(BodyMorphState.Entry entry, int inherited) {
        return entry == null ? 0 : SHAPE.equals(entry.shape()) ? entry.progress() : inherited;
    }
    public static Map<Identifier, Identifier> targets(String row) { return ROWS.get(row); }
}
