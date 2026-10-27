package sscextras.client;

import java.util.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.ability.FormAbilityManager;
import sscextras.bodymorph.*;
import sscextras.trainer.TrainerMorphs;

/** One adapter for all individual-morph rows; native whole-form anatomy is never counted. */
public final class BodyMorphGauge extends AbstractGauge {
    public record Binding(List<Identifier> sites, Identifier shape, boolean growth) {
        public Binding { sites = List.copyOf(sites); }
    }
    public static final Map<String, Binding> BINDINGS = Map.of(
            "head", new Binding(List.of(BodyParts.FACE), Stretchers.SNOUT_SHAPE, false),
            "neck", new Binding(List.of(BodyParts.NECK), Stretchers.NECK_SHAPE, false),
            "arms", new Binding(BodyParts.ARMS, TrainerMorphs.SHAPE, false),
            "hands", new Binding(BodyParts.HANDS, TrainerMorphs.SHAPE, false),
            "nails", new Binding(BodyParts.PAWS.stream().flatMap(paw -> java.util.stream.IntStream.range(0, 3)
                    .mapToObj(i -> BodyParts.claw(paw, i))).toList(), Claws.SHAPE, true),
            "pads", new Binding(BodyParts.HANDS.stream().map(BodyParts::pads).toList(), PawPads.SHAPE, true),
            "legs", new Binding(BodyParts.LEGS, TrainerMorphs.SHAPE, false),
            "feet", new Binding(BodyParts.FEET, TrainerMorphs.SHAPE, false));
    /** One resolved anatomy snapshot per player tick for the whole list. No saved or server state. */
    public static final class Source {
        private PlayerEntity previous;
        private int tick;
        private Map<Identifier, BodyAnatomy.View> anatomy = Map.of();
        Map<Identifier, BodyAnatomy.View> read(PlayerEntity player) {
            if (previous != player || tick != player.age) {
                previous = player; tick = player.age; anatomy = BodyAnatomy.resolve(player);
            }
            return anatomy;
        }
        public void reset() { previous = null; anatomy = Map.of(); }
    }
    private final Binding binding;
    private final Source source;
    private final Icon left, right;
    private final Text leftLabel, rightLabel;
    public BodyMorphGauge(String id, Source source) {
        super(id, "hud.ssc-extras.body." + id + ".", "ssc-extras:physical_hint", Mode.FILLING, Preset.DOUBLE_ICON_CENTER_TEXT, 100);
        this.binding = Objects.requireNonNull(BINDINGS.get(id)); this.source = source;
        left = GaugeGlyphs.icon(id, false); right = GaugeGlyphs.icon(id, true);
        leftLabel = label(id, "from"); rightLabel = label(id, "to");
    }
    private static Text label(String id, String endpoint) {
        return Text.translatable("hud.ssc-extras.body." + id + "." + endpoint)
                .styled(style -> style.withInsertion("ssc-extras:physical_hint"));
    }
    /** Average each selected site, including zero/unstarted sites; never infer progress from a form ID. */
    public static double progress(Binding binding, Map<Identifier, BodyAnatomy.View> anatomy) {
        double total = 0;
        for (var site : binding.sites()) {
            var view = anatomy.get(site);
            if (view == null) continue;
            // Trained pads are supplied by the same limb provider that actually renders those pads.
            boolean matching = binding.shape().equals(view.shape())
                    || binding.shape().equals(PawPads.SHAPE) && TrainerMorphs.SHAPE.equals(view.shape());
            if (matching) total += binding.growth() ? view.growth() : view.morph();
        }
        return binding.sites().isEmpty() ? 0 : total / binding.sites().size();
    }
    @Override protected Sample sample(PlayerEntity player) {
        var shape = BodyMorphs.shape(binding.shape());
        // Derived hands/feet use their owning arm/leg shape's body predicate.
        if (shape == null || !shape.supported().test(player)) return null;
        int units = (int)Math.round(progress(binding, source.read(player)) * BodyMorphState.MAX_PROGRESS);
        return new Sample(units / 240d, units, 240, FormAbilityManager.getForm(player).FormID,
                false, left, right, null, leftLabel, rightLabel);
    }
}
