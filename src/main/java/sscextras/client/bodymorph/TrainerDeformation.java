package sscextras.client.bodymorph;

import net.minecraft.client.model.ModelData;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.entity.player.PlayerEntity;
import sscextras.client.TrainerLimbModel;

/** Reuses the existing posed limb/skin implementation; migration does not replace its geometry or equipment joints. */
public final class TrainerDeformation implements BodyMorphDeformation {
    @Override public void add(ModelData data, boolean slim) { TrainerLimbModel.add(data, slim); }
    @Override public void apply(PlayerEntityModel<?> model, PlayerEntity player) { TrainerLimbModel.apply(model, player); }
}
