package sscextras.farm;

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
import sscextras.drake.DrakeOutpostOwnership;
import sscextras.golem.DrakePedestal;
import sscextras.guardian.GuardianCores;

/** Durable housing belongs to the farm save; the core remains the designation's authority. */
public final class FarmStalls {
    public record Claim(RegistryKey<World> world, FarmSite farm, int stall, String designation) {
        NbtCompound write(UUID player) {
            var tag = new NbtCompound(); tag.putUuid("Player", player);
            tag.putString("World", world.getValue().toString()); tag.putLong("Origin", farm.origin().asLong());
            tag.putInt("Stall", stall); tag.putString("Designation", designation); return tag;
        }
        static Claim read(NbtCompound tag) {
            var dimension = Identifier.tryParse(tag.getString("World")); int stall = tag.getInt("Stall");
            return dimension == null || stall < 1 || stall >= DrakeFarmLayout.WORKER_HOMES.length ? null
                    : new Claim(RegistryKey.of(RegistryKeys.WORLD, dimension), new FarmSite(BlockPos.fromLong(tag.getLong("Origin"))),
                            stall, tag.getString("Designation"));
        }
    }
    private FarmStalls() { }
    public static BlockPos sign(FarmSite farm, int stall) { return farm.at(DrakeFarmLayout.WORKER_HOMES[stall].add(0, 2, -3)); }
    public static Claim claim(ServerPlayerEntity player) { return FarmConversionState.get(player.getServer()).stalls.get(player.getUuid()); }
    public static void release(ServerPlayerEntity player, FarmEquipment.Binding binding) {
        var state = FarmConversionState.get(player.getServer()); var old = claim(player);
        if (old == null || !old.world.equals(binding.world()) || !old.farm.equals(binding.farm())) return;
        state.stalls.remove(player.getUuid()); state.markDirty();
        DrakeOutpostOwnership.get(player.getServer()).queueSign(GlobalPos.create(old.world, sign(old.farm, old.stall)), "");
    }
    public static boolean assign(ServerPlayerEntity player, FarmSite farm) { return assign(player,farm,null); }
    public static boolean assign(ServerPlayerEntity player, FarmSite farm, BlockPos required) {
        var state = FarmConversionState.get(player.getServer()); var world = player.getServerWorld();
        var old = claim(player);
        if (old != null && old.world.equals(world.getRegistryKey()) && old.farm.equals(farm)) {
            restoreSign(world, sign(farm, old.stall)); return true;
        }
        var core = GuardianCores.record(player);
        if (core != null && core.destroyed) return false;
        String designation=core==null?"Drake #"+sscextras.golem.GolemDesignations.suffix(player.getRandom()):core.name;
        // The initial native worker owns bay zero even while its chunk is unloaded.
        for (int stall = 1; stall < DrakeFarmLayout.WORKER_HOMES.length; stall++) {
            final int index = stall;
            if (state.stalls.values().stream().anyMatch(c -> c.world.equals(world.getRegistryKey()) && c.farm.equals(farm) && c.stall == index)) continue;
            var home = farm.at(DrakeFarmLayout.WORKER_HOMES[stall]);
            if (required!=null&&!required.equals(home))continue;
            if (!world.isChunkLoaded(home) || !DrakePedestal.intact(world, home)) continue;
            var center = DrakePedestal.position(home, world.getBlockState(home));
            var room = new Box(center.add(-1, 0, -1.8), center.add(1, 2, 1.8));
            if (!world.getEntitiesByClass(LivingEntity.class, room, e -> e != player && e.isAlive() && !e.isSpectator()
                    && !(DrakeOutpostOwnership.get(player.getServer()).assignments().owner(player.getUuid())!=null
                    && DrakeOutpostOwnership.get(player.getServer()).assignments().owner(e.getUuid())==DrakeOutpostOwnership.get(player.getServer()).assignments().owner(player.getUuid()))).isEmpty()) continue;
            var claim = new Claim(world.getRegistryKey(), farm, stall, designation);
            state.stalls.put(player.getUuid(), claim); state.markDirty();
            if (old != null) {
                DrakeOutpostOwnership.get(player.getServer()).queueSign(GlobalPos.create(old.world, sign(old.farm, old.stall)), "");
            }
            restoreSign(world, sign(farm, stall));
            player.sendMessage(net.minecraft.text.Text.translatable("message.ssc-extras.farm.stall", designation, stall + 1), false);
            return true;
        }
        return false;
    }
    public static List<BlockPos> available(ServerPlayerEntity player,FarmSite farm) {
        var result=new ArrayList<BlockPos>();var existing=claim(player);
        for(int i=1;i<DrakeFarmLayout.WORKER_HOMES.length;i++){
            if(existing!=null&&existing.farm.equals(farm)&&existing.world.equals(player.getWorld().getRegistryKey())&&existing.stall!=i)continue;
            var pos=farm.at(DrakeFarmLayout.WORKER_HOMES[i]);if(vacant(player,farm,pos,null))result.add(pos);
        }
        return result;
    }
    public static boolean vacant(ServerPlayerEntity player,FarmSite farm,BlockPos pos,sscextras.events.NpcEvent event) {
        var world=player.getServerWorld();if(!world.isChunkLoaded(pos)||!DrakePedestal.intact(world,pos))return false;
        int stall=-1;for(int i=1;i<DrakeFarmLayout.WORKER_HOMES.length;i++)if(farm.at(DrakeFarmLayout.WORKER_HOMES[i]).equals(pos))stall=i;
        if(stall<0)return false;
        var state=FarmConversionState.get(player.getServer());
        for(var entry:state.stalls.entrySet()){
            var c=entry.getValue();if(c.world.equals(world.getRegistryKey())&&c.farm.equals(farm)&&c.stall==stall&&!entry.getKey().equals(player.getUuid()))return false;
        }
        var assignments=DrakeOutpostOwnership.get(player.getServer()).assignments();
        var owner=assignments.owner(sscextras.guardian.GuardianPedestal.reservation(world,pos));if(owner!=null&&owner!=event)return false;
        var center=DrakePedestal.position(pos,world.getBlockState(pos));
        var room=new Box(center.add(-1,0,-1.8),center.add(1,2,1.8));
        return world.isSpaceEmpty(player,room)&&world.getEntitiesByClass(LivingEntity.class,room,e->e!=player&&e.isAlive()&&!e.isSpectator()
                &&!(event!=null&&assignments.owner(e.getUuid())==event)).isEmpty();
    }
    public static void syncName(ServerPlayerEntity player) {
        var claim=claim(player);var name=claim==null?"":claim.designation();
        var data=(FarmPresentation)player;
        if(!data.sscExtras$farmName().equals(name)){data.sscExtras$farmName(name);sscextras.player.PlayerNames.refresh(player);}
    }
    public static void restoreSign(ServerWorld world, BlockPos pos) {
        if (!world.isChunkLoaded(pos) || !(world.getBlockEntity(pos) instanceof SignBlockEntity)) return;
        for (var claim : FarmConversionState.get(world.getServer()).stalls.values())
            if (claim.world.equals(world.getRegistryKey()) && sign(claim.farm, claim.stall).equals(pos)) {
                DrakeOutpostOwnership.writeSign(world, pos, claim.designation, false); return;
            }
    }
    public static void register() {
        ServerChunkEvents.CHUNK_LOAD.register((world, chunk) -> {
            for (var claim : FarmConversionState.get(world.getServer()).stalls.values()) {
                var pos = sign(claim.farm, claim.stall);
                if (claim.world.equals(world.getRegistryKey()) && new ChunkPos(pos).equals(chunk.getPos()))
                    DrakeOutpostOwnership.get(world.getServer()).queueSign(GlobalPos.create(claim.world, pos), claim.designation);
            }
        });
    }
}
