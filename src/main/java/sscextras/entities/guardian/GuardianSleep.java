package sscextras.entities.guardian;

import static net.minecraft.SharedConstants.TICKS_PER_IN_GAME_DAY;
import net.minecraft.advancement.criterion.Criteria;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.stat.Stats;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import sscextras.entities.golem.DrakeGolemBody;
import sscextras.blocks.pedestal.DrakePedestal;
import sscextras.blocks.pedestal.GuardianPedestal;

public final class GuardianSleep {
    private GuardianSleep() { }
    public static boolean daytime(PlayerEntity player) {
        return RuneboundGuardian.stage(player) >= 1 && RuneboundGuardian.state(player).daySleep && player.isSleeping();
    }
    public static boolean statue(PlayerEntity player) {
        return player.isSleeping() && pedestalRest(player);
    }
    private static boolean pedestalRest(PlayerEntity player) {
        var drake = DrakeGolemBody.get(player);
        return drake != null ? drake.resting()
                : RuneboundGuardian.stage(player) >= 1 && RuneboundGuardian.state(player).pedestalSleeping;
    }
    /** Shared native-sleep anchor; does not admit a new rest or change the form's pose policy. */
    public static Vec3d position(PlayerEntity player, BlockPos corner) {
        if (corner == null || !pedestalRest(player)) return null;
        return DrakeGolemBody.get(player) != null
                ? DrakePedestal.intact(player.getWorld(), corner) ? DrakePedestal.position(corner, player.getWorld().getBlockState(corner)) : null
                : GuardianPedestal.intact(player.getWorld(), corner) ? GuardianPedestal.position(corner) : null;
    }
    public static boolean canSleepNow(PlayerEntity player) {
        return RuneboundGuardian.stage(player) < 2 || player.getWorld().isDay();
    }
    public static boolean pedestal(ServerPlayerEntity player, BlockPos corner) {
        var world = player.getServerWorld();
        PlayerEntity.SleepFailureReason failure = null;
        if (RuneboundGuardian.stage(player) < 1 || player.isSleeping() || !player.isAlive() || player.isSpectator()) return false;
        if (!world.getDimension().natural()) failure = PlayerEntity.SleepFailureReason.NOT_POSSIBLE_HERE;
        else if (!intactAndNear(player, corner)) failure = PlayerEntity.SleepFailureReason.TOO_FAR_AWAY;
        else if (!canSleepNow(player)) { player.sendMessage(Text.translatable("message.ssc-extras.guardian.day_sleep"), true); return false; }
        else if (player.hasVehicle() || player.hasPassengers() || !world.isSpaceEmpty(player,
                player.getDimensions(EntityPose.STANDING).getBoxAt(GuardianPedestal.position(corner)))) failure = PlayerEntity.SleepFailureReason.OBSTRUCTED;
        else if (!player.isCreative() && !world.getEntitiesByClass(HostileEntity.class, new Box(corner).expand(8, 5, 8),
                entity -> entity.isAngryAt(player)).isEmpty()) failure = PlayerEntity.SleepFailureReason.NOT_SAFE;
        if (failure != null) {
            if (failure.getMessage() != null) player.sendMessage(failure.getMessage(), true);
            return false;
        }
        var state = RuneboundGuardian.state(player);
        state.pedestalSleeping = true; state.daySleep = world.isDay(); state.sleepTicks = 0;
        sleep(player, corner);
        state.sync(); return true;
    }
    private static void sleep(ServerPlayerEntity player, BlockPos corner) {
        player.sleep(corner); player.setPosition(position(player, corner)); player.setOnGround(true);
        player.setPose(EntityPose.STANDING);
        player.incrementStat(Stats.SLEEP_IN_BED); Criteria.SLEPT_IN_BED.trigger(player);
        player.getServerWorld().updateSleepingPlayers();
    }
    private static boolean intactAndNear(PlayerEntity player, BlockPos corner) {
        return GuardianPedestal.intact(player.getWorld(), corner) && player.squaredDistanceTo(GuardianPedestal.position(corner)) <= 16;
    }
    public static void tick(ServerPlayerEntity player) {
        var state = RuneboundGuardian.state(player);
        var drake = DrakeGolemBody.get(player);
        if (drake == null || !drake.resting()) state.drakeSleepDay = Long.MIN_VALUE;
        long day = Math.floorDiv(player.getWorld().getTimeOfDay(), TICKS_PER_IN_GAME_DAY);
        if (drake != null && drake.resting() && !player.isSleeping() && player.isAlive() && !player.isSpectator()
                && !player.hasVehicle() && !player.hasPassengers() && player.getWorld().getDimension().natural()
                && !player.getWorld().isDay() && player.isOnGround() && state.drakeSleepDay != day) {
            var corner = DrakePedestal.beneath(player);
            if (corner != null) { state.drakeSleepDay = day; sleep(player, corner); }
        }
        if (!player.isSleeping()) {
            if (state.pedestalSleeping || state.daySleep) { state.pedestalSleeping = state.daySleep = false; state.sleepTicks = 0; state.sync(); }
            return;
        }
        if (statue(player)) {
            var pos = player.getSleepingPosition().orElse(null);
            var at = position(player, pos);
            if (at == null) { player.wakeUp(); return; }
            player.setPose(EntityPose.STANDING); player.setPosition(at); player.setOnGround(true);
        }
    }
    public static long skipTarget(ServerWorld world, long vanillaTarget) {
        if (world.isDay() && world.getPlayers().stream().anyMatch(GuardianSleep::daytime))
            return Math.floorDiv(world.getTimeOfDay(), TICKS_PER_IN_GAME_DAY) * TICKS_PER_IN_GAME_DAY + 13000;
        return vanillaTarget;
    }
    public static boolean canSkipDay(PlayerEntity player) {
        var body = DrakeGolemBody.get(player);
        return body != null && body.resting() && player.isAlive() && !player.isSpectator()
                && !player.hasVehicle() && !player.hasPassengers() && player.getWorld().getDimension().natural()
                && player.getWorld().getGameRules().getBoolean(net.minecraft.world.GameRules.DO_DAYLIGHT_CYCLE)
                && DrakePedestal.beneath(player) != null;
    }
    public static boolean nextDay(ServerPlayerEntity player, long expectedDay) {
        var world = player.getServerWorld();
        long day = Math.floorDiv(world.getTimeOfDay(), TICKS_PER_IN_GAME_DAY);
        if (day != expectedDay || !canSkipDay(player) || player.isDisconnected()
                || player.getServer().getCurrentPlayerCount() != 1 || !player.getServer().getPlayerManager().getPlayerList().contains(player)
                || sscextras.events.farm.FarmCommands.ritualActive(player)) return false;
        var form = sscextras.entities.golem.AbstractGolemForm.get(player);
        if (form == null || !form.canRechargeHere(player)) return false;
        if (sscextras.events.farm.FarmLabor.accountEligible(player))
            sscextras.events.farm.FarmLabor.bill(player, sscextras.events.farm.FarmLabor.account(player));
        long morning = (day + 1) * TICKS_PER_IN_GAME_DAY;
        skipped(world, morning);
        world.setTimeOfDay(morning);
        if (world.isRaining() && world.getGameRules().getBoolean(net.minecraft.world.GameRules.DO_WEATHER_CYCLE))
            world.setWeather(0, 0, false, false);
        if (player.isSleeping()) player.wakeUp();
        return true;
    }
    public static void skipped(ServerWorld world, long target) {
        long amount = Math.max(0, target - world.getTimeOfDay());
        for (var player : world.getPlayers()) {
            var state = RuneboundGuardian.state(player);
            if (state.rechargeOnPedestal(amount)) state.sync();
        }
    }
}
