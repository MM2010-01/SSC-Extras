package sscextras.entities.player.bodymorph;

import java.util.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import sscextras.items.trainer.QuadrupedalTrainer;
import sscextras.entities.player.training.TrainerMorphs;
import sscextras.items.morph.BodyMorphScroll;

/** Operator controls over the existing anatomy and trainer owners; no separate saved progress. */
public final class BodyMorphEditor {
    public static final List<String> ROWS = List.of("head", "neck", "arms", "hands", "nails", "pads", "legs", "feet", "tail", "quad");
    public record Row(String id, Text target, int units, int minimum, String reason) {
        public boolean editable() { return reason.isEmpty(); }
    }
    private BodyMorphEditor() { }
    private static List<Identifier> owners(String id) {
        return switch (id) {
            case "hands" -> BodyParts.ARMS;
            case "feet" -> BodyParts.LEGS;
            default -> BodyMorphGauges.BINDINGS.get(id).sites();
        };
    }
    public static List<Row> rows(PlayerEntity player) {
        var anatomy = BodyAnatomy.resolve(player);
        var result = new ArrayList<Row>();
        for (String id : ROWS) {
            if (id.equals("quad")) {
                boolean locked = QuadrupedalTrainer.nativeQuadruped(player)
                        || sscextras.events.drakes.DrakeFeralization.permanent(player) || sscextras.events.drakes.DrakeSoulbinding.bound(player)
                        || QuadrupedalTrainer.fit(player) != QuadrupedalTrainer.Fit.SUITABLE;
                result.add(new Row(id, Text.translatable("hud.ssc-extras.quad.quad"),
                        Math.round(QuadrupedalTrainer.quadProgress(player) * BodyMorphState.MAX_PROGRESS), 0,
                        locked ? "native" : ""));
                continue;
            }
            var binding = BodyMorphGauges.BINDINGS.get(id);
            var shape = BodyMorphs.shape(binding.shape());
            var targets = BodyMorphs.targets(owners(id), binding.shape());
            String reason = !shape.supported().test(player) ? "unsupported"
                    : !BodyMorphs.canFit(player, targets) ? "conflict" : "";
            if (reason.isEmpty() && binding.growth() && binding.sites().stream().map(anatomy::get).anyMatch(view ->
                    view.present() && view.inherited() && !binding.shape().equals(view.shape())
                    && !(id.equals("pads") && TrainerMorphs.SHAPE.equals(view.shape())))) reason = "native";
            var saved = owners(id).stream().map(site -> BodyMorphState.get(player).entry(site))
                    .filter(Objects::nonNull).map(BodyMorphState.Entry::shape).distinct().toList();
            Text target = saved.size() > 1 ? Text.translatable("gui.ssc-extras.morph.mixed")
                    : shapeName(saved.isEmpty() ? binding.shape() : saved.get(0));
            result.add(new Row(id, target, (int)Math.round(BodyMorphGauges.progress(binding, anatomy) * BodyMorphState.MAX_PROGRESS), 0, reason));
        }
        return List.copyOf(result);
    }
    private static Text shapeName(Identifier shape) { return Text.translatable("shape." + shape.getNamespace() + "." + shape.getPath()); }

    public static boolean apply(ServerPlayerEntity actor, ServerPlayerEntity target, int row, int units) {
        if (!BodyMorphScroll.canTarget(actor, target) || row < 0 || row >= ROWS.size()
                || units < 0 || units > BodyMorphState.MAX_PROGRESS) return false;
        var current = rows(target).get(row);
        if (!current.editable() || units < current.minimum()) return false;
        String id = current.id();
        if (id.equals("quad")) {
            PawPads.preserveSize(target, BodyParts.PAWS);
            QuadrupedalTrainer.setProgress(target, QuadrupedalTrainer.HANDS | QuadrupedalTrainer.FEET, units, false);
        } else if (Set.of("arms", "hands", "legs", "feet").contains(id)) {
            PawPads.preserveSize(target, id.equals("arms") || id.equals("hands") ? BodyParts.HANDS : BodyParts.FEET);
            QuadrupedalTrainer.setProgress(target, id.equals("arms") || id.equals("hands")
                    ? QuadrupedalTrainer.HANDS : QuadrupedalTrainer.FEET, units, true);
        } else {
            var binding = BodyMorphGauges.BINDINGS.get(id);
            if (id.equals("pads")) BodyMorphs.independentGrowth(target, BodyMorphs.targets(binding.sites(), binding.shape()), units);
            else if (binding.growth()) BodyMorphs.set(target, BodyMorphs.targets(binding.sites(), binding.shape()),
                    units == 0 ? 0 : BodyMorphState.MAX_PROGRESS, units);
            else for (var part : binding.sites()) BodyMorphs.advance(target, part, binding.shape(), units);
            BodyMorphState.get(target).sync(target);
        }
        return true;
    }
}
