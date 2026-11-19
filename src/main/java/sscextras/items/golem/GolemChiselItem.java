package sscextras.items.golem;

import java.util.List;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.world.World;
import sscextras.entities.golem.AbstractGolemForm;
import sscextras.entities.petrification.StatueBodies;
import sscextras.entities.guardian.GuardianCombat;
import sscextras.entities.guardian.GuardianCores;

/** A player-operated tool; the shared core manager still owns the soul and body. */
public final class GolemChiselItem extends Item {
    public GolemChiselItem() { super(new Settings().maxCount(1)); }

    public ActionResult use(PlayerEntity actor, Entity target, Hand hand) {
        if (!actor.getStackInHand(hand).isOf(this) || !(target instanceof PlayerEntity golem)
                || actor == golem || !AbstractGolemForm.hasCore(golem)) return ActionResult.PASS;
        if (actor.isSpectator() || !actor.isAlive() || !GuardianCombat.canUse(actor, actor.getStackInHand(hand))
                || StatueBodies.locked(actor) || actor.getWorld() != target.getWorld()
                || actor.squaredDistanceTo(target) > 36 || !actor.canSee(target)) return ActionResult.FAIL;
        if (actor.getWorld().isClient) return ActionResult.SUCCESS;
        if (!(golem instanceof ServerPlayerEntity player) || !GuardianCores.extract(player)) return ActionResult.FAIL;
        actor.getWorld().playSound(null, target.getBlockPos(), SoundEvents.BLOCK_STONE_BREAK, SoundCategory.PLAYERS, 1, 1.2f);
        player.sendMessage(Text.translatable("message.ssc-extras.golem_chisel.removed"), false);
        return ActionResult.SUCCESS;
    }

    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable("tooltip.ssc-extras.golem_chisel"));
    }
}
