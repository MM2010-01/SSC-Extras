package sscextras.items.morph;

import sscextras.entities.player.Announce;
import java.util.*;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.world.World;
import net.onixary.shapeShifterCurseFabric.items.accessory.AccessoryItem;
import sscextras.items.collar.AccessoryEquipment;
import sscextras.items.collar.CollarSlots;
import sscextras.items.collar.CleansedEquipment;
import sscextras.entities.player.bodymorph.BodyMorphState;
import sscextras.entities.player.bodymorph.BodyMorphs;
import sscextras.entities.player.bodymorph.MorphRate;
import sscextras.entities.player.bodymorph.MorphTraining;

/** Default cursed mold: select anatomical targets/rate; the framework owns progress, binding and recovery. */
public abstract class AbstractMoldItem extends AccessoryItem {
    public record Location(String group, String trinkets, String curios, String accessories) {
        public String activeGroup() { return AccessoryEquipment.backend() == null ? group : ""; }
        public String activeSlot() { return AccessoryEquipment.backend() == null ? trinkets
                : AccessoryEquipment.usesAccessories() ? accessories : curios; }
        public SlotData data(int index) {
            return new SlotData(new Identifier(AccessoryEquipment.slotNamespace(),
                    AccessoryEquipment.backend() == null ? group + "/" + trinkets : activeSlot()), index);
        }
        public boolean matches(SlotData data) { return data.slot().equals(data(data.index()).slot()); }
    }
    public record Worn(Location location, int index, ItemStack stack) { }
    private final List<Location> locations;
    protected AbstractMoldItem(Settings settings, Location... locations) {
        super(settings); this.locations = List.of(locations);
    }
    public final List<Location> locations() { return locations; }
    public abstract Map<Identifier, Identifier> targets(Location location);
    public abstract MorphRate rate(PlayerEntity player, Location location);
    /** Weighted work for this tick; changing activity need not reset the anatomy clock. */
    public int clockTicks(PlayerEntity player) { return MorphTraining.clockTicks(player); }
    public boolean usesDefaultProgression() { return true; }
    public Identifier moldId() { return Registries.ITEM.getId(this); }
    public boolean eligible(PlayerEntity player, Location location) {
        return targets(location).entrySet().stream().allMatch(e -> BodyMorphs.shape(e.getValue()) != null
                && BodyMorphs.shape(e.getValue()).supports(player, e.getKey()));
    }
    public final boolean complete(PlayerEntity player, Location location) {
        var targets = targets(location);
        return !targets.isEmpty() && targets.entrySet().stream().allMatch(e ->
                BodyMorphState.get(player).progress(e.getKey(), e.getValue()) == BodyMorphState.MAX_PROGRESS);
    }
    /** Feature adapters can supply their existing clock/gait value without owning a second anatomy copy. */
    public final boolean morph(PlayerEntity player, Location location, int units, boolean create) {
        var targets = targets(location);
        if (!create) targets = targets.entrySet().stream().filter(e ->
                BodyMorphState.get(player).progress(e.getKey(), e.getValue()) > 0)
                .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        return BodyMorphs.set(player, targets, units);
    }
    public final List<ItemStack> stacks(PlayerEntity player, Location location) {
        var io = AccessoryEquipment.slots();
        var stacks = io == null ? null : io.getEntitySlot(player, location.activeGroup(), location.activeSlot());
        return stacks == null ? List.of() : stacks;
    }
    public final List<Worn> equipped(PlayerEntity player) {
        return equipped(player, null);
    }
    /** Reuse slot reads only within one reconciliation; clear after any equipment mutation. */
    public final List<Worn> equipped(PlayerEntity player, Map<Location, List<ItemStack>> slots) {
        var result = new ArrayList<Worn>();
        for (var location : locations) {
            var stacks = slots == null ? stacks(player, location) : slots.computeIfAbsent(location, key -> stacks(player, key));
            for (int i = 0; i < stacks.size(); i++) if (stacks.get(i).isOf(this)) result.add(new Worn(location, i, stacks.get(i)));
        }
        return result;
    }
    public final boolean visible(PlayerEntity player, Worn worn) {
        return AccessoryEquipment.backend() == null
                || AccessoryEquipment.backend().visible(player, worn.location.activeSlot(), worn.index);
    }
    @Override public boolean canEquip(ItemStack stack, LivingEntity entity, SlotData data) {
        if (!(entity instanceof PlayerEntity player) || !CollarSlots.isActive(data)) return false;
        return locations.stream().anyMatch(location -> location.matches(data)
                && eligible(player, location) && BodyMorphs.canFit(player, targets(location)));
    }
    @Override public boolean canUnequip(ItemStack stack, LivingEntity entity, SlotData data) {
        if (!(entity instanceof PlayerEntity player)) return false;
        return player.isCreative() || CleansedEquipment.isCleansed(stack) || locations.stream().filter(location -> location.matches(data))
                .anyMatch(location -> !eligible(player, location) || complete(player, location));
    }
    @Override public ItemStack getDefaultStack() {
        var stack = super.getDefaultStack(); binding(stack, true); return stack;
    }
    @Override public void onEquip(ItemStack stack, LivingEntity entity, SlotData data) {
        if (entity instanceof ServerPlayerEntity player && CollarSlots.isActive(data)) {
            locations.stream().filter(location -> location.matches(data)).findFirst()
                    .ifPresent(location -> binding(stack, !complete(player, location)));
        }
    }
    @Override public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
        var stack = player.getStackInHand(hand);
        if (world.isClient) return TypedActionResult.success(stack);
        return player instanceof ServerPlayerEntity wearer && equipHeld(wearer, stack)
                ? TypedActionResult.consume(stack) : TypedActionResult.fail(stack);
    }
    public boolean equipHeld(ServerPlayerEntity player, ItemStack source) {
        return equip(player, source, false);
    }
    /** Existing loot hooks call this for default molds; completed anatomy never refits automatically. */
    public final boolean equipAutomatically(ServerPlayerEntity player, ItemStack source) {
        return usesDefaultProgression() && !CleansedEquipment.isCleansed(source) && sscextras.items.collar.Collars.canAutoEquip(player)
                && equip(player, source, true);
    }
    @Override public void inventoryTick(ItemStack stack, World world, net.minecraft.entity.Entity entity, int slot, boolean selected) {
        if (!world.isClient && entity instanceof ServerPlayerEntity player && slot >= 0
                && slot < player.getInventory().size() && player.getInventory().getStack(slot) == stack)
            equipAutomatically(player, stack);
    }
    private boolean equip(ServerPlayerEntity player, ItemStack source, boolean automatic) {
        if (!source.isOf(this) || !player.isAlive() || player.isSpectator()) return false;
        for (var location : locations) {
            if (automatic && complete(player, location)) continue;
            if (!eligible(player, location) || !BodyMorphs.canFit(player, targets(location))) continue;
            var stacks = stacks(player, location);
            // Manual and automatic fitting take only an empty slot; worn gear stays intact.
            if (stacks.isEmpty() || stacks.stream().noneMatch(ItemStack::isEmpty)
                    || stacks.stream().anyMatch(stack -> stack.isOf(this))) continue;
            if (!canEquip(source, player, location.data(java.util.stream.IntStream.range(0, stacks.size())
                    .filter(index -> stacks.get(index).isEmpty()).findFirst().orElseThrow()))) continue;
            var fitted = AccessoryEquipment.forceEquip(player, location.activeGroup(), location.activeSlot(), source);
            if (fitted == null || !fitted.changed()) return false;
            source.decrement(1); onEquip(fitted.stack(), player, location.data(fitted.index()));
            player.getInventory().markDirty(); player.currentScreenHandler.sendContentUpdates();
            player.getWorld().playSound(null, player.getBlockPos(), SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE,
                    player.getSoundCategory(), .7f, .7f);
            Announce.formChange(player, Text.translatable("message.ssc-extras.body_morph.fitted", getName()));
            return true;
        }
        if (!automatic) player.sendMessage(Text.translatable("message.ssc-extras.body_morph.cannot_fit"), false);
        return false;
    }
    public final boolean release(ServerPlayerEntity player, Worn worn) {
        return release(player, worn, player.getInventory()::offerOrDrop);
    }
    public final boolean release(ServerPlayerEntity player, Worn worn, java.util.function.Consumer<ItemStack> destination) {
        var current = stacks(player, worn.location);
        if (worn.index >= current.size() || !current.get(worn.index).isOf(this)) return false;
        return AccessoryEquipment.clear(player, AccessoryEquipment.slots(), worn.location.activeGroup(),
                worn.location.activeSlot(), worn.index, stack -> {
                    binding(stack, false); destination.accept(stack);
                });
    }
    public static void binding(ItemStack stack, boolean bound) {
        CleansedEquipment.binding(stack, bound);
    }
    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable("tooltip.ssc-extras." + moldId().getPath()).formatted(Formatting.GRAY));
        if (CleansedEquipment.isCleansed(stack))
            lines.add(Text.translatable("tooltip.ssc-extras.cleansed").formatted(Formatting.AQUA));
    }
}
