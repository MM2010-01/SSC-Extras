package sscextras.entities.player.bodymorph;

import java.util.*;
import java.util.function.Function;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

/** Native effects own the timer; BodyMorphState remains the sole anatomy owner. */
public final class AnatomyGrowthEffect extends StatusEffect {
    public static final int DURATION = 3 * 60 * 20 * MorphTraining.TIME_MULTIPLIER;
    public static final int EXTRA_GROWTH = BodyMorphState.MAX_PROGRESS / 4;
    private final Function<PlayerEntity, Map<Identifier, Identifier>> targets;

    public AnatomyGrowthEffect(int color, Function<PlayerEntity, Map<Identifier, Identifier>> targets) {
        super(StatusEffectCategory.BENEFICIAL, color);
        this.targets = targets;
    }

    /** Read-only admission for eating; complete/native anatomy keeps ordinary dye use. */
    public boolean canGrow(PlayerEntity player) {
        if (!player.isAlive() || player.isSpectator()) return false;
        var selected = targets.apply(player);
        return !selected.isEmpty() && BodyMorphs.accepts(player, selected);
    }

    /** Pre-serving quarter of the least-grown eligible site; -1 means no incomplete sites. */
    public int consumptionStage(PlayerEntity player) {
        var selected = targets.apply(player);
        if (selected.isEmpty()) return -1;
        var anatomy = BodyAnatomy.resolve(player);
        return selected.keySet().stream().mapToInt(part -> (int)(anatomy.get(part).growth() * 4)).min().orElse(-1);
    }

    /** A first serving starts growth; further servings add 25 points and refresh the full course. */
    public boolean consume(PlayerEntity player) {
        if (!(player instanceof ServerPlayerEntity) || !canGrow(player)) return false;
        var selected = targets.apply(player);
        var state = BodyMorphState.get(player);
        boolean repeat = player.hasStatusEffect(this) || selected.entrySet().stream().anyMatch(target -> {
            var entry = state.entry(target.getKey());
            return entry != null && entry.shape().equals(target.getValue());
        });
        if (!player.hasStatusEffect(this) && !start(player)) return false;
        player.setStatusEffect(new StatusEffectInstance(this, DURATION, 0, false, false, true), null);
        if (repeat) selected.forEach((part, shape) -> {
            var entry = state.entry(part);
            BodyMorphs.set(player, Map.of(part, shape), BodyMorphState.MAX_PROGRESS,
                    (entry == null ? 0 : entry.growth()) + EXTRA_GROWTH);
        });
        return true;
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
        // Distribute the complete course exactly, including the final effect tick.
        int phase = Math.floorMod(DURATION - effect.getDuration(), DURATION);
        long units = (long)BodyMorphState.MAX_PROGRESS * MorphTraining.clockTicks(player);
        long duration = (long)DURATION * MorphTraining.CLOCK_SCALE;
        int amount = (int)(((phase + 1) * units / duration) - (phase * units / duration));
        if (amount == 0) return;
        var state = BodyMorphState.get(player);
        targets.apply(player).forEach((part, shape) -> {
            var entry = state.entry(part);
            int growth = entry == null ? 0 : entry.growth();
            BodyMorphs.set(player, Map.of(part, shape), BodyMorphState.MAX_PROGRESS, growth + amount);
        });
        // Normal BodyMorphs.tick batches synchronization with the other anatomy changes.
    }
}
