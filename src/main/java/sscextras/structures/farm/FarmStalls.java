package sscextras.structures.farm;

import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.blocks.pedestal.DrakePedestal;
import sscextras.entities.guardian.GuardianCores;
import sscextras.entities.guardian.GuardianShellEntity;
import sscextras.entities.golem.DrakeWorkerEntity;
import sscextras.events.NpcEvent;
import sscextras.events.farm.FarmConversionState;
import sscextras.events.farm.FarmPlots;
import sscextras.events.farm.FarmPresentation;
import sscextras.events.farm.FarmText;
import sscextras.items.farm.FarmEquipment;

/** Durable housing belongs to the farm save; the core remains the designation's authority. */
public final class FarmStalls {
    public record Claim(RegistryKey<World> world, FarmSite farm, int stall, String designation) {
        public NbtCompound write(UUID player) {
            var tag = new NbtCompound(); tag.putUuid("Player", player);
            tag.putString("World", world.getValue().toString()); tag.putLong("Origin", farm.origin().asLong());
            tag.putInt("Stall", stall); tag.putString("Designation", designation); return tag;
        }
        public static Claim read(NbtCompound tag) {
            var dimension = Identifier.tryParse(tag.getString("World")); int stall = tag.getInt("Stall");
            return dimension == null || !tag.contains("Stall") || stall < 0 || stall >= DrakeFarmLayout.WORKER_HOMES.length ? null
                    : new Claim(RegistryKey.of(RegistryKeys.WORLD, dimension), new FarmSite(BlockPos.fromLong(tag.getLong("Origin"))),
                            stall, tag.getString("Designation"));
        }
    }
    private FarmStalls() { }
    /** The two front gates of a compact pedestal bay; expanded bays may have no gates here. */
    public static List<BlockPos> exitGates(ServerWorld world, BlockPos home) {
        var state = world.getBlockState(home);
        if (!DrakePedestal.isPedestal(state)) return List.of();
        var front = state.get(DrakePedestal.FACING);
        return java.util.stream.IntStream.range(0,2).mapToObj(side -> DrakePedestal.part(home,state,side).offset(front))
                .filter(pos -> world.getBlockState(pos).getBlock() instanceof net.minecraft.block.FenceGateBlock).toList();
    }
    public static BlockPos home(ServerWorld world, FarmSite farm, int stall) {
        return farm.at(DrakeFarmLayout.workerHome(FarmPlots.layoutVersion(world, farm), stall));
    }
    public static BlockPos sign(ServerWorld world, FarmSite farm, int stall) { return home(world, farm, stall).add(0, 2, -3); }
    private static BlockPos sign(FarmConversionState state, Claim claim) {
        var layout = state.plots.get(GlobalPos.create(claim.world, claim.farm.origin()));
        return claim.farm.at(DrakeFarmLayout.workerHome(layout == null ? 1 : layout.layoutVersion, claim.stall)).add(0, 2, -3);
    }
    public static Claim claim(ServerPlayerEntity player) { return FarmConversionState.get(player.getServer()).stalls.get(player.getUuid()); }
    public static void release(ServerPlayerEntity player, FarmEquipment.Binding binding) {
        release(player.getServer(), player.getUuid(), binding);
    }
    public static void release(net.minecraft.server.MinecraftServer server, UUID id, FarmEquipment.Binding binding) {
        var state = FarmConversionState.get(server); var old = state.stalls.get(id);
        if (old == null || !old.world.equals(binding.world()) || !old.farm.equals(binding.farm())) return;
        state.stalls.remove(id); state.markDirty();
        DrakeOutpostOwnership.get(server).queueSign(GlobalPos.create(old.world, sign(state, old)), "");
    }
    public static boolean assign(ServerPlayerEntity player, FarmSite farm) { return assign(player,farm,null); }
    /** An egg only enrolls a worker when its pedestal is one of the farm's authored stalls. */
    public record Bay(FarmSite farm, int stall) {}
    public static Bay bayAt(ServerWorld world, BlockPos corner) {
        var farm = FarmSite.containing(world, corner);
        if (farm == null || sscextras.events.farm.FarmCommunity.abandoned(world, farm)) return null;
        for (int i = 0; i < DrakeFarmLayout.WORKER_HOMES.length; i++)
            if (home(world, farm, i).equals(corner)) return new Bay(farm, i);
        return null;
    }
    public static boolean clearForBody(ServerWorld world, BlockPos corner, Bay bay, GuardianShellEntity model) {
        return clear(world, null, bay == null ? null : bay.farm, corner, bay == null ? -1 : bay.stall, null, model, null);
    }
    public static void claimWorker(DrakeWorkerEntity worker, Bay bay) {
        var world = (ServerWorld)worker.getWorld();
        var state = FarmConversionState.get(world.getServer());
        var claim = new Claim(world.getRegistryKey(), bay.farm, bay.stall, worker.getName().getString());
        state.stalls.put(worker.getUuid(), claim);
        state.markDirty();
        restoreSign(world, sign(world, bay.farm, bay.stall));
    }
    private static int firstBay(ServerWorld world, FarmSite farm) {
        return FarmPlots.layoutVersion(world, farm) >= DrakeFarmLayout.CORELESS_STALL ? 0 : 1;
    }
    public static boolean assign(ServerPlayerEntity player, FarmSite farm, BlockPos required) {
        var state = FarmConversionState.get(player.getServer()); var world = player.getServerWorld();
        if (sscextras.events.farm.FarmCommunity.abandoned(world, farm)) return false;
        var old = claim(player);
        if (old != null && old.world.equals(world.getRegistryKey()) && old.farm.equals(farm)) {
            if (required != null && !required.equals(home(world, farm, old.stall))) return false;
            restoreSign(world, sign(world, farm, old.stall)); return true;
        }
        var core = GuardianCores.record(player);
        if (core != null && core.destroyed) return false;
        var event = DrakeOutpostOwnership.get(player.getServer()).assignments().owner(player.getUuid());
        for (int stall = firstBay(world, farm); stall < DrakeFarmLayout.WORKER_HOMES.length; stall++) {
            var home = home(world, farm, stall);
            if (required!=null&&!required.equals(home))continue;
            if (!vacant(player, farm, home, event)) continue;
            String designation = core == null ? "Drake #" + sscextras.entities.golem.GolemDesignations.reserve(
                    player.getServer(), player.getUuid(), old == null ? "" : old.designation(), player.getRandom()) : core.name;
            var claim = new Claim(world.getRegistryKey(), farm, stall, designation);
            state.stalls.put(player.getUuid(), claim); state.markDirty();
            if (old != null) {
                DrakeOutpostOwnership.get(player.getServer()).queueSign(GlobalPos.create(old.world, sign(state, old)), "");
            }
            restoreSign(world, sign(world, farm, stall));
            FarmText.chat(player, "stall", designation, stall + 1);
            return true;
        }
        return false;
    }
    public static List<BlockPos> available(ServerPlayerEntity player,FarmSite farm) {
        return available(player, farm, null);
    }
    public static List<BlockPos> available(ServerPlayerEntity player,FarmSite farm,NpcEvent event) {
        var result=new ArrayList<BlockPos>();var existing=claim(player);var world=player.getServerWorld();
        if (sscextras.events.farm.FarmCommunity.abandoned(world, farm)) return result;
        for(int i=firstBay(world,farm);i<DrakeFarmLayout.WORKER_HOMES.length;i++){
            if(existing!=null&&existing.farm.equals(farm)&&existing.world.equals(player.getWorld().getRegistryKey())&&existing.stall!=i)continue;
            var pos=home(world, farm, i);if(vacant(player,farm,pos,event))result.add(pos);
        }
        return result;
    }
    public record Model(BlockPos home, GuardianShellEntity shell) { }
    public static Model spareModel(ServerPlayerEntity player, FarmSite farm, net.minecraft.entity.passive.VillagerEntity handler) {
        return spareModel(player, farm, handler, null);
    }
    /** Recovery can borrow an unclaimed stock model without transferring its bay to the worker. */
    public static Model spareModel(ServerPlayerEntity player, FarmSite farm, net.minecraft.entity.passive.VillagerEntity handler, NpcEvent recovery) {
        var world = player.getServerWorld();
        var claim = claim(player);
        for (int i = firstBay(world, farm); i < DrakeFarmLayout.WORKER_HOMES.length; i++) {
            if (recovery == null && claim != null && claim.farm.equals(farm) && claim.world.equals(world.getRegistryKey()) && claim.stall != i) continue;
            var pos = home(world, farm, i);
            if (!world.isChunkLoaded(pos) || !DrakePedestal.intact(world, pos)) continue;
            var room = DrakePedestal.clearance(pos, world.getBlockState(pos));
            for (var shell : world.getEntitiesByClass(GuardianShellEntity.class, room, FarmStalls::emptyModel))
                if (shell.formerOwner == null && DrakeOutpostOwnership.get(player.getServer()).assignments().owner(shell.getUuid()) == null
                        && clear(world, player, farm, pos, i, recovery, shell, handler)) return new Model(pos, shell);
        }
        return null;
    }
    public static boolean emptyModel(GuardianShellEntity shell) {
        return shell.isAlive() && shell.drake() && shell.statue() && shell.core.isEmpty() && !shell.resident()
                && !shell.hasVehicle() && !shell.hasPassengers();
    }
    /** Village recovery leaves farm residents, registered workers' shells and farm stock in their owner's care. */
    public static boolean farmVessel(GuardianShellEntity shell, UUID soul) {
        if (shell.farm() != null) return true;
        if (!shell.drake()) return false;
        var world = (ServerWorld)shell.getWorld();
        if (shell.formerOwner != null) return !shell.formerOwner.equals(soul)
                && FarmConversionState.get(world.getServer()).stalls.containsKey(shell.formerOwner);
        var slab = DrakePedestal.beneath(shell);
        if (slab == null) return false;
        var site = FarmSite.containing(world, slab);
        if (site != null) for (int i = firstBay(world,site); i < DrakeFarmLayout.WORKER_HOMES.length; ++i)
            if (home(world,site,i).equals(slab)) return true;
        return false;
    }
    public static boolean vacant(ServerPlayerEntity player,FarmSite farm,BlockPos pos,NpcEvent event) {
        var world=player.getServerWorld();if(!world.isChunkLoaded(pos)||!DrakePedestal.intact(world,pos))return false;
        for (int i=firstBay(world, farm);i<DrakeFarmLayout.WORKER_HOMES.length;i++)
            if (home(world, farm, i).equals(pos)) return clear(world, player, farm, pos, i, event, null, null);
        return false;
    }
    private static boolean clear(ServerWorld world,ServerPlayerEntity player,FarmSite farm,BlockPos pos,int stall,NpcEvent event,GuardianShellEntity model,LivingEntity handler) {
        var state=FarmConversionState.get(world.getServer());
        UUID ownerId = player == null ? null : player.getUuid();
        for (var entry : state.admissions.entrySet()) {
            var pending = entry.getValue();
            if ((pending.drakeModel != null || pending.housing != FarmConversionState.Housing.NONE) && pos.equals(pending.intakePedestal) && Objects.equals(farm, pending.farm)
                    && world.getRegistryKey().equals(pending.world) && !entry.getKey().equals(ownerId)) return false;
        }
        for(var entry:state.stalls.entrySet()){
            var c=entry.getValue();if(c.world.equals(world.getRegistryKey())&&c.farm.equals(farm)&&c.stall==stall&&!entry.getKey().equals(ownerId))return false;
        }
        var assignments=DrakeOutpostOwnership.get(world.getServer()).assignments();
        var owner=assignments.owner(sscextras.blocks.pedestal.GuardianPedestal.reservation(world,pos));if(owner!=null&&owner!=event)return false;
        // Fitting an existing stock body in place needs no additional room around the person holding its core.
        if (player == null && model != null) return true;
        var room=DrakePedestal.clearance(pos,world.getBlockState(pos));
        return world.isSpaceEmpty(player == null ? model : player,room)&&world.getEntitiesByClass(LivingEntity.class,room,e->e!=player&&e!=model&&e!=handler&&e.isAlive()&&!e.isSpectator()
                &&!(event!=null&&assignments.owner(e.getUuid())==event)).isEmpty();
    }
    public static void syncName(ServerPlayerEntity player) {
        var claim = claim(player);
        var data = (FarmPresentation)player;
        String name = claim == null ? "" : claim.designation();
        if (claim == null && (sscextras.events.farm.FarmLabor.account(player) != null || FarmEquipment.collar(player) != null)) {
            var core = GuardianCores.record(player);
            name = core == null ? "Drake #" + sscextras.entities.golem.GolemDesignations.reserve(player.getServer(),
                    player.getUuid(), data.sscExtras$farmName(), player.getRandom()) : core.name;
        }
        if (!data.sscExtras$farmName().equals(name)) {
            data.sscExtras$farmName(name);
            sscextras.entities.player.PlayerNames.refresh(player);
        }
    }
    public static void restoreSign(ServerWorld world, BlockPos pos) {
        if (!world.isChunkLoaded(pos) || !(world.getBlockEntity(pos) instanceof SignBlockEntity)) return;
        for (var claim : FarmConversionState.get(world.getServer()).stalls.values())
            if (claim.world.equals(world.getRegistryKey()) && sign(world, claim.farm, claim.stall).equals(pos)) {
                DrakeOutpostOwnership.writeSign(world, pos, claim.designation, false); return;
            }
    }
    public static void register() {
        ServerChunkEvents.CHUNK_LOAD.register((world, chunk) -> {
            for (var claim : FarmConversionState.get(world.getServer()).stalls.values()) {
                var pos = sign(world, claim.farm, claim.stall);
                if (claim.world.equals(world.getRegistryKey()) && new ChunkPos(pos).equals(chunk.getPos()))
                    DrakeOutpostOwnership.get(world.getServer()).queueSign(GlobalPos.create(claim.world, pos), claim.designation);
            }
        });
    }
}
