package sscextras.items.golem;

import java.util.List;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.particle.VibrationParticleEffect;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.world.World;
import net.minecraft.world.event.EntityPositionSource;
import sscextras.entities.golem.Golem;
import sscextras.entities.guardian.GuardianCores;
import sscextras.items.statue.StatueCrates;

public final class CoreSwitcherItem extends HeldEntityTool {
    public static final int USE_TICKS = 60;
    public CoreSwitcherItem() { super(USE_TICKS); }

    @Override protected boolean eligible(Entity target) {
        var body = Golem.of(target);
        return body != null && body.canFillSocket() && target.isAlive() && !target.isSpectator()
                && (!(target instanceof LivingEntity living) || !StatueCrates.packed(living));
    }
    @Override protected boolean canWork(PlayerEntity user, ItemStack tool) {
        var body = Golem.of(user);
        return body != null && body.corePresent() && super.canWork(user, tool);
    }
    @Override protected ItemStack required(ServerPlayerEntity user, Entity target) {
        return GuardianCores.canExtract(user) ? GuardianCores.equipped(user) : ItemStack.EMPTY;
    }
    @Override protected boolean inReach(ServerPlayerEntity user, Entity target) {
        return inContactRange(user, target);
    }
    @Override protected void pulse(ServerPlayerEntity user, Entity target, int elapsed) {
        var source = user.getBoundingBox().getCenter();
        var destination = target.getBoundingBox().getCenter();
        var world = user.getServerWorld();
        if (elapsed % 15 == 0) {
            var socket = new EntityPositionSource(target, (float)(destination.y - target.getY()));
            world.spawnParticles(new VibrationParticleEffect(socket, 9), source.x, source.y, source.z, 1, 0, 0, 0, 0);
            world.playSound(null, source.x, source.y, source.z, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                    SoundCategory.PLAYERS, .65f, .75f + elapsed / (float)USE_TICKS);
        }
        if (elapsed % 4 == 0) {
            var point = source.lerp(destination, (elapsed % 20) / 20.0);
            world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
    }
    @Override protected void complete(ServerPlayerEntity user, Entity target, ItemStack core) {
        if (GuardianCores.switchBody(user, target)) {
            var socket = target.getBoundingBox().getCenter();
            var world = user.getServerWorld();
            world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, socket.x, socket.y, socket.z, 12, .12, .12, .12, .04);
            world.playSound(null, socket.x, socket.y, socket.z, SoundEvents.BLOCK_RESPAWN_ANCHOR_CHARGE,
                    SoundCategory.PLAYERS, .7f, 1.4f);
        }
    }
    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable("tooltip.ssc-extras.core_switcher"));
    }
}
