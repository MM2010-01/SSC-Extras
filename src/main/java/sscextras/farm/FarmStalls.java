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
    public static boolean assign(ServerPlayerEntity player, FarmSite farm) {
        var state = FarmConversionState.get(player.getServer()); var world = player.getServerWorld();
        var old = claim(player);
        if (old != null && old.world.equals(world.getRegistryKey()) && old.farm.equals(farm)) {
            restoreSign(world, sign(farm, old.stall)); return true;
        }
        var core = GuardianCores.record(player);
        if (core == null || core.destroyed) return false;
        // The initial native worker owns bay zero even while its chunk is unloaded.
        for (int stall = 1; stall < DrakeFarmLayout.WORKER_HOMES.length; stall++) {
            final int index = stall;
            if (state.stalls.values().stream().anyMatch(c -> c.world.equals(world.getRegistryKey()) && c.farm.equals(farm) && c.stall == index)) continue;
            var home = farm.at(DrakeFarmLayout.WORKER_HOMES[stall]);
            if (!world.isChunkLoaded(home) || !DrakePedestal.intact(world, home)) continue;
            var center = DrakePedestal.position(home, world.getBlockState(home));
            var room = new Box(center.add(-1, 0, -1.8), center.add(1, 2, 1.8));
            if (!world.getEntitiesByClass(LivingEntity.class, room, e -> e != player && e.isAlive() && !e.isSpectator()).isEmpty()) continue;
            var claim = new Claim(world.getRegistryKey(), farm, stall, core.name);
            state.stalls.put(player.getUuid(), claim); state.markDirty();
            if (old != null) {
                DrakeOutpostOwnership.get(player.getServer()).queueSign(GlobalPos.create(old.world, sign(old.farm, old.stall)), "");
            }
            restoreSign(world, sign(farm, stall));
            player.sendMessage(net.minecraft.text.Text.translatable("message.ssc-extras.farm.stall", core.name, stall + 1), false);
            return true;
        }
        return false;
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
