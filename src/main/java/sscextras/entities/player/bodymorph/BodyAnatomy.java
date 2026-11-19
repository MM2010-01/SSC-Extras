package sscextras.entities.player.bodymorph;

import java.util.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;

/** Read-only native anatomy providers. The form or morph remains the owner of inherited anatomy. */
public final class BodyAnatomy {
    public record NativePart(Identifier shape, float morph, float growth, BodyPart.Attachment attachment) {
        public NativePart {
            Objects.requireNonNull(shape); Objects.requireNonNull(attachment);
            if (!Float.isFinite(morph) || !Float.isFinite(growth)) throw new IllegalArgumentException("Non-finite anatomy");
            morph = Math.max(0, Math.min(1, morph)); growth = Math.max(0, Math.min(1, growth));
        }
    }
    @FunctionalInterface public interface Provider { Map<Identifier, NativePart> parts(PlayerEntity player); }
    public record View(BodyPart definition, Identifier shape, float morph, float growth,
                       BodyPart.Attachment attachment, BodyMorphState.Appearance appearance, boolean inherited) {
        public boolean present() { return shape != null && growth > 0; }
    }
    private static final Map<Identifier, Provider> PROVIDERS = new LinkedHashMap<>();
    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();
    /** Read-only render operation. Never hold a scope across gameplay mutations or frames. */
    public static final class Scope implements AutoCloseable {
        private final Scope previous = CURRENT.get();
        private final PlayerEntity player;
        private Map<Identifier, View> anatomy;
        private Scope(PlayerEntity player) { this.player = player; CURRENT.set(this); }
        @Override public void close() { if (previous == null) CURRENT.remove(); else CURRENT.set(previous); }
    }
    public static Scope begin(PlayerEntity player) { return new Scope(player); }
    private BodyAnatomy() { }
    public static void register(Identifier id, Provider provider) {
        if (PROVIDERS.putIfAbsent(id, provider) != null) throw new IllegalArgumentException("Duplicate anatomy provider: " + id);
    }
    public static Map<Identifier, View> resolve(PlayerEntity player) {
        var scope = CURRENT.get();
        if (scope == null || scope.player != player) return resolveUncached(player);
        while (scope.previous != null && scope.previous.player == player) scope = scope.previous;
        if (scope.anatomy == null) scope.anatomy = resolveUncached(player);
        return scope.anatomy;
    }
    private static Map<Identifier, View> resolveUncached(PlayerEntity player) {
        var inherited = new LinkedHashMap<Identifier, NativePart>();
        // Later explicit adapters override the native baseline (e.g. trained limbs).
        for (var provider : PROVIDERS.values()) inherited.putAll(provider.parts(player));
        var nativeClawedPaws = BodyParts.PAWS.stream().filter(paw -> inherited.entrySet().stream()
                .anyMatch(entry -> BodyParts.get(entry.getKey()).kind() == BodyPart.Kind.CLAW
                        && BodyParts.contains(paw, entry.getKey()) && entry.getValue().growth() > 0)).toList();
        var result = new LinkedHashMap<Identifier, View>(); var state = BodyMorphState.get(player);
        for (var definition : BodyParts.definitions()) {
            var base = inherited.get(definition.id()); var entry = state.entry(definition.id());
            var shape = entry == null ? null : BodyMorphs.shape(entry.shape());
            boolean active = shape != null && shape.supports(player, definition.id());
            if (definition.kind() == BodyPart.Kind.PAD && base != null && base.growth() > 0) active = false;
            if (definition.kind() == BodyPart.Kind.CLAW && nativeClawedPaws.stream().anyMatch(paw -> BodyParts.contains(paw, definition.id()))) active = false;
            result.put(definition.id(), new View(definition,
                    active ? entry.shape() : base == null ? null : base.shape(),
                    active ? entry.progress() / (float)BodyMorphState.MAX_PROGRESS : base == null ? 0 : base.morph(),
                    active ? entry.growth() / (float)BodyMorphState.MAX_PROGRESS : base == null ? 0 : base.growth(),
                    base == null ? definition.attachment() : base.attachment(), state.appearance(definition.id()), !active));
        }
        return Collections.unmodifiableMap(result);
    }
    public static View part(PlayerEntity player, Identifier part) { return resolve(player).get(part); }
    public static List<View> group(PlayerEntity player, Collection<Identifier> roots) {
        return resolve(player).values().stream().filter(view -> roots.stream().anyMatch(root -> BodyParts.contains(root, view.definition.id()))).toList();
    }
}
