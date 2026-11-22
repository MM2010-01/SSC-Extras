package sscextras.client;

import java.util.Map;
import java.util.Objects;
import net.minecraft.util.Identifier;

/** Approved artwork sampled directly from immutable atlases; no per-frame pixel masks or image generation. */
final class GaugeGlyphs {
    private static final Identifier BODY = atlas("body"), REFINED = atlas("refined"), QUAD = atlas("quad"), TAIL = atlas("tail");
    private record Pair(AbstractGauge.Icon human, AbstractGauge.Icon animal) { }
    // Rectangles exclude preview captions while preserving the approved silhouettes and transparent edges.
    private static final Map<String, Pair> ICONS = Map.of(
            "head", new Pair(region(BODY, 45, 62, 211, 242), region(REFINED, 128, 145, 483, 392)),
            "neck", new Pair(region(BODY, 648, 118, 276, 186), region(BODY, 979, 62, 240, 242)),
            "arms", new Pair(region(BODY, 57, 361, 205, 238), region(BODY, 357, 361, 224, 238)),
            "hands", new Pair(region(BODY, 667, 370, 196, 234), region(REFINED, 722, 83, 388, 470)),
            "nails", new Pair(region(BODY, 44, 682, 226, 187), region(BODY, 345, 682, 263, 187)),
            "pads", new Pair(region(BODY, 666, 648, 241, 233), region(BODY, 978, 660, 230, 221)),
            "legs", new Pair(region(BODY, 72, 922, 148, 254), region(BODY, 385, 922, 171, 249)),
            "feet", new Pair(region(BODY, 658, 971, 214, 198), region(BODY, 965, 933, 226, 243)),
            "tail", new Pair(AbstractGauge.Icon.texture(TAIL, 237, 124, 462, 630, 1774, 887),
                    AbstractGauge.Icon.texture(TAIL, 927, 124, 710, 690, 1774, 887)),
            "quad", new Pair(region(REFINED, 103, 674, 421, 446), region(QUAD, 61, 132, 1072, 947)));
    private GaugeGlyphs() { }
    private static final Identifier KOBOLD = new Identifier("ssc-extras", "textures/kobold/icons.png");
    private static final AbstractGauge.Icon[] BUILDS = java.util.stream.IntStream.range(0, 3)
            .mapToObj(i -> AbstractGauge.Icon.texture(KOBOLD, i * 32, 0, 32, 32, 96, 32))
            .toArray(AbstractGauge.Icon[]::new);
    private static final Identifier STEVE = new Identifier("minecraft", "textures/entity/player/wide/steve.png");
    private static final Identifier SAPPHIRE = new Identifier("ssc-extras", "textures/kobold/average_sapphire.png");
    private static final Pair SCALES = new Pair(AbstractGauge.Icon.texture(STEVE, 44, 20, 4, 8, 64, 64),
            AbstractGauge.Icon.texture(SAPPHIRE, 0, 32, 32, 32, 128, 96));
    private static final Pair EYES = new Pair(AbstractGauge.Icon.texture(STEVE, 8, 10, 8, 4, 64, 64),
            AbstractGauge.Icon.texture(SAPPHIRE, 96, 6, 32, 22, 128, 96));
    static AbstractGauge.Icon icon(String id, boolean animal) {
        if (id.equals("torso")) return animal ? BUILDS[1] : ICONS.get("quad").human();
        if (id.equals("kobold_build")) return animal ? BUILDS[2] : BUILDS[0];
        var pair = switch (id) {
            case "scales" -> SCALES;
            case "eyes" -> EYES;
            default -> Objects.requireNonNull(ICONS.get(id), "Unknown gauge icon: " + id);
        };
        return animal ? pair.animal() : pair.human();
    }
    private static Identifier atlas(String name) {
        return new Identifier("ssc-extras", "textures/gui/gauges/" + name + ".png");
    }
    private static AbstractGauge.Icon region(Identifier atlas, int x, int y, int width, int height) {
        return AbstractGauge.Icon.texture(atlas, x, y, width, height, 1254, 1254);
    }
}
