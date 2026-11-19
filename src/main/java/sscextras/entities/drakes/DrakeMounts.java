package sscextras.entities.drakes;

import net.minecraft.entity.player.PlayerEntity;
import sscextras.entities.player.bodymorph.Claws;
import sscextras.entities.player.bodymorph.MoldedDrake;

/** Mount admission is separate from Earthen Drake powers, transformation and soulbinding. */
public final class DrakeMounts {
    private DrakeMounts() { }

    public static boolean drake(PlayerEntity player) {
        return EarthenDrake.stage(player) >= 0 || MoldedDrake.active(player);
    }

    public static boolean ready(PlayerEntity player) {
        return EarthenDrake.stage(player) >= 2 || MoldedDrake.active(player);
    }

    /** One course for a clawless morph; an active course or existing claws need no further serving. */
    public static boolean needsClawthorn(PlayerEntity player) {
        return MoldedDrake.active(player) && !player.hasStatusEffect(Claws.GROWING)
                && Claws.GROWING.canGrow(player) && Claws.present(player).isEmpty();
    }
}
