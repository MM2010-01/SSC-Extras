package sscextras.entities.player.bodymorph;

import java.util.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.*;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

/** The one player-owned anatomy store. Items never carry or transfer the wearer's progress. */
public final class BodyMorphState {
    public static final String SAVE_KEY = "SscExtrasBodyMorph";
    public static final int MAX_PROGRESS = 24000;
    public interface Owner {
        BodyMorphState sscExtras$bodyMorph();
        void sscExtras$bodyMorphSnapshot(NbtCompound snapshot);
        void sscExtras$refreshMorphDimensions(net.minecraft.entity.data.TrackedData<?> data);
    }
    public record Entry(Identifier shape, int progress, int growth, int milestones, boolean independentGrowth) {
        public Entry(Identifier shape, int progress, int growth, int milestones) { this(shape, progress, growth, milestones, false); }
    }
    /** Null dye/texture means inherit the body's current natural surface. */
    public record Appearance(Integer dye, Identifier texture) {
        public Appearance { if (dye != null) dye &= 0xffffff; }
        public static final Appearance NATURAL = new Appearance(null, null);
    }
    private record Clock(Identifier source, MorphRate rate, int ticks) { }
    private final Map<Identifier, Entry> parts = new LinkedHashMap<>();
    private final Map<Identifier, Appearance> appearances = new LinkedHashMap<>();
    private final Map<Identifier, Clock> clocks = new HashMap<>();
    private boolean dirty;
    int lastTick = Integer.MIN_VALUE;

    public static BodyMorphState get(PlayerEntity player) { return ((Owner)player).sscExtras$bodyMorph(); }
    public Entry entry(Identifier part) { return parts.get(part); }
    public Map<Identifier, Entry> entries() { return Map.copyOf(parts); }
    Set<Identifier> partIds() { return parts.keySet(); }
    public Appearance appearance(Identifier part) { return appearances.getOrDefault(part, Appearance.NATURAL); }
    public Map<Identifier, Appearance> appearances() { return Map.copyOf(appearances); }
    public boolean appearance(Identifier part, Appearance value) {
        if (appearance(part).equals(value)) return false;
        if (value.equals(Appearance.NATURAL)) appearances.remove(part); else appearances.put(part, value);
        dirty = true; return true;
    }
    public int progress(Identifier part, Identifier shape) {
        var entry = parts.get(part);
        return entry != null && entry.shape.equals(shape) ? entry.progress : 0;
    }
    public boolean accepts(Identifier part, Identifier shape) {
        var entry = parts.get(part);
        return entry == null || entry.shape.equals(shape);
    }
    boolean put(Identifier part, Identifier shape, int progress) {
        return put(part, shape, progress, progress);
    }
    boolean put(Identifier part, Identifier shape, int progress, int growth) {
        var before = parts.get(part);
        return put(part, shape, progress, growth, before != null && before.independentGrowth);
    }
    boolean put(Identifier part, Identifier shape, int progress, int growth, boolean independentGrowth) {
        if (!accepts(part, shape)) return false;
        int amount = MathHelper.clamp(progress, 0, MAX_PROGRESS);
        var before = parts.get(part);
        if (amount == 0) {
            if (parts.remove(part) != null) { dirty = true; clocks.remove(part); }
        } else {
            var next = new Entry(shape, amount, MathHelper.clamp(growth, 0, MAX_PROGRESS), before == null ? 0 : before.milestones, independentGrowth);
            if (!next.equals(before)) { parts.put(part, next); dirty = true; }
        }
        return true;
    }
    void milestone(Identifier part, int bits) {
        var entry = parts.get(part);
        if (entry != null && (entry.milestones | bits) != entry.milestones) {
            parts.put(part, new Entry(entry.shape, entry.progress, entry.growth, entry.milestones | bits, entry.independentGrowth)); dirty = true;
        }
    }
    public void clear(Identifier shape) {
        parts.entrySet().removeIf(e -> {
            if (!e.getValue().shape.equals(shape)) return false;
            clocks.remove(e.getKey()); appearances.remove(e.getKey()); dirty = true; return true;
        });
    }
    int elapsed(Identifier part, Identifier source, MorphRate rate) {
        return elapsed(part, source, rate, 1);
    }
    int elapsed(Identifier part, Identifier source, MorphRate rate, int elapsedTicks) {
        var previous = clocks.get(part);
        int ticks = (previous == null || !previous.source.equals(source) || !previous.rate.equals(rate)
                ? 0 : previous.ticks) + elapsedTicks;
        clocks.put(part, new Clock(source, rate, ticks % rate.interval()));
        return ticks / rate.interval() * rate.units();
    }
    void resetClock(Identifier part) { clocks.remove(part); }
    void retainClocks(Set<Identifier> active) { clocks.keySet().retainAll(active); }
    public void write(NbtCompound root) { root.put(SAVE_KEY, snapshot()); }
    public NbtCompound snapshot() {
        var result = new NbtCompound(); result.putInt("Version", 3);
        var list = new NbtList();
        parts.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            var value = new NbtCompound();
            value.putString("Part", entry.getKey().toString()); value.putString("Shape", entry.getValue().shape.toString());
            value.putInt("Progress", entry.getValue().progress); value.putInt("Milestones", entry.getValue().milestones);
            value.putInt("Growth", entry.getValue().growth);
            if (entry.getValue().independentGrowth) value.putBoolean("IndependentGrowth", true);
            list.add(value);
        });
        result.put("Parts", list);
        var surfaces = new NbtList();
        appearances.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            var value = new NbtCompound(); value.putString("Part", entry.getKey().toString());
            if (entry.getValue().dye != null) value.putInt("Dye", entry.getValue().dye);
            if (entry.getValue().texture != null) value.putString("Texture", entry.getValue().texture.toString());
            surfaces.add(value);
        });
        result.put("Appearance", surfaces); return result;
    }
    public void read(NbtCompound root) { readSnapshot(root.getCompound(SAVE_KEY)); }
    public void readSnapshot(NbtCompound snapshot) {
        parts.clear(); appearances.clear(); clocks.clear(); lastTick = Integer.MIN_VALUE;
        var list = snapshot.getList("Parts", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) {
            var value = list.getCompound(i);
            var part = Identifier.tryParse(value.getString("Part")); var shape = Identifier.tryParse(value.getString("Shape"));
            int progress = MathHelper.clamp(value.getInt("Progress"), 0, MAX_PROGRESS);
            // Unknown, well-formed IDs survive saves. Their absent provider cannot render or advance them.
            if (part != null && shape != null && progress > 0)
                parts.put(part, new Entry(shape, progress, value.contains("Growth")
                        ? MathHelper.clamp(value.getInt("Growth"), 0, MAX_PROGRESS) : progress, value.getInt("Milestones"), value.getBoolean("IndependentGrowth")));
        }
        var surfaces = snapshot.getList("Appearance", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < surfaces.size(); i++) {
            var value = surfaces.getCompound(i); var part = Identifier.tryParse(value.getString("Part"));
            var appearance = new Appearance(value.contains("Dye", NbtElement.NUMBER_TYPE) ? value.getInt("Dye") : null,
                    value.contains("Texture") ? Identifier.tryParse(value.getString("Texture")) : null);
            if (part != null && !appearance.equals(Appearance.NATURAL)) appearances.put(part, appearance);
        }
        dirty = true;
    }
    public void copyFrom(BodyMorphState old, PlayerEntity player, boolean alive) {
        readSnapshot(old.snapshot());
        if (!alive) parts.entrySet().removeIf(entry -> {
            var shape = BodyMorphs.shape(entry.getValue().shape);
            return shape != null && !shape.retainOnDeath().test(player);
        });
        if (!alive) appearances.keySet().removeIf(part -> BodyParts.get(part) != null && !parts.containsKey(part));
    }
    public void sync(PlayerEntity player) {
        if (!player.getWorld().isClient && dirty) {
            ((Owner)player).sscExtras$bodyMorphSnapshot(snapshot()); dirty = false;
            BodyMorphs.changed(player);
        }
    }
}
