package sscextras.entities.player.bodymorph;

import java.util.*;
import net.minecraft.util.Identifier;
import sscextras.entities.player.training.TrainerMorphs;
import sscextras.items.morph.Stretchers;

/** Server-safe row definitions shared by the HUD and operator editor. */
public final class BodyMorphGauges {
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
            "feet", new Binding(BodyParts.FEET, TrainerMorphs.SHAPE, false),
            "tail", new Binding(List.of(BodyParts.TAIL), Stretchers.TAIL_SHAPE, false));
    private BodyMorphGauges() { }

    /** Average selected sites, including unstarted sites; native whole-form anatomy never counts. */
    public static double progress(Binding binding, Map<Identifier, BodyAnatomy.View> anatomy) {
        double total = 0;
        for (var site : binding.sites()) {
            var view = anatomy.get(site);
            if (view == null) continue;
            boolean matching = binding.shape().equals(view.shape())
                    || binding.shape().equals(PawPads.SHAPE) && TrainerMorphs.SHAPE.equals(view.shape());
            if (matching) total += binding.growth() ? view.growth() : view.morph();
        }
        return binding.sites().isEmpty() ? 0 : total / binding.sites().size();
    }
}
