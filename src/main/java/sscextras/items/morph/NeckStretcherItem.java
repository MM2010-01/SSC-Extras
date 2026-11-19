package sscextras.items.morph;

import java.util.Map;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import sscextras.items.trainer.QuadrupedalTrainer;
import sscextras.entities.player.training.TrainerMorphs;
import sscextras.entities.player.bodymorph.BodyParts;
import sscextras.entities.player.bodymorph.MorphRate;

/** A neck brace on compatible bodies; anatomy grows alongside a fitted or completed muzzle. */
public final class NeckStretcherItem extends AbstractMoldItem {
    public NeckStretcherItem() { super(new Settings().maxCount(1), TrainerMorphs.NECK); }
    @Override public Map<Identifier, Identifier> targets(Location location) {
        return Map.of(BodyParts.NECK, Stretchers.NECK_SHAPE);
    }
    @Override public MorphRate rate(PlayerEntity player, Location location) { return Stretchers.trainingRate(player); }
    @Override public int clockTicks(PlayerEntity player) { return Stretchers.clockTicks(player); }
    @Override public boolean eligible(PlayerEntity player, Location location) {
        return QuadrupedalTrainer.fit(player, QuadrupedalTrainer.NECK) == QuadrupedalTrainer.Fit.SUITABLE;
    }
    @Override public void onEquip(net.minecraft.item.ItemStack stack, net.minecraft.entity.LivingEntity entity, SlotData slot) {
        super.onEquip(stack, entity, slot);
        if (entity instanceof net.minecraft.server.network.ServerPlayerEntity player
                && sscextras.items.collar.CollarSlots.isActive(slot)) {
            QuadrupedalTrainer.refresh(player);
            if (!Stretchers.neckPrerequisite(player)) player.sendMessage(net.minecraft.text.Text.translatable(
                    "message.ssc-extras.body_morph.neck.waiting"), false);
        }
    }
}
