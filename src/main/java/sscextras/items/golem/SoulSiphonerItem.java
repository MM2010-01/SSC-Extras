package sscextras.items.golem;

import java.util.List;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.world.World;
import sscextras.entities.golem.AbstractGolemEntity;
import sscextras.entities.golem.CapturedMobMind;
import sscextras.entities.guardian.GuardianCores;
import sscextras.entities.guardian.GuardianShellEntity;
import sscextras.entities.guardian.RuneboundGuardian;
import sscextras.items.statue.StatueCrates;

public final class SoulSiphonerItem extends HeldEntityTool {
    public static final int USE_TICKS = 100;
    public SoulSiphonerItem() { super(USE_TICKS); }

    @Override protected boolean eligible(Entity target) {
        if (!(target instanceof LivingEntity living) || !living.isAlive() || living.isSpectator() || StatueCrates.packed(living)) return false;
        if (living instanceof PlayerEntity player) return !player.isCreative() && !RuneboundGuardian.state(player).detached
                && (!(player instanceof ServerPlayerEntity serverPlayer) || GuardianCores.canSiphon(serverPlayer));
        if (living instanceof GuardianShellEntity shell && !shell.corePresent() && shell.carved() != null)
            return shell.carved().hasOriginal();
        if (living instanceof AbstractGolemEntity golem) return golem.corePresent() && (golem.getWorld().isClient
                || golem.canChiselCore() && GolemCoreItem.aiType(golem.installedCore()) != null);
        return living instanceof MobEntity mob && !mob.isAiDisabled();
    }
    private static int blankSlot(PlayerEntity user) {
        var inventory = user.getInventory();
        for (int i = 0; i < inventory.size(); i++) if (inventory.getStack(i).isOf(GuardianCores.INACTIVE_CORE)) return i;
        return -1;
    }
    @Override protected ItemStack required(ServerPlayerEntity user, Entity target) {
        int slot = blankSlot(user);
        if (slot < 0) return ItemStack.EMPTY;
        return target instanceof AbstractGolemEntity golem && golem.corePresent() ? golem.installedCore() : user.getInventory().getStack(slot);
    }
    @Override protected boolean stillAvailable(ServerPlayerEntity user, Entity target, ItemStack initial) {
        return blankSlot(user) >= 0 && (!(target instanceof AbstractGolemEntity golem)
                || (golem.corePresent() ? golem.installedCore() == initial : initial.isOf(GuardianCores.INACTIVE_CORE)));
    }
    @Override protected boolean inReach(ServerPlayerEntity user, Entity target) {
        return inContactRange(user, target)
                && (!(target instanceof PlayerEntity other) || user.getServer().isPvpEnabled() && user.shouldDamagePlayer(other));
    }
    @Override protected boolean start(ServerPlayerEntity user, Entity target, Hand hand) {
        var hit = new EntityHitResult(target);
        if (!sscextras.entities.petrification.PetrificationMining.attackAllowed(user, (LivingEntity)target, hand, hit)) return false;
        // PlayerEntity rejects zero before combat hooks. This positive amount rounds away at normal health.
        var velocity = target.getVelocity();
        boolean attacked = target.damage(user.getDamageSources().playerAttack(user), target instanceof PlayerEntity ? Float.MIN_NORMAL : 0);
        if (attacked) target.setVelocity(velocity);
        if (attacked) user.onAttacking(target);
        return attacked;
    }
    @Override protected void pulse(ServerPlayerEntity user, Entity target, int elapsed) {
        if (elapsed % 5 == 0) {
            var from = target.getBoundingBox().getCenter();
            var to = user.getEyePos().add(user.getRotationVec(1).multiply(.7)).add(0, -.35, 0);
            var point = from.lerp(to, (elapsed % 20) / 20.0);
            user.getServerWorld().spawnParticles(ParticleTypes.SCULK_SOUL, point.x, point.y, point.z, 1, .035, .035, .035, .005);
        }
        if (elapsed % 20 == 0) user.getWorld().playSound(null, target.getBlockPos(),
                SoundEvents.PARTICLE_SOUL_ESCAPE, SoundCategory.PLAYERS, .55f, .7f + elapsed / 140f);
    }
    @Override protected void complete(ServerPlayerEntity user, Entity target, ItemStack required) {
        int slot = blankSlot(user);
        if (slot < 0) return;
        if (target instanceof ServerPlayerEntity player) {
            GuardianCores.siphon(player, core -> fill(user, slot, core));
        } else if (target instanceof GuardianShellEntity shell && !shell.corePresent() && shell.carved() != null) {
            var core = shell.carved().releaseOriginal(user.getServerWorld());
            if (!core.isEmpty()) fill(user, slot, core);
            shell.carved(shell.carved());
        } else {
            var core = target instanceof AbstractGolemEntity golem ? golem.siphonCore(user) : CapturedMobMind.extract((MobEntity)target);
            if (!core.isEmpty()) fill(user, slot, core);
        }
    }
    private void fill(ServerPlayerEntity user, int slot, ItemStack core) {
        var inventory = user.getInventory();
        inventory.removeStack(slot, 1);
        if (!inventory.getStack(slot).isEmpty()) slot = inventory.getEmptySlot();
        if (slot >= 0) {
            inventory.setStack(slot, core);
            GuardianCores.observe(core, user, "entity");
        } else {
            var drop = user.dropItem(core, false);
            if (drop != null) { drop.setNeverDespawn(); GuardianCores.observe(drop); }
        }
        inventory.markDirty();
        user.currentScreenHandler.sendContentUpdates();
        user.getWorld().playSound(null, user.getBlockPos(), SoundEvents.BLOCK_RESPAWN_ANCHOR_CHARGE, SoundCategory.PLAYERS, .8f, 1.3f);
    }
    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable("tooltip.ssc-extras.soul_siphoner"));
    }
}
