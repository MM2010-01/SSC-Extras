package sscextras.client;

import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.player_form.IForm;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.PlayerFormComponent;
import net.onixary.shapeShifterCurseFabric.player_form.utils.InstinctUtils;
import sscextras.entities.player.instinct.CreatureInstinct;
import sscextras.entities.player.instinct.InstinctTarget;
import sscextras.items.cuffs.MetalCuffs;

public final class InstinctGainFeedback {
    private PlayerFormComponent previous;
    private IForm previousForm;
    private float previousValue;
    private double previousBlockedGain;
    private int previousTick, until;
    private float rate, cooldown, baseRate;
    private boolean suppressed;

    public void update(PlayerEntity player, PlayerFormComponent instinct) {
        var form = FormUtils.getPlayerForm(player);
        suppressed = MetalCuffs.isSuppressing(player);
        cooldown = CreatureInstinct.cooldownRate(player, instinct);
        baseRate = InstinctUtils.getBaseInstinctRate(player);
        int tick = player.age;
        double blockedGain = ((InstinctTarget) instinct).sscExtras$getBlockedGain();
        float blockedChange = (float) Math.max(0, blockedGain - previousBlockedGain);
        float change = instinct.instinctValue - previousValue;
        if (blockedChange > 0) change = Math.max(0, change) + blockedChange;
        if (previous != instinct || previousForm != form || tick < previousTick || blockedGain < previousBlockedGain || change < -0.001f) {
            rate = 0;
            until = tick;
        } else {
            if (tick >= until) rate = 0;
            float extra = change - Math.max(0, instinct.instinctRate) * Math.max(1, tick - previousTick);
            if (extra > 0.001f) {
                rate = Math.max(rate, Math.max(0, instinct.instinctRate) + extra / 20);
                until = tick + 20;
            }
        }
        previous = instinct;
        previousForm = form;
        previousValue = instinct.instinctValue;
        previousBlockedGain = blockedGain;
        previousTick = tick;
    }

    public boolean increasing(PlayerFormComponent instinct) {
        float attempted = ((InstinctTarget) instinct).sscExtras$getAttemptedRate();
        return rate > 0 || attempted > baseRate + 0.000001f || suppressed && attempted > 0;
    }
    public boolean decreasing(PlayerFormComponent instinct) {
        float attempted = ((InstinctTarget) instinct).sscExtras$getAttemptedRate();
        return rate <= 0 && attempted < 0 && attempted - cooldown < -0.000001f;
    }
    public float rate(PlayerFormComponent instinct) {
        float attempted = ((InstinctTarget) instinct).sscExtras$getAttemptedRate();
        return rate > 0 ? Math.max(rate, attempted) : attempted;
    }
}
