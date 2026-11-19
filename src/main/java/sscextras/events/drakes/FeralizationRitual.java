package sscextras.events.drakes;

import net.minecraft.item.ItemStack;
import sscextras.items.drakes.BeastizationCatalyst;
import sscextras.entities.drakes.EarthenDrake;

public final class FeralizationRitual extends SoulRitual {
    public FeralizationRitual(DrakeRitualCheckpoint checkpoint) { super(checkpoint, 3); }
    @Override public String hintPrefix() { return "punishment"; }
    @Override protected String feederSlot() { return "guide"; }
    @Override protected ItemStack catalyst() { return new ItemStack(BeastizationCatalyst.ITEM); }
    @Override protected boolean feedBeforeProgress(Context context) {
        boolean intActive = sscextras.entities.player.MentalProgression.eligible(context.player());
        boolean unfinished = EarthenDrake.stage(context.player()) < 3
                || intActive && sscextras.entities.player.PlayerMind.points(context.player()) > -50;
        int required = ticks() >= 300
                ? intActive ? checkpoint.catalystsFed + (unfinished ? 1 : 0)
                    : Math.max(9, checkpoint.catalystsFed + (unfinished ? 1 : 0))
                : intActive && !unfinished ? checkpoint.catalystsFed : Math.min(4, ticks() / 60);
        if (checkpoint.catalystsFed < required) {
            if (!feed(context)) return false;
            if (checkpoint.catalystsFed < required || ticks() >= 300 && unfinished) { feed(context); return false; }
        }
        return true;
    }
    @Override public void complete(Context context) { DrakeSoulbinding.completeSoul(context.player(), context.claim(), true); }
}
