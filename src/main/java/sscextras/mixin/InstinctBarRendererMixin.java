package sscextras.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.World;
import net.onixary.shapeShifterCurseFabric.player_form.IForm;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.InstinctBarRenderer;
import net.onixary.shapeShifterCurseFabric.player_form.utils.PlayerFormComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.player.instinct.CreatureInstinct;
import sscextras.client.CuffDurabilityOutline;
import sscextras.client.InstinctGainFeedback;

@Mixin(value = InstinctBarRenderer.class, remap = false)
public abstract class InstinctBarRendererMixin {
    @Unique private final InstinctGainFeedback sscExtras$gainFeedback = new InstinctGainFeedback();

    @Inject(method = "updateBarTextures", at = @At("HEAD"))
    private void sscExtras$trackGain(PlayerEntity player, CallbackInfo ci) {
        sscExtras$gainFeedback.update(player, PlayerFormComponent.COMPONENT.get(player));
    }

    @Redirect(method = "updateBarTextures", at = @At(value = "FIELD", target =
            "Lnet/onixary/shapeShifterCurseFabric/player_form/utils/PlayerFormComponent;instinctRate:F"))
    private float sscExtras$gainColor(PlayerFormComponent instinct) {
        if (!sscExtras$gainFeedback.increasing(instinct) && !sscExtras$gainFeedback.decreasing(instinct)) return 0;
        return sscExtras$gainFeedback.rate(instinct);
    }

    @Redirect(method = {"render", "renderInstinctBar"}, at = @At(value = "INVOKE", target =
            "Lnet/onixary/shapeShifterCurseFabric/player_form/utils/FormUtils$FlagData;hasFlag(Lnet/onixary/shapeShifterCurseFabric/player_form/IForm;)Z"))
    private boolean sscExtras$progressionGauge(FormUtils.FlagData flag, IForm form) {
        if (flag == FormUtils.NoInstinct && RegPlayerForms.ORIGINAL_SHIFTER.isEquals(form)) return false;
        PlayerEntity player = MinecraftClient.getInstance().player;
        if (flag == FormUtils.LockInstinct && player != null && CreatureInstinct.permanentTarget(player) != null) return false;
        return flag.hasFlag(form);
    }

    @Redirect(method = "renderInstinctBar", at = @At(value = "INVOKE", target =
            "Lnet/onixary/shapeShifterCurseFabric/cursed_moon/CursedMoon;isInCursedMoon"))
    private boolean sscExtras$removeMoonLock(World world) { return false; }

    @Inject(method = "renderInstinctBar", at = @At("TAIL"))
    private void sscExtras$cuffDurability(DrawContext context, float tickDelta, int x, int y,
            PlayerEntity player, CallbackInfo ci) {
        CuffDurabilityOutline.render(context, x, y, player);
    }
}
