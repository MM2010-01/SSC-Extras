package sscextras.entities.player;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;

/** Converts legacy player component payloads before CCA reads them or discards retired keys. */
public final class LegacyInstinctMigration {
    public static final String LEGACY_KEY = "shape-shifter-curse:player_instinct_component";
    public static final String FORM_KEY = "shape-shifter-curse:player_form";
    private LegacyInstinctMigration() { }

    public static void migratePlayerNbt(NbtCompound playerNbt) {
        if (playerNbt.contains("cardinal_components", NbtElement.COMPOUND_TYPE)) {
            NbtCompound components = playerNbt.getCompound("cardinal_components");
            if (!components.contains(LEGACY_KEY, NbtElement.COMPOUND_TYPE)
                    && !components.contains(FORM_KEY, NbtElement.COMPOUND_TYPE)) return;
            NbtCompound form = components.getCompound(FORM_KEY);
            if (components.contains(LEGACY_KEY, NbtElement.COMPOUND_TYPE)) migrate(components.getCompound(LEGACY_KEY), form);
            LegacyFormMigration.migrate(form);
            components.put(FORM_KEY, form);
            components.remove(LEGACY_KEY);
        } else if (playerNbt.contains("cardinal_components", NbtElement.LIST_TYPE)) {
            NbtList components = playerNbt.getList("cardinal_components", NbtElement.COMPOUND_TYPE);
            NbtCompound legacy = null, form = null;
            for (int i = 0; i < components.size(); i++) {
                NbtCompound component = components.getCompound(i);
                if (LEGACY_KEY.equals(component.getString("componentId"))) legacy = component;
                if (FORM_KEY.equals(component.getString("componentId"))) form = component;
            }
            if (legacy == null && form == null) return;
            if (form == null) {
                form = new NbtCompound();
                form.putString("componentId", FORM_KEY);
                components.add(form);
            }
            if (legacy != null) migrate(legacy, form);
            LegacyFormMigration.migrate(form);
            for (int i = components.size() - 1; i >= 0; i--)
                if (LEGACY_KEY.equals(components.getCompound(i).getString("componentId"))) components.remove(i);
        }
    }

    private static void migrate(NbtCompound legacy, NbtCompound form) {
        // A 1.10 payload is authoritative. Never reapply a leftover 1.9 gauge or queue.
        if (form.contains("instinctValue", NbtElement.NUMBER_TYPE)) return;
        form.putFloat("instinctValue", legacy.getFloat("instinctValue"));
        // The first native tick computes an accepted rate using the player's current equipment.
        form.putFloat("instinctRate", 0);
        form.putFloat("ssc_extras:attempted_rate", legacy.getFloat("currentInstinctRate"));
        if (legacy.contains("ssc_extras:target", NbtElement.STRING_TYPE))
            form.putString("ssc_extras:target", legacy.getString("ssc_extras:target"));
        form.putDouble("ssc_extras:blocked_gain", legacy.getDouble("ssc_extras:blocked_gain"));
        NbtCompound effects = new NbtCompound();
        NbtList sustained = legacy.getList("sustainedEffects", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < sustained.size(); i++) {
            NbtCompound old = sustained.getCompound(i);
            int remaining = old.getInt("remain_duration");
            if (remaining <= 0) continue;
            // 1.9 serialized every effect ID as 'instinct'; retain each entry under a unique valid ID.
            String id = "ssc-extras:legacy_sustained_" + i;
            NbtCompound effect = new NbtCompound();
            effect.putString("id", id);
            effect.putFloat("value", old.getFloat("value"));
            effect.putInt("duration", remaining);
            effects.put(id, effect);
        }
        form.put("instinctEffects", effects);
        NbtList immediate = legacy.getList("immediateEffects", NbtElement.COMPOUND_TYPE);
        if (!immediate.isEmpty()) form.put("ssc_extras:legacy_immediate_effects", immediate.copy());
    }
}
