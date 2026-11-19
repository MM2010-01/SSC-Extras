package sscextras.events.farm;

import java.util.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.*;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.events.VillagerWork;
import sscextras.entities.golem.*;
import sscextras.events.guardian.GuardianRitual;
import sscextras.entities.player.*;
import sscextras.events.rituals.*;

/** One reserved farmer seals and smooths the existing stone head in the mud detention area. */
public final class FarmBlindingRitual extends AbstractRitual<FarmBlindingRitual> {
    private static final Identifier CONTROL = DrakeGolem.id("farm_blinding");
    private static final List<RitualStage<FarmBlindingRitual>> STAGES = List.of(
            RitualStage.afterAndWhen("prepare_eyes", 40, r -> true, r -> true),
            RitualStage.afterAndWhen("seal_eyes", 80, r -> true, r -> true),
            RitualStage.afterAndWhen("smooth_eyes", 100, r -> true, r -> {
                var body = DrakeGolemBody.get(r.player); if (body == null) return false;
                body.eyeless(true); FarmConversions.hint(r.player, "eyes_sealed"); return true;
            }),
            RitualStage.afterAndWhen("release_eyes", 20, r -> true, r -> true));
    private final ServerPlayerEntity player;
    private final ServerWorld world;
    private final FarmConversionState.Admission data;
    private VillagerEntity farmer;
    private PlayerControl.Handle control;
    private String announced = "";

    public FarmBlindingRitual(ServerPlayerEntity player, FarmConversionState.Admission data) {
        super(STAGES, data.ritual); this.player = player; this.data = data; world = player.getServerWorld();
        stages.resume();
    }
    public void tick() {
        if (status() == Status.FINISHED) return;
        if (!player.isAlive() || player.isCreative() || player.isSpectator() || player.isDisconnected()
                || player.getWorld() != world || !DrakeGolem.is(player)
                || !(data.service ? data.farm.contains(player.getBlockPos()) : FarmConversions.detained(player, data.farm))) {
            finish(); return;
        }
        boolean ready = worker();
        if (ready) {
            farmer.getLookControl().lookAt(player.getEyePos().x, player.getEyePos().y, player.getEyePos().z);
            if (farmer.squaredDistanceTo(player) > 6.25 || !farmer.canSee(player)) {
                var desired = player.getPos().add(player.getRotationVec(1).multiply(2, 0, 2));
                var station = VillagerWork.safeStation(farmer, desired);
                if (station != null) VillagerWork.walk(farmer, station, .8, true);
                ready = false;
            } else {
                farmer.getNavigation().stop();
                if (control == null || !control.active()) control = PlayerControl.tryStart(player, CONTROL, () -> new PlayerBrain() {
                    public net.minecraft.world.World world() { return world; }
                    public Vec3d movement() { return Vec3d.ZERO; }
                    public boolean freeLook() { return true; }
                    public void think() { player.setVelocity(Vec3d.ZERO); }
                    public void stop() { }
                }, 0);
                ready = control != null && control.active();
            }
        }
        if (ready) {
            resume(); RitualView.begin(player, this);
            String phase = stages.current().id();
            if (!phase.equals(announced)) { announced = phase; if (!phase.equals("release_eyes")) FarmConversions.hint(player, phase); }
            perform(farmer, player, phase, data.ritual.elapsed());
        } else {
            pause(); releaseControl();
        }
        var result = stages.tick(this, 1, ready); FarmConversionState.get(player.getServer()).markDirty();
        if (result == RitualStageRunner.Result.COMPLETE || result == RitualStageRunner.Result.CANCELLED) finish();
    }
    /** Shared physical action for player rituals and the farm's native worker; callers own stage commits. */
    public static void perform(VillagerEntity farmer, net.minecraft.entity.LivingEntity body, String phase, int elapsed) {
        VillagerWork.prop(farmer, phase.equals("seal_eyes") ? GuardianRitual.LIQUID_STONE : GuardianRitual.CHISEL);
        if (elapsed % 16 != 0 || !(body.getWorld() instanceof ServerWorld world)) return;
        farmer.swingHand(Hand.MAIN_HAND);
        boolean smoothing = phase.equals("smooth_eyes");
        world.playSound(null, body.getBlockPos(), smoothing ? SoundEvents.ENTITY_VILLAGER_WORK_MASON : SoundEvents.ITEM_BOTTLE_EMPTY,
                SoundCategory.NEUTRAL, .6f, .85f);
        if (smoothing) {
            var face = body.getEyePos();
            world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, net.minecraft.block.Blocks.STONE.getDefaultState()),
                    face.x, face.y, face.z, 5, .2, .1, .2, .02);
        }
    }
    private boolean worker() {
        if (farmer != null && (!farmer.isAlive() || farmer.isRemoved() || farmer.getWorld() != world)) {
            VillagerWork.releaseWorker(farmer); releaseParticipant(farmer.getUuid()); farmer = null;
        }
        if (farmer != null) return true;
        var candidates = FarmConversions.residents(world, data.farm);
        candidates.sort(Comparator.comparingDouble(v -> v.squaredDistanceTo(player)));
        for (var candidate : candidates) {
            var held = candidate.getMainHandStack();
            if (!held.isEmpty() && !(held.hasNbt() && held.getNbt().getBoolean("GuardianProp"))) continue;
            if (reserve(DrakeOutpostOwnership.get(player.getServer()).assignments(), List.of(player.getUuid(), candidate.getUuid()))) {
                farmer = candidate; data.caretaker = farmer.getUuid();
                farmer.addCommandTag("ssc_extras_guardian_worker"); farmer.wakeUp(); return true;
            }
        }
        return false;
    }
    private void releaseControl() {
        if (control != null && control.active()) control.close(); control = null;
        RitualView.end(player, this);
    }
    @Override protected void releaseParticipants() {
        releaseControl();
        if (farmer != null && owns(farmer.getUuid())) VillagerWork.releaseWorker(farmer);
    }
}
