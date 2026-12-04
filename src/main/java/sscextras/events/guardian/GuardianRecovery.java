package sscextras.events.guardian;

import net.minecraft.entity.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WanderingTraderManager;
import sscextras.mixin.GuardianSpawnerAccessor;
import java.util.Comparator;
import sscextras.events.farm.FarmCoreBearer;
import sscextras.events.farm.FarmCoreRecovery;
import sscextras.blocks.pedestal.DrakePedestal;
import sscextras.blocks.pedestal.GuardianPedestal;
import sscextras.entities.golem.DrakeGolem;
import sscextras.entities.guardian.GuardianCores;
import sscextras.entities.guardian.GuardianEnergy;
import sscextras.entities.guardian.GuardianShellEntity;
import sscextras.entities.guardian.RuneboundGuardian;
import sscextras.items.guardian.GuardianEquipment;

public final class GuardianRecovery {
    private GuardianRecovery() { }

    public static boolean tradersSpawn(ServerWorld world) {
        return ((GuardianSpawnerAccessor)world).sscExtras$spawners().stream().anyMatch(WanderingTraderManager.class::isInstance);
    }

    private static final int GIVE_UP_DELAY = 15 * 20;
    private enum Offer {
        NONE, IMMEDIATE, DELAYED;
        boolean available(int ticks) { return this == IMMEDIATE || this == DELAYED && ticks >= GIVE_UP_DELAY; }
    }

    private static boolean farmTransfer(ServerPlayerEntity player) {
        var admission = sscextras.events.farm.FarmConversionState.get(player.getServer()).admissions.get(player.getUuid());
        return admission != null && (admission.switchingCore() || admission.ritual != null);
    }
    private static Offer offer(ServerPlayerEntity player) {
        var core = GuardianCores.record(player);
        return core == null || farmTransfer(player) ? Offer.NONE : offer(player, core, dropped(player, core));
    }
    private static Offer offer(ServerPlayerEntity player, GuardianWorldState.Core core, ItemEntity drop) {
        var state = RuneboundGuardian.state(player);
        if (!player.isAlive() || core.destroyed || !player.getUuid().equals(core.owner)
                || state.ritualTicks != 0 || sscextras.events.rituals.RitualView.active(player)
                || sscextras.items.statue.StatueCrates.packed(player)) return Offer.NONE;
        var binding = GuardianVillages.claim(player);
        if (binding != null && binding.ritualTicks > 0) return Offer.NONE;
        if (!state.detached) {
            return state.deactivated && !state.statueMode && !player.isCreative()
                    && state.energy < GuardianEnergy.RESTART && GuardianCores.canExtract(player) ? Offer.DELAYED : Offer.NONE;
        }
        if ("block".equals(core.location) || "entity".equals(core.location)) return Offer.DELAYED;
        if (drop != null) return !state.siphoned && !tradersSpawn((ServerWorld)drop.getWorld()) ? Offer.IMMEDIATE : Offer.NONE;
        if (!"item".equals(core.location) || core.holder == null) return Offer.NONE;
        // A dropped shulker box still holds the soul in storage.
        var world = player.getServer().getWorld(core.world);
        return world != null && world.getEntity(core.holder) instanceof ItemEntity item && item.isAlive()
                && sscextras.items.inventory.TrackedItemLocations.containsCore(item.getStack(), core.id) ? Offer.DELAYED : Offer.NONE;
    }
    public static boolean canGiveUp(ServerPlayerEntity player) {
        return offer(player).available(RuneboundGuardian.state(player).giveUpTicks);
    }
    public static void tickGiveUp(ServerPlayerEntity player) {
        tickGiveUp(player, offer(player));
    }
    private static void tickGiveUp(ServerPlayerEntity player, Offer offer) {
        var state = RuneboundGuardian.state(player);
        state.giveUpTicks = offer == Offer.DELAYED ? Math.min(GIVE_UP_DELAY, state.giveUpTicks + 1) : 0;
        boolean visible = offer.available(state.giveUpTicks);
        if (state.canGiveUp != visible) { state.canGiveUp = visible; state.sync(); }
    }

    public static void giveUp(ServerPlayerEntity player) {
        if (!canGiveUp(player)) return;
        // Keep an unpowered body, its inventory and its accessories in the same vessel as a normal extraction.
        if (!RuneboundGuardian.state(player).detached && !GuardianCores.extract(player)) return;
        GuardianCores.abandon(player);
    }

    public static void tick(ServerPlayerEntity player, GuardianWorldState.Village binding) {
        var core = GuardianCores.record(player);
        var state = RuneboundGuardian.state(player);
        if (core == null) return;
        if (farmTransfer(player)) { tickGiveUp(player, Offer.NONE); suspend(player); return; }
        if (!player.isAlive() || core.destroyed || !state.detached || state.ritualTicks > 0 || binding != null && binding.ritualTicks > 0) {
            tickGiveUp(player, Offer.NONE); stop(player); return;
        }
        var drop = dropped(player, core);
        tickGiveUp(player, offer(player, core, drop));
        var holderWorld = player.getServer().getWorld(core.world);
        var holder = holderWorld == null || core.holder == null ? null : holderWorld.getEntity(core.holder);
        var bearer = holder instanceof VillagerEntity farmer && farmer.isAlive() && farmer.getUuid().equals(core.rescuer)
                && core.id.equals(GuardianCores.id(farmer.getMainHandStack())) ? farmer : null;
        if (drop == null && bearer == null) {
            if (holder == null && "entity".equals(core.location) && core.rescuer != null && core.rescuer.equals(core.holder)) {
                // A saved handoff may be in an unloaded chunk. Recheck the real hand when the resident loads.
                suspend(player); return;
            }
            if (core.recoveryRun != null || core.rescuer != null || core.traderTicks != 0 || FarmCoreRecovery.assigned(player)) {
                core.traderTicks = 0; stop(player);
            }
            return;
        }
        var claim = FarmCoreRecovery.claim(player);
        var farm = claim != null ? claim.farm() : FarmCoreRecovery.intakeFarm(player, drop, bearer);
        boolean villageBearer = bearer != null && !FarmCoreRecovery.carrying(bearer, core.id);
        boolean outsideHome = claim != null && drop != null
                && (!core.world.equals(claim.world()) || !claim.farm().contains(drop.getBlockPos()));
        var local = DrakeGolem.is(player) && (farm == null || outsideHome || villageBearer)
                ? GuardianCoreRecoveryEvent.villagePickup(player, holder, core) : null;
        if (local != null && outsideHome && sscextras.structures.farm.FarmSite.containing(holderWorld, drop.getBlockPos()) != null) local = null;
        if (farm != null && local == null && !villageBearer) {
            if (core.recoveryRun != null) { core.recoveryRun.finish(); core.recoveryRun = null; }
            FarmCoreRecovery.recover(player, core, farm, claim, drop, bearer);
        } else {
            FarmCoreRecovery.suspend(player);
            if (core.recoveryRun == null) core.recoveryRun = new GuardianCoreRecoveryEvent(player, core);
            core.recoveryRun.tick(binding, local);
        }
        GuardianWorldState.get(player.getServer()).markDirty();
    }
    public static void suspend(ServerPlayerEntity player) {
        FarmCoreRecovery.suspend(player);
        var core = GuardianCores.record(player);
        if (core != null && core.recoveryRun != null) {
            core.recoveryRun.finish(); core.recoveryRun = null;
        }
    }
    public static void stop(ServerPlayerEntity player) {
        var core = GuardianCores.record(player);
        if (core == null) return;
        suspend(player);
        core.rescuer = core.recoveryBody = null;
        core.recoveryTicks = core.insertionTicks = 0;
        var village = GuardianVillages.claim(player);
        if (village != null && village.ritualTicks == 0) village.rebuildTicks = village.recoveryTicks = 0;
        GuardianWorldState.get(player.getServer()).markDirty();
    }

    static boolean returnByTrader(ServerPlayerEntity player, GuardianWorldState.Village binding, GuardianCoreRecoveryEvent run) {
        var state = RuneboundGuardian.state(player);
        var core = GuardianCores.record(player);
        var drop = dropped(player, core);
        var personal = DrakeGolem.is(player) ? core.drakePedestal : null;
        if ((personal == null && binding == null) || !traderDue(core, drop)) return false;
        if (personal != null) {
            var world = player.getServer().getWorld(personal.getDimension());
            var home = personal.getPos();
            if (world == null) return false;
            world.getChunk(home);
            if (!DrakePedestal.intact(world, home)) return false;
            var slab = world.getBlockState(home);
            if (drop.getWorld() == world && home.equals(DrakePedestal.beneath(drop))) {
                core.traderReturned = true; core.traderTicks = 0;
                return false;
            }
            return leaveOnPedestal(player, core, run, drop, world, DrakePedestal.position(home, slab));
        }
        var world = player.getServer().getWorld(binding.world);
        if (world == null) return false;
        world.getChunk(binding.pedestal);
        if (!GuardianPedestal.intact(world, binding.pedestal)) return false;
        var center = GuardianPedestal.position(binding.pedestal);
        if (world.isNearOccupiedPointOfInterest(binding.pedestal)) {
            var body = waitingBody(player, binding, world, center, run);
            if (body == null) return false;
            var bearer = GuardianVillages.villagers(world, binding.pedestal).stream()
                    .filter(v -> !v.isBaby() && !v.isAiDisabled() && v.getMainHandStack().isEmpty() && run.available(v) && (!GuardianRitual.assigned(v) || v.getUuid().equals(core.rescuer)))
                    .min(Comparator.comparingDouble(v -> v.squaredDistanceTo(body))).orElse(null);
            boolean created = bearer == null;
            if (created) bearer = EntityType.VILLAGER.create(world);
            if (bearer == null) return false;
            var at = GuardianRitual.safeStation(bearer, body.getPos(), 0);
            if (at == null) return false;
            if (created) {
                bearer.refreshPositionAndAngles(at.x, at.y, at.z, 0, 0);
                bearer.initialize(world, world.getLocalDifficulty(body.getBlockPos()), SpawnReason.EVENT, null, null);
                bearer.setBreedingAge(0); bearer.setPersistent();
                if (!world.spawnEntity(bearer)) return false;
            }
            if (!run.worker(bearer)) { if (created) bearer.discard(); return false; }
            if (!FarmCoreBearer.takeDrop(bearer, drop)) {
                run.resetWork(); if (created) bearer.discard();
                return false;
            }
            core.recoveryTicks = 0;
            bearer.getNavigation().stop(); bearer.setVelocity(Vec3d.ZERO);
            bearer.refreshPositionAndAngles(at.x, at.y, at.z, 0, 0);
            core.insertionTicks = 1;
            binding.rebuildTicks = 1;
            state.recoveryHintPending = true; state.traderRecoveryHint = true;
        } else return leaveOnPedestal(player, core, run, drop, world, center);
        returned(player, core);
        return true;
    }

    private static boolean leaveOnPedestal(ServerPlayerEntity player, GuardianWorldState.Core core, GuardianCoreRecoveryEvent run,
                                          ItemEntity drop, ServerWorld world, Vec3d center) {
        if (returnDrop(drop, world, center) == null) return false;
        run.resetWork();
        player.sendMessage(Text.translatable("message.ssc-extras.guardian.trader_pedestal"), false);
        returned(player, core); return true;
    }

    static GuardianShellEntity waitingBody(ServerPlayerEntity player, GuardianWorldState.Village village, ServerWorld world, Vec3d center,
            GuardianCoreRecoveryEvent run) {
        if (!world.isChunkLoaded(new net.minecraft.util.math.ChunkPos(village.pedestal).toLong())) return null;
        if (village.bodyPos != null) {
            world.getChunk(village.bodyPos);
            if (!world.isChunkLoaded(new net.minecraft.util.math.ChunkPos(village.bodyPos).toLong())) return null;
        }
        var body = village.body == null ? null : world.getEntity(village.body) instanceof GuardianShellEntity shell && shell.isAlive() ? shell : null;
        if (body != null && body.squaredDistanceTo(center) > GuardianEquipment.RANGE * GuardianEquipment.RANGE) body = null;
        if (body != null && !body.core.isEmpty()) return null;
        if (body == null) {
            body = GuardianCores.SHELL.create(world);
            body.refreshPositionAndAngles(center.x, center.y, center.z, 180, 0);
            if (!world.isSpaceEmpty(body)) return null;
            body.formerOwner = player.getUuid(); body.stage(3); body.restoreEnergy(100); body.setHealth(26);
            if (!world.spawnEntity(body)) return null;
            village.body = body.getUuid();
        }
        if (!run.body(body)) return null;
        body.work(0); village.bodyPos = body.getBlockPos();
        GuardianWorldState.get(player.getServer()).markDirty();
        return body;
    }
    public static boolean insertGesture(VillagerEntity bearer, Vec3d center, int ticks) {
        bearer.getLookControl().lookAt(center.x, center.y + 1.4, center.z);
        if (ticks == 20) {
            bearer.swingHand(net.minecraft.util.Hand.MAIN_HAND);
            GuardianRitual.sound((ServerWorld)bearer.getWorld(), center, net.minecraft.sound.SoundEvents.BLOCK_BEACON_ACTIVATE, 1);
        }
        return ticks >= 40;
    }
    public static ItemEntity dropped(ServerPlayerEntity player, GuardianWorldState.Core core) {
        if (!"item".equals(core.location) || core.holder == null) return null;
        var world = player.getServer().getWorld(core.world);
        return world != null && world.getEntity(core.holder) instanceof ItemEntity item && item.isAlive()
                && core.id.equals(GuardianCores.id(item.getStack())) ? item : null;
    }
    public static boolean traderDue(GuardianWorldState.Core core, ItemEntity item) {
        if (item == null || core.traderReturned || !tradersSpawn((ServerWorld)item.getWorld())) {
            core.traderTicks = 0; return false;
        }
        if (core.traderTicks < 300) return ++core.traderTicks == 300;
        return item.age % 20 == 0;
    }
    public static ItemEntity returnDrop(ItemEntity source, ServerWorld world, Vec3d center) {
        if (!source.isAlive() || GuardianCores.id(source.getStack()) == null) return null;
        var delivered = new ItemEntity(world, center.x, center.y + .25, center.z, source.getStack().copy());
        delivered.setVelocity(Vec3d.ZERO); delivered.setNeverDespawn(); delivered.setToDefaultPickupDelay();
        if (world.getBlockCollisions(delivered, delivered.getBoundingBox()).iterator().hasNext() || !world.spawnEntity(delivered)) return null;
        source.setStack(ItemStack.EMPTY); source.discard(); GuardianCores.observe(delivered);
        return delivered;
    }
    public static void returned(ServerPlayerEntity player, GuardianWorldState.Core core) {
        core.traderReturned = true; core.traderTicks = 0;
        var state = RuneboundGuardian.state(player);
        state.recoveryBlackout = 25; state.resetGiveUp(); state.sync();
    }
}
