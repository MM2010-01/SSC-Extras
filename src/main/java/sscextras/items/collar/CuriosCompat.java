package sscextras.items.collar;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.Pair;
import net.onixary.shapeShifterCurseFabric.items.accessory.AccessoryItem;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Optional Forge API bridge: SSC's Connector jar does not enable its Curios mixins. */
public final class CuriosCompat implements EquipmentBackend {
    private final Class<?> itemInterface, contextClass;
    private final Method register, inventory, resolve, getHandler, getStacks, getCount, getStack, setStack, renders;
    private final Method entity, identifier, index;
    private final Method slotModifiers, addSlotModifier, removeSlotModifier;

    CuriosCompat() {
        try {
        Class<?> api = Class.forName("top.theillusivec4.curios.api.CuriosApi");
        itemInterface = Class.forName("top.theillusivec4.curios.api.type.capability.ICurioItem");
        contextClass = Class.forName("top.theillusivec4.curios.api.SlotContext");
        Class<?> handler = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler");
        Class<?> stacks = Class.forName("top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler");
        Class<?> dynamic = Class.forName("top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler");
        register = api.getMethod("registerCurio", Item.class, itemInterface);
        inventory = api.getMethod("getCuriosInventory", LivingEntity.class);
        resolve = inventory.getReturnType().getMethod("resolve");
        getHandler = handler.getMethod("getStacksHandler", String.class);
        getStacks = stacks.getMethod("getStacks");
        renders = stacks.getMethod("getRenders");
        slotModifiers = stacks.getMethod("getModifiers");
        addSlotModifier = stacks.getMethod("addPermanentModifier", EntityAttributeModifier.class);
        removeSlotModifier = stacks.getMethod("removeModifier", UUID.class);
        getCount = dynamic.getMethod("getSlots");
        getStack = dynamic.getMethod("getStackInSlot", int.class);
        setStack = dynamic.getMethod("setStackInSlot", int.class, ItemStack.class);
        entity = contextClass.getMethod("entity");
        identifier = contextClass.getMethod("identifier");
        index = contextClass.getMethod("index");
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Could not initialize Curios equipment access", exception);
        }
    }

    @Override public String id() { return "curios"; }

    @Override public void registerAccessory(Item item, AccessoryItem behavior) {
        try {
            Object adapter = Proxy.newProxyInstance(itemInterface.getClassLoader(), new Class<?>[]{itemInterface},
                    (proxy, method, args) -> dispatch(behavior, proxy, method, args));
            register.invoke(null, item, adapter);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Could not register SSC accessory with Curios", exception);
        }
    }

    private Object dispatch(AccessoryItem item, Object proxy, Method method, Object[] args) throws Throwable {
        if (method.getDeclaringClass() == Object.class) {
            return switch (method.getName()) {
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> "SSC Extras Curios collar";
            };
        }
        if (method.getName().equals("getDropRule") && args != null && args.length > 0
                && args[args.length - 1] instanceof ItemStack stack && sscextras.items.drakes.SoulboundEquipment.bound(stack))
            return method.getReturnType().getField("ALWAYS_KEEP").get(null);
        if (args != null && args.length > 0 && contextClass.isInstance(args[0])) {
            LivingEntity wearer = (LivingEntity) call(entity, args[0]);
            var slot = new AccessoryItem.SlotData(new Identifier("curios", (String) call(identifier, args[0])), (int) call(index, args[0]));
            switch (method.getName()) {
                case "curioTick": item.accessoryTick((ItemStack) args[1], wearer, slot); return null;
                case "onEquip": item.onEquip((ItemStack) args[2], wearer, slot); return null;
                case "onUnequip": item.onUnequip((ItemStack) args[2], wearer, slot); return null;
                case "canEquip": return item.canEquip((ItemStack) args[1], wearer, slot);
                case "canUnequip": return item.canUnequip((ItemStack) args[1], wearer, slot);
            }
        }
        return InvocationHandler.invokeDefault(proxy, method, args == null ? new Object[0] : args);
    }

    private static Object call(Method method, Object target, Object... args) {
        try {
            return method.invoke(target, args);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Curios collar access failed: " + method.getName(), exception);
        }
    }

    private Object handler(LivingEntity entity, String slot) {
        Optional<?> inventory = (Optional<?>) call(resolve, call(this.inventory, null, entity));
        return inventory.isEmpty() ? null : ((Optional<?>) call(getHandler, inventory.get(), slot)).orElse(null);
    }

    public boolean visible(LivingEntity entity, String slot, int index) {
        Object handler = handler(entity, slot);
        if (handler == null) return false;
        var values = (List<?>) call(renders, handler);
        return index < values.size() && Boolean.TRUE.equals(values.get(index));
    }

    @Override public Map<Pair<String, String>, List<ItemStack>> getEntitySlots(LivingEntity entity) {
        return Map.of(new Pair<>("", "necklace"), getEntitySlot(entity, "", "necklace"));
    }

    public void setSlotModifier(LivingEntity entity, String slot, UUID id, double amount) {
        Object handler = handler(entity, slot);
        if (handler == null) return;
        var modifiers = (Map<?, ?>) call(slotModifiers, handler);
        var old = (EntityAttributeModifier) modifiers.get(id);
        if (old != null && old.getValue() == amount || old == null && amount == 0) return;
        call(removeSlotModifier, handler, id);
        if (amount != 0) call(addSlotModifier, handler, new EntityAttributeModifier(id, "Guardian core slot", amount,
                EntityAttributeModifier.Operation.ADDITION));
        call(getStacks, handler);
    }

    public Map<Pair<String, String>, List<ItemStack>> allSlots(LivingEntity wearer) {
        var result = new java.util.HashMap<Pair<String, String>, List<ItemStack>>();
        Optional<?> resolved = (Optional<?>) call(resolve, call(inventory, null, wearer));
        if (resolved.isEmpty()) return result;
        try {
            Class<?> api = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler");
            var handlers = (Map<?, ?>)api.getMethod("getCurios").invoke(resolved.get());
            for (var entry : handlers.entrySet()) {
                Object dynamic = call(getStacks, entry.getValue());
                var items = new ArrayList<ItemStack>();
                for (int i = 0; i < (int)call(getCount, dynamic); i++) items.add((ItemStack)call(getStack, dynamic, i));
                result.put(new Pair<>("", (String)entry.getKey()), items);
            }
        } catch (ReflectiveOperationException exception) { throw new IllegalStateException("Could not transfer Guardian body accessories", exception); }
        return result;
    }

    @Override public List<ItemStack> getEntitySlot(LivingEntity entity, String group, String name) {
        Object handler = handler(entity, name);
        if (handler == null) return List.of();
        Object stacks = call(getStacks, handler);
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < (int) call(getCount, stacks); i++) items.add((ItemStack) call(getStack, stacks, i));
        return items;
    }

    @Override public ItemStack getEntitySlot(LivingEntity entity, String group, String name, int index) {
        Object handler = handler(entity, name);
        return handler == null ? ItemStack.EMPTY : (ItemStack) call(getStack, call(getStacks, handler), index);
    }

    @Override public void setEntitySlot(LivingEntity entity, String group, String name, int index, ItemStack stack) {
        Object handler = handler(entity, name);
        if (handler != null) call(setStack, call(getStacks, handler), index, stack);
    }
}
