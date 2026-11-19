package sscextras.entities.player.bodymorph;

import java.util.List;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

/** Immutable shape policy; progress and delivered milestones remain in BodyMorphState. */
public record MorphProgression(List<Milestone> milestones, Effect effect) {
    public record Milestone(int threshold, int bit, String messageKey, boolean shapeArgument) { }
    @FunctionalInterface public interface Effect {
        void advance(ServerPlayerEntity player, Identifier part, int before, int after);
    }
    public static final MorphProgression DEFAULT = new MorphProgression(List.of(
            new Milestone(1200, 0, "message.ssc-extras.body_morph.first", true),
            new Milestone(12000, 1, "message.ssc-extras.body_morph.half", true),
            new Milestone(24000, 2, "message.ssc-extras.body_morph.complete", true)), (p, part, before, after) -> { });
    public MorphProgression {
        milestones = List.copyOf(milestones);
        int used = 0;
        for (var milestone : milestones) {
            if (milestone.threshold <= 0 || milestone.threshold > BodyMorphState.MAX_PROGRESS
                    || milestone.bit < 0 || milestone.bit > 30 || (used & 1 << milestone.bit) != 0)
                throw new IllegalArgumentException("Invalid morph milestone");
            used |= 1 << milestone.bit;
        }
        java.util.Objects.requireNonNull(effect);
    }
}
