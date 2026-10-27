package sscextras.bodymorph;

import java.util.*;
import java.util.function.Function;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

/** Native effects own the timer; BodyMorphState remains the sole anatomy owner. */
public final class AnatomyGrowthEffect extends StatusEffect {
    public static final int DURATION = 3 * 60 * 20;
    private final Function<PlayerEntity, Map<Identifier, Identifier>> targets;

    public AnatomyGrowthEffect(int color, Function<PlayerEntity, Map<Identifier, Identifier>> targets) {
        super(StatusEffectCategory.BENEFICIAL, color);
        this.targets = targets;
    }

    /** Starts a course without refreshing an active buff or resetting existing anatomy. */
    public boolean start(PlayerEntity player) {
        if (!(player instanceof ServerPlayerEntity) || player.hasStatusEffect(this)) return false;
        var selected = targets.apply(player);
        if (selected.isEmpty() || !BodyMorphs.accepts(player, selected)
                || !player.addStatusEffect(new StatusEffectInstance(this, DURATION, 0, false, false, true))) return false;
        var state = BodyMorphState.get(player);
        // Zero-size entries keep initial dye on the body without instant visible growth.
        selected.forEach((part, shape) -> {
            if (state.entry(part) == null) BodyMorphs.set(player, Map.of(part, shape), BodyMorphState.MAX_PROGRESS, 0);
        });
        return true;
    }

    /** Include pending invisible sites in the existing dye transaction. */
    public List<Identifier> dyeSites(PlayerEntity player, List<Identifier> present) {
        var sites = new LinkedHashSet<>(present);
        if (player.hasStatusEffect(this)) sites.addAll(targets.apply(player).keySet());
        return List.copyOf(sites);
    }

    @Override public boolean canApplyUpdateEffect(int duration, int amplifier) { return true; }

    @Override public void applyUpdateEffect(LivingEntity entity, int amplifier) {
        if (!(entity instanceof ServerPlayerEntity player) || !player.isAlive() || player.isSpectator()) return;
        var effect = player.getStatusEffect(this);
        if (effect == null) return;
        // Distribute 24,000 units exactly across 3,600 ticks, including the final effect tick.
        int phase = Math.floorMod(DURATION - effect.getDuration(), DURATION);
        int amount = (phase + 1) * BodyMorphState.MAX_PROGRESS / DURATION
                - phase * BodyMorphState.MAX_PROGRESS / DURATION;
        var state = BodyMorphState.get(player);
        targets.apply(player).forEach((part, shape) -> {
            var entry = state.entry(part);
            int growth = entry == null ? 0 : entry.growth();
            BodyMorphs.set(player, Map.of(part, shape), BodyMorphState.MAX_PROGRESS, growth + amount);
        });
        // Normal BodyMorphs.tick batches synchronization with the other anatomy changes.
    }
}
