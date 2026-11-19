package sscextras.events.drakes;

import net.minecraft.entity.decoration.LeashKnotEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import net.onixary.shapeShifterCurseFabric.items.RegCustomItem;
import net.onixary.shapeShifterCurseFabric.player_form.utils.TransformManager;
import sscextras.events.EventAssignments;
import sscextras.events.NpcEvent;
import sscextras.events.rituals.RitualProgress;
import sscextras.events.rituals.RitualStage;
import sscextras.events.rituals.RitualStageRunner;
import java.util.List;
import sscextras.entities.drakes.MountMerchantEntity;
import sscextras.entities.drakes.StableDrakeEntity;
import sscextras.events.LeashEscortEvent;
import sscextras.items.drakes.DrakeEquipment;
import sscextras.entities.drakes.DrakeFaction;
import sscextras.entities.drakes.DrakeMountNames;
import sscextras.entities.drakes.DrakeMounts;
import sscextras.entities.drakes.DrakeStableNavigation;
import sscextras.entities.drakes.EarthenDrake;
import sscextras.entities.drakes.MountMerchantForms;

public final class MountConversionRitual extends NpcEvent {
    private final MountMerchantEntity merchant;
    private final ServerPlayerEntity player;
    private final EventAssignments assignments;
    private final RitualStageRunner<MountConversionRitual> stages;
    private LeashEscortEvent escort;
    private int feeding;
    private int observedStage;
    private boolean atGate;

    public MountConversionRitual(MountMerchantEntity merchant, ServerPlayerEntity player, RitualProgress progress, boolean pretend) {
        this.merchant = merchant; this.player = player;
        var transform = sscextras.entities.player.SscTransforms.data(player);
        observedStage = sscextras.entities.player.SscTransforms.transforming(player) && transform.transformStartForm != null
                ? sscextras.entities.player.SscForms.stage(transform.transformStartForm) : EarthenDrake.stage(player);
        assignments = DrakeOutpostOwnership.get(player.getServer()).assignments();
        stages = new RitualStageRunner<>(List.of(
                RitualStage.afterAndWhen("answer", pretend ? 60 : 0, ritual -> ritual.merchant.squaredDistanceTo(ritual.player) <= 4, MountConversionRitual::harness),
                RitualStage.afterAndWhen("pen", 0, ritual -> ritual.merchant.pen().contains(ritual.player.getPos())
                        && ritual.player.getBoundingBox().minZ >= ritual.merchant.gate().getZ() + 1, MountConversionRitual::tie),
                new RitualStage<>("convert", 0, ritual -> DrakeMounts.ready(ritual.player)
                        && !DrakeMounts.needsClawthorn(ritual.player) && !ritual.transforming(),
                        RitualStage.Completion.WHEN, 72000, RitualStage.Fallback.pause(), RitualStage.Fallback.cancel(), ritual -> {
                            MountMerchantEntity.say(ritual.player, ritual.merchant.capturedSeller() ? "captured_ready" : "ready");
                            MountMerchantEntity.say(ritual.player, "return_to_counter"); return true;
                        })), progress);
    }
    private boolean transforming() { return sscextras.entities.player.SscTransforms.transforming(player); }
    private boolean harness() {
        for (var item : List.of(DrakeEquipment.REINS, DrakeEquipment.SADDLE))
            if (!DrakeEquipment.equipHarnessPiece(player, item)) return false;
        if (sscextras.items.collar.CollarSlots.includingLegacy(player).stream().noneMatch(slot -> slot.stack().getItem() instanceof sscextras.items.collar.CollarItem)
                && !(sscextras.entities.player.bodymorph.MoldedDrake.active(player) && sscextras.items.collar.CollarSlots.get(player).stream()
                    .anyMatch(slot -> slot.stack().getItem() instanceof sscextras.items.morph.AbstractMoldItem))) {
            if (!sscextras.items.collar.Collars.equipNamedDrake(player, DrakeMountNames.choose(player.getRandom()))) return false;
            MountMerchantEntity.say(player, "collar");
        }
        MountMerchantEntity.say(player, merchant.capturedSeller() ? "captured_enter" : "enter");
        if (!DrakeLeashing.attachPillager(player, merchant)) return false;
        DrakeOutpostOwnership.release(player);
        return true;
    }
    private boolean tie() {
        if (!player.getWorld().getBlockState(merchant.tie()).isIn(net.minecraft.registry.tag.BlockTags.FENCES)) return false;
        if (!DrakeLeashing.attachPillager(player, LeashKnotEntity.getOrCreate(player.getWorld(), merchant.tie()))) return false;
        if (escort != null) { escort.handoff(); escort = null; }
        merchant.getNavigation().stop(); merchant.registerSeller(); return true;
    }
    public boolean tick() {
        if (!player.isAlive() || player.getWorld() != merchant.getWorld() || !merchant.isAlive() || !MountMerchantForms.convertible(player)) return false;
        if (!assignments.acquire(this, List.of(player.getUuid(), merchant.getUuid()))) return true;
        if (status() == Status.PAUSED) { resume(); stages.resume(); }
        String stage = stages.current().id();
        if (stage.equals("answer") && merchant.squaredDistanceTo(player) > 4) {
            if (merchant.age % 10 == 0 || merchant.getNavigation().isIdle())
                merchant.getNavigation().startMovingTo(player, MountMerchantEntity.MOVE_SPEED);
        }
        if (stage.equals("pen")) {
            if (DrakeLeashing.holder(player) != merchant && !DrakeLeashing.attachPillager(player, merchant)) return false;
            var navigation = (DrakeStableNavigation)merchant.getNavigation(); navigation.open(merchant.gate());
            if (escort == null) escort = LeashEscortEvent.start(merchant, player, merchant.inside(), this);
            var approach = Vec3d.ofBottomCenter(merchant.gate()).add(.5, 0, -.5);
            if (Math.abs(merchant.getX() - approach.x) < .2 && Math.abs(merchant.getZ() - approach.z) < .45 && merchant.squaredDistanceTo(player) < 16
                    || merchant.pen().contains(merchant.getPos()) && merchant.pen().contains(player.getPos())) atGate = true;
            if (escort == null || !escort.move(atGate ? merchant.inside() : approach, MountMerchantEntity.MOVE_SPEED, atGate || merchant.squaredDistanceTo(approach) < 2.25)) return false;
        }
        if (stage.equals("convert")) {
            if (!merchant.pen().contains(player.getPos())) return false;
            if (!transforming()) {
                int currentStage = EarthenDrake.stage(player);
                if (currentStage >= 0 && currentStage > observedStage && currentStage <= 2)
                    MountMerchantEntity.say(player, "stage_" + currentStage);
                observedStage = currentStage;
            }
            if (!DrakeLeashing.attached(player)) {
                clearFeeding(); merchant.getNavigation().stop(); return true;
            }
            ((DrakeStableNavigation)merchant.getNavigation()).close(merchant.gate());
            if ((!DrakeMounts.ready(player) || DrakeMounts.needsClawthorn(player)) && !transforming()) convert();
            else clearFeeding();
        }
        var result = stages.tick(this, 1, true);
        if (result == RitualStageRunner.Result.COMPLETE) finish();
        return result != RitualStageRunner.Result.CANCELLED;
    }
    private void convert() {
        boolean morph = sscextras.entities.player.bodymorph.MoldedDrake.active(player);
        for (var drake : morph ? List.<StableDrakeEntity>of() : merchant.stock()) {
            drake.getLookControl().lookAt(player, 30, 30);
            if (drake.squaredDistanceTo(player) > 6.25) {
                if (merchant.age % 20 == 0) drake.getNavigation().startMovingTo(player, .6);
            } else if (merchant.age % 20 == 0) { drake.swingHand(Hand.MAIN_HAND); drake.tryAttack(player); }
        }
        merchant.getLookControl().lookAt(player, 30, 30);
        if (merchant.squaredDistanceTo(player) > 4 || !merchant.getVisibilityCache().canSee(player)) {
            if (merchant.getNavigation().isIdle() || merchant.age % 10 == 0) {
                var positions = new java.util.HashSet<net.minecraft.util.math.BlockPos>();
                for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                    var pos = player.getBlockPos().add(dx, 0, dz);
                    var point = Vec3d.ofBottomCenter(pos);
                    if (merchant.pen().contains(point) && player.squaredDistanceTo(point) <= 1.25 * 1.25) positions.add(pos);
                }
                merchant.getNavigation().startMovingAlong(merchant.getNavigation().findPathTo(positions, 0), MountMerchantEntity.MOVE_SPEED);
            }
            clearFeeding(); return;
        }
        merchant.getNavigation().stop();
        if (player.isUsingItem()) { clearFeeding(); return; }
        var catalyst = morph ? sscextras.items.morph.Clawthorn.ITEM.getDefaultStack() : new ItemStack(RegCustomItem.CATALYST);
        if (morph && feeding == 0) MountMerchantEntity.say(player, "morph_clawthorn");
        ((DrakeFaction.EquipmentDisplay)(Object)merchant).sscExtras$showEquipment(catalyst);
        DrakeSoulbinding.role(merchant, DrakeSoulbinding.FEEDING);
        DrakeFeedGoal.chew(player, catalyst, ++feeding);
        if (feeding >= DrakeSoulbinding.FEED_TICKS) {
            if (morph) sscextras.items.morph.Clawthorn.ITEM.feedGrowth(merchant, player, catalyst);
            else catalyst.finishUsing(player.getWorld(), player);
            merchant.swingHand(Hand.MAIN_HAND);
            clearFeeding();
        }
    }
    private void clearFeeding() {
        feeding = 0; DrakeSoulbinding.role(merchant, 0);
        ((DrakeFaction.EquipmentDisplay)(Object)merchant).sscExtras$showEquipment(ItemStack.EMPTY);
    }
    @Override protected void release() {
        if (escort != null) { escort.handoff(); escort = null; }
        clearFeeding(); assignments.release(this); merchant.getNavigation().stop();
        for (var drake : merchant.stock()) { drake.setTarget(null); drake.getNavigation().stop(); }
    }
}
