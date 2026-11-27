package sscextras.events.farm;

import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import sscextras.entities.guardian.GuardianCores;
import sscextras.entities.guardian.RuneboundGuardian;
import sscextras.events.NpcEvent;
import sscextras.events.VillagerWork;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.structures.farm.FarmSite;

/** The physical cube carried between extraction and insertion by either farm ritual. */
public final class FarmCoreBearer {
    private FarmCoreBearer() { }
    public static void hold(VillagerEntity farmer, ItemStack cube) {
        farmer.equipStack(EquipmentSlot.MAINHAND, cube);
        farmer.setEquipmentDropChance(EquipmentSlot.MAINHAND, 2);
        GuardianCores.observe(cube, farmer, "entity");
    }
    /** Move the live dropped stack into an empty hand in a single server tick. */
    public static boolean takeDrop(VillagerEntity farmer, ItemEntity item) {
        if (!item.isAlive() || !item.getStack().isOf(GuardianCores.CORE)) return false;
        VillagerWork.clearProp(farmer);
        if (!farmer.getMainHandStack().isEmpty()) return false;
        var cube = item.getStack();
        item.setStack(ItemStack.EMPTY); item.discard(); hold(farmer, cube); return true;
    }
    static boolean ready(ServerPlayerEntity player, VillagerEntity farmer) {
        var id = RuneboundGuardian.state(player).coreId;
        return id != null && id.equals(GuardianCores.id(farmer.getMainHandStack()));
    }
    static boolean recover(ServerPlayerEntity player, VillagerEntity guide, FarmSite farm, NpcEvent event) {
        if (ready(player, guide)) return true;
        var record = GuardianCores.record(player);
        if (record == null || record.destroyed || record.holder == null) return false;
        var holder = player.getServerWorld().getEntity(record.holder);
        if (holder instanceof VillagerEntity bearer && bearer.isAlive() && farm.equals(FarmStorage.data(bearer).farm)
                && ready(player, bearer)) {
            var owner = DrakeOutpostOwnership.get(player.getServer()).assignments().owner(bearer.getUuid());
            if (owner != null && owner != event) return false;
            if (guide.squaredDistanceTo(bearer) > 4) { VillagerWork.walk(guide, bearer.getPos(), .8, true); return false; }
            VillagerWork.clearProp(guide);
            if (!guide.getMainHandStack().isEmpty()) return false;
            var cube = bearer.getMainHandStack();
            bearer.equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY); hold(guide, cube);
            return true;
        }
        if (!(holder instanceof ItemEntity item) || !record.id.equals(GuardianCores.id(item.getStack()))) return false;
        if (guide.squaredDistanceTo(item) > 4) { VillagerWork.walk(guide, item.getPos(), .8, true); return false; }
        return takeDrop(guide, item);
    }
}
