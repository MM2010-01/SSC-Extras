package sscextras.client;

import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import sscextras.items.drakes.DrakeEquipment;
import sscextras.items.drakes.DrakeShoes;
import sscextras.items.drakes.DrakeGearVisuals;

/** Fits the existing Drake equipment geometry to the saved Golem rig, without rebuilding meshes. */
public final class DrakeGolemGear {
    private final DrakeGearModel gear = new DrakeGearModel(3);
    private final DrakeShoeModel shoes = new DrakeShoeModel(3);

    public void render(DrakeGolemPlayerModel model, AbstractClientPlayerEntity player,
            MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        render(model, DrakeGearVisuals.of(player), matrices, buffers, light, !DrakeCameraControl.firstPersonBody(player));
    }

    public void render(DrakeGolemPlayerModel model, DrakeGearVisuals visible,
            MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        render(model, visible, matrices, buffers, light, true);
    }
    private void render(DrakeGolemPlayerModel model, DrakeGearVisuals visible,
            MatrixStack matrices, VertexConsumerProvider buffers, int light, boolean showHead) {
        if (showHead && visible.reins()) {
            matrices.push(); model.transform(matrices, "bipedHead");
            matrices.translate(0, 17.95 / 16, -2.5 / 16); matrices.scale(1.56f, -1.4f, -1.72f);
            gear.render("bipedHead", matrices, buffers, light, true, false, false, false, false,
                    visible.blinkers(), visible.closed());
            matrices.pop();
        }
        if (visible.chest()) {
            matrices.push(); model.transform(matrices, "bipedBody");
            matrices.translate(0, 19.1 / 16, 0); matrices.scale(1.54f, -1.4f, -1.6f);
            gear.render("bipedBody", matrices, buffers, light, false, false, true, false);
            matrices.pop();
        }
        for (boolean left : new boolean[]{true, false}) {
            paw(model, matrices, buffers, light, left, true, visible.handShoes(), visible.handClaws());
            paw(model, matrices, buffers, light, left, false, visible.footShoes(), visible.footClaws());
        }
    }

    /** The first-person paw uses this same fit and current joint, including accessory visibility. */
    public void paw(DrakeGolemPlayerModel model, AbstractClientPlayerEntity player,
            MatrixStack matrices, VertexConsumerProvider buffers, int light, boolean left, boolean front) {
        boolean iron = DrakeShoes.visible(player, !front);
        boolean claws = !iron && !(front ? DrakeEquipment.equipped(player, DrakeEquipment.CLAW_TIPS)
                : DrakeEquipment.footClaws(player)).isEmpty() && (front ? DrakeEquipment.visible(player, DrakeEquipment.CLAW_TIPS)
                        : DrakeEquipment.footClawsVisible(player));
        paw(model, matrices, buffers, light, left, front, iron, claws);
    }
    private void paw(DrakeGolemPlayerModel model, MatrixStack matrices, VertexConsumerProvider buffers,
            int light, boolean left, boolean front, boolean iron, boolean claws) {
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
