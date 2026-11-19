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
            return dimension == null || stall < 1 || stall >= DrakeFarmLayout.WORKER_HOMES.length ? null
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
        var state = FarmConversionState.get(player.getServer()); var old = claim(player);
        if (old == null || !old.world.equals(binding.world()) || !old.farm.equals(binding.farm())) return;
        state.stalls.remove(player.getUuid()); state.markDirty();
        DrakeOutpostOwnership.get(player.getServer()).queueSign(GlobalPos.create(old.world, sign(state, old)), "");
    }
    public static boolean assign(ServerPlayerEntity player, FarmSite farm) { return assign(player,farm,null); }
    public static boolean assign(ServerPlayerEntity player, FarmSite farm, BlockPos required) {
        var state = FarmConversionState.get(player.getServer()); var world = player.getServerWorld();
        var old = claim(player);
        if (old != null && old.world.equals(world.getRegistryKey()) && old.farm.equals(farm)) {
            restoreSign(world, sign(world, farm, old.stall)); return true;
        }
        var core = GuardianCores.record(player);
        if (core != null && core.destroyed) return false;
        String designation=core==null?"Drake #"+sscextras.entities.golem.GolemDesignations.suffix(player.getRandom()):core.name;
        // The initial native worker owns bay zero even while its chunk is unloaded.
        for (int stall = 1; stall < DrakeFarmLayout.WORKER_HOMES.length; stall++) {
            final int index = stall;
            if (state.stalls.values().stream().anyMatch(c -> c.world.equals(world.getRegistryKey()) && c.farm.equals(farm) && c.stall == index)) continue;
            var home = home(world, farm, stall);
            if (required!=null&&!required.equals(home))continue;
            if (!world.isChunkLoaded(home) || !DrakePedestal.intact(world, home)) continue;
            var room = DrakePedestal.clearance(home, world.getBlockState(home));
            if (!world.isSpaceEmpty(player, room)) continue;
            if (!world.getEntitiesByClass(LivingEntity.class, room, e -> e != player && e.isAlive() && !e.isSpectator()
                    && !(DrakeOutpostOwnership.get(player.getServer()).assignments().owner(player.getUuid())!=null
                    && DrakeOutpostOwnership.get(player.getServer()).assignments().owner(e.getUuid())==DrakeOutpostOwnership.get(player.getServer()).assignments().owner(player.getUuid()))).isEmpty()) continue;
            var claim = new Claim(world.getRegistryKey(), farm, stall, designation);
            state.stalls.put(player.getUuid(), claim); state.markDirty();
            if (old != null) {
                DrakeOutpostOwnership.get(player.getServer()).queueSign(GlobalPos.create(old.world, sign(state, old)), "");
            }
            restoreSign(world, sign(world, farm, stall));
            player.sendMessage(FarmText.text(player, "stall", designation, stall + 1), false);
            return true;
        }
        return false;
    }
    public static List<BlockPos> available(ServerPlayerEntity player,FarmSite farm) {
        var result=new ArrayList<BlockPos>();var existing=claim(player);var world=player.getServerWorld();
        for(int i=1;i<DrakeFarmLayout.WORKER_HOMES.length;i++){
            if(existing!=null&&existing.farm.equals(farm)&&existing.world.equals(player.getWorld().getRegistryKey())&&existing.stall!=i)continue;
            var pos=home(player.getServerWorld(), farm, i);if(vacant(player,farm,pos,null))result.add(pos);
        }
        return result;
    }
    public static boolean vacant(ServerPlayerEntity player,FarmSite farm,BlockPos pos,sscextras.events.NpcEvent event) {
        var world=player.getServerWorld();if(!world.isChunkLoaded(pos)||!DrakePedestal.intact(world,pos))return false;
        int stall=-1;for(int i=1;i<DrakeFarmLayout.WORKER_HOMES.length;i++)if(home(world, farm, i).equals(pos))stall=i;
        if(stall<0)return false;
        var state=FarmConversionState.get(player.getServer());
        for(var entry:state.stalls.entrySet()){
            var c=entry.getValue();if(c.world.equals(world.getRegistryKey())&&c.farm.equals(farm)&&c.stall==stall&&!entry.getKey().equals(player.getUuid()))return false;
        }
        var assignments=DrakeOutpostOwnership.get(player.getServer()).assignments();
        var owner=assignments.owner(sscextras.blocks.pedestal.GuardianPedestal.reservation(world,pos));if(owner!=null&&owner!=event)return false;
        var room=DrakePedestal.clearance(pos,world.getBlockState(pos));
        return world.isSpaceEmpty(player,room)&&world.getEntitiesByClass(LivingEntity.class,room,e->e!=player&&e.isAlive()&&!e.isSpectator()
                &&!(event!=null&&assignments.owner(e.getUuid())==event)).isEmpty();
    }
    public static void syncName(ServerPlayerEntity player) {
        var claim=claim(player);var name=claim==null?"":claim.designation();
        var data=(FarmPresentation)player;
        if(!data.sscExtras$farmName().equals(name)){data.sscExtras$farmName(name);sscextras.entities.player.PlayerNames.refresh(player);}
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
