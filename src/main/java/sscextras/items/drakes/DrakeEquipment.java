package sscextras.items.drakes;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.enchantment.EnchantmentHelper;
import sscextras.items.collar.CleansedEquipment;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.onixary.shapeShifterCurseFabric.util.Accessory.AccessoryUtils;
import net.onixary.shapeShifterCurseFabric.items.accessory.AccessoryItem;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.InstinctUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.TransformManager;
import net.onixary.shapeShifterCurseFabric.status_effects.attachment.EffectManager;
import sscextras.entities.player.instinct.CreatureInstinct;
import sscextras.items.collar.Collars;
import sscextras.items.collar.AccessoryEquipment;
import java.util.List;
import sscextras.entities.drakes.DrakeFaction;
import sscextras.events.drakes.DrakeLeashing;
import sscextras.entities.drakes.DrakeRiding;
import sscextras.events.drakes.DrakeSoulbinding;
import sscextras.entities.drakes.EarthenDrake;
import sscextras.entities.drakes.StableDrakeEntity;

public final class DrakeEquipment {
    public static final DrakeAccessoryItem REINS = new DrakeAccessoryItem("head", "face", "cursed_reins", false, false);
    public static final DrakeAccessoryItem BLINDING_REIN = new DrakeAccessoryItem("head", "face", "blinding_rein", false, false);
    public static final DrakeAccessoryItem SADDLE = new DrakeAccessoryItem("chest", "back", "cursed_saddle", false, false);
    public static final DrakeAccessoryItem RIDERS_CHEST = new DrakeAccessoryItem("chest", "cape", "riders_chest", true, false);
    public static final DrakeAccessoryItem CLAW_TIPS = new DrakeAccessoryItem("hand", "glove", "netherite_claw_tips", true, true);
    public static final DrakeShoesItem SHOES = new DrakeShoesItem();

    private DrakeEquipment() { }

    public static void register() {
        Registry.register(Registries.ITEM, EarthenDrake.id("cursed_reins"), REINS);
        Registry.register(Registries.ITEM, EarthenDrake.id("blinding_rein"), BLINDING_REIN);
        Registry.register(Registries.ITEM, EarthenDrake.id("cursed_saddle"), SADDLE);
        Registry.register(Registries.ITEM, EarthenDrake.id("riders_chest"), RIDERS_CHEST);
        Registry.register(Registries.ITEM, EarthenDrake.id("netherite_claw_tips"), CLAW_TIPS);
        Registry.register(Registries.ITEM, EarthenDrake.id("cursed_iron_drake_shoes"), SHOES);
        AccessoryEquipment.register(REINS, BLINDING_REIN, SADDLE, RIDERS_CHEST, CLAW_TIPS, SHOES);
        AccessoryEquipment.register(Items.SADDLE, SADDLE);
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("trinkets")) VanillaSaddleTrinket.register();
        DrakeRiding.register();
        DrakeFaction.register();
        DrakeLeashing.register();
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (player.isSpectator()) return ActionResult.PASS;
            ItemStack held = player.getStackInHand(hand);
            var chisel = sscextras.entities.guardian.GuardianCores.CHISEL;
            if ((held.isOf(chisel) || hand == Hand.MAIN_HAND && held.isEmpty() && player.getOffHandStack().isOf(chisel))
                    && sscextras.items.golem.GolemChiselItem.canTarget(entity)) return ActionResult.PASS;
            if (hand == Hand.MAIN_HAND && player.isSneaking() && entity instanceof net.minecraft.entity.mob.MobEntity passenger
                    && DrakeRiding.accepts(player, passenger) && !player.hasPassengers() && !player.hasVehicle()
                    && passenger.isAlive() && !passenger.hasVehicle() && !passenger.hasPassengers()) {
                if (!world.isClient) {
                    passenger.getNavigation().stop();
                    if (!passenger.startRiding(player)) return ActionResult.FAIL;
                }
                return ActionResult.SUCCESS;
            }
            if (!(entity instanceof PlayerEntity drake) || !(DrakeRiding.mountForm(drake) || DrakeRiding.quadruped(drake))) return ActionResult.PASS;
            if (held.isOf(chisel)) return ActionResult.PASS;
            if (isReins(held) || isSaddle(held) || held.isOf(RIDERS_CHEST)) {
                return tryEquip(drake, held, !player.isCreative()) ? ActionResult.SUCCESS : ActionResult.FAIL;
            }
            if (hand != Hand.MAIN_HAND) return ActionResult.PASS;
            if (player.isSneaking() && !equipped(drake, RIDERS_CHEST).isEmpty()) {
                if (player instanceof ServerPlayerEntity serverPlayer) RiderChestInventory.open(serverPlayer, drake);
                return ActionResult.SUCCESS;
            }
            if (!player.isSneaking() && canRide(drake) && player.getVehicle() == null && !drake.hasPassengers()
                    && !drake.hasVehicle() && player != drake) {
                if (!world.isClient) player.startRiding(drake);
                return ActionResult.SUCCESS;
            }
            return ActionResult.PASS;
        });
    }

    public static AccessoryUtils.AccessoryIO slots() {
        return AccessoryEquipment.slots();
    }

    public static boolean tryEquip(PlayerEntity player, ItemStack source, boolean consume) {
        if (source.isOf(SHOES)) return DrakeShoes.tryEquip(player, source, false, consume)
                || DrakeShoes.tryEquip(player, source, true, consume);
        return tryEquip(player, source, consume, false)
                || source.isOf(CLAW_TIPS) && tryEquip(player, source, consume, true);
    }

    /** NPC fitting preserves a matching harness and returns any displaced accessory intact. */
    public static boolean equipHarnessPiece(PlayerEntity player, DrakeAccessoryItem item) {
        if (player.getWorld().isClient || !player.isAlive() || player.isSpectator() || item != REINS && item != SADDLE) return false;
        if (item == REINS && hasReins(player)) return true;
        String group = AccessoryEquipment.backend() == null ? item.group : "";
        String name = AccessoryEquipment.backend() == null ? item.slot : item.curiosSlot();
        var fit = AccessoryEquipment.forceEquip(player, group, name, item.getDefaultStack(),
                item == SADDLE ? DrakeEquipment::isSaddle : DrakeEquipment::isReins, player.getInventory()::offerOrDrop);
        if (fit == null) return false;
        if (fit.changed()) {
            var pending = CreatureInstinct.getTarget(player);
            // A successfully fitted harness starts its own curse, not an old species' buildup.
            if (pending != null && pending.getFormGroup() != EarthenDrake.GROUP
                    && FormUtils.getPlayerForm(player) == RegPlayerForms.ORIGINAL_SHIFTER
                    && !EffectManager.hasTransformativeEffect(player)
                    && !sscextras.entities.player.SscTransforms.transforming(player))
                InstinctUtils.clearInstinct(player);
            item.onEquip(fit.stack(), player, new AccessoryItem.SlotData(new net.minecraft.util.Identifier(
                    AccessoryEquipment.slotNamespace(),
                    AccessoryEquipment.backend() == null ? group + "/" + name : name), fit.index()));
            player.getWorld().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ENTITY_HORSE_SADDLE, SoundCategory.PLAYERS, 1, 1);
        }
        return true;
    }

    private static boolean tryEquip(PlayerEntity player, ItemStack source, boolean consume, boolean feet) {
        DrakeAccessoryItem item = source.isOf(Items.SADDLE) ? SADDLE
                : source.getItem() instanceof DrakeAccessoryItem accessory ? accessory : null;
        if (!player.isAlive() || player.isSpectator() || source.isEmpty() || item == null) return false;
        var io = slots();
        if (io == null) return false;
        String group = AccessoryEquipment.backend() == null ? feet ? "feet" : item.group : "";
        String name = AccessoryEquipment.backend() == null ? feet ? "shoes" : item.slot : feet ? "feet" : item.curiosSlot();
        var stacks = feet ? DrakeShoes.stacks(player, true) : stacks(player, item);
        if (item == CLAW_TIPS && stacks.stream().anyMatch(stack -> stack.isOf(CLAW_TIPS))) return false;
        for (int index = 0; index < stacks.size(); index++) {
            if (!stacks.get(index).isEmpty()) continue;
            var data = new AccessoryItem.SlotData(new net.minecraft.util.Identifier(
                    AccessoryEquipment.slotNamespace(),
                    AccessoryEquipment.backend() == null ? group + "/" + name : name), index);
            if (!item.canEquip(source, player, data)) continue;
            if (player.getWorld().isClient) return true;
            ItemStack copy = source.copyWithCount(1);
            io.setEntitySlot(player, group, name, index, copy);
            ItemStack equipped = io.getEntitySlot(player, group, name, index);
            if (equipped == null || !ItemStack.areEqual(equipped, copy)) return false;
            item.onEquip(equipped, player, data);
            if (consume) source.decrement(1);
            player.currentScreenHandler.sendContentUpdates();
            player.getWorld().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ENTITY_HORSE_SADDLE, SoundCategory.PLAYERS, 1, 1);
            return true;
        }
        return false;
    }

    public static List<ItemStack> stacks(PlayerEntity player, DrakeAccessoryItem item) {
        if (item == SHOES) {
            var result = new java.util.ArrayList<>(DrakeShoes.stacks(player, false));
            result.addAll(DrakeShoes.stacks(player, true));
            return result;
        }
        var io = slots();
        if (io == null) return List.of();
        var stacks = io.getEntitySlot(player, AccessoryEquipment.backend() != null ? "" : item.group,
                AccessoryEquipment.backend() != null ? item.curiosSlot() : item.slot);
        return stacks == null ? List.of() : stacks;
    }

    public static ItemStack equipped(PlayerEntity player, DrakeAccessoryItem item) {
        if (player.isSpectator() || !item.fitsForm(player)) return ItemStack.EMPTY;
        for (ItemStack stack : stacks(player, item)) if (matches(stack, item)) return stack;
        return ItemStack.EMPTY;
    }

    public static ItemStack footClaws(PlayerEntity player) {
        if (!player.isSpectator() && CLAW_TIPS.fitsForm(player))
            for (var stack : DrakeShoes.stacks(player, true)) if (stack.isOf(CLAW_TIPS)) return stack;
        return ItemStack.EMPTY;
    }

    public static boolean visible(PlayerEntity player, DrakeAccessoryItem item) {
        if (!item.fitsForm(player)) return false;
        if (item == SHOES) return DrakeShoes.visible(player, false) || DrakeShoes.visible(player, true);
        var stacks = stacks(player, item);
        for (int i = 0; i < stacks.size(); i++) if ((matches(stacks.get(i), item) || item == SADDLE && stacks.get(i).isOf(Items.SADDLE))
                && (AccessoryEquipment.backend() == null || AccessoryEquipment.backend().visible(player, item.curiosSlot(), i))) return true;
        return false;
    }

    public static boolean footClawsVisible(PlayerEntity player) {
        if (footClaws(player).isEmpty()) return false;
        var stacks = DrakeShoes.stacks(player, true);
        for (int i = 0; i < stacks.size(); i++)
            if (stacks.get(i).isOf(CLAW_TIPS) && (AccessoryEquipment.backend() == null
                    || AccessoryEquipment.backend().visible(player, "feet", i))) return true;
        return false;
    }

    public static void tickEquipped(PlayerEntity player, ItemStack stack) {
        if (isReins(stack) || isSaddle(stack) || stack.getItem() instanceof DrakeShoesItem) {
            if (!stack.isOf(Items.SADDLE)) {
                stack.getOrCreateNbt().putString(Collars.INFUSION, Registries.STATUS_EFFECT.getId(EarthenDrake.CURSE).toString());
                Collars.applyCurse(player, stack);
            }
            if (stack.isOf(Items.SADDLE)) setBinding(stack, false);
            refreshBinding(player);
            if (stack.getItem() instanceof DrakeShoesItem) DrakeShoes.tick(player, stack);
        }
    }

    public static void refreshBinding(PlayerEntity player) {
        ItemStack reins = equipped(player, REINS), saddle = equipped(player, SADDLE);
        boolean paired = !reins.isEmpty() && !saddle.isEmpty();
        setBinding(reins, paired);
        setBinding(saddle, paired);
    }

    public static void clearSetBinding(ItemStack stack) {
        if (isReins(stack) || stack.isOf(SADDLE)) setBinding(stack, false);
    }

    private static void setBinding(ItemStack stack, boolean bound) {
        CleansedEquipment.binding(stack, bound);
    }

    public static boolean canRide(Entity entity) {
        return entity instanceof PlayerEntity player && player.isAlive() && !player.isSpectator() && (DrakeRiding.quadruped(player) || sscextras.entities.player.bodymorph.MoldedDrake.active(player) || EarthenDrake.stage(player) == 3
                || EarthenDrake.stage(player) >= 0 && DrakeSoulbinding.drakeSoul(player))
                && !saddle(player).isEmpty() || entity instanceof StableDrakeEntity drake && drake.isSaddled();
    }

    public static boolean isSaddle(ItemStack stack) { return stack.isOf(SADDLE) || stack.isOf(Items.SADDLE); }

    public static boolean isReins(ItemStack stack) { return stack.isOf(REINS) || stack.isOf(BLINDING_REIN); }

    private static boolean matches(ItemStack stack, DrakeAccessoryItem item) {
        return item == REINS ? isReins(stack) : stack.isOf(item);
    }

    public static ItemStack saddle(PlayerEntity player) {
        if (!player.isSpectator()) for (ItemStack stack : stacks(player, SADDLE)) if (isSaddle(stack)) return stack;
        return ItemStack.EMPTY;
    }

    public static boolean hasReins(Entity entity) {
        return entity instanceof PlayerEntity player && (!equipped(player, REINS).isEmpty()
                || !sscextras.items.morph.Stretchers.SNOUT.equipped(player).isEmpty())
                || entity instanceof StableDrakeEntity drake && drake.hasReins();
    }

    public static ItemStack claws(PlayerEntity player, Item tool) {
        if (!player.getInventory().getMainHandStack().isEmpty() || DrakeShoes.restricted(player)) return ItemStack.EMPTY;
        ItemStack tips = equipped(player, CLAW_TIPS);
        if (tips.isEmpty()) return ItemStack.EMPTY;
        ItemStack result = new ItemStack(tool);
        EnchantmentHelper.set(EnchantmentHelper.get(tips), result);
        result.getOrCreateNbt().putBoolean("Unbreakable", true);
        return result;
    }
}
