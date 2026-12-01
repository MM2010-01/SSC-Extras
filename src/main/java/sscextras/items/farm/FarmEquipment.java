package sscextras.items.farm;

import sscextras.entities.player.Announce;
import java.util.function.Consumer;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import sscextras.items.collar.*;
import sscextras.entities.guardian.*;
import sscextras.structures.farm.FarmSite;
import sscextras.events.farm.FarmText;
import sscextras.items.guardian.GuardianEquipment;
import sscextras.structures.farm.FarmStalls;

/** Farm-bound variants of the shared cuffs/collar. Item NBT owns the binding; no Guardian curse or pedestal claim. */
public final class FarmEquipment {
    public record Binding(RegistryKey<World> world, FarmSite farm) { }
    private FarmEquipment() { }
    public static Binding binding(ItemStack stack) {
        if (!stack.hasNbt() || !stack.getNbt().contains("FarmBinding")) return null;
        var tag = stack.getNbt().getCompound("FarmBinding"); var world = Identifier.tryParse(tag.getString("World"));
        return world == null || !tag.contains("Origin") ? null
                : new Binding(RegistryKey.of(RegistryKeys.WORLD, world), new FarmSite(BlockPos.fromLong(tag.getLong("Origin"))));
    }
    public static Binding cuffs(PlayerEntity player) {
        for (var location : new String[]{"wrist", "ankle"}) {
            var binding = binding(GuardianEquipment.equipped(player, location)); if (binding != null) return binding;
        }
        return null;
    }
    public static Binding collar(PlayerEntity player) { return binding(GuardianEquipment.equipped(player, "necklace")); }
    public static boolean fitted(PlayerEntity player, Binding farm) {
        return GuardianEquipment.LOCATIONS.stream().allMatch(slot -> farm.equals(binding(GuardianEquipment.equipped(player, slot))));
    }
    public static boolean command(PlayerEntity player) {
        return command(GuardianEquipment.equipped(player, "necklace"));
    }
    public static boolean command(ItemStack stack) {
        return binding(stack) != null && stack.getNbt().getBoolean("FarmCommand");
    }
    /** Upgrade the same physical collar, retaining its binding, offence history and enchantments. */
    public static boolean fitCommand(ServerPlayerEntity player, Binding farm) {
        var stack = GuardianEquipment.equipped(player, "necklace");
        if (!farm.equals(binding(stack))) return false;
        upgradeCommand(stack);
        player.currentScreenHandler.sendContentUpdates(); return true;
    }
    public static void upgradeCommand(ItemStack stack) {
        stack.getOrCreateNbt().putBoolean("FarmCommand", true);
        stack.setCustomName(Text.translatable("item.ssc-extras.farm_command_collar"));
    }
    /** Remove only this farm's physical pieces through the active accessory backend. Partial failures can retry. */
    public static boolean release(ServerPlayerEntity player, Binding farm, Consumer<ItemStack> destination) {
        var io = AccessoryEquipment.slots(); if (io == null) return false;
        for (var location : GuardianEquipment.LOCATIONS) {
            var group = GuardianEquipment.group(location); var slot = GuardianEquipment.slot(location);
            var stacks = io.getEntitySlot(player, group, slot); if (stacks == null) continue;
            for (int i = 0; i < stacks.size(); i++) if (farm.equals(binding(stacks.get(i)))
                    && !AccessoryEquipment.clear(player, io, group, slot, i, destination)) return false;
        }
        return true;
    }
    public static ItemStack stack(boolean collar, Binding binding) {
        var stack = (collar ? GuardianEquipment.COLLAR : GuardianEquipment.CUFFS).getDefaultStack();
        var tag = new NbtCompound(); tag.putString("World", binding.world.getValue().toString());
        tag.putLong("Origin", binding.farm.origin().asLong()); stack.getOrCreateNbt().put("FarmBinding", tag);
        stack.setCustomName(Text.translatable("item.ssc-extras.farm_" + (collar ? "collar" : "cuffs")));
        return stack;
    }
    public static boolean fit(ServerPlayerEntity player, FarmSite farm, Consumer<ItemStack> displaced) {
        return fit(player, farm, null, displaced);
    }
    /** Keep the same physical command collar, offence count and enchantments when a farm takes custody. */
    public static boolean fit(ServerPlayerEntity player, FarmSite farm, Binding previous, Consumer<ItemStack> displaced) {
        if (!sscextras.entities.golem.DrakeGolem.is(player) || !GuardianEquipment.hasSlots(player)
                || sscextras.events.farm.FarmCommunity.abandoned(player.getServerWorld(), farm)) return false;
        var binding = new Binding(player.getWorld().getRegistryKey(), farm);
        var fitted = new java.util.ArrayList<ItemStack>();
        for (var location : GuardianEquipment.LOCATIONS) {
            boolean collar = location.equals("necklace");
            var template = stack(collar, binding);
            var result = AccessoryEquipment.forceEquip(player, GuardianEquipment.group(location), GuardianEquipment.slot(location),
                    template, worn -> worn.isOf(template.getItem()) && (binding.equals(binding(worn))
                            || previous != null && previous.equals(binding(worn))), displaced);
            if (result == null) return false;
            fitted.add(result.stack());
        }
        if (previous != null) {
            var tag = stack(true, binding).getNbt().getCompound("FarmBinding");
            for (var worn : fitted) {
                if (previous.equals(binding(worn))) worn.getOrCreateNbt().put("FarmBinding", tag.copy());
            }
            RuneboundGuardian.state(player).cuffPosition = null;
        }
        sscextras.entities.guardian.GuardianCores.setFarmRelease(player, false);
        player.currentScreenHandler.sendContentUpdates(); return true;
    }
    public static boolean outside(PlayerEntity player, Binding binding, RegistryKey<World> world, Vec3d position) {
        if (player instanceof ServerPlayerEntity server && (sscextras.events.farm.FarmCommunity.abandoned(server.getServer(), binding)
                || sscextras.events.farm.FarmDiscipline.escapedFrom(server, binding))) return false;
        var bounds = binding.farm.bounds();
        var body = player.getBoundingBox().offset(position.subtract(player.getPos()));
        return !binding.world.equals(world) || body.minX < bounds.getMinX() || body.maxX > bounds.getMaxX() + 1
                || body.minZ < bounds.getMinZ() || body.maxZ > bounds.getMaxZ() + 1;
    }
    public static void confine(ServerPlayerEntity player, Binding binding) {
        var state = RuneboundGuardian.state(player);
        if (!outside(player, binding, player.getWorld().getRegistryKey(), player.getPos())) { state.cuffPosition = player.getPos(); return; }
        var world = player.getServer().getWorld(binding.world); if (world == null) return;
        var destination = state.cuffPosition;
        if (destination == null || outside(player, binding, binding.world, destination))
            destination = Vec3d.ofBottomCenter(FarmStalls.home(world,binding.farm,0)).add(0,.25,0);
        world.getChunk(BlockPos.ofFloored(destination));
        var box = player.getDimensions(player.getPose()).getBoxAt(destination);
        if (!world.isSpaceEmpty(player, box)) {
            destination = Vec3d.ofBottomCenter(binding.farm.at(new BlockPos(70,3,30)));
            if (!world.isSpaceEmpty(player, player.getDimensions(player.getPose()).getBoxAt(destination))) return;
        }
        player.stopRiding(); player.setVelocity(Vec3d.ZERO); player.fallDistance = 0;
        player.teleport(world, destination.x, destination.y, destination.z, player.getYaw(), player.getPitch());
        boundaryHint(player);
    }
    public static void boundaryHint(ServerPlayerEntity player) {
        var state = RuneboundGuardian.state(player);
        long now = player.age;
        if (now >= state.lastFarmBoundaryHint && now - state.lastFarmBoundaryHint < 20) return;
        state.lastFarmBoundaryHint = now;
        Announce.status(player, FarmText.text(player, "boundary"));
    }
}
