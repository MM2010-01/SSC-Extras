package sscextras.events.drakes;

import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Box;
import java.util.Comparator;
import sscextras.entities.drakes.DrakeVisitorEntity;
import sscextras.entities.drakes.MountMarket;
import sscextras.structures.drakes.DrakeStableLayout;
import sscextras.compat.BondOfTheBeastCompat;
import sscextras.entities.drakes.DrakeDialogue;
import sscextras.entities.drakes.DrakeFaction;
import sscextras.entities.drakes.DrakeMounts;
import sscextras.entities.drakes.DrakeRiding;
import sscextras.entities.drakes.DrakeStableNavigation;

public final class DrakeRoaming {
    public static final int RANGE = 64;
    public static final int ESCAPE_HINT_TICKS = 30 * 20;
    private DrakeRoaming() { }

    static boolean mustReturn(PlayerEntity player, DrakeOutpostOwnership.Claim claim) {
        return claim.soulbound && player.isAlive() && !player.isCreative() && !player.isSpectator()
                && !player.isSleeping() && !player.hasVehicle() && !player.hasPassengers()
                && !claim.awaitingRespawn && DrakeMounts.drake(player)
                && claim.world.equals(player.getWorld().getRegistryKey()) && !DrakeSoulbinding.ritualActive(player)
                && !DrakeCaptureGoal.near(claim.stable, player.getPos(),
                        DrakeStableLayout.roamRange(claim.stable) - (claim.returning ? 2 : 0));
    }

    public static boolean canSee(PillagerEntity pillager, PlayerEntity player) {
        double range = pillager.getAttributeValue(EntityAttributes.GENERIC_FOLLOW_RANGE);
        return pillager.isAlive() && !pillager.isAiDisabled()
                && (!pillager.hasVehicle() || DrakeBattleGoal.of(pillager).pursuing(player))
                && pillager.squaredDistanceTo(player) <= range * range && pillager.getVisibilityCache().canSee(player);
    }

    static void tick(PlayerEntity player, DrakeOutpostOwnership.Claim claim) {
        if (MountMarket.get(player.getServer()).busy(player)) return;
        if (claim.pursuit != null) claim.pursuit.active();
        if (escapeHint(player, claim)) return;
        if (!player.isAlive() || player.isCreative() || player.isSpectator() || !DrakeMounts.drake(player)
                || !claim.world.equals(player.getWorld().getRegistryKey()) || player.hasPassengers()) {
            claim.seenSince = -1; claim.witness = claim.escort = 0;
            claim.outside = claim.spotted = claim.warnedEdge = false;
            return;
        }
        escort(player, claim);
        boolean inside = DrakeCaptureGoal.near(claim.stable, player.getPos(), DrakeStableLayout.roamRange(claim.stable));
        boolean edge = inside && !DrakeCaptureGoal.near(claim.stable, player.getPos(), DrakeStableLayout.roamRange(claim.stable) - 8);
        if (edge && !claim.warnedEdge && !claim.outside && player.getWorld().isDay()) hint(player, "roam_edge");
        claim.warnedEdge = edge;
        if (claim.soulbound) {
            claim.outside = !inside; claim.spotted = false;
            claim.seenSince = -1; claim.witness = 0;
            return;
        }
        long time = player.getWorld().getTime();
        if (inside && !edge) {
            claim.outside = claim.spotted = false;
            claim.seenSince = -1; claim.witness = 0;
            return;
        }
        if (!inside && !claim.outside && time >= claim.nextOutsideHint) {
            hint(player, "roam_outside"); claim.nextOutsideHint = time + 600;
        }
        claim.outside = !inside;
        if (inside) { claim.spotted = false; claim.seenSince = -1; }
        if (!claim.tryingToEscape && DrakeLeashing.holder(player) instanceof PillagerEntity holder
                && claim.escort == holder.getId()) {
            claim.spotted = false; claim.seenSince = -1;
            return;
        }
        var previous = player.getWorld().getEntityById(claim.witness);
        PillagerEntity witness = previous instanceof PillagerEntity pillager && tracking(pillager, player, claim)
                && time < claim.recallUntil ? pillager : null;
        if (witness == null) {
            claim.seenSince = -1; claim.witness = 0;
            var escort = player.getWorld().getEntityById(claim.escort);
            if (escort instanceof PillagerEntity pillager && canSee(pillager, player)) witness = pillager;
            else {
                if (time % 20 != 0) return;
                witness = player.getWorld().getEntitiesByClass(PillagerEntity.class, player.getBoundingBox().expand(64),
                        pillager -> canSee(pillager, player) && belongs(pillager, claim)).stream()
                        .min(Comparator.comparingDouble(player::squaredDistanceTo)).orElse(null);
            }
        }
        if (witness == null) { claim.seenSince = -1; claim.witness = 0; return; }
        claim.witness = witness.getId();
        if (!witness.getVisibilityCache().canSee(player)) { claim.seenSince = -1; return; }
        claim.recallUntil = time + 1200;
        if (inside) return;
        if (!claim.spotted) { hint(player, "roam_spotted"); claim.spotted = true; }
        if (claim.seenSince < 0) claim.seenSince = time;
        if (!claim.tryingToEscape && time - claim.seenSince >= 100) {
            claim.tryingToEscape = true;
            DrakeOutpostOwnership.get(player.getServer()).markDirty();
            hint(player, "escape_marked");
            DrakeDialogue.say(player, "escape_seen");
        }
        if (claim.tryingToEscape && claim.pursuit == null) {
            var stable = ((DrakeStableNavigation)witness.getNavigation()).stable();
            if (stable != null) DrakeEscapePursuit.alert(witness, player, stable);
        }
    }

    private static boolean escapeHint(PlayerEntity player, DrakeOutpostOwnership.Claim claim) {
        if (!player.isAlive() || player.isCreative() || player.isSpectator()
                || claim.soulbound || claim.feral || claim.returning || player.hasVehicle() || player.hasPassengers() || claim.awaitingRespawn
                || DrakeSoulbinding.ritualActive(player)
                || claim.world.equals(player.getWorld().getRegistryKey())
                    && DrakeCaptureGoal.near(claim.stable, player.getPos(), DrakeStableLayout.roamRange(claim.stable))) {
            claim.escapeOutsideSince = -1; claim.escapeHinted = false;
            return false;
        }
        long time = player.getServer().getOverworld().getTime();
        if (claim.escapeOutsideSince < 0) claim.escapeOutsideSince = time;
        if (claim.escapeHinted || time - claim.escapeOutsideSince < ESCAPE_HINT_TICKS
                || time % 20 != 0 || DrakeLeashing.attached(player) || pursued(player)) return false;
        claim.escapeHinted = true;
        DrakeOutpostOwnership.escape(player);
        return true;
    }

    static boolean pursued(PlayerEntity player) {
        if (DrakeLeashing.holder(player) instanceof PillagerEntity holder && holder.isAlive()) return true;
        var claim = DrakeOutpostOwnership.claim(player);
        if (claim != null && claim.pursuit != null && claim.pursuit.active()) return true;
        return !player.getWorld().getEntitiesByClass(PillagerEntity.class,
                player.getBoundingBox().expand(DrakeCaptureGoal.RANGE * 2 + 24), guard -> {
                    if (!guard.isAlive() || guard.isAiDisabled()) return false;
                    var capture = ((DrakeCaptureGoal.Captor)guard).sscExtras$captureGoal();
                    var battle = DrakeBattleGoal.of(guard);
                    return capture != null && capture.quarry() == player && capture.shouldContinue()
                            || battle != null && battle.pursuing(player) && battle.shouldContinue()
                            || ((DrakeFaction.EquipmentDisplay)guard).sscExtras$recruiting() == player
                            || following(guard) == player;
                }).isEmpty();
    }

    private static boolean tracking(PillagerEntity pillager, PlayerEntity player, DrakeOutpostOwnership.Claim claim) {
        int range = DrakeStableLayout.captureRange(claim.stable);
        return pillager.isAlive() && !pillager.isAiDisabled()
                && (!pillager.hasVehicle() || DrakeBattleGoal.of(pillager).pursuing(player))
                && pillager.squaredDistanceTo(player) <= range * range
                && belongs(pillager, claim);
    }

    private static boolean roaming(PlayerEntity player, DrakeOutpostOwnership.Claim claim) {
        return player.isAlive() && !player.isCreative() && !player.isSpectator() && !player.isSleeping()
                && DrakeMounts.ready(player) && claim.world.equals(player.getWorld().getRegistryKey())
                && !DrakeCaptureGoal.recallTime(player.getWorld()) && !player.hasVehicle() && !player.hasPassengers()
                && !mustReturn(player, claim) && !claim.returning && !DrakeBattleGoal.assigned(player) && !DrakeSoulbinding.ritualActive(player)
                && !BondOfTheBeastCompat.hasOwner(player)
                && (!DrakeLeashing.attached(player) || !claim.tryingToEscape
                    && DrakeLeashing.holder(player) instanceof PillagerEntity holder && belongs(holder, claim));
    }

    private static void escort(PlayerEntity player, DrakeOutpostOwnership.Claim claim) {
        if (!roaming(player, claim)) { claim.escort = 0; return; }
        if (DrakeLeashing.holder(player) instanceof PillagerEntity holder) {
            claim.escort = escortAvailable(holder, player, claim, true) ? holder.getId() : 0;
            return;
        }
        var previous = player.getWorld().getEntityById(claim.escort);
        if (previous instanceof PillagerEntity guard && escortAvailable(guard, player, claim, true)) return;
        boolean replaced = claim.escort != 0;
        claim.escort = 0;
        long time = player.getWorld().getTime();
        if (!replaced && time < claim.nextEscortSearch) return;
        claim.nextEscortSearch = time + 20;
        var guard = player.getWorld().getEntitiesByClass(PillagerEntity.class,
                Box.from(claim.stable).expand(DrakeStableLayout.captureRange(claim.stable)), candidate ->
                        escortAvailable(candidate, player, claim, false) && following(candidate) == null).stream()
                .min(Comparator.comparingDouble(player::squaredDistanceTo)).orElse(null);
        if (guard != null) claim.escort = guard.getId();
    }

    private static boolean escortAvailable(PillagerEntity guard, PlayerEntity player, DrakeOutpostOwnership.Claim claim, boolean defending) {
        return DrakeSoulbinding.available(guard, defending && DrakeRiding.canCarryPillager(player))
                && DrakeSoulbinding.attendee(guard) == null && belongs(guard, claim)
                && DrakeCaptureGoal.near(claim.stable, player.getPos());
    }

    public static PlayerEntity following(PillagerEntity pillager) {
        for (var player : pillager.getWorld().getPlayers()) {
            if (MountMarket.get(player.getServer()).busy(player)) continue;
            var claim = DrakeOutpostOwnership.claim(player);
            if (claim == null) continue;
            if (claim.tryingToEscape) continue;
            if (claim.escort == pillager.getId() && roaming(player, claim) && escortAvailable(pillager, player, claim, true)) return player;
            if ((claim.outside || claim.warnedEdge) && !DrakeLeashing.attached(player) && claim.witness == pillager.getId()
                    && player.getWorld().getTime() < claim.recallUntil && tracking(pillager, player, claim)) return player;
        }
        return null;
    }

    private static boolean belongs(PillagerEntity pillager, DrakeOutpostOwnership.Claim claim) {
        if (pillager instanceof DrakeVisitorEntity) return false;
        var stable = ((DrakeStableNavigation)pillager.getNavigation()).stable();
        return stable != null && claim.matches(pillager.getWorld(), stable);
    }

    private static void hint(PlayerEntity player, String key) {
        player.sendMessage(Text.translatable("message.ssc-extras.drake." + key).formatted(Formatting.YELLOW), false);
    }
}
