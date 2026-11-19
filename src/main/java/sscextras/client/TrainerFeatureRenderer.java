package sscextras.client;

import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.Identifier;
import sscextras.entities.player.bodymorph.*;
import sscextras.client.bodymorph.ClawDeformation;
import sscextras.client.bodymorph.NeckDeformation;
import sscextras.entities.player.PlayerStance;
import sscextras.items.trainer.QuadrupedalTrainer;
import sscextras.items.morph.Stretchers;

public final class TrainerFeatureRenderer extends FeatureRenderer<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> {
    private final TrainerEquipmentModel equipment = new TrainerEquipmentModel();
    private final TrainerNeckModel neck = new TrainerNeckModel();
    public TrainerFeatureRenderer(PlayerEntityRenderer renderer) { super(renderer); }
    @Override public void render(MatrixStack m, VertexConsumerProvider b, int light, AbstractClientPlayerEntity p,
            float limbAngle, float limbDistance, float delta, float age, float yaw, float pitch) {
        if (p.isInvisible() || p.isSpectator()) return;
        var model = getContextModel();
        var anatomy = Claws.hasAdditions(p) ? BodyAnatomy.resolve(p) : java.util.Map.<Identifier,BodyAnatomy.View>of();
        var support = QuadrupedalTrainer.equipped(p, QuadrupedalTrainer.NECK, true);
        if (support.isOf(QuadrupedalTrainer.COLLAR) && NeckDeformation.renderAmount(p)>0
                && model.body.hasChild(NeckDeformation.PREFIX+0)) {
            if (NeckDeformation.visible(model,p)) {
                m.push();
                neck.renderFitted(m,b,light,NeckDeformation.fitMiddleSupport(model,p,m));
                m.pop();
            }
        } else if (!support.isEmpty() && (!support.isOf(Stretchers.NECK)
                || !NeckDeformation.usesBraceRig(model,p))) {
            m.push();
            if(QuadrupedalTrainer.pitch(p)==-90)m.translate(0,-2.5/16,0);
            model.head.rotate(m);
            m.multiply(RotationAxis.POSITIVE_X.rotation(QuadrupedalTrainer.pitch(p)*MathHelper.RADIANS_PER_DEGREE-model.head.pitch));
            neck.render(m,b,light); m.pop();
        }
        for (boolean arm : new boolean[]{true,false}) {
            if (QuadrupedalTrainer.equipped(p,arm ? QuadrupedalTrainer.HANDS : QuadrupedalTrainer.FEET,true).isEmpty()) continue;
            if (model instanceof GuardianPlayerModel) continue; // The authored mesh fits its own deformed paw surfaces.
            if (model instanceof DrakeGolemPlayerModel golem) {
                for (String name : arm ? new String[]{"left_front_paw","right_front_paw"} : new String[]{"left_hock","right_hock"}) {
                    var bone=golem.mesh().bones.get(name);if(bone==null)continue;
                    m.push();golem.transform(m,name);TrainerMeshMolds.render(golem.moldSurface(name),m,b,light,point->point,true);m.pop();
                }
                continue;
            }
            // Native feral meshes have their own paw attachment layer.
            if (QuadrupedalTrainer.nativeDigitigrade(p)) continue;
            boolean quad=PlayerStance.quadrupedal(p);
            boolean ground=p.isOnGround()&&(quad||!arm)&&!p.isSwimming()&&!p.isFallFlying()&&!p.hasVehicle()&&!p.isSleeping();
            boolean leftClaws=false,rightClaws=false;
            for(int digit=0;digit<3;digit++) {
                leftClaws|=ClawDeformation.added(anatomy.get(BodyParts.claw(BodyParts.PAWS.get(arm?0:2),digit)));
                rightClaws|=ClawDeformation.added(anatomy.get(BodyParts.claw(BodyParts.PAWS.get(arm?1:3),digit)));
            }
            equipment.limb(m,b,light,arm ? model.leftArm : model.leftLeg, arm, true, TrainerLimbModel.active(p,arm),ground,quad,leftClaws);
            equipment.limb(m,b,light,arm ? model.rightArm : model.rightLeg, arm, false, TrainerLimbModel.active(p,arm),ground,quad,rightClaws);
        }
    }
}
