package sscextras.entities.drakes;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.Merchant;
import sscextras.items.drakes.DrakeEquipment;
import sscextras.events.drakes.DrakeBattleGoal;
import sscextras.events.drakes.DrakeFeralization;
import sscextras.events.drakes.DrakeSoulbinding;
import sscextras.items.drakes.RiderChestInventory;

public final class DrakeRiding {
    public static final Identifier INPUT = EarthenDrake.id("rider_input");
    public static final Identifier CHEST = EarthenDrake.id("open_riders_chest");
    public static final TagKey<net.minecraft.entity.EntityType<?>> HUMANOID_PASSENGERS = TagKey.of(
            RegistryKeys.ENTITY_TYPE, EarthenDrake.id("drake_humanoid_passengers"));

    public record Input(float sideways, float forward, boolean jump, float yaw, long tick, int rider, boolean sprint) {
        public Input(float sideways, float forward, boolean jump, float yaw, long tick, int rider) {
            this(sideways, forward, jump, yaw, tick, rider, false);
        }
        public boolean moving() { return Math.abs(sideways) > .001f || Math.abs(forward) > .001f || jump; }
    }

    public interface State {
        void sscExtras$refreshMountStance();
        Input sscExtras$getRiderInput();
        void sscExtras$setRiderInput(Input input);
        RiderChestInventory sscExtras$getChest();
        void sscExtras$setChest(RiderChestInventory inventory);
        boolean sscExtras$tracksDrakePassenger();
        PillagerEntity sscExtras$battleRider();
        void sscExtras$battleRider(PillagerEntity rider);
        long sscExtras$nextPatrol();
        void sscExtras$nextPatrol(long tick);
        MountRideSession sscExtras$rideSession();
        void sscExtras$rideSession(MountRideSession session);
    }

    private DrakeRiding() { }

    public static boolean mountForm(PlayerEntity player) {
        int stage = EarthenDrake.stage(player);
        return sscextras.entities.player.bodymorph.MoldedDrake.active(player) || stage >= 2 || stage >= 0 && DrakeSoulbinding.drakeSoul(player);
    }
    /** Shared posture admission for saddles; faction and stable ownership remain separate. */
    public static boolean quadruped(PlayerEntity player) {
        return sscextras.entities.player.PlayerStance.quadrupedal(player) || sscextras.items.trainer.QuadrupedalTrainer.nativeQuadruped(player);
    }
    public static double seatHeight(PlayerEntity player) {
        int stage=EarthenDrake.stage(player);
        if(stage==3)return 1.15;
        if(sscextras.entities.golem.DrakeGolem.is(player))return 1.05;
        if(stage==2)return .95;
        if(stage>=0&&mountForm(player))return stage==1?.87:.78;
        if(net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils.getPlayerForm(player).getBodyType()
                ==net.onixary.shapeShifterCurseFabric.player_form.PlayerFormBodyType.FERAL)
            // SSC's common feral torso carries the saddle one model block above ground.
            // The seated player's pelvis is .4 blocks above its vehicle offset.
            return Math.max(.05,virtuoel.pehkui.util.ScaleUtils.getModelHeightScale(player)-.4);
        // Vanilla adds the passenger's own height offset; this is the saddle seat above the current body's back.
        // Neck growth raises the head/bounds, not the torso carrying the saddle.
        double neckLift = sscextras.entities.player.bodymorph.NeckMorph.eyeLift(player, player.getPose())
                * virtuoel.pehkui.util.ScaleUtils.getBoundingBoxHeightScale(player);
        return Math.max(.2,(player.getHeight() - neckLift)*.75);
    }

    public static boolean canCarryPillager(PlayerEntity player) {
        return player.isAlive() && (mountForm(player) || quadruped(player)) && DrakeFaction.harnessed(player);
    }

    public static boolean canCarryMob(PlayerEntity player) {
        return player.isAlive() && (mountForm(player) || quadruped(player)) && !DrakeEquipment.saddle(player).isEmpty();
    }

    public static boolean inInteractionReach(PillagerEntity rider, Entity target) {
        var mount = rider.getRootVehicle();
        var other = target.getRootVehicle();
        if (mount == rider) return rider.squaredDistanceTo(other) <= 4;
        var from = mount.getBoundingBox().union(rider.getBoundingBox());
        var to = other.getBoundingBox();
        double dx = Math.max(0, Math.max(from.minX - to.maxX, to.minX - from.maxX));
        double dy = Math.max(0, Math.max(from.minY - to.maxY, to.minY - from.maxY));
        double dz = Math.max(0, Math.max(from.minZ - to.maxZ, to.minZ - from.maxZ));
        return dx * dx + dy * dy + dz * dz <= 4;
    }

    public static boolean accepts(PlayerEntity mount, Entity passenger) {
        if (DrakeSoulbinding.role(mount) != 0) return false;
        if (passenger instanceof PlayerEntity) return DrakeEquipment.canRide(mount);
        if (passenger instanceof PillagerEntity) return canCarryPillager(mount);
        return passenger instanceof MobEntity && canCarryMob(mount) && humanoidPassenger(passenger);
    }

    /** Shared passenger shape/category filter; the vehicle still owns capacity and admission. */
    public static boolean humanoidPassenger(Entity passenger) {
        return passenger instanceof PlayerEntity || passenger instanceof MobEntity
                && (passenger instanceof Merchant || passenger.getType().isIn(HUMANOID_PASSENGERS));
    }

    public static void register() {
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> MountRideSession.flush(handler.player));
        ServerPlayNetworking.registerGlobalReceiver(INPUT, (server, rider, handler, buf, sender) -> {
            float sideways = buf.readFloat(), forward = buf.readFloat(), yaw = buf.readFloat();
            boolean jump = buf.readBoolean();
            if (!Float.isFinite(sideways) || !Float.isFinite(forward) || !Float.isFinite(yaw)) return;
            server.execute(() -> {
                Entity mount = rider.getVehicle();
                if (!canControl(mount, rider)) return;
                Input input = new Input(MathHelper.clamp(sideways, -1, 1), MathHelper.clamp(forward, -1, 1),
                        jump, MathHelper.wrapDegrees(yaw), mount.getWorld().getTime(), rider.getId());
                publishInput(mount, input);
            });
        });
        ServerPlayNetworking.registerGlobalReceiver(CHEST, (server, player, handler, buf, sender) -> server.execute(() -> {
            if (DrakeFeralization.controlled(player) || DrakeFeralization.itemsRestricted(player)) return;
            if (player.getVehicle() instanceof LivingEntity mount && DrakeEquipment.canRide(mount))
                RiderChestInventory.open(player, mount);
            else RiderChestInventory.open(player, player);
        }));
    }

    public static boolean canControl(Entity mount, LivingEntity rider) {
        if (mount == null || !mount.isAlive() || !rider.isAlive() || mount.getFirstPassenger() != rider
                || !(DrakeEquipment.canRide(mount) || rider instanceof PillagerEntity
                && mount instanceof PlayerEntity player && canCarryPillager(player)) || !DrakeEquipment.hasReins(mount)) return false;
        return rider instanceof PlayerEntity player && !player.isSpectator()
                || rider instanceof PillagerEntity pillager && !pillager.isAiDisabled()
                && (mount instanceof PlayerEntity player && canCarryPillager(player) || mount instanceof StableDrakeEntity);
    }

    private static void publishInput(Entity mount, Input input) {
        Input previous = ((State) mount).sscExtras$getRiderInput();
        if (previous != null && previous.rider() == input.rider() && previous.sideways() == input.sideways()
                && previous.forward() == input.forward() && previous.jump() == input.jump() && previous.sprint() == input.sprint()
                && Math.abs(MathHelper.wrapDegrees(previous.yaw() - input.yaw())) < .5f && input.tick() - previous.tick() < 10) return;
        ((State) mount).sscExtras$setRiderInput(input);
        if (!(mount instanceof ServerPlayerEntity owner)) return;
        var packet = PacketByteBufs.create();
        packet.writeInt(input.rider());
        packet.writeFloat(input.sideways());
        packet.writeFloat(input.forward());
        packet.writeFloat(input.yaw());
        packet.writeBoolean(input.jump());
        packet.writeBoolean(input.sprint());
        ServerPlayNetworking.send(owner, INPUT, packet);
    }

    public static void tickPillager(PillagerEntity pillager) {
        if (!(pillager.getVehicle() instanceof LivingEntity mount)
                || !(mount instanceof PlayerEntity || mount instanceof StableDrakeEntity)) return;
        var enemy = pillager.getTarget();
        var path = pillager.getNavigation().getCurrentPath();
        var battle = DrakeBattleGoal.of(pillager);
        var buyer = pillager instanceof MountBuyerEntity visitor ? visitor : null;
        Vec3d direct = buyer != null ? buyer.directDestination() : battle != null && battle.mount() == mount ? battle.directDestination() : null;
        float forward = 0, yaw = mount.getYaw();
        boolean jump = false, sprint = false;
        boolean moving = direct != null || buyer != null && buyer.travelling() || battle != null && battle.mount() == mount && battle.pathing()
                || enemy != null && enemy.isAlive() && enemy != mount && !pillager.isTeammate(enemy);
        if (canControl(mount, pillager) && moving && (direct != null || path != null && !path.isFinished())) {
            if (direct == null) advancePath(path, mount);
            if (direct != null || !path.isFinished()) {
                var node = direct != null ? direct : path.getNodePosition(mount);
                double dx = node.x - mount.getX(), dz = node.z - mount.getZ();
                yaw = (float)(MathHelper.atan2(dz, dx) * 180 / Math.PI) - 90;
                forward = direct != null ? .8f : MathHelper.clamp((float)pillager.getMoveControl().getSpeed(), 0, 1);
                sprint = (battle == null || !battle.leading()) && direct == null && path != null && path.getEnd() != null
                        && mount.squaredDistanceTo(Vec3d.ofBottomCenter(path.getTarget())) > 100
                        && (!(mount instanceof PlayerEntity player) || player.getHungerManager().getFoodLevel() > 6);
                if (sprint) forward = 1;
                jump = node.y > mount.getY() + 1 && dx * dx + dz * dz < 2.25;
            }
        }
        Input previous = ((State)mount).sscExtras$getRiderInput();
        if (forward != 0 || jump || previous != null && previous.rider() == pillager.getId() && previous.moving())
            publishInput(mount, new Input(0, forward, jump, yaw, mount.getWorld().getTime(), pillager.getId(), sprint));
    }

    public static void advancePath(net.minecraft.entity.ai.pathing.Path path, LivingEntity mount) {
        while (path != null && !path.isFinished()) {
            var node = path.getNodePosition(mount);
            double dx = node.x - mount.getX(), dz = node.z - mount.getZ();
            boolean descending = path.getCurrentNodeIndex() + 1 < path.getLength()
                    && path.getNode(path.getCurrentNodeIndex() + 1).y < node.y;
            if (dx * dx + dz * dz >= .36 || node.y > mount.getY() + .5 && !descending) break;
            path.next();
        }
    }

    public static Input input(Entity mount) {
        Input input = ((State) mount).sscExtras$getRiderInput();
        if (input == null || !input.moving() || mount.getWorld().getTime() - input.tick() > 20
                || !(mount.getFirstPassenger() instanceof LivingEntity rider) || rider.getId() != input.rider()
                || !canControl(mount, rider)) return null;
        return input;
    }

    public static Vec3d movement(LivingEntity mount, Vec3d own) {
        Input input = input(mount);
        if (mount.getFirstPassenger() instanceof PillagerEntity && (input != null || !(mount instanceof PlayerEntity)))
            mount.setSprinting(input != null && input.sprint());
        if (input == null) return own;
        mount.setYaw(input.yaw());
        mount.setHeadYaw(input.yaw());
        mount.bodyYaw = input.yaw();
        if (input.jump() && mount.isOnGround()) {
            if (mount instanceof PlayerEntity player) player.jump();
            else if (mount instanceof StableDrakeEntity drake) drake.riderJump();
        }
        return new Vec3d(input.sideways() * .5, own.y, input.forward() < 0 ? input.forward() * .25 : input.forward());
    }
}
