package sscextras.entities.trainer;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.projectile.thrown.ThrownItemEntity;
import net.minecraft.item.Item;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import sscextras.blocks.trainer.PackagedDrakeTrainingSet;

/** Native snowball/egg movement, item tracking and persistence, with package deployment on impact. */
public final class ThrownDrakeTrainingSet extends ThrownItemEntity {
    public ThrownDrakeTrainingSet(EntityType<? extends ThrownDrakeTrainingSet> type, World world) { super(type, world); }
    public ThrownDrakeTrainingSet(World world, LivingEntity owner) { super(PackagedDrakeTrainingSet.PROJECTILE, owner, world); }
    @Override protected Item getDefaultItem() { return PackagedDrakeTrainingSet.ITEM; }

    @Override protected void onCollision(HitResult hit) {
        if (isRemoved() || hit.getType() == HitResult.Type.MISS) return;
        super.onCollision(hit);
        if (!(getWorld() instanceof ServerWorld world)) return;
        var position = hit.getPos();
        if (hit instanceof BlockHitResult block) {
            var side = block.getSide();
            // Clear the hit face using the actual deployed mob's dimensions.
            double clearance = EnchantedTrainingSet.DRAKE_TYPE.getWidth() / 2 + .02;
            position = position.add(side.getOffsetX() * clearance,
                    side.getOffsetY() > 0 ? .01 : side.getOffsetY() < 0 ? -EnchantedTrainingSet.DRAKE_TYPE.getHeight() - .01 : 0,
                    side.getOffsetZ() * clearance);
        } else if (hit instanceof EntityHitResult entity) {
            var target = entity.getEntity();
            var approach = getVelocity().multiply(-1, 0, -1).normalize();
            if (approach.lengthSquared() < .001) approach = new Vec3d(0, 0, -1);
            position = target.getPos().add(approach.multiply((target.getWidth() + EnchantedTrainingSet.DRAKE_TYPE.getWidth()) / 2 + .05));
        }
        if (!PackagedDrakeTrainingSet.release(world, position, getYaw(), this)) dropStack(getStack().copyWithCount(1));
        discard();
    }
}
