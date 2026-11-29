package sscextras.events.guardian;

import sscextras.entities.player.Announce;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.Hand;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import sscextras.events.rituals.RitualComposition;
import sscextras.events.rituals.RitualProgress;
import sscextras.events.rituals.RitualStage;
import sscextras.events.rituals.RitualStageRunner;
import java.util.List;
import java.util.Objects;

import static sscextras.events.guardian.GuardianRitual.*;
import sscextras.entities.guardian.GuardianCores;
import sscextras.entities.guardian.GuardianEscort;
import sscextras.entities.guardian.GuardianShellEntity;

/** Villager/core adapter; the shared runner owns advancement and committed effects. */
final class GuardianAwakening extends AbstractGuardianRitual<GuardianAwakening> {
    static final RitualComposition COMPOSITION = new RitualComposition(List.of(
            // Allow the navigator's arrival radius without leaving workers inside the 4x4 cast.
            new RitualComposition.Participant("guide", new Vec3d(.5, -.75, -3.5), true),
            new RitualComposition.Participant("left_carver", new Vec3d(-3.5, -.75, -.5), false),
            new RitualComposition.Participant("right_carver", new Vec3d(3.5, -.75, -.5), false)));
    private static final List<RitualStage<GuardianAwakening>> STAGES = List.of(
            RitualStage.afterAndWhen("escort", 1, r -> true, GuardianAwakening::arrive),
            RitualStage.afterAndWhen("binding", SOUL_START - 1, r -> true, GuardianAwakening::beginSoul),
            RitualStage.afterAndWhen("extraction", SOUL_SEALED - SOUL_START, r -> true, GuardianAwakening::sealSoul),
            RitualStage.afterAndWhen("encasing", ENCASED - SOUL_SEALED, r -> true, GuardianAwakening::beginCarving),
            RitualStage.afterAndWhen("carving", SCULPTED - ENCASED, r -> r.village.stoneCast.finished(), GuardianAwakening::returnSoul),
            RitualStage.afterAndWhen("release", COMPLETE - SCULPTED, r -> true, r -> {
                Announce.formChange(r.player, Text.translatable("message.ssc-extras.guardian.ritual_complete", r.state().guardianName));
                return true;
            }));

    private boolean failed, spaceHint;

    GuardianAwakening(ServerPlayerEntity player, GuardianWorldState.Village village) {
        super(player, village, COMPOSITION, STAGES, progress(village));
    }

    private static RitualProgress progress(GuardianWorldState.Village village) {
        if (village.awakening == null) village.awakening = legacyProgress(village.ritualTicks);
        return village.awakening;
    }

    static RitualProgress legacyProgress(int nextTick) {
        return RitualProgress.fromTimeline(STAGES, Math.max(0, Math.min(COMPLETE, nextTick - 1)));
    }
    int ticks() {
        if (village.awakening.finished()) return 0;
        return stages.current().id().equals("carving") ? Math.min(SCULPTED, stages.timeline() + 1) : stages.timeline() + 1;
    }
    private GuardianShellEntity shell() {
        return village.body != null && world.getEntity(village.body) instanceof GuardianShellEntity body && body.isAlive() ? body : null;
    }

    RitualStageRunner.Result tick() {
        if (!resolveActors()) return RitualStageRunner.Result.CANCELLED;
        String stage = stages.current().id();
        if ((stage.equals("encasing") || stage.equals("carving")) && shell() == null) return RitualStageRunner.Result.CANCELLED;
        boolean ready = assign();
        if (ready && !stage.equals("release")) ready = clearPedestal();
        if (ready) ready = stage.equals("escort") ? approach() : positionActors();
        if (ready && (stage.equals("carving") || stage.equals("encasing") && village.awakening.elapsed() >= ENCASED - SOUL_SEALED - 1)) {
            ready = village.stoneCast.harden(world, village.pedestal, shell());
            if (!ready && !spaceHint) player.sendMessage(Text.translatable("message.ssc-extras.guardian.ritual_space"), false);
            spaceHint = !ready;
        }
        if (ready) { resume(); present(stage); }
        else { village.stoneCast.clearCracks(world); pause(); }
        var result = stages.tick(this, 1, ready);
        return failed ? RitualStageRunner.Result.CANCELLED : result;
    }

    private boolean clearPedestal() {
        for (var blocker : GuardianStoneCast.blockers(world, village.pedestal, shell())) {
            if (blocker == player || villagers.contains(blocker)) continue;
            var assignments = sscextras.events.drakes.DrakeOutpostOwnership.get(player.getServer()).assignments();
            if (blocker.hasVehicle() || blocker.hasPassengers() || !reserve(assignments, List.of(blocker.getUuid()))) return false;
            var worker = villagers.subList(1, villagers.size()).stream()
                    .min(java.util.Comparator.comparingDouble(v -> v.squaredDistanceTo(blocker))).orElseThrow();
            worker.getLookControl().lookAt(blocker);
            if (worker.squaredDistanceTo(blocker) > 16) {
                var approach = safeStation(worker, blocker.getPos());
                if (approach != null) walk(worker, approach, .8, true);
                return false;
            }
            Vec3d destination = null;
            for (var offset : new Vec3d[]{new Vec3d(5, -.75, 0), new Vec3d(-5, -.75, 0),
                    new Vec3d(0, -.75, 5), new Vec3d(0, -.75, -5)}) {
                destination = safeStation(blocker, center.add(offset), box -> !GuardianStoneCast.obstructs(village.pedestal, box)
                        && world.getOtherEntities(blocker, box, e -> e.isAlive() && !e.isSpectator()).isEmpty());
                if (destination != null) break;
            }
            if (destination == null) return false;
            if (blocker instanceof GuardianShellEntity guardian) guardian.routes.stop(true);
            else if (blocker instanceof MobEntity mob) mob.getNavigation().stop();
            blocker.teleport(destination.x, destination.y, destination.z);
            blocker.setVelocity(Vec3d.ZERO); blocker.fallDistance = 0;
            worker.swingHand(Hand.MAIN_HAND);
            sound(world, worker.getPos(), SoundEvents.ENTITY_VILLAGER_WORK_MASON, 1);
            return false;
        }
        return true;
    }

    private boolean approach() {
        var guide = villagers.get(COMPOSITION.index("guide"));
        prop(guide, Items.LEAD);
        var state = state();
        if (state.escort == null) {
            walk(guide, player.getPos(), 1, true); guide.getLookControl().lookAt(player);
            if (player.squaredDistanceTo(guide) > 6.25 || !guide.canSee(player)) return false;
            state.escort = new GuardianEscort(player, center);
            state.ritualGuideId = guide.getId();
            player.clearActiveItem(); player.closeHandledScreen(); player.setSprinting(false);
            player.getAbilities().flying = false; player.sendAbilitiesUpdate(); state.sync();
        }
        Vec3d target = safeStation(guide, center, COMPOSITION.index("guide"));
        if (target != null) walk(guide, target, 1, true);
        if (center.squaredDistanceTo(player.getPos()) > .64) { state.escort.guide(); return false; }
        return true;
    }
    private boolean arrive() {
        stopEscort(player);
        player.teleport(world, center.x, center.y, center.z, 180, 0); player.setOnGround(true);
        return true;
    }
    private void present(String stage) {
        int time = ticks();
        if ((stage.equals("binding") || stage.equals("extraction")) && !state().detached) {
            player.setVelocity(Vec3d.ZERO); player.setPosition(center); player.setYaw(180); player.setHeadYaw(180); player.bodyYaw = 180;
        }
        switch (stage) {
            case "binding" -> {
                prop(villagers.get(1), Items.CHAIN); prop(villagers.get(2), Items.CHAIN);
                if (time == 40) sound(world, center, SoundEvents.BLOCK_CHAIN_PLACE, .7f);
            }
            case "extraction" -> {
                prop(villagers.get(0), GuardianCores.INACTIVE_CORE);
                Vec3d source = center.add(0, 1.5, 0), target = villagers.get(0).getPos().add(0, 1.2, 0);
                Vec3d soul = source.lerp(target, (time - SOUL_START) / (double)(SOUL_SEALED - SOUL_START));
                world.spawnParticles(ParticleTypes.SOUL, soul.x, soul.y, soul.z, 3, .10, .20, .10, .01);
                world.spawnParticles(ParticleTypes.ENCHANT, center.x, center.y + 1.5, center.z, 4, 1, 1, 1, .3);
                if (time % 30 == 0) sound(world, center, SoundEvents.ENTITY_VILLAGER_AMBIENT, .6f);
            }
            case "encasing" -> {
                shell().work(1 + (time - SOUL_SEALED) * 99 / (ENCASED - SOUL_SEALED));
                prop(villagers.get(1), LIQUID_STONE); prop(villagers.get(2), LIQUID_STONE);
                if (time % 5 == 0) world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.FALLING_DUST,
                        net.minecraft.block.Blocks.STONE.getDefaultState()), center.x, center.y + 2.7, center.z, 18, .45, .1, .45, .02);
            }
            case "carving" -> {
                for (int i = 1; i < villagers.size(); i++) prop(villagers.get(i), CHISEL);
                village.stoneCast.carve(world, villagers.subList(1, villagers.size()));
            }
        }
    }
    private boolean beginSoul() {
        prop(villagers.get(0), GuardianCores.INACTIVE_CORE);
        Announce.formChange(player, Text.translatable("message.ssc-extras.guardian.ritual_soul"));
        return true;
    }
    private boolean sealSoul() {
        var bearer = villagers.get(0);
        var body = GuardianCores.sealForRitual(player, core -> {
            clearProp(bearer); bearer.equipStack(EquipmentSlot.MAINHAND, core);
            bearer.setEquipmentDropChance(EquipmentSlot.MAINHAND, 2);
            GuardianCores.observe(core, bearer, "entity");
        });
        if (body == null) { failed = true; return false; }
        body.work(1); village.body = body.getUuid();
        sound(world, center, SoundEvents.BLOCK_BEACON_ACTIVATE, 1);
        Announce.formChange(player, Text.translatable("message.ssc-extras.guardian.ritual_stone"));
        return true;
    }
    private boolean beginCarving() {
        if (!village.stoneCast.harden(world, village.pedestal, shell())) return false;
        shell().stage(3); shell().work(100);
        Announce.formChange(player, Text.translatable("message.ssc-extras.guardian.ritual_carving"));
        return true;
    }
    @Override protected void releaseParticipants() {
        if (world != null) village.stoneCast.clearCracks(world);
        super.releaseParticipants();
    }
    private boolean returnSoul() {
        var body = shell(); body.work(0); body.restoreEnergy(200); body.setHealth(26);
        var bearer = villagers.get(0); var core = bearer.getMainHandStack();
        if (!Objects.equals(GuardianCores.id(core), state().coreId) || !GuardianCores.occupy(player, body, core)) {
            failed = true; return false;
        }
        bearer.equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        village.readyDay = -1;
        state().ritualTicks = SCULPTED;
        Announce.formChange(player, Text.translatable("message.ssc-extras.guardian.ritual_commands", state().guardianName));
        return true;
    }
}
