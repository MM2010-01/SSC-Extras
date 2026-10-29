package sscextras.client;

import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import sscextras.drake.*;

/** Fits the existing Drake equipment geometry to the saved Golem rig, without rebuilding meshes. */
public final class DrakeGolemGear {
    private final DrakeGearModel gear = new DrakeGearModel(3);
    private final DrakeShoeModel shoes = new DrakeShoeModel(3);

    public void render(DrakeGolemPlayerModel model, AbstractClientPlayerEntity player,
            MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        boolean reins = DrakeEquipment.visible(player, DrakeEquipment.REINS);
        boolean chest = !DrakeEquipment.equipped(player, DrakeEquipment.RIDERS_CHEST).isEmpty()
                && DrakeEquipment.visible(player, DrakeEquipment.RIDERS_CHEST);
        if (reins) {
            matrices.push(); model.transform(matrices, "bipedHead");
            matrices.translate(0, 17.95 / 16, -2.5 / 16); matrices.scale(1.56f, -1.4f, -1.72f);
            gear.render("bipedHead", matrices, buffers, light, true, false, false, false, false,
                    DrakeEquipment.visible(player, DrakeEquipment.BLINDING_REIN),
                    BlindingRein.closed(DrakeEquipment.equipped(player, DrakeEquipment.BLINDING_REIN)));
            matrices.pop();
        }
        if (chest) {
            matrices.push(); model.transform(matrices, "bipedBody");
            matrices.translate(0, 19.1 / 16, 0); matrices.scale(1.54f, -1.4f, -1.6f);
            gear.render("bipedBody", matrices, buffers, light, false, false, true, false);
            matrices.pop();
        }
        for (boolean left : new boolean[]{true, false}) {
            paw(model, player, matrices, buffers, light, left, true);
            paw(model, player, matrices, buffers, light, left, false);
        }
    }

    /** The first-person paw uses this same fit and current joint, including accessory visibility. */
    public void paw(DrakeGolemPlayerModel model, AbstractClientPlayerEntity player,
            MatrixStack matrices, VertexConsumerProvider buffers, int light, boolean left, boolean front) {
        boolean iron = DrakeShoes.visible(player, !front);
        boolean claws = !iron && !(front ? DrakeEquipment.equipped(player, DrakeEquipment.CLAW_TIPS)
                : DrakeEquipment.footClaws(player)).isEmpty() && (front ? DrakeEquipment.visible(player, DrakeEquipment.CLAW_TIPS)
                        : DrakeEquipment.footClawsVisible(player));
        if (!iron && !claws) return;
        String bone = (left ? "left" : "right") + (front ? "_front_paw" : "_hind_paw");
        matrices.push(); model.transform(matrices, bone);
        float center = (left ? 1 : -1) * (front ? 6.96f : 6.88f);
        if (iron) {
            float source = (left ? 1 : -1) * (front ? 4.565f : 4.18f);
            matrices.translate((center - source * 1.65f) / 16, 23.626 / 16, (front ? -.205 : .835) / 16);
            matrices.scale(1.65f, -1.7f, -1.7f);
            shoes.render(bone, matrices, buffers, light, front, !front);
        } else {
            float source = (left ? 1 : -1) * 4.565f;
            matrices.translate((center - source * 1.84f) / 16, 24.3965 / 16, (front ? -2.32 : 14.64) / 16);
            matrices.scale(1.84f, -3.15f, -1.6f);
            gear.render(left ? "left_front_paw" : "right_front_paw", matrices, buffers, light, false, false, false, true);
        }
        matrices.pop();
    }

}
