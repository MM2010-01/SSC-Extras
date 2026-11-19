package sscextras.items.collar;

import io.wispforest.accessories.api.AccessoriesAPI;
import io.wispforest.accessories.api.AccessoriesCapability;
import io.wispforest.accessories.api.AccessoriesContainer;
import io.wispforest.accessories.api.Accessory;
import io.wispforest.accessories.api.DropRule;
import io.wispforest.accessories.api.events.AccessoryChangeCallback;
import io.wispforest.accessories.api.events.OnDropCallback;
import io.wispforest.accessories.api.events.SlotStateChange;
import io.wispforest.accessories.api.slot.SlotReference;
import net.fabricmc.fabric.api.event.registry.RegistryEntryAddedCallback;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.Pair;
import net.onixary.shapeShifterCurseFabric.items.accessory.AccessoryItem;
import net.onixary.shapeShifterCurseFabric.util.Accessory.AccessoryUtils;
import sscextras.items.drakes.SoulboundEquipment;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Direct Accessories integration; native containers own saves, change detection and packets. */
public final class AccessoriesBackend implements EquipmentBackend {
    AccessoriesBackend() {
        for (Item item : Registries.ITEM) registerSscItem(item);
        RegistryEntryAddedCallback.event(Registries.ITEM).register((rawId, id, item) -> registerSscItem(item));
        AccessoryUtils.registerAccessoryMod(id(), this);
        AccessoryUtils.reCalcAccessoryMod();
        AccessoryChangeCallback.EVENT.register((previous, current, reference, change) -> {
            if (change != SlotStateChange.REPLACEMENT || !(reference.entity() instanceof PlayerEntity player)
                    || player.getWorld().isClient) return;
            var oldId = Registries.ITEM.getId(previous.getItem());
            var newId = Registries.ITEM.getId(current.getItem());
            if (AccessoryUtils.CanAutoExecute(oldId, id())) AccessoryUtils.onPlayerUnEquip(player, oldId, id());
            if (AccessoryUtils.CanAutoExecute(newId, id())) AccessoryUtils.onPlayerEquip(player, newId, id());
        });
        OnDropCallback.EVENT.register((rule, stack, reference, source) -> SoulboundEquipment.bound(stack) ? DropRule.KEEP : rule);
    }

    private void registerSscItem(Item item) {
        if (item instanceof AccessoryItem accessory) registerAccessory(item, accessory);
    }

    @Override public String id() { return "accessories"; }
    @Override public int priority() { return 3000; }
    @Override public boolean canLoaded() { return true; }

    // Keep the flat slot names already used by equipment policies and stored Guardian bodies.
    private static String physical(String name) {
        return switch (name) {
            case "head" -> "hat";
            case "body" -> "cape";
            case "hands", "glove" -> "hand";
            case "feet" -> "shoes";
            case "bracelet" -> "wrist";
            case "ankle", "aglet" -> "anklet";
            case "curio" -> "any";
            default -> name;
        };
    }

    private static String logical(String name) {
        return switch (name) {
            case "hat" -> "head";
            case "cape" -> "body";
            case "hand" -> "hands";
            case "shoes" -> "feet";
            case "wrist" -> "bracelet";
            case "any" -> "curio";
            default -> name;
        };
    }

    private static AccessoryItem.SlotData slot(SlotReference reference) {
        return new AccessoryItem.SlotData(new Identifier("accessories", logical(reference.slotName())), reference.slot());
    }

    @Override public void registerAccessory(Item item, AccessoryItem behavior) {
        AccessoriesAPI.registerAccessory(item, new Accessory() {
            @Override public void tick(ItemStack stack, SlotReference reference) { behavior.accessoryTick(stack, reference.entity(), slot(reference)); }
            @Override public void onEquip(ItemStack stack, SlotReference reference) { behavior.onEquip(stack, reference.entity(), slot(reference)); }
            @Override public void onUnequip(ItemStack stack, SlotReference reference) { behavior.onUnequip(stack, reference.entity(), slot(reference)); }
            @Override public boolean canEquip(ItemStack stack, SlotReference reference) { return behavior.canEquip(stack, reference.entity(), slot(reference)); }
            @Override public boolean canUnequip(ItemStack stack, SlotReference reference) { return behavior.canUnequip(stack, reference.entity(), slot(reference)); }
            @Override public void onBreak(ItemStack stack, SlotReference reference) { behavior.onBreak(stack, reference.entity(), slot(reference)); }
            @Override public DropRule getDropRule(ItemStack stack, SlotReference reference, DamageSource source) {
                return DropRule.valueOf(behavior.getDropRule(stack, reference.entity(), slot(reference)).name());
            }
        });
    }

    private static AccessoriesContainer container(LivingEntity entity, String slot) {
        var capability = AccessoriesCapability.get(entity);
        return capability == null ? null : capability.getContainers().get(physical(slot));
    }

    @Override public boolean visible(LivingEntity entity, String slot, int index) {
        var container = container(entity, slot);
        return container != null && index >= 0 && index < container.getSize() && container.shouldRender(index);
    }

    @Override public void setSlotModifier(LivingEntity entity, String slot, UUID id, double amount) {
        var container = container(entity, slot);
        if (container == null) return;
        var old = container.getModifiers().get(id);
        if (old != null && old.getValue() == amount || old == null && amount == 0) return;
        container.removeModifier(id);
        if (amount != 0) container.addPersistentModifier(new EntityAttributeModifier(id, "Guardian core slot", amount,
                EntityAttributeModifier.Operation.ADDITION));
        container.update();
    }

    @Override public Map<Pair<String, String>, List<ItemStack>> allSlots(LivingEntity entity) {
        var result = new LinkedHashMap<Pair<String, String>, List<ItemStack>>();
        var capability = AccessoriesCapability.get(entity);
        if (capability != null) for (String name : capability.getContainers().keySet())
            result.put(new Pair<>("", logical(name)), getEntitySlot(entity, "", name));
        return result;
    }

    @Override public Map<Pair<String, String>, List<ItemStack>> getEntitySlots(LivingEntity entity) {
        // SSC distinguishes ungrouped slots by null; saved body snapshots use empty strings.
        var result = new LinkedHashMap<Pair<String, String>, List<ItemStack>>();
        allSlots(entity).forEach((key, stacks) -> result.put(new Pair<>(null, key.getRight()), stacks));
        return result;
    }

    @Override public List<ItemStack> getEntitySlot(LivingEntity entity, String group, String name) {
        var container = container(entity, name);
        if (container == null) return List.of();
        var stacks = container.getAccessories();
        var result = new ArrayList<ItemStack>();
        for (int i = 0; i < stacks.size(); i++) result.add(stacks.getStack(i));
        return result;
    }

    @Override public ItemStack getEntitySlot(LivingEntity entity, String group, String name, int index) {
        var container = container(entity, name);
        return container == null || index < 0 || index >= container.getSize()
                ? ItemStack.EMPTY : container.getAccessories().getStack(index);
    }

    @Override public void setEntitySlot(LivingEntity entity, String group, String name, int index, ItemStack stack) {
        var container = container(entity, name);
        if (container != null && index >= 0 && index < container.getSize()) {
            container.getAccessories().setStack(index, stack);
            // Preserve a same-tick resize notification when equipping a newly visible core slot.
            container.markChanged(false);
        }
    }
}
