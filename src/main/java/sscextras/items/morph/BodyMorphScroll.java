package sscextras.items.morph;

import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.registry.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.world.World;
import sscextras.entities.player.bodymorph.BodyMorphEditor;
import sscextras.entities.player.bodymorph.BodyParts;

/** Native use/use-on-player entry points, with authorization repeated for every network intent. */
public final class BodyMorphScroll extends Item {
    public static final Identifier ID = BodyParts.id("body_morphing_scroll");
    public static final Identifier REQUEST = BodyParts.id("body_morph_edit");
    public static final Identifier REPLY = BodyParts.id("body_morph_menu");
    public static final BodyMorphScroll ITEM = new BodyMorphScroll();
    public static final int SELECT = 255;
    private BodyMorphScroll() { super(new Item.Settings().maxCount(1).rarity(Rarity.EPIC)); }
    public static void register() {
        Registry.register(Registries.ITEM, ID, ITEM);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.OPERATOR).register(entries -> entries.add(ITEM));
        ServerPlayNetworking.registerGlobalReceiver(REQUEST, (server, player, handler, buffer, sender) -> {
            if (buffer.readableBytes() != 21) return;
            UUID targetId = buffer.readUuid(); int row = buffer.readUnsignedByte(); int units = buffer.readInt();
            server.execute(() -> {
                var target = server.getPlayerManager().getPlayer(targetId);
                if (!canTarget(player, target)) { reply(player, targetId, 0); return; }
                if (row == SELECT && units == 0) reply(player, targetId, 1);
                else reply(player, targetId, BodyMorphEditor.apply(player, target, row, units) ? 2 : 3);
            });
        });
    }
    public static boolean allowed(ServerPlayerEntity player) {
        return player.hasPermissionLevel(2) && player.isAlive()
                && (player.getMainHandStack().isOf(ITEM) || player.getOffHandStack().isOf(ITEM));
    }
    public static boolean canTarget(ServerPlayerEntity actor, ServerPlayerEntity target) {
        return allowed(actor) && target != null && target.isAlive() && target.getWorld() == actor.getWorld()
                && actor.squaredDistanceTo(target) <= 128 * 128;
    }
    private static void reply(ServerPlayerEntity player, UUID target, int status) {
        var buffer = PacketByteBufs.create(); buffer.writeUuid(target); buffer.writeByte(status);
        ServerPlayNetworking.send(player, REPLY, buffer);
    }
    private static void open(ServerPlayerEntity actor, ServerPlayerEntity target) {
        if (canTarget(actor, target)) reply(actor, target.getUuid(), 1);
        else actor.sendMessage(Text.translatable("gui.ssc-extras.morph.denied"), true);
    }
    @Override public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        if (user instanceof ServerPlayerEntity serverPlayer) open(serverPlayer, serverPlayer);
        return TypedActionResult.success(user.getStackInHand(hand), world.isClient);
    }
    @Override public ActionResult useOnEntity(ItemStack stack, PlayerEntity user, LivingEntity entity, Hand hand) {
        if (!(entity instanceof PlayerEntity)) return ActionResult.PASS;
        if (user instanceof ServerPlayerEntity actor && entity instanceof ServerPlayerEntity target) open(actor, target);
        return ActionResult.success(user.getWorld().isClient);
    }
    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable("tooltip.ssc-extras.body_morphing_scroll").formatted(Formatting.GRAY));
    }
}
