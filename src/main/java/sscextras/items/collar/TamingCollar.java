package sscextras.items.collar;

import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.onixary.shapeShifterCurseFabric.items.accessory.AccessoryItem;
import sscextras.items.drakes.DrakeAccessoryItem;
import sscextras.items.drakes.DrakeEquipment;
import sscextras.events.drakes.DrakeLeashing;

public final class TamingCollar {
    private TamingCollar() { }

    public static boolean worn(PlayerEntity player) {
        return CollarSlots.get(player).stream().anyMatch(slot -> slot.stack().isOf(Collars.TAMING));
    }

    public static boolean restricted(PlayerEntity player) {
        return !player.isCreative() && !player.isSpectator() && worn(player);
    }

    public static boolean equip(PlayerEntity player) {
        if (player.getWorld().isClient || !player.isAlive() || player.isCreative() || player.isSpectator()) return false;
        var slots = CollarSlots.get(player);
        if (slots.isEmpty()) return false;
        if (!worn(player)) {
            for (var slot : CollarSlots.includingLegacy(player)) {
                if (!slot.clear(player, displaced -> {
                    if (!displaced.isOf(Collars.CURSED)) player.getInventory().offerOrDrop(displaced);
                })) return false;
            }
            var stack = Collars.TAMING.getDefaultStack();
            name(player, stack);
            var fit = AccessoryEquipment.forceEquip(player, slots.get(0).group(), "necklace", stack);
            if (fit == null) return false;
            Collars.TAMING.onEquip(fit.stack(), player, new AccessoryItem.SlotData(new net.minecraft.util.Identifier(
                    AccessoryEquipment.slotNamespace(),
                    AccessoryEquipment.backend() == null ? "chest/necklace" : "necklace"), fit.index()));
            player.sendMessage(Text.translatable("message.ssc-extras.drake.taming_collar").formatted(Formatting.DARK_PURPLE), false);
        }
        restore(player, DrakeEquipment.REINS);
        restore(player, DrakeEquipment.SADDLE);
        sscextras.items.drakes.BlindingRein.upgrade(player);
        player.getInventory().markDirty();
        player.currentScreenHandler.sendContentUpdates();
        return true;
    }

    public static void name(PlayerEntity player, ItemStack stack) {
        var claim = sscextras.events.drakes.DrakeOutpostOwnership.claim(player);
        if (claim == null) return;
        var name = Text.translatable("item.ssc-extras.named_cursed_taming_collar", claim.name);
        if (!stack.hasCustomName() || !stack.getName().equals(name)) stack.setCustomName(name);
    }

    private static void restore(PlayerEntity player, DrakeAccessoryItem item) {
        DrakeEquipment.equipHarnessPiece(player, item);
    }

    public static ActionResult struggle(PlayerEntity player, Hand hand) {
        if (struggleSucceeds(player, hand)) {
            DrakeLeashing.detach(player, true);
            player.sendMessage(Text.translatable("message.ssc-extras.drake.struggle_free").formatted(Formatting.YELLOW), false);
        }
        return ActionResult.SUCCESS;
    }

    private static boolean struggleSucceeds(PlayerEntity player, Hand hand) {
        return !player.getWorld().isClient && hand == Hand.MAIN_HAND && player.getRandom().nextFloat() < .05f;
    }

    public static void register() {
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            var block = world.getBlockState(hit.getBlockPos());
            if (!restricted(player) || !(block.getBlock() instanceof FenceGateBlock) || block.get(FenceGateBlock.OPEN))
                return ActionResult.PASS;
            if (world.isClient) return ActionResult.SUCCESS;
            return struggleSucceeds(player, hand) ? ActionResult.PASS : ActionResult.FAIL;
        });
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> restricted(player) ? ActionResult.FAIL : ActionResult.PASS);
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, entity) -> !restricted(player));
        AttackEntityCallback.EVENT.register((player, world, hand, target, hit) ->
                restricted(player) && DrakeLeashing.holder(player) == target ? ActionResult.FAIL : ActionResult.PASS);
    }
}
