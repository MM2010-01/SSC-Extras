package sscextras.items.trainer;

import java.util.List;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.stat.Stats;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.world.World;
import sscextras.blocks.trainer.PackagedDrakeTrainingSet;
import sscextras.entities.trainer.ThrownDrakeTrainingSet;

/** Normal use throws the physical package; sneak-use retains native block placement. */
public final class PackagedDrakeTrainingSetItem extends BlockItem {
    public PackagedDrakeTrainingSetItem() { super(PackagedDrakeTrainingSet.BLOCK, new Settings()); }

    @Override public ActionResult useOnBlock(ItemUsageContext context) {
        var player = context.getPlayer();
        if (player == null) return ActionResult.PASS;
        return player.isSneaking() ? super.useOnBlock(context) : use(context.getWorld(), player, context.getHand()).getResult();
    }
    @Override public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
        var stack = player.getStackInHand(hand);
        if (player.isSneaking() || player.isSpectator()) return TypedActionResult.pass(stack);
        if (!world.isClient) {
            var thrown = new ThrownDrakeTrainingSet(world, player);
            thrown.setItem(stack);
            thrown.setVelocity(player, player.getPitch(), player.getYaw(), 0, 1.5f, 1);
            if (!world.spawnEntity(thrown)) return TypedActionResult.fail(stack);
        }
        world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENTITY_SNOWBALL_THROW,
                SoundCategory.NEUTRAL, .5f, .4f / (world.getRandom().nextFloat() * .4f + .8f));
        player.incrementStat(Stats.USED.getOrCreateStat(this));
        if (!player.getAbilities().creativeMode) stack.decrement(1);
        return TypedActionResult.success(stack, world.isClient);
    }
    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable("tooltip.ssc-extras.packaged_drake_training_set"));
        lines.add(Text.translatable("tooltip.ssc-extras.packaged_drake_training_set.placed"));
    }
}
