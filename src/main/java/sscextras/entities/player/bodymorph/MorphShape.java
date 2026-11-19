package sscextras.entities.player.bodymorph;

import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;

/** Server-safe shape policy. Geometry is registered separately on the client under the same ID. */
public record MorphShape(Identifier id, Set<Identifier> parts, Predicate<PlayerEntity> supported,
                         MorphRate recovery, Predicate<PlayerEntity> retainOnDeath, MorphRate growth,
                         MorphProgression progression, Predicate<PlayerEntity> prerequisite) {
    /** A missing anatomical prerequisite stops growth and recovers even a completed shape.
     * It does not make the body unsupported or remove its equipment. */
    public MorphShape(Identifier id, Set<Identifier> parts, Predicate<PlayerEntity> supported,
                      MorphRate recovery, Predicate<PlayerEntity> retainOnDeath, MorphRate growth,
                      MorphProgression progression) {
        this(id, parts, supported, recovery, retainOnDeath, growth, progression, player -> true);
    }
    public MorphShape(Identifier id, Set<Identifier> parts, Predicate<PlayerEntity> supported,
                      MorphRate recovery, Predicate<PlayerEntity> retainOnDeath, MorphRate growth) {
        this(id, parts, supported, recovery, retainOnDeath, growth, MorphProgression.DEFAULT);
    }
    public MorphShape(Identifier id, Set<Identifier> parts, Predicate<PlayerEntity> supported,
                      MorphRate recovery, Predicate<PlayerEntity> retainOnDeath) {
        this(id, parts, supported, recovery, retainOnDeath, MorphRate.NONE);
    }
    public MorphShape { parts = Set.copyOf(parts); }
    public boolean supports(PlayerEntity player, Identifier part) {
        return parts.contains(part) && supported.test(player);
    }
}
