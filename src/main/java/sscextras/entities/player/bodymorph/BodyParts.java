package sscextras.entities.player.bodymorph;

import java.util.*;
import net.minecraft.util.Identifier;

/** Stable sites and parent relationships. Groups are selectors, never additional saved anatomy. */
public final class BodyParts {
    private static final Map<Identifier, BodyPart> DEFINITIONS = new LinkedHashMap<>();
    private static final Map<Identifier, Identifier> CLAW_PAWS = new HashMap<>();
    private static final Map<Identifier, List<Identifier>> BUILTIN_CLAWS = new HashMap<>();
    private static volatile List<BodyPart> definitionSnapshot;
    public static final Identifier BODY = id("body"), HEAD = id("head");
    public static final Identifier LEFT_ARM = id("left_arm"), RIGHT_ARM = id("right_arm");
    public static final Identifier LEFT_LEG = id("left_leg"), RIGHT_LEG = id("right_leg");
    public static final Identifier FACE = id("face"), TAIL = id("tail"), NECK = id("neck");
    public static final List<Identifier> ARMS = List.of(LEFT_ARM, RIGHT_ARM), LEGS = List.of(LEFT_LEG, RIGHT_LEG);
    public static final Identifier LEFT_HAND = id("left_hand"), RIGHT_HAND = id("right_hand");
    public static final Identifier LEFT_FOOT = id("left_foot"), RIGHT_FOOT = id("right_foot");
    public static final List<Identifier> HANDS = List.of(LEFT_HAND, RIGHT_HAND), FEET = List.of(LEFT_FOOT, RIGHT_FOOT);
    public static final List<Identifier> PAWS = List.of(LEFT_HAND, RIGHT_HAND, LEFT_FOOT, RIGHT_FOOT);
    public static final List<Identifier> PADS = PAWS.stream().map(BodyParts::pads).toList();
    public static final List<Identifier> HORNS = List.of(id("left_horn"), id("right_horn"));
    public static final List<Identifier> WINGS = List.of(id("left_wing"), id("right_wing"));
    static {
        add(BODY, null, BodyPart.Kind.BODY, "body"); add(HEAD, BODY, BodyPart.Kind.HEAD, "head");
        add(NECK, BODY, BodyPart.Kind.NECK, "ssc_morph_neck_0");
        add(FACE, HEAD, BodyPart.Kind.FACE, "head"); add(TAIL, BODY, BodyPart.Kind.TAIL, "body");
        for (int i = 0; i < 2; i++) {
            String side = i == 0 ? "left" : "right";
            add(ARMS.get(i), BODY, BodyPart.Kind.LIMB, side + "_arm");
            add(LEGS.get(i), BODY, BodyPart.Kind.LIMB, side + "_leg");
            add(HANDS.get(i), ARMS.get(i), BodyPart.Kind.HAND, side + "_hand");
            add(FEET.get(i), LEGS.get(i), BodyPart.Kind.FOOT, side + "_foot");
            add(HORNS.get(i), HEAD, BodyPart.Kind.HORN, side + "_horn");
            add(WINGS.get(i), BODY, BodyPart.Kind.WING, side + "_wing");
        }
        for (var paw : PAWS) {
            add(pads(paw), paw, BodyPart.Kind.PAD, paw.getPath());
            var claws = new ArrayList<Identifier>();
            // Providers may register additional digits. A body's actual count comes from its provider.
            for (int digit = 0; digit < 5; digit++) {
                var site = digit(paw, digit);
                add(site, paw, BodyPart.Kind.DIGIT, paw.getPath() + "_digit_" + digit);
                var claw = claw(paw, digit);
                add(claw, site, BodyPart.Kind.CLAW, paw.getPath() + "_digit_" + digit);
                claws.add(claw);
            }
            BUILTIN_CLAWS.put(paw, List.copyOf(claws));
        }
        definitionSnapshot = List.copyOf(DEFINITIONS.values());
    }
    private static void add(Identifier id, Identifier parent, BodyPart.Kind kind, String joint) {
        register(new BodyPart(id, parent, kind, new BodyPart.Attachment(joint)));
    }
    public static void register(BodyPart part) {
        if (part.parent() != null && !DEFINITIONS.containsKey(part.parent())) throw new IllegalArgumentException("Unknown parent: " + part.parent());
        if (DEFINITIONS.putIfAbsent(part.id(), part) != null) throw new IllegalArgumentException("Duplicate body part: " + part.id());
        if (part.kind() == BodyPart.Kind.CLAW) {
            for (var paw : PAWS) {
                if (contains(paw, part.id())) { CLAW_PAWS.put(part.id(), paw); break; }
            }
        }
        if (definitionSnapshot != null) definitionSnapshot = List.copyOf(DEFINITIONS.values());
    }
    public static BodyPart get(Identifier id) { return DEFINITIONS.get(id); }
    public static Collection<BodyPart> definitions() { return definitionSnapshot; }
    static Identifier clawPaw(Identifier site) { return CLAW_PAWS.get(site); }
    static List<Identifier> builtinClaws(Identifier paw) { return BUILTIN_CLAWS.getOrDefault(paw, List.of()); }
    public static List<Identifier> descendants(Identifier root) {
        return DEFINITIONS.keySet().stream().filter(part -> contains(root, part)).toList();
    }
    public static boolean contains(Identifier root, Identifier part) {
        for (var current = get(part); current != null; current = get(current.parent())) if (current.id().equals(root)) return true;
        return false;
    }
    public static Identifier pads(Identifier paw) { return new Identifier(paw.getNamespace(),paw.getPath() + "/pads"); }
    public static Identifier digit(Identifier paw, int index) { return new Identifier(paw.getNamespace(),paw.getPath() + "/digit_" + index); }
    public static Identifier claw(Identifier paw, int index) { return new Identifier(paw.getNamespace(),paw.getPath() + "/digit_" + index + "/claw"); }
    private BodyParts() { }
    public static Identifier id(String path) { return new Identifier("ssc-extras", path); }
}
