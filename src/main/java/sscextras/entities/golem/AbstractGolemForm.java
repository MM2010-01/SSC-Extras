package sscextras.entities.golem;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.NormalForm;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;

/** SSC form definition. Per-body core and energy operations are exposed by Golem.of(entity). */
public abstract class AbstractGolemForm extends NormalForm {
    protected AbstractGolemForm(Identifier id) { super(id); }
    /** -1 opts out; stages 2/3 replace hunger, and stage 3 carries a physical soul core. */
    public int golemStage() { return -1; }
    public double reserveCapacity() { return 0; }
    public boolean onPedestal(PlayerEntity player) { return false; }
    /** Validate this form's charging surface and any access rules before drawing power. */
    public boolean canRechargeHere(ServerPlayerEntity player) { return onPedestal(player); }
    public boolean resting(PlayerEntity player) { return statue(player); }
    public boolean sunlightDrainsEnergy() { return true; }
    public boolean canPowerOn(PlayerEntity player) { return true; }
    public boolean supportsStatueControl() { return false; }
    public boolean statue(PlayerEntity player) { return false; }
    public boolean toggleStatue(ServerPlayerEntity player) { return false; }
    /** Update any form-owned absolute facing after the common saved pose is turned. */
    public void turnStatue(PlayerEntity player, float yaw) { }
    public static AbstractGolemForm get(PlayerEntity player) {
        if (sscextras.entities.guardian.CarvedBody.of(player) != null) return sscextras.entities.guardian.CarvedGolemForm.INSTANCE;
        return sscextras.entities.player.SscForms.master(FormUtils.getPlayerForm(player)) instanceof AbstractGolemForm form ? form : null;
    }
    public static int stage(PlayerEntity player) { var form = get(player); return form == null ? -1 : form.golemStage(); }
}
