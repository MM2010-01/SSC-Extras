package sscextras.events.drakes;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ai.goal.CrossbowAttackGoal;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.decoration.LeashKnotEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.onixary.shapeShifterCurseFabric.util.AttackEntityDataTracker;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import sscextras.entities.drakes.StableDrakeEntity;
import sscextras.items.drakes.DrakeEquipment;
import sscextras.structures.drakes.DrakeStableLayout;
import sscextras.structures.drakes.DrakeStablePiece;
import sscextras.compat.BondOfTheBeastCompat;
import sscextras.entities.drakes.DrakeDialogue;
import sscextras.entities.drakes.DrakeFaction;
import sscextras.entities.drakes.DrakeRiding;
import sscextras.entities.drakes.DrakeStableNavigation;
import sscextras.items.drakes.BlindingRein;

public final class DrakeBattleGoal extends Goal {
    public interface Rider { DrakeBattleGoal sscExtras$battleGoal(); }
    private enum Phase { APPROACH, EXIT, FIGHT, PATROL, PURSUIT, RETURN, ALIGN, ENTER, LEAVE }
    private enum Purpose { BATTLE, PATROL, RECALL, PURSUIT }
    private final PillagerEntity pillager;
    private final CrossbowAttackGoal<PillagerEntity> attack;
    private DrakeStablePiece stable;
    private LivingEntity mount, enemy;
    private LivingEntity attacker;
    private long attackedAt;
    private BlockPos homeGate, homeTie, exitGate;
    private int homeStall;
    private Phase phase;
    private Purpose purpose;
    private int nextSearch, nextPatrolSearch, started, nextPath, nextEnemySearch, lastSeen, hungerBefore, patrolUntil;
    private boolean complete, fighting, won, engaged, pendingRecall;
    private int nextPursuitSearch;
    private Vec3d pursuitDestination;
    private Vec3d pursuitPosition;

    public DrakeBattleGoal(PillagerEntity pillager) {
        this.pillager = pillager;
        attack = new CrossbowAttackGoal<>(pillager, 1, 8);
        setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    public static DrakeBattleGoal of(PillagerEntity pillager) { return ((Rider)pillager).sscExtras$battleGoal(); }
    public LivingEntity mount() { return phase == null && !pendingRecall ? null : mount; }
    public boolean reserves(DrakeStablePiece home, int stall, PlayerEntity candidate) {
        return mount() instanceof PlayerEntity player && player != candidate && stable != null
                && homeStall == stall && stable.getBoundingBox().equals(home.getBoundingBox());
    }
    public boolean returning() { return phase == Phase.RETURN || phase == Phase.ALIGN || phase == Phase.ENTER || phase == Phase.LEAVE; }
    public boolean pathing() { return returning() || phase == Phase.PATROL || phase == Phase.PURSUIT; }
    public boolean pursuing(PlayerEntity target) { return target != null && purpose == Purpose.PURSUIT && phase != null && enemy == target; }
    public PlayerEntity pursuitTarget() { return purpose == Purpose.PURSUIT && phase != null && enemy instanceof PlayerEntity player ? player : null; }
    public boolean leading() { return purpose == Purpose.PURSUIT && enemy instanceof PlayerEntity player && DrakeLeashing.holder(player) == pillager; }
    public boolean patrolling() { return purpose == Purpose.PATROL && phase != null; }
    public void shot(LivingEntity target) { if (purpose == Purpose.BATTLE && phase == Phase.FIGHT && target == enemy) engaged = true; }
    public boolean holdsOpen(BlockPos gate) {
        return phase != null && !complete && (gate.equals(exitGate) && phase == Phase.EXIT
                || gate.equals(homeGate) && (phase == Phase.ENTER || phase == Phase.LEAVE));
    }
    public static boolean riding(LivingEntity mount) {
        return mount.getFirstPassenger() instanceof PillagerEntity pillager && of(pillager) != null && of(pillager).mount() == mount;
    }
    public static boolean assigned(LivingEntity mount) {
        var pillager = ((DrakeRiding.State)mount).sscExtras$battleRider();
        return pillager != null && pillager.getWorld() == mount.getWorld() && pillager.isAlive() && !pillager.isRemoved() && of(pillager) != null && of(pillager).mount() == mount;
    }

    private boolean owned(PlayerEntity player) {
        var claim = DrakeOutpostOwnership.claim(player);
        return claim != null && claim.matches(pillager.getWorld(), stable) && !BondOfTheBeastCompat.hasOwner(player);
    }

    private boolean owned(LivingEntity entity) {
        return entity instanceof PlayerEntity player && owned(player) || entity instanceof StableDrakeEntity drake && drake.belongsTo(stable);
    }

    public static void alert(LivingEntity mount, LivingEntity attacker) {
        if (DrakeFaction.member(attacker)) return;
        for (var pillager : mount.getWorld().getEntitiesByClass(PillagerEntity.class, mount.getBoundingBox().expand(64),
                candidate -> candidate.isAlive() && !candidate.isAiDisabled())) {
            var goal = of(pillager);
            if (goal == null) continue;
            var stable = ((DrakeStableNavigation)pillager.getNavigation()).stable();
            boolean matches = stable != null && (mount instanceof PlayerEntity player && DrakeOutpostOwnership.owns(player, stable)
                    || mount instanceof StableDrakeEntity drake && drake.belongsTo(stable));
            if (matches) { goal.attacker = attacker; goal.attackedAt = mount.getWorld().getTime(); }
        }
    }

    private boolean threat(LivingEntity target) {
        if (target == null || !target.isAlive() || target.getWorld() != pillager.getWorld() || target.isSpectator() || target == mount || DrakeFaction.member(target)
                || target instanceof StableDrakeEntity || pillager.isTeammate(target)) return false;
        if (target instanceof PlayerEntity player) return !player.isCreative() && !owned(player)
                && (target == attacker && pillager.getWorld().getTime() - attackedAt < 1200
                || pillager.getWorld().getTime() - AttackEntityDataTracker.lastAttackPillagerTimeMap
                        .getOrDefault(player.getUuid(), -1200L) < 1200);
        return DrakeFaction.hostileThreat(target) || target instanceof MobEntity mob
                && mob.getTarget() != null && owned(mob.getTarget())
                || target == attacker && pillager.getWorld().getTime() - attackedAt < 1200;
    }

    private LivingEntity findEnemy() {
        var nearest = pillager.getWorld().getEntitiesByClass(LivingEntity.class, Box.from(stable.getBoundingBox()).expand(128), target ->
                threat(target) && (pillager.squaredDistanceTo(target) <= 32 * 32
                        || target instanceof MobEntity mob && mob.getTarget() != null && owned(mob.getTarget()))
                        && pillager.getVisibilityCache().canSee(target)).stream()
                .min(Comparator.comparingDouble(pillager::squaredDistanceTo)).orElse(null);
        for (var candidate : new LivingEntity[]{attacker, pillager.getTarget()})
            if (threat(candidate) && pillager.squaredDistanceTo(candidate) <= 64 * 64
                    && (candidate == attacker || pillager.getVisibilityCache().canSee(candidate))
                    && (nearest == null || pillager.squaredDistanceTo(candidate) < pillager.squaredDistanceTo(nearest))) nearest = candidate;
        return nearest;
    }

    private boolean available(LivingEntity candidate) {
        if (!candidate.isAlive() || candidate.hasPassengers() || candidate.hasVehicle()
                || !(candidate instanceof PlayerEntity player ? DrakeRiding.canCarryPillager(player) : DrakeEquipment.canRide(candidate))
                || !DrakeEquipment.hasReins(candidate) || !DrakeCaptureGoal.near(stable, candidate.getPos())
                || assigned(candidate) && ((DrakeRiding.State)candidate).sscExtras$battleRider() != pillager
                || candidate instanceof PlayerEntity player && DrakeSoulbinding.ritualActive(player)) return false;
        if (candidate instanceof PlayerEntity player) {
            var claim = DrakeOutpostOwnership.claim(player);
            var holder = DrakeLeashing.holder(player);
            return !player.isCreative() && !player.isSpectator() && !player.isSleeping() && owned(player)
                    && !claim.tryingToEscape && !claim.returning
                    && pillager.getWorld().getEntitiesByClass(PillagerEntity.class, player.getBoundingBox().expand(DrakeCaptureGoal.RANGE),
                        guard -> guard.isAlive() && (((DrakeCaptureGoal.Captor)guard).sscExtras$captureGoal().quarry() == player
                            || ((DrakeFaction.EquipmentDisplay)guard).sscExtras$recruiting() == player)).isEmpty()
                    && (holder == null || holder instanceof LeashKnotEntity knot && knot.getDecorationBlockPos().equals(claim.tie())
                        || holder == pillager && DrakeRoaming.following(pillager) == player);
        }
        return candidate instanceof StableDrakeEntity drake && drake.belongsTo(stable)
                && (!drake.isLeashed() || drake.getHoldingEntity() instanceof LeashKnotEntity knot
                    && knot.getDecorationBlockPos().equals(stable.tie(drake.homeStall())));
    }

    @Override public boolean canStart() {
        if (phase != null) return false;
        if (pendingRecall) {
            if (mount instanceof PlayerEntity player && DrakeCaptureGoal.eligible(player) && DrakeRiding.canCarryPillager(player)
                    && !mount.hasPassengers() && !mount.hasVehicle() && !pillager.hasVehicle()) return true;
            stop(); return false;
        }
        if (pillager.hasVehicle() || pillager.age < nextSearch
                || !pillager.getEquippedStack(EquipmentSlot.MAINHAND).isOf(net.minecraft.item.Items.CROSSBOW)
                    && !pillager.getEquippedStack(EquipmentSlot.OFFHAND).isOf(net.minecraft.item.Items.CROSSBOW)
                || DrakeSoulbinding.attendee(pillager) != null) return false;
        nextSearch = pillager.age + 40;
        stable = navigation().stable();
        if (stable == null) return false;
        enemy = findEnemy();
        purpose = enemy != null ? Purpose.BATTLE : Purpose.RECALL;
        if (chooseMount()) return true;
        if (enemy != null || DrakeCaptureGoal.recallTime(pillager.getWorld()) || pillager.age < nextPatrolSearch) return false;
        nextPatrolSearch = pillager.age + 200;
        boolean called = pillager.getWorld().getPlayers().stream().anyMatch(player -> DrakeAttention.called(player)
                && available(player) && pillager.squaredDistanceTo(player) <= 32 * 32
                && pillager.getVisibilityCache().canSee(player));
        if (pillager.getRandom().nextInt(5) >= (called ? 3 : 1)) return false;
        purpose = Purpose.PATROL;
        return chooseMount();
    }

    private boolean chooseMount() {
        var candidates = new ArrayList<LivingEntity>();
        candidates.addAll(pillager.getWorld().getEntitiesByClass(StableDrakeEntity.class,
                Box.from(stable.getBoundingBox()).expand(DrakeCaptureGoal.RANGE), this::available));
        for (var player : pillager.getWorld().getPlayers()) if (available(player)) candidates.add(player);
        if (purpose == Purpose.PURSUIT) candidates.remove(enemy);
        candidates.sort(Comparator.comparingInt(this::mountPriority));
        while (!candidates.isEmpty()) {
            int priority = mountPriority(candidates.get(0));
            int total = candidates.stream().filter(candidate -> mountPriority(candidate) == priority)
                    .mapToInt(candidate -> DrakeAttention.called(candidate) ? 3 : 1).sum();
            int choice = pillager.getRandom().nextInt(total), index = 0;
            while ((choice -= DrakeAttention.called(candidates.get(index)) ? 3 : 1) >= 0) index++;
            var candidate = candidates.remove(index);
            if (purpose == Purpose.PURSUIT && pillager.squaredDistanceTo(candidate) >= pillager.squaredDistanceTo(pursuitPosition)) continue;
            if ((purpose == Purpose.PATROL || purpose == Purpose.RECALL && !DrakeCaptureGoal.recallTime(pillager.getWorld())) && (!pillager.getVisibilityCache().canSee(candidate)
                    || pillager.squaredDistanceTo(candidate) > 32 * 32)) continue;
            if (purpose == Purpose.RECALL && (!(candidate instanceof StableDrakeEntity drake)
                    || !DrakeCaptureGoal.recallTime(pillager.getWorld()) && DrakeCaptureGoal.near(stable.getBoundingBox(), candidate.getPos(), 8)
                    || DrakeCaptureGoal.recallTime(pillager.getWorld()) && drake.isLeashed())) continue;
            if (purpose == Purpose.PATROL && (((DrakeRiding.State)candidate).sscExtras$nextPatrol() > pillager.getWorld().getTime()
                    || !DrakeCaptureGoal.near(stable.getBoundingBox(), candidate.getPos(), DrakeStableLayout.roamRange(stable.getBoundingBox()))
                    || candidate instanceof PlayerEntity player && DrakeOutpostOwnership.claim(player).tryingToEscape)) continue;
            if (!navigation().reaches(candidate.getBlockPos())) continue;
            setMount(candidate);
            if (navigation().reaches(stable.keeperPosition(homeStall))) return true;
        }
        mount = null; return false;
    }

    private int mountPriority(LivingEntity candidate) {
        int stall = candidate instanceof StableDrakeEntity drake ? drake.homeStall() : DrakeOutpostOwnership.claim((PlayerEntity)candidate).stallIndex;
        return (candidate instanceof PlayerEntity ? 0 : 2) + (stable.stall(stall).contains(candidate.getPos()) ? 0 : 1);
    }

    // The owning goal equips or leashes its target without giving up the borrowed mount.
    public boolean pursue(PlayerEntity target) {
        return pursue(target, target.getRootVehicle().getPos());
    }

    public boolean pursue(PlayerEntity target, Vec3d lastKnownPosition) {
        pursuitPosition = lastKnownPosition;
        if (pursuing(target)) {
            if (phase == Phase.APPROACH && (pillager.squaredDistanceTo(lastKnownPosition) <= 64
                    || pillager.squaredDistanceTo(lastKnownPosition) <= pillager.squaredDistanceTo(mount))) {
                stopPursuit(); return false;
            }
            if (!shouldContinue() || !target.isAlive() || target.getWorld() != pillager.getWorld()
                    || phase != Phase.APPROACH && !DrakeRiding.canControl(mount, pillager)) {
                stopPursuit(); return false;
            }
            if (phase == Phase.PURSUIT && DrakeRiding.inInteractionReach(pillager, target) && pillager.getVisibilityCache().canSee(target)) {
                movePursuit(target, null, 0, false); return false;
            }
            pursuitDestination = null;
            tick();
            if (complete) { stopPursuit(); return false; }
            return true;
        }
        if (phase != null || pendingRecall || pillager.hasVehicle() || pillager.age < nextPursuitSearch
                || pillager.squaredDistanceTo(lastKnownPosition) <= 64) return false;
        nextPursuitSearch = pillager.age + 40;
        stable = navigation().stable();
        if (stable == null) return false;
        purpose = Purpose.PURSUIT; enemy = target;
        if (!chooseMount()) { enemy = null; return false; }
        start(); tick();
        if (complete) { stopPursuit(); return false; }
        return true;
    }

    public void stopPursuit() {
        if (purpose == Purpose.PURSUIT && phase != null) {
            stop(); nextPursuitSearch = pillager.age + 100;
        }
    }

    public boolean movePursuit(PlayerEntity target, Vec3d destination, double speed, boolean direct) {
        if (!pursuing(target) || phase != Phase.PURSUIT) return false;
        if (!shouldContinue() || !DrakeRiding.canControl(mount, pillager)) { stopPursuit(); return false; }
        pursuitDestination = direct ? destination : null;
        if (destination == null || direct) navigation().stop();
        else navigation().startMovingTo(destination.x, destination.y, destination.z, speed);
        return true;
    }

    private void setMount(LivingEntity candidate) {
        mount = candidate;
        homeStall = candidate instanceof StableDrakeEntity drake ? drake.homeStall()
                : DrakeOutpostOwnership.availableStall((ServerWorld)pillager.getWorld(), stable, (PlayerEntity)candidate);
        homeGate = stable.gate(homeStall);
        homeTie = stable.tie(homeStall);
    }

    public boolean recall(PlayerEntity player, DrakeStablePiece home) {
        if (phase != null || pendingRecall || player.hasPassengers() || player.hasVehicle()
                || !DrakeRiding.canCarryPillager(player) || assigned(player)) return false;
        if (DrakeOutpostOwnership.availableStall((ServerWorld)pillager.getWorld(), home, player) < 0) return false;
        stable = home; purpose = Purpose.RECALL; enemy = null;
        setMount(player); pendingRecall = true;
        ((DrakeRiding.State)player).sscExtras$battleRider(pillager);
        return true;
    }

    @Override public void start() {
        phase = Phase.APPROACH; complete = fighting = won = engaged = pendingRecall = false; started = pillager.age; nextPath = 0;
        patrolUntil = 0; nextEnemySearch = 0;
        ((DrakeRiding.State)mount).sscExtras$battleRider(pillager);
        pillager.clearActiveItem(); pillager.setCharging(false); pillager.setTarget(null);
        ((DrakeFaction.EquipmentDisplay)pillager).sscExtras$showEquipment(net.minecraft.item.ItemStack.EMPTY);
        if (purpose != Purpose.PURSUIT) DrakeDialogue.say(mount, purpose == Purpose.BATTLE ? "mount_battle" : purpose == Purpose.RECALL ? "mount_recall"
                : (pillager.getId() & 1) == 0 ? "mount_guard" : "mount_roam");
    }

    @Override public boolean shouldContinue() {
        if (complete || mount == null || !mount.isAlive() || mount.getWorld() != pillager.getWorld()
                || purpose != Purpose.PURSUIT && pillager.age - started > 3600) return false;
        if (mount instanceof PlayerEntity player && (purpose != Purpose.RECALL && !owned(player)
                || player.isCreative() || player.isSpectator() || player.isSleeping()
                || !DrakeRiding.canCarryPillager(player)
                || purpose == Purpose.RECALL && (!DrakeCaptureGoal.eligible(player) || !DrakeOutpostOwnership.available((ServerWorld)pillager.getWorld(), stable, homeStall, player)))) return false;
        return phase == Phase.APPROACH || phase == Phase.LEAVE || pillager.getVehicle() == mount;
    }

    @Override public boolean shouldRunEveryTick() { return true; }

    @Override public void tick() {
        if (purpose == Purpose.BATTLE && (phase == Phase.APPROACH || phase == Phase.EXIT || phase == Phase.FIGHT)
                && (!threat(enemy) || pillager.age >= nextEnemySearch)) {
            nextEnemySearch = pillager.age + 10;
            boolean invalid = !threat(enemy);
            won |= invalid && engaged && enemy != null && !enemy.isAlive();
            var next = findEnemy();
            if (next != null && (invalid || next != enemy && pillager.squaredDistanceTo(next) < pillager.squaredDistanceTo(enemy) * .64))
                selectEnemy(next);
            else if (invalid) {
                if (engaged || won) beginReturn();
                else { complete = true; navigation().stop(); pillager.setTarget(null); }
                return;
            }
        }
        if (phase == Phase.APPROACH) {
            if (mount.hasPassengers() || mount.hasVehicle() || mount instanceof PlayerEntity player && player.isSleeping()
                    || (purpose != Purpose.RECALL || mount instanceof StableDrakeEntity) && !available(mount)) {
                complete = true; return;
            }
            pathTo(mount.getPos(), 1);
            if (pillager.squaredDistanceTo(mount) > 4 || !pillager.getVisibilityCache().canSee(mount)) return;
            if (purpose == Purpose.RECALL && mount instanceof StableDrakeEntity drake && stable.stall(homeStall).contains(drake.getPos())) {
                tetherResident(drake);
                phase = Phase.LEAVE; nextPath = 0;
                return;
            }
            if (mount instanceof PlayerEntity player) {
                hungerBefore = player.getHungerManager().getFoodLevel();
            }
            if (!pillager.startRiding(mount)) { complete = true; return; }
            if (mount instanceof PlayerEntity player) {
                BlindingRein.upgrade(player);
                if (purpose == Purpose.BATTLE) BlindingRein.setClosed(player, true);
                DrakeLeashing.detach(player, false);
            } else if (mount instanceof StableDrakeEntity drake) drake.detachLeash(true, false);
            exitGate = stable.gateAt(mount.getPos());
            phase = exitGate == null ? afterExit() : Phase.EXIT;
            nextPath = 0; lastSeen = pillager.age;
        }
        if (phase == Phase.EXIT) {
            navigation().open(exitGate);
            if (DrakeStableLayout.outsideGate(stable.getBoundingBox(), exitGate, mount.getBoundingBox(), .5)) {
                navigation().close(exitGate); phase = afterExit(); nextPath = 0;
            } else { navigation().stop(); return; }
        }
        if (phase == Phase.FIGHT) {
            if (!DrakeCaptureGoal.near(stable, mount.getPos()) || pillager.age - lastSeen > 200) {
                var next = findEnemy();
                if (next != null && next != enemy && DrakeCaptureGoal.near(stable, mount.getPos())) selectEnemy(next);
                else { beginReturn(); return; }
            }
            if (pillager.getVisibilityCache().canSee(enemy)) lastSeen = pillager.age;
            pillager.setTarget(enemy);
            if (!fighting) { attack.start(); fighting = true; }
            attack.tick();
            return;
        }
        if (phase == Phase.PURSUIT) {
            pillager.setTarget(null);
            pillager.getLookControl().lookAt(pursuitPosition.x, pursuitPosition.y + 1, pursuitPosition.z, 30, 30);
            pathTo(pursuitPosition, 1);
            return;
        }
        if (phase == Phase.PATROL) {
            var threat = findEnemy();
            if (threat != null) {
                purpose = Purpose.BATTLE; enemy = threat; engaged = false; phase = Phase.FIGHT; lastSeen = pillager.age;
                if (mount instanceof PlayerEntity player) BlindingRein.setClosed(player, true);
                DrakeDialogue.say(mount, "battle_spotted"); return;
            }
            if (DrakeCaptureGoal.recallTime(pillager.getWorld()) || pillager.age >= patrolUntil
                    || !DrakeCaptureGoal.near(stable.getBoundingBox(), mount.getPos(), DrakeStableLayout.roamRange(stable.getBoundingBox()))) { beginReturn(); return; }
            if (navigation().isIdle() && pillager.age >= nextPath) {
                nextPath = pillager.age + 40;
                var route = DrakeGuardGoal.patrolPath(pillager, stable);
                if (route != null) navigation().startMovingAlong(route, 1);
            }
            return;
        }
        if (phase == Phase.RETURN) {
            pillager.setTarget(null);
            var outside = DrakeStableLayout.gatePoint(stable.getBoundingBox(), homeGate, -2.5);
            pathTo(outside, 1);
            if (mount.squaredDistanceTo(outside) >= 2.25) return;
            phase = Phase.ALIGN; navigation().stop();
        }
        if (phase == Phase.ALIGN) {
            if (Math.abs(mount.getX() - homeGate.getX() - 1) < .2
                    && Math.abs(mount.getZ() - DrakeStableLayout.gatePoint(stable.getBoundingBox(), homeGate, -2.5).z) < .45 && mount.getY() >= homeGate.getY() - .2)
                phase = Phase.ENTER;
            else return;
        }
        if (phase == Phase.ENTER) {
            navigation().open(homeGate);
            if (!DrakeStableLayout.insideGate(stable.getBoundingBox(), homeGate, mount.getBoundingBox(), 1)) return;
            pillager.stopRiding();
            ((DrakeRiding.State)mount).sscExtras$setRiderInput(null);
            if (mount instanceof PlayerEntity player) {
                if (purpose == Purpose.RECALL) DrakeOutpostOwnership.capture(player, stable, homeStall);
                BlindingRein.setClosed(player, false);
                DrakeLeashing.attachPillager(player, LeashKnotEntity.getOrCreate(pillager.getWorld(), homeTie));
                DrakeDialogue.say(player, "stable_arrived");
            } else if (mount instanceof StableDrakeEntity drake) {
                tetherResident(drake);
            }
            if (purpose == Purpose.BATTLE && won && pillager.getRandom().nextFloat() < .3f) {
                if (mount instanceof PlayerEntity player)
                    DrakeFeedGoal.treat(pillager, player, Math.max(0, hungerBefore - player.getHungerManager().getFoodLevel()));
                else {
                    mount.heal(4);
                    mount.playSound(net.minecraft.sound.SoundEvents.ENTITY_GENERIC_EAT, .7f, 1);
                    ((ServerWorld)mount.getWorld()).spawnParticles(new net.minecraft.particle.ItemStackParticleEffect(
                            net.minecraft.particle.ParticleTypes.ITEM, new net.minecraft.item.ItemStack(net.minecraft.item.Items.BEEF)),
                            mount.getX(), mount.getEyeY(), mount.getZ(), 8, .15, .1, .15, .05);
                }
            }
            phase = Phase.LEAVE; nextPath = 0;
        }
        if (phase == Phase.LEAVE) {
            pillager.setTarget(null);
            if (DrakeStableLayout.outsideGate(stable.getBoundingBox(), homeGate, pillager.getBoundingBox(), .5)) {
                navigation().close(homeGate); complete = true;
            } else pathTo(DrakeStableLayout.gatePoint(stable.getBoundingBox(), homeGate, -2.5), .8);
        }
    }

    private void tetherResident(StableDrakeEntity drake) {
        drake.getNavigation().stop(); drake.setTarget(null);
        drake.attachLeash(LeashKnotEntity.getOrCreate(pillager.getWorld(), homeTie), true);
    }

    private Phase afterExit() {
        if (purpose == Purpose.PURSUIT) return Phase.PURSUIT;
        if (purpose == Purpose.PATROL) { patrolUntil = pillager.age + 400 + pillager.getRandom().nextInt(401); return Phase.PATROL; }
        return purpose == Purpose.RECALL ? Phase.RETURN : Phase.FIGHT;
    }

    private void selectEnemy(LivingEntity next) {
        if (fighting) { attack.stop(); fighting = false; }
        navigation().stop();
        enemy = next; engaged = false; lastSeen = pillager.age;
    }

    private void beginReturn() {
        if (fighting) { attack.stop(); fighting = false; }
        phase = Phase.RETURN; nextPath = 0; navigation().stop();
    }

    private void pathTo(Vec3d target, double speed) {
        if (pillager.age >= nextPath) {
            navigation().startMovingAlong(navigation().findPathTo(target.x, target.y, target.z, phase == Phase.RETURN ? 0 : 1), speed);
            nextPath = pillager.age + 10;
        }
    }

    public Vec3d directDestination() {
        if (phase == Phase.PURSUIT) return pursuitDestination;
        if (phase == Phase.ALIGN) return DrakeStableLayout.gatePoint(stable.getBoundingBox(), homeGate, -2.5);
        if (phase == Phase.EXIT) return DrakeStableLayout.gatePoint(stable.getBoundingBox(), exitGate, -4);
        if (phase == Phase.ENTER) return DrakeStableLayout.gatePoint(stable.getBoundingBox(), homeGate, 5);
        return null;
    }

    private DrakeStableNavigation navigation() { return (DrakeStableNavigation)pillager.getNavigation(); }

    @Override public void stop() {
        pursuitDestination = null;
        pursuitPosition = null;
        if (fighting) attack.stop();
        if (pillager.getVehicle() == mount) pillager.stopRiding();
        if (mount != null) {
            if (!mount.hasPassengers()) mount.setSprinting(false);
            ((DrakeRiding.State)mount).sscExtras$nextPatrol(pillager.getWorld().getTime() + 1200);
            var input = ((DrakeRiding.State)mount).sscExtras$getRiderInput();
            if (input != null && input.rider() == pillager.getId()) ((DrakeRiding.State)mount).sscExtras$setRiderInput(null);
            if (((DrakeRiding.State)mount).sscExtras$battleRider() == pillager) ((DrakeRiding.State)mount).sscExtras$battleRider(null);
            if (mount instanceof PlayerEntity player && !DrakeRiding.canCarryPillager(player))
                ((DrakeCaptureGoal.Captor)pillager).sscExtras$captureGoal().recallAfterDismount();
        }
        phase = null; pendingRecall = false; mount = enemy = null; nextSearch = pillager.age + 100;
        navigation().stop();
    }
}
