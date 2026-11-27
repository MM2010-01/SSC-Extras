package sscextras.items.goggles;

import sscextras.entities.player.Announce;
import java.util.List;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.world.World;
import net.onixary.shapeShifterCurseFabric.items.accessory.AccessoryItem;
import sscextras.items.collar.AccessoryEquipment;
import sscextras.items.collar.CleansedEquipment;
import sscextras.items.collar.CollarSlots;
import sscextras.items.collar.Collars;
import sscextras.entities.player.IntLevel;
import sscextras.entities.player.MentalProgression;
import sscextras.entities.player.PlayerMind;

/** A stack-owned program, driven only by the native equipped-accessory callback. */
public final class HypnoGoggles extends AccessoryItem {
    public static final HypnoGoggles NORMAL = new HypnoGoggles(false), CURSED = new HypnoGoggles(true);
    private static final String PRESET = "HypnoPreset", COMPLETE = "HypnoComplete", TICKS = "HypnoTicks";
    public enum Preset {
        SUB_PAR(300), SIMPLE(200), DUMB(100), FERAL(0), FOREVER(Double.NEGATIVE_INFINITY);
        public final double target;
        Preset(double target) { this.target = target; }
        public Text text() { return this == FOREVER ? Text.translatable("tooltip.ssc-extras.goggles.forever")
                : IntLevel.valueOf(name()).text(); }
    }
    private final boolean cursed;
    private HypnoGoggles(boolean cursed) { super(new Settings().maxCount(1)); this.cursed = cursed; }
    public boolean cursed() { return cursed; }
    public double rate() { return cursed ? 2.5 : 1; }
    public static void register() {
        Registry.register(Registries.ITEM, new Identifier("ssc-extras", "int_drain_goggles"), NORMAL);
        Registry.register(Registries.ITEM, new Identifier("ssc-extras", "cursed_int_drain_goggles"), CURSED);
        AccessoryEquipment.register(NORMAL);
        AccessoryEquipment.register(CURSED);
    }
    public static String group() { return AccessoryEquipment.backend() == null ? "head" : ""; }
    public static String slot() { return AccessoryEquipment.backend() == null ? "hat" : "head"; }
    public static SlotData slotData(int index) {
        return new SlotData(new Identifier(AccessoryEquipment.slotNamespace(),
                AccessoryEquipment.backend() == null ? "head/hat" : "head"), index);
    }
    private static boolean activeSlot(SlotData data) {
        // SSC's grouped Trinkets callback uses trinket:head/hat; NPC fittings use the same grouped path.
        return CollarSlots.isActive(data) && data.slot().getPath().equals(AccessoryEquipment.backend() == null ? "head/hat" : slot());
    }
    public static List<ItemStack> stacks(PlayerEntity player) {
        var io = AccessoryEquipment.slots();
        var stacks = io == null ? null : io.getEntitySlot(player, group(), slot());
        return stacks == null ? List.of() : stacks;
    }
    public static ItemStack worn(PlayerEntity player, boolean visible) {
        var stacks = stacks(player);
        for (int i = 0; i < stacks.size(); i++) {
            var stack = stacks.get(i);
            if (stack.getItem() instanceof HypnoGoggles && (!visible || AccessoryEquipment.backend() == null
                    || AccessoryEquipment.backend().visible(player, slot(), i))) return stack;
        }
        return ItemStack.EMPTY;
    }
    public Preset preset(ItemStack stack) {
        if (cursed) return Preset.FOREVER;
        int index = stack.hasNbt() ? stack.getNbt().getInt(PRESET) : 0;
        return Preset.values()[Math.max(0, Math.min(Preset.values().length - 1, index))];
    }
    public boolean complete(ItemStack stack) { return !cursed && stack.hasNbt() && stack.getNbt().getBoolean(COMPLETE); }
    /** Saved program power, independent of temporary progression pauses and accessory visibility. */
    public static boolean powered(ItemStack stack) {
        return stack.getItem() instanceof HypnoGoggles goggles && !goggles.complete(stack);
    }
    public void cycle(ItemStack stack) {
        if (cursed) return;
        program(stack, Preset.values()[(preset(stack).ordinal() + 1) % Preset.values().length]);
    }
    private void program(ItemStack stack, Preset preset) {
        var tag = stack.getOrCreateNbt();
        tag.putInt(PRESET, preset.ordinal());
        tag.remove(COMPLETE); tag.remove(TICKS);
        CleansedEquipment.binding(stack, false);
    }
    private void binding(ItemStack stack, PlayerEntity player) {
        CleansedEquipment.binding(stack, cursed || !complete(stack) && PlayerMind.enabled(player)
                && PlayerMind.baseInt(player).ordinal() < IntLevel.SUB_PAR.ordinal());
    }
    private boolean finish(ItemStack stack, ServerPlayerEntity player) {
        if (cursed || complete(stack) || PlayerMind.points(player) > preset(stack).target) return complete(stack);
        stack.getOrCreateNbt().putBoolean(COMPLETE, true);
        stack.getOrCreateNbt().remove(TICKS);
        CleansedEquipment.binding(stack, false);
        Announce.formChangeIgnoreInt(player, Text.translatable("message.ssc-extras.goggles.complete"));
        return true;
    }
    public static Text hint(Text text) {
        return Announce.readable(text.copy().formatted(Formatting.LIGHT_PURPLE));
    }
    /** Wrap the original decline hint so every source retains the native tier narrative. */
    public static Text fallingHint(PlayerEntity player, Text original) {
        return powered(worn(player, false)) ? Text.translatable("message.ssc-extras.goggles.falling", original) : original;
    }
    /** Completion must permit taking off the headset even at Feral; native slot checks still run. */
    public static boolean allowsRemoval(PlayerEntity player, int slot, net.minecraft.screen.slot.SlotActionType action) {
        var handler = player.currentScreenHandler;
        if (slot < 0 || slot >= handler.slots.size() || !handler.getCursorStack().isEmpty()) return false;
        var stack = handler.getSlot(slot).getStack();
        return stack.getItem() instanceof HypnoGoggles && !EnchantmentHelper.hasBindingCurse(stack)
                && stacks(player).stream().anyMatch(worn -> worn == stack)
                && (action == net.minecraft.screen.slot.SlotActionType.PICKUP
                    || action == net.minecraft.screen.slot.SlotActionType.QUICK_MOVE
                    || action == net.minecraft.screen.slot.SlotActionType.THROW);
    }
    @Override public ItemStack getDefaultStack() {
        var stack = super.getDefaultStack();
        if (cursed) CleansedEquipment.binding(stack, true);
        return stack;
    }
    @Override public boolean canEquip(ItemStack stack, LivingEntity entity, SlotData data) {
        return entity instanceof PlayerEntity && activeSlot(data);
    }
    @Override public boolean canUnequip(ItemStack stack, LivingEntity entity, SlotData data) {
        return entity instanceof PlayerEntity player && player.isCreative() || !EnchantmentHelper.hasBindingCurse(stack);
    }
    @Override public void onEquip(ItemStack stack, LivingEntity entity, SlotData data) {
        if (entity instanceof ServerPlayerEntity player && activeSlot(data)) {
            if (MentalProgression.eligible(player)) finish(stack, player);
            binding(stack, player);
        }
    }
    @Override public void accessoryTick(ItemStack stack, LivingEntity entity, SlotData data) {
        if (!(entity instanceof ServerPlayerEntity player) || !activeSlot(data)) return;
        binding(stack, player);
        if (!MentalProgression.eligible(player) || finish(stack, player)) return;
        var tag = stack.getOrCreateNbt();
        int ticks = Math.max(0, Math.min(19, tag.getInt(TICKS))) + 1;
        tag.putInt(TICKS, ticks % 20);
        if (ticks < 20) return;
        PlayerMind.losePoints(player, Math.min(rate(), PlayerMind.points(player) - preset(stack).target));
        finish(stack, player);
        binding(stack, player);
    }
    public boolean equip(ServerPlayerEntity player, ItemStack source, boolean automatic) {
        if (!source.isOf(this) || !player.isAlive() || player.isSpectator()
                || automatic && (!cursed || CleansedEquipment.isCleansed(source) || !Collars.canAutoEquip(player))) return false;
        var stacks = stacks(player);
        if (stacks.isEmpty() || stacks.stream().noneMatch(ItemStack::isEmpty)
                || stacks.stream().anyMatch(s -> s.getItem() instanceof HypnoGoggles)) return false;
        var fit = AccessoryEquipment.forceEquip(player, group(), slot(), source);
        if (fit == null || !fit.changed()) return false;
        source.decrement(1);
        onEquip(fit.stack(), player, slotData(fit.index()));
        player.getInventory().markDirty(); player.currentScreenHandler.sendContentUpdates();
        player.getWorld().playSound(null, player.getBlockPos(), SoundEvents.ITEM_ARMOR_EQUIP_IRON, player.getSoundCategory(), .6f, 1.2f);
        if (automatic) Announce.formChangeIgnoreInt(player, Text.translatable("message.ssc-extras.goggles.auto_equipped"));
        return true;
    }
    /** Device/NPC fitting keeps a matching headset and returns displaced gear intact, protecting Morphscale. */
    public boolean canForceFit(ServerPlayerEntity player) {
        var slots = stacks(player);
        return !slots.isEmpty() && (slots.stream().anyMatch(stack -> stack.isOf(this) || stack.isEmpty())
                || !net.onixary.shapeShifterCurseFabric.additional_power.IsMorphScaleItemCondition.MSI_condition(null, slots.get(0)));
    }
    public boolean forceFit(ServerPlayerEntity player) {
        return forceFit(player, null, player.getInventory()::offerOrDrop);
    }
    /** A requested normal program is set on the live headset, including a matching one already worn. */
    public boolean forceFit(ServerPlayerEntity player, Preset requested, java.util.function.Consumer<ItemStack> displaced) {
        if (!canForceFit(player)) return false;
        var template = getDefaultStack();
        if (!cursed && requested != null) program(template, requested);
        var fitted = AccessoryEquipment.forceEquip(player, group(), slot(), template, stack -> stack.isOf(this), displaced);
        if (fitted == null) return false;
        boolean reprogram = !cursed && requested != null && (preset(fitted.stack()) != requested
                || complete(fitted.stack()) && PlayerMind.points(player) > requested.target);
        if (reprogram) program(fitted.stack(), requested);
        if (fitted.changed() || reprogram) {
            onEquip(fitted.stack(), player, slotData(fitted.index()));
            player.currentScreenHandler.sendContentUpdates();
        }
        return true;
    }
    @Override public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
        var stack = player.getStackInHand(hand);
        if (world.isClient) return TypedActionResult.success(stack);
        if (!(player instanceof ServerPlayerEntity server)) return TypedActionResult.fail(stack);
        if (player.isSneaking()) {
            cycle(stack);
            Announce.status(server, hint(Text.translatable("message.ssc-extras.goggles.preset", preset(stack).text())));
            server.currentScreenHandler.sendContentUpdates();
            return TypedActionResult.consume(stack);
        }
        return equip(server, stack, false) ? TypedActionResult.consume(stack) : TypedActionResult.fail(stack);
    }
    @Override public void inventoryTick(ItemStack stack, World world, Entity entity, int slot, boolean selected) {
        if (!cursed || !(entity instanceof ServerPlayerEntity player) || slot < 0
                || slot >= player.getInventory().size() || player.getInventory().getStack(slot) != stack) return;
        CleansedEquipment.binding(stack, true);
        equip(player, stack, true);
    }
    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable("tooltip.ssc-extras.goggles.rate", rate()).formatted(Formatting.GRAY));
        lines.add(Text.translatable("tooltip.ssc-extras.goggles.preset", preset(stack).text()).formatted(Formatting.LIGHT_PURPLE));
        lines.add(Text.translatable("tooltip.ssc-extras.goggles." + (cursed ? "cursed" : "controls")).formatted(Formatting.GRAY));
        if (CleansedEquipment.isCleansed(stack)) lines.add(Text.translatable("tooltip.ssc-extras.cleansed").formatted(Formatting.AQUA));
    }
}
