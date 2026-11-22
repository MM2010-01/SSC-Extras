package sscextras.entities.player.bodymorph;

import java.util.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import sscextras.items.morph.AbstractMoldItem;

/** Shape registry and shared authoritative progression; feature policies retain gait and other abilities. */
public final class BodyMorphs {
    private static final Map<Identifier, MorphShape> SHAPES = new LinkedHashMap<>();
    private static final List<AbstractMoldItem> MOLDS = new ArrayList<>();
    private static final List<java.util.function.Consumer<PlayerEntity>> LISTENERS = new ArrayList<>();
    private record Source(AbstractMoldItem item, AbstractMoldItem.Worn worn, Identifier shape) { }
    private BodyMorphs() { }
    public static void register() {
        NativeBodyParts.register();
        ServerPlayerEvents.COPY_FROM.register((old, player, alive) -> {
            BodyMorphState.get(player).copyFrom(BodyMorphState.get(old), player, alive || MoldedDrake.complete(old));
            BodyMorphState.get(player).sync(player);
        });
    }
    public static void onChange(java.util.function.Consumer<PlayerEntity> listener) { LISTENERS.add(listener); }
    static void changed(PlayerEntity player) { LISTENERS.forEach(listener -> listener.accept(player)); }
    /** Atomic surface update. Appearance-only entries do not invent a morph or reset existing progress. */
    public static boolean appearance(PlayerEntity player, Collection<Identifier> parts, BodyMorphState.Appearance appearance) {
        if (player.getWorld().isClient || parts.stream().anyMatch(part -> BodyParts.get(part) == null)) return false;
        boolean changed = false;
        for (var part : parts) changed |= BodyMorphState.get(player).appearance(part, appearance);
        if (changed) BodyMorphState.get(player).sync(player);
        return changed;
    }
    public static void registerShape(MorphShape shape) {
        if (SHAPES.putIfAbsent(shape.id(), shape) != null) throw new IllegalArgumentException("Duplicate morph shape: " + shape.id());
    }
    public static void registerMold(AbstractMoldItem item) {
        if (!MOLDS.contains(item)) MOLDS.add(item);
    }
    public static List<AbstractMoldItem> molds() { return List.copyOf(MOLDS); }
    public static MorphShape shape(Identifier id) { return SHAPES.get(id); }
    public static float progress(PlayerEntity player, Identifier part, Identifier shape) {
        return BodyMorphState.get(player).progress(part, shape) / (float)BodyMorphState.MAX_PROGRESS;
    }
    public static boolean visible(PlayerEntity player, Identifier part, Identifier target) {
        var shape = shape(target);
        return shape != null && shape.supports(player, part) && progress(player, part, target) > 0;
    }
    /** Atomic target validation: a different retained shape cannot silently be overwritten by another mold. */
    public static boolean accepts(PlayerEntity player, Map<Identifier, Identifier> targets) {
        return targets.entrySet().stream().allMatch(e -> shape(e.getValue()) != null
                && shape(e.getValue()).parts().contains(e.getKey()) && BodyMorphState.get(player).accepts(e.getKey(), e.getValue()));
    }
    public static boolean canFit(PlayerEntity player, Map<Identifier, Identifier> targets) {
        if (!accepts(player, targets)) return false;
        for (var mold : MOLDS) for (var worn : mold.equipped(player)) {
            for (var other : mold.targets(worn.location()).entrySet()) {
                var requested = targets.get(other.getKey());
                if (requested != null && !requested.equals(other.getValue())) return false;
            }
        }
        return true;
    }
    public static boolean set(PlayerEntity player, Map<Identifier, Identifier> targets, int progress) {
        return set(player, targets, progress, progress);
    }
    public static boolean set(PlayerEntity player, Map<Identifier, Identifier> targets, int progress, int growth) {
        if (player.getWorld().isClient || !accepts(player, targets)) return false;
        targets.forEach((part, shape) -> BodyMorphState.get(player).put(part, shape, progress, growth));
        return true;
    }
    public static Map<Identifier, Identifier> targets(Collection<Identifier> parts, Identifier shape) {
        var targets = new LinkedHashMap<Identifier, Identifier>(); parts.forEach(part -> targets.put(part, shape));
        return Map.copyOf(targets);
    }
    /** Explicit growth channel, without an inherited contribution. Providers opt in to this saved policy. */
    public static boolean independentGrowth(PlayerEntity player, Map<Identifier, Identifier> targets, int growth) {
        if (player.getWorld().isClient || !accepts(player, targets)) return false;
        targets.forEach((part, shape) -> BodyMorphState.get(player).put(part, shape, BodyMorphState.MAX_PROGRESS, growth, true));
        return true;
    }
    /** Gameplay/debug progress: positive changes deliver the shape's effects and crossed hints once.
     * Assignment, migration and recovery use set/put and never charge or refund these effects. */
    public static boolean advance(ServerPlayerEntity player, Identifier part, Identifier target, int progress) {
        if (!accepts(player, Map.of(part, target))) return false;
        var state = BodyMorphState.get(player);
        int before = state.progress(part, target);
        state.put(part, target, progress);
        int after = state.progress(part, target);
        if (after > before) {
            shape(target).progression().effect().advance(player, part, before, after);
            announce(player, part, target, before, after);
        }
        return true;
    }
    public static void tick(ServerPlayerEntity player) {
        var state = BodyMorphState.get(player);
        if (state.lastTick == player.age) return;
        state.lastTick = player.age;
        if (!player.isAlive() || player.isSpectator()) { state.retainClocks(Set.of()); return; }
        var active = new LinkedHashMap<Identifier, Source>();
        var slots = new HashMap<AbstractMoldItem.Location, List<net.minecraft.item.ItemStack>>();
        for (var mold : MOLDS) {
            if (!mold.usesDefaultProgression()) continue;
            for (var worn : mold.equipped(player, slots)) {
                var targets = mold.targets(worn.location());
                if (!mold.eligible(player, worn.location()) || !accepts(player, targets)) {
                    mold.release(player, worn); slots.clear(); continue;
                }
                if (targets.entrySet().stream().anyMatch(e -> active.containsKey(e.getKey())
                        && !active.get(e.getKey()).shape.equals(e.getValue()))) {
                    mold.release(player, worn); slots.clear(); continue;
                }
                AbstractMoldItem.binding(worn.stack(), !mold.complete(player, worn.location()));
                targets.forEach((part, target) -> {
                    var shape = shape(target);
                    if (shape.supports(player, part) && shape.prerequisite().test(player))
                        active.putIfAbsent(part, new Source(mold, worn, target));
                });
            }
        }
        if (active.isEmpty() && state.partIds().isEmpty()) {
            state.retainClocks(Set.of()); state.sync(player); return;
        }
        var sites = new LinkedHashSet<>(state.partIds()); sites.addAll(active.keySet());
        var clocks = new HashSet<Identifier>();
        var completed = new LinkedHashSet<Source>();
        for (var part : sites) {
            var source = active.get(part);
            if (source != null) {
                int before = state.progress(part, source.shape);
                if (before == BodyMorphState.MAX_PROGRESS) continue; // Voluntary re-equipping remains equipped.
                var rate = source.item.rate(player, source.worn.location()); clocks.add(part);
                int amount = state.elapsed(part, source.item.moldId(), MorphTraining.rate(rate), source.item.clockTicks(player));
                if (amount == 0) continue;
                advance(player, part, source.shape, before + amount);
                if (state.progress(part, source.shape) == BodyMorphState.MAX_PROGRESS) completed.add(source);
            } else {
                var entry = state.entry(part); var shape = entry == null ? null : shape(entry.shape());
                if (shape != null && shape.supports(player, part) && shape.prerequisite().test(player)
                        && shape.growth().units() > 0 && entry.growth() < BodyMorphState.MAX_PROGRESS) {
                    clocks.add(part);
                    int amount = state.elapsed(part, shape.id(), MorphTraining.rate(shape.growth()), MorphTraining.clockTicks(player));
                    if (amount > 0) state.put(part, shape.id(), entry.progress(), entry.growth() + amount);
                    continue;
                }
                if (shape == null || !shape.supports(player, part) || shape.recovery().units() == 0
                        || entry.progress() == BodyMorphState.MAX_PROGRESS && shape.prerequisite().test(player)) continue;
                clocks.add(part);
                int amount = state.elapsed(part, shape.id(), shape.recovery());
                if (amount > 0) state.put(part, shape.id(), entry.progress() - amount);
            }
        }
        state.retainClocks(clocks);
        for (var source : completed)
            if (source.item.complete(player, source.worn.location())) source.item.release(player, source.worn);
        state.sync(player);
    }
    private static void announce(ServerPlayerEntity player, Identifier part, Identifier shape, int before, int after) {
        var state = BodyMorphState.get(player); var entry = state.entry(part);
        for (var milestone : shape(shape).progression().milestones()) if (before < milestone.threshold() && after >= milestone.threshold()
                && (entry.milestones() & (1 << milestone.bit())) == 0) {
            state.milestone(part, 1 << milestone.bit());
            var hint = milestone.shapeArgument() ? Text.translatable(milestone.messageKey(),
                    Text.translatable("shape." + shape.getNamespace() + "." + shape.getPath()))
                    : Text.translatable(milestone.messageKey());
            player.sendMessage(hint.formatted(net.minecraft.util.Formatting.LIGHT_PURPLE)
                    .styled(style -> style.withInsertion("ssc-extras:mental_hint")), false);
        }
    }
    /** Powerful inhibitor only. Unregistered saved shapes are retained until their provider returns. */
    public static boolean cure(ServerPlayerEntity player) {
        var state = BodyMorphState.get(player);
        boolean changed = state.koboldSurface(0, 0);
        for (var shape : SHAPES.keySet()) {
            if (state.entries().values().stream().anyMatch(entry -> entry.shape().equals(shape))) {
                state.clear(shape); changed = true;
            }
        }
        if (changed) { state.sync(player); player.sendMessage(Text.translatable("message.ssc-extras.body_morph.cured"), false); }
        return changed;
    }
}
