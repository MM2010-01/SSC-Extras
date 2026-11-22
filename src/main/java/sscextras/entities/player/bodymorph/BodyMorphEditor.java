package sscextras.entities.player.bodymorph;

import java.util.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import sscextras.items.trainer.QuadrupedalTrainer;
import sscextras.entities.player.training.TrainerMorphs;
import sscextras.items.morph.BodyMorphScroll;
import sscextras.entities.kobold.KoboldMorph;
import sscextras.entities.kobold.KoboldParts;

/** Operator controls over the existing anatomy and trainer owners; no separate saved progress. */
public final class BodyMorphEditor {
    public static final List<String> ROWS = List.of("head", "neck", "arms", "hands", "nails", "pads", "legs", "feet", "tail", "quad");
    public enum Target {
        DRAKE, KOBOLD;
        public int wireRow(int local) {
            if (this == DRAKE) return local;
            return local < ROWS.size() + 1 ? KOBOLD_PARTS + local : KOBOLD_SETTINGS.get(local - ROWS.size() - 1);
        }
    }
    private static final int KOBOLD_BUILD = 17, KOBOLD_SCALES = 19, KOBOLD_EYES = 20, KOBOLD_PARTS = 32;
    private static final List<Integer> KOBOLD_SETTINGS = List.of(KOBOLD_BUILD, KOBOLD_SCALES, KOBOLD_EYES);
    public static final int KOBOLD_PALETTE = 18;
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
    public static List<Row> rows(PlayerEntity player, Target target) {
        if (target == Target.DRAKE) return rows(player);
        if (KoboldMorph.GROUP == null) return List.of();
        int build = KoboldMorph.build(player);
        boolean supported = KoboldMorph.supported(player);
        var state = BodyMorphState.get(player);
        var result = new ArrayList<Row>();
        for (String id : ROWS) {
            if (id.equals("quad")) {
                result.add(new Row(id, Text.translatable("hud.ssc-extras.quad.biped"), 0, 0, "native"));
            } else result.add(koboldPart(player, state, id, supported));
        }
        result.add(koboldPart(player, state, "torso", supported));
        result.add(new Row("kobold_build", Text.translatable("gui.ssc-extras.morph.kobold_build." + KoboldMorph.nearest(build)),
                build, 0, supported ? "" : "unsupported"));
        result.add(new Row("scales", Text.translatable("gui.ssc-extras.morph.kobold_part.scales"),
                state.koboldScales(), 0, supported ? "" : "unsupported"));
        result.add(new Row("eyes", Text.translatable("gui.ssc-extras.morph.kobold_part.eyes"),
                state.koboldEyes(), 0, supported ? "" : "unsupported"));
        return List.copyOf(result);
    }
    private static Row koboldPart(PlayerEntity player, BodyMorphState state, String id, boolean supported) {
        var sites = KoboldParts.targets(id);
        int units = (int)Math.round(sites.keySet().stream().mapToInt(site -> KoboldMorph.units(state, site)).average().orElse(0));
        String reason = !supported ? "unsupported" : BodyMorphs.canFit(player, sites) ? "" : "conflict";
        return new Row(id, Text.translatable("gui.ssc-extras.morph.kobold_part." + id), units, 0, reason);
    }
    private static Text shapeName(Identifier shape) { return Text.translatable("shape." + shape.getNamespace() + "." + shape.getPath()); }

    public static boolean apply(ServerPlayerEntity actor, ServerPlayerEntity target, int row, int units) {
        if (!BodyMorphScroll.canTarget(actor, target) || row < 0
                || units < 0 || units > BodyMorphState.MAX_PROGRESS) return false;
        if (KOBOLD_SETTINGS.contains(row) || row == KOBOLD_PALETTE) {
            if (!KoboldMorph.supported(target)) return false;
            var state = BodyMorphState.get(target);
            if (row == KOBOLD_BUILD) state.koboldBuild(units);
            else if (row == KOBOLD_SCALES) state.koboldSurface(units, state.koboldEyes());
            else if (row == KOBOLD_EYES) state.koboldSurface(state.koboldScales(), units);
            else if (units <= sscextras.entities.kobold.KoboldAppearance.count()) state.koboldPalette(units);
            else return false;
            state.sync(target);
            return true;
        }
        if (row >= KOBOLD_PARTS && row <= KOBOLD_PARTS + ROWS.size()) {
            int index = row - KOBOLD_PARTS;
            return KoboldMorph.edit(target, index == ROWS.size() ? "torso" : ROWS.get(index), units);
        }
        if (row >= ROWS.size()) return false;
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
