package sscextras.items.farm;

import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.stat.Stats;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import sscextras.entities.golem.DrakeGolem;
import sscextras.entities.player.Announce;
import sscextras.events.VillagerWork;
import sscextras.structures.farm.FarmDestination;

public final class DrakeFarmTicket extends Item {
    public static final DrakeFarmTicket ITEM = new DrakeFarmTicket();

    private DrakeFarmTicket() { super(new Settings()); }

    public static void register() {
        Registry.register(Registries.ITEM, DrakeGolem.id("drake_farm_ticket"), ITEM);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(entries -> entries.add(ITEM));
    }

    @Override public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        var stack = user.getStackInHand(hand);
        if (user.isSpectator()) return TypedActionResult.pass(stack);
        if (!(user instanceof ServerPlayerEntity player)) return TypedActionResult.success(stack, true);

        var destination = FarmDestination.nearest(player.getServerWorld(), player.getBlockPos());
        if (destination == null) {
            Announce.status(player, Text.translatable("message.ssc-extras.drake_farm_ticket.no_farm"));
            return TypedActionResult.fail(stack);
        }
        var target = destination.world();
        target.getChunk(destination.gate());
        var feet = VillagerWork.safeStation(target, player, Vec3d.ofBottomCenter(destination.gate()), box -> true);
        // Forge can veto the inner dimension transfer after the outer teleport has reported success.
        if (feet == null || !player.teleport(target, feet.x, feet.y, feet.z, Set.of(), Direction.NORTH.asRotation(), 0)
                || player.getServerWorld() != target) {
            Announce.status(player, Text.translatable("message.ssc-extras.drake_farm_ticket.unreachable"));
            return TypedActionResult.fail(stack);
        }
        player.setVelocity(Vec3d.ZERO);
        player.fallDistance = 0;
        sscextras.events.farm.FarmerTravelOffers.recordVisit(player);
        player.incrementStat(Stats.USED.getOrCreateStat(this));
        if (!player.getAbilities().creativeMode) stack.decrement(1);
        return TypedActionResult.success(stack, false);
    }

    @Override public void appendTooltip(ItemStack stack, World world, List<Text> tooltip, TooltipContext context) {
        tooltip.add(Text.translatable("tooltip.ssc-extras.drake_farm_ticket"));
    }
}
