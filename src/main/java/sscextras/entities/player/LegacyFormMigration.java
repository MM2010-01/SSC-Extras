package sscextras.entities.player;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.IForm;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;

/** Converts only recoverable 1.9 form history and moon state before native component loading. */
public final class LegacyFormMigration {
    private LegacyFormMigration() { }

    public static void migrate(NbtCompound form) {
        if (!form.contains("currentForm", NbtElement.STRING_TYPE)) return;
        // Native 1.10 otherwise lets leftover currentForm override nowFormID during readFromNbt.
        if (form.contains("nowFormID", NbtElement.STRING_TYPE) || form.contains("no_form_id")) {
            form.remove("currentForm");
            return;
        }
        String currentID = form.getString("currentForm");
        IForm current = parse(currentID);
        IForm previous = parse(form.getString("previousForm"));
        form.putString("nowFormID", currentID);
        form.remove("currentForm");
        if (!form.contains("formHistory") && current != null) {
            NbtList history = new NbtList();
            if (previous != null && !previous.isEquals(current)) history.add(NbtString.of(previous.getFormID().toString()));
            history.add(NbtString.of(current.getFormID().toString()));
            form.put("formHistory", history);
        }
        if (form.contains("isCursedMoonApplied")) return;
        boolean active = form.getBoolean("moonEffectApplied") && !form.getBoolean("endMoonEffectApplied");
        form.putBoolean("isCursedMoonApplied", active);
        if (!form.contains("lastTransformByCure")) form.putBoolean("lastTransformByCure", form.getBoolean("isByCure"));
        if (!active || !form.getBoolean("isByCursedMoon") || form.getBoolean("isByCure") || current == null) return;
        IForm restore = dawnForm(current, previous, form.getBoolean("isRegressedFromFinal"));
        if (restore != null && !form.contains("BeforeCursedMoonAppliedForm") && !form.contains("AfterCursedMoonAppliedForm")) {
            form.putString("BeforeCursedMoonAppliedForm", restore.getFormID().toString());
            form.putString("AfterCursedMoonAppliedForm", current.getFormID().toString());
        }
    }

    private static IForm parse(String id) {
        Identifier parsed = Identifier.tryParse(id);
        return parsed == null ? null : FormUtils.parseForm(parsed, null);
    }

    private static IForm dawnForm(IForm current, IForm previous, boolean regressed) {
        // Exact 1.9 handleMoonEndTransform switch, expressed in Extras' existing stage convention.
        int stage = SscForms.stage(current);
        if (stage == 0 && !regressed) return RegPlayerForms.ORIGINAL_SHIFTER;
        int targetStage = stage == 0 ? 2 : stage == 1 ? 0 : stage == 2 ? 1 : -1;
        var group = current.getFormGroup();
        if (targetStage < 0 || group == null) return null;
        if (previous != null && previous.getFormGroup() == group && SscForms.stage(previous) == targetStage) return previous;
        var candidates = group.getFormWeightList(targetStage + 1);
        IForm only = null;
        if (candidates != null) for (var candidate : candidates) {
            if (candidate.getLeft() == null || candidate.getLeft() <= 0 || candidate.getRight() == null) continue;
            if (only != null && !only.isEquals(candidate.getRight())) return null;
            only = candidate.getRight();
        }
        return only;
    }
}
