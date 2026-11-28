package sscextras.entities.player.bodymorph;

import java.util.List;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

/** Immutable shape policy; progress and delivered milestones remain in BodyMorphState. */
public record MorphProgression(List<Milestone> milestones, Effect effect) {
    public record Milestone(int threshold, int bit, String messageKey, boolean shapeArgument) {
        public int mask() { return 1 << bit; }
        public boolean crossed(int before, int after) { return before < threshold && after >= threshold; }
        public static Milestone atPercent(int percent, int bit, String messageKey, boolean shapeArgument) {
            if (percent < 1 || percent > 100) throw new IllegalArgumentException("Invalid morph percentage: " + percent);
            return new Milestone(BodyMorphState.MAX_PROGRESS * percent / 100, bit, messageKey, shapeArgument);
        }
    }
    @FunctionalInterface public interface Effect {
        void advance(ServerPlayerEntity player, Identifier part, int before, int after);
    }
    public static final MorphProgression DEFAULT = new MorphProgression(List.of(
            Milestone.atPercent(5, 0, "message.ssc-extras.body_morph.first", true),
            Milestone.atPercent(50, 1, "message.ssc-extras.body_morph.half", true),
            Milestone.atPercent(100, 2, "message.ssc-extras.body_morph.complete", true)), (p, part, before, after) -> { });
    public MorphProgression {
        milestones = List.copyOf(milestones);
        int used = 0;
        for (var milestone : milestones) {
            if (milestone.threshold <= 0 || milestone.threshold > BodyMorphState.MAX_PROGRESS
                    || milestone.bit < 0 || milestone.bit > 30 || (used & milestone.mask()) != 0)
                throw new IllegalArgumentException("Invalid morph milestone");
            used |= milestone.mask();
        }
        java.util.Objects.requireNonNull(effect);
    }
}
