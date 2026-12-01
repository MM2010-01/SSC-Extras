package sscextras.events.guardian;

import sscextras.events.VillagerWork;
import sscextras.events.farm.FarmLabor;
import sscextras.events.farm.FarmRoutine;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.events.AssignedNpcEvent;
import sscextras.entities.player.PlayerBrain;
import sscextras.entities.player.PlayerControl;
import java.util.Comparator;
import java.util.List;
import sscextras.blocks.pedestal.GuardianOffering;
import sscextras.blocks.pedestal.GuardianPedestal;
import sscextras.entities.guardian.GuardianPursuit;
import sscextras.entities.guardian.GuardianShellEntity;
import sscextras.entities.guardian.GuardianVillageMobs;
import sscextras.items.guardian.GuardianEquipment;

/** Transient, exclusive capture. An interruption releases control; only completed equipment/binding persists. */
public final class GuardianCaptureEvent extends AssignedNpcEvent {
    public interface Passenger { void sscExtras$guardianCarried(boolean carried); }
    public static final int PEDESTAL_HOLD_TICKS = 100;
    private final GuardianShellEntity guardian;
    private final ServerPlayerEntity player;
    private final ServerWorld world;
    private final BlockPos pedestal;
    private final boolean farmDelivery, penDelivery, chamberDelivery;
    private PlayerControl.Handle control;
    private VillagerEntity worker;
    private int ticks, fittingTicks, heldTicks, entranceStep;
    private boolean arrived;
    private Vec3d lastClearPosition;
    private long lastStruggle = Long.MIN_VALUE;

    private GuardianCaptureEvent(GuardianShellEntity guardian, ServerPlayerEntity player, BlockPos pedestal) {
        this.guardian = guardian; this.player = player; world = player.getServerWorld(); this.pedestal = pedestal;
        farmDelivery = guardian.farm() != null;
        chamberDelivery = farmDelivery && sscextras.events.farm.FarmConversions.toChamber(player, guardian.farm());
        penDelivery = farmDelivery && sscextras.events.farm.FarmConversions.returnToPen(player, guardian.farm());
    }
    public static GuardianCaptureEvent start(GuardianShellEntity guardian, ServerPlayerEntity player) {
        if (!guardian.powered() || guardian.core.isEmpty() || guardian.recharging() || guardian.energy() < 20
                || !PlayerControl.available(player)
                || (guardian.farm() == null ? !GuardianEquipment.hasSlots(player) : !sscextras.events.farm.FarmProtection.captureEligible(player, guardian.farm()))) return null;
        var world = player.getServerWorld();
        var assignments = DrakeOutpostOwnership.get(world.getServer()).assignments();
        boolean takeOverWork = guardian.farm() != null && assignments.owner(player.getUuid()) instanceof FarmRoutine
                && guardian.respondingTo(player) && GuardianPursuit.inGrabRange(guardian, player);
        if (PlayerControl.active(player) && !(takeOverWork && PlayerControl.owns(player, FarmLabor.CONTROL))) return null;
        var candidates = guardian.farm() == null ? GuardianPedestal.nearby(world, guardian.home(), 128)
                : sscextras.events.farm.FarmConversions.toChamber(player, guardian.farm())
                    ? new java.util.ArrayList<>(List.of(guardian.farm().at(sscextras.structures.farm.FarmChamber.CENTER)))
                : sscextras.events.farm.FarmConversions.returnToPen(player, guardian.farm())
                    ? guardian.farm().waitingPlaces() : sscextras.structures.farm.FarmStalls.available(player,guardian.farm());
        candidates.sort(Comparator.comparingDouble(pos -> player.squaredDistanceTo(Vec3d.ofCenter(pos))));
        for (var pos : candidates) {
            var event = new GuardianCaptureEvent(guardian, player, pos);
            if (!event.destinationAvailable()) continue;
            if (!guardian.routes.reachable(event.chamberDelivery ? sscextras.structures.farm.FarmChamber.entrance(guardian.farm()) : event.destination().add(0, .5, 0))) continue;
            // A handler can resume supervision while the Guardian is crossing the farm.
            if (takeOverWork) FarmLabor.interrupt(player);
            if (event.reserve(assignments, List.of(guardian.getUuid(), player.getUuid(), GuardianPedestal.reservation(world, pos)))) {
                event.resume(); return event;
            }
        }
        return null;
    }
    public void tick() {
        if (!guardian.isAlive() || guardian.isRemoved() || !player.isAlive() || player.isCreative() || player.isSpectator()
                || player.isDisconnected() || guardian.getWorld() != world || player.getWorld() != world || ++ticks > (farmDelivery ? 3600 : 1200)
                || !owns(player.getUuid()) || !owns(guardian.getUuid()) || !destinationAvailable()
                || farmDelivery && (!sscextras.events.farm.FarmProtection.captureEligible(player, guardian.farm())
                    || !guardian.farm().pursuitRange(player.getPos()))) {
            finish(); return;
        }
        if (control == null) {
            // An interrupted approach must not keep following an unseen player's live position.
            if (farmDelivery && !GuardianPursuit.detects(guardian, player)) { finish(); return; }
            if (ticks % 10 == 1) guardian.routes.pursue(player);
            guardian.getLookControl().lookAt(player, 30, 30);
            if (!GuardianPursuit.inGrabRange(guardian, player)) return;
            control = PlayerControl.tryStart(player, GuardianVillageMobs.STRUGGLE, () -> new Hold(), 0);
            if (control == null) { finish(); return; }
            lastClearPosition = player.getPos();
            ((Passenger)player).sscExtras$guardianCarried(true);
            guardian.grabbing(true);
            if (farmDelivery) sscextras.events.farm.FarmProtection.caughtStealing(player, guardian.farm());
            if (farmDelivery) sscextras.events.farm.FarmConversions.hint(player,
                    chamberDelivery ? "captured_chamber" : penDelivery ? "captured_pen" : "captured");
            else sscextras.entities.drakes.DrakeDialogue.chat(player, Text.translatable("message.ssc-extras.guardian.captured"));
        }
        if (!control.active()) { finish(); return; }
        Vec3d center = destination();
        if (!arrived) {
            if (farmDelivery || ticks % 10 == 1 || !guardian.flying()) guardian.routes.carryTo(carryDestination());
            if (!placeOnPedestal()) return;
        }
        if (farmDelivery) {
            player.setPosition(center); PlayerControl.syncPosition(player);
            if(sscextras.blocks.pedestal.DrakePedestal.isPedestal(world.getBlockState(pedestal))
                    &&!sscextras.events.farm.FarmConversions.deliveredToPedestal(player,guardian.farm(),pedestal)){finish();return;}
            if (penDelivery && !sscextras.events.farm.FarmConversions.deliveredToPen(player, guardian.farm())) { finish(); return; }
            if (penDelivery) guardian.closeTrainingPen();
            if (chamberDelivery && !sscextras.events.farm.FarmConversions.deliveredToChamber(player, guardian.farm())) { finish(); return; }
            if (chamberDelivery) sscextras.structures.farm.FarmChamber.gates(world, guardian.farm(), false);
            sscextras.events.farm.FarmProtection.delivered(guardian, player);
            sscextras.events.farm.FarmConversions.hint(player, chamberDelivery ? "delivered_chamber" : penDelivery ? "delivered_pen" : "delivered");
            finish(); return;
        }
        sscextras.events.rituals.RitualView.begin(player, this);
        heldTicks++;
        var offering = (GuardianOffering)world.getBlockEntity(pedestal);
        boolean displayedSet = offering.fullSet();
        if (displayedSet) {
            if (heldTicks <= PEDESTAL_HOLD_TICKS - GuardianOffering.DURATION) return;
            offering.captureFlight(player);
        }
        else {
            if (!attendantReady()) { fittingTicks = 0; return; }
            GuardianRitual.prop(worker, fittingTicks < 20 ? GuardianEquipment.CUFFS : GuardianEquipment.COLLAR);
            if (fittingTicks % 20 == 0) worker.swingHand(Hand.MAIN_HAND);
        }
        if (++fittingTicks < (displayedSet ? GuardianOffering.DURATION : 60) || heldTicks < PEDESTAL_HOLD_TICKS) return;
        // Fitting uses the same accessory/curse path as the voluntary offering.
        if (GuardianEquipment.fitCaptured(player, pedestal)) {
            if (offering.available()) offering.consumeSet();
            GuardianRitual.sound(world, center, net.minecraft.sound.SoundEvents.ITEM_ARMOR_EQUIP_CHAIN, .65f);
            guardian.clearCaptureAlert();
        }
        player.setPosition(center); PlayerControl.syncPosition(player);
        finish();
    }
    private boolean placeOnPedestal() {
        if (arrived) return true;
        var center = destination();
        // At the chamber the carrier stops outside its low lintel. Bound the handoff
        // by the carried body's actual reach; the carrier's feet remain farther away.
        if ((chamberDelivery ? player.squaredDistanceTo(center) > 9 : guardian.squaredDistanceTo(center) > 2.25)
                || !world.isSpaceEmpty(player, player.getBoundingBox().offset(center.subtract(player.getPos())))) return false;
        if (chamberDelivery && entranceStep < 2) return false;
        arrived = true; guardian.routes.stop(false);
        player.setVelocity(Vec3d.ZERO); player.fallDistance = 0; player.setPosition(center);
        ((Passenger)player).sscExtras$guardianCarried(false);
        PlayerControl.syncPosition(player);
        guardian.getLookControl().lookAt(player, 30, 30);
        return true;
    }
    private Vec3d destination() {
        if (chamberDelivery) return sscextras.structures.farm.FarmChamber.delivery(guardian.farm());
        return farmDelivery ? sscextras.blocks.pedestal.DrakePedestal.isPedestal(world.getBlockState(pedestal))
                ? sscextras.blocks.pedestal.DrakePedestal.position(pedestal,world.getBlockState(pedestal)) : sscextras.structures.farm.FarmSite.waitingPosition(world, pedestal) : GuardianPedestal.position(pedestal);
    }
    private Vec3d carryDestination() {
        if (!chamberDelivery) return destination().add(0,.5,0);
        sscextras.structures.farm.FarmChamber.reset(world, guardian.farm());
        sscextras.structures.farm.FarmChamber.gates(world, guardian.farm(), true);
        var route = List.of(sscextras.structures.farm.FarmChamber.entrance(guardian.farm()),
                sscextras.structures.farm.FarmChamber.aisle(guardian.farm()), sscextras.structures.farm.FarmChamber.threshold(guardian.farm()));
        if (entranceStep < route.size()-1 && guardian.squaredDistanceTo(route.get(entranceStep)) < 2.25) entranceStep++;
        return route.get(entranceStep);
    }
    private boolean destinationAvailable() {
        if (chamberDelivery) return guardian.farm() != null && sscextras.structures.farm.FarmChamber.vacant(player, guardian.farm(), this);
        return farmDelivery ? guardian.farm() != null && (sscextras.blocks.pedestal.DrakePedestal.isPedestal(world.getBlockState(pedestal))
                ?sscextras.structures.farm.FarmStalls.vacant(player,guardian.farm(),pedestal,this):guardian.farm().waitingClear(world, pedestal, player, this))
                : GuardianPedestal.vacant(world, pedestal, player, this);
    }
    private boolean attendantReady() {
        if (worker != null && (!worker.isAlive() || worker.isRemoved() || worker.getWorld() != world || !owns(worker.getUuid()))) {
            if (owns(worker.getUuid())) { GuardianRitual.releaseWorker(worker); releaseParticipant(worker.getUuid()); }
            worker = null;
        }
        if (worker == null && ticks % 20 == 0) {
            worker = GuardianVillages.villagers(world, pedestal).stream().filter(v -> !v.isBaby() && !v.isAiDisabled()
                    && v.getMainHandStack().isEmpty() && !GuardianRitual.assigned(v))
                    .sorted(Comparator.comparingDouble(v -> v.squaredDistanceTo(player)))
                    .filter(v -> reserve(DrakeOutpostOwnership.get(world.getServer()).assignments(), List.of(v.getUuid())))
                    .findFirst().orElse(null);
            if (worker != null) {
                worker.wakeUp(); VillagerWork.markWorker(worker);
                sscextras.entities.drakes.DrakeDialogue.chat(player, Text.translatable("message.ssc-extras.guardian.capture_fitting"));
            }
        }
        if (worker == null) return false;
        if (worker.squaredDistanceTo(player) > 6.25 || !worker.canSee(player)) {
            GuardianRitual.walk(worker, player.getPos(), .8); return false;
        }
        worker.getNavigation().stop(); worker.getLookControl().lookAt(player); return true;
    }
    public void struggle() {
        long now = world.getTime();
        if (control == null || !control.active() || lastStruggle == now || player.getWorld() != world) return;
        lastStruggle = now;
        if (player.getRandom().nextFloat() < .05f) {
            player.sendMessage(Text.translatable("message.ssc-extras.guardian.capture_escaped"), true);
            finish();
        }
    }
    @Override protected void releaseParticipants() {
        sscextras.events.rituals.RitualView.end(player, this);
        if (control != null && !arrived) {
            if (player.isAlive() && player.getWorld() == world && !world.isSpaceEmpty(player, player.getBoundingBox())) {
                var clear = sscextras.events.VillagerWork.safeStation(player, guardian.getPos());
                if (clear == null && lastClearPosition != null)
                    clear = sscextras.events.VillagerWork.safeStation(player, lastClearPosition);
                if (clear == null && lastClearPosition != null && world.isSpaceEmpty(player,
                        player.getDimensions(player.getPose()).getBoxAt(lastClearPosition))) clear = lastClearPosition;
                if (clear != null) player.setPosition(clear);
            }
            ((Passenger)player).sscExtras$guardianCarried(false);
        }
        guardian.finishCapture(this, !farmDelivery || control != null, world);
        if (worker != null && owns(worker.getUuid())) GuardianRitual.releaseWorker(worker);
        if (!farmDelivery && world.getBlockEntity(pedestal) instanceof GuardianOffering offering) offering.cancelFlight(player.getUuid());
        if (control != null && control.active()) control.close();
        player.fallDistance = 0;
    }
    private final class Hold implements PlayerBrain {
        public net.minecraft.world.World world() { return world; }
        public Vec3d movement() { return Vec3d.ZERO; }
        public boolean freeLook() { return true; }
        public void stop() { finish(); }
        public void think() {
            if (!guardian.isAlive() || guardian.isRemoved() || guardian.getWorld() != world) { finish(); return; }
            // Native movement happens after the goal tick. Complete arrival before checking the carried body's next step.
            placeOnPedestal();
            double radians = Math.toRadians(guardian.bodyYaw);
            Vec3d destination = arrived ? GuardianCaptureEvent.this.destination()
                    : guardian.getPos().add(-Math.sin(radians) * 1.05, .85, Math.cos(radians) * 1.05);
            if (world.isSpaceEmpty(player, player.getBoundingBox().offset(destination.subtract(player.getPos()))))
                lastClearPosition = destination;
            else if (arrived) { finish(); return; }
            player.setVelocity(Vec3d.ZERO); player.fallDistance = 0;
            player.setPosition(destination);
        }
    }
}
