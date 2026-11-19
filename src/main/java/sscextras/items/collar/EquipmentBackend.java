package sscextras.items.collar;

import net.minecraft.entity.LivingEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Pair;
import net.onixary.shapeShifterCurseFabric.items.accessory.AccessoryItem;
import net.onixary.shapeShifterCurseFabric.util.Accessory.AccessoryUtils;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Native equipment access using the existing flat slot names in SSC Extras saves. */
public interface EquipmentBackend extends AccessoryUtils.AccessoryIO {
    String id();
    void registerAccessory(Item item, AccessoryItem behavior);
    boolean visible(LivingEntity entity, String slot, int index);
    void setSlotModifier(LivingEntity entity, String slot, UUID id, double amount);
    Map<Pair<String, String>, List<ItemStack>> allSlots(LivingEntity entity);
}
