package sscextras.client;

import java.util.WeakHashMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.network.packet.s2c.play.EntityTrackerUpdateS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import sscextras.entities.golem.Golem;
import sscextras.entities.guardian.CarvedBody;
import sscextras.entities.petrification.Petrification;

/** The destination's native species renderer is the physical rig for both shell and player occupation. */
public final class CarvedRendering {
    private record Rig(NbtCompound look, LivingEntity model) {}
    private static final WeakHashMap<LivingEntity,Rig> RIGS = new WeakHashMap<>();
    private static final WeakHashMap<CarvedBody,PlayerListEntry> SKINS = new WeakHashMap<>();
    private static LivingEntity physical, rig;
    private CarvedRendering() {}
    public static LivingEntity physical(LivingEntity entity) { return entity == rig ? physical : entity; }
    /** Stand-ins have no ticking player animation controller. Install the native mature Drake rest skeleton
     * before the frozen-pose system reapplies any joints saved on the actual player. */
    public static void poseShell(PlayerEntity player, net.minecraft.client.render.entity.model.PlayerEntityModel<?> model) {
        if (rig != player || sscextras.entities.drakes.EarthenDrake.stage(player) != 3) return;
        float pitch = model.head.pitch, yaw = model.head.yaw;
        float left = model.leftLeg.pitch, right = model.rightLeg.pitch;
        EarthenDrakeAnimation.posePermanentRestBody(model);
        model.head.pitch = pitch; model.head.yaw = yaw;
        model.leftArm.pitch = model.rightLeg.pitch = right;
        model.rightArm.pitch = model.leftLeg.pitch = left;
    }
    public static boolean stone(LivingEntity entity) { return CarvedBody.of(physical(entity)) != null; }
    public static PlayerListEntry skin(PlayerEntity player) {
        var body = CarvedBody.of(player);
        if (body == null || !body.appearance.contains("Profile")) return null;
        return SKINS.computeIfAbsent(body, b -> {
            var profile = NbtHelper.toGameProfile(b.appearance.getCompound("Profile"));
            return profile == null ? null : new PlayerListEntry(profile,false);
        });
    }
    private static LivingEntity create(LivingEntity source, NbtCompound look) {
        if (!look.contains("Species")) return HollowPlayerRenderer.model(look, source);
        var id = Identifier.tryParse(look.getString("Species"));
        var type = id == null ? null : Registries.ENTITY_TYPE.getOrEmpty(id).orElse(null);
        if (type == null || !(type.create(source.getWorld()) instanceof LivingEntity model)) return null;
        if (look.contains("Tracked")) {
            var buffer = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
            try {
                buffer.writeBytes(look.getByteArray("Tracked"));
                model.getDataTracker().writeUpdatedEntries(new EntityTrackerUpdateS2CPacket(buffer).trackedValues());
            } finally { buffer.release(); }
        }
        model.setId(source.getId()); model.setUuid(source.getUuid());
        return model;
    }
    public static boolean render(LivingEntity source, float yaw, float delta, MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        var body = CarvedBody.of(source);
        if (body == null || source instanceof PlayerEntity && !body.appearance.contains("Species")) return false;
        var saved = RIGS.get(source);
        if (saved == null || saved.look != body.appearance) {
            saved = new Rig(body.appearance, create(source,body.appearance));
            RIGS.put(source,saved);
            if (saved.model != null && !(source instanceof PlayerEntity))
                for (var slot : EquipmentSlot.values())
                    saved.model.equipStack(slot, ItemStack.fromNbt(body.appearance.getCompound("Gear").getCompound(slot.getName())));
        }
        var model = saved.model;
        if (model == null) return false;
        model.setPosition(source.getPos()); model.setYaw(source.getYaw()); model.prevYaw = source.prevYaw;
        model.setPitch(source.getPitch()); model.prevPitch = source.prevPitch;
        model.bodyYaw = source.bodyYaw; model.prevBodyYaw = source.prevBodyYaw;
        model.headYaw = source.headYaw; model.prevHeadYaw = source.prevHeadYaw;
        if (model.age != source.age) {
            model.limbAnimator.updateLimbs(source.limbAnimator.getSpeed(),1);
            model.age = source.age;
        }
        if (source instanceof PlayerEntity) for (var slot : EquipmentSlot.values())
            if (model.getEquippedStack(slot) != source.getEquippedStack(slot)) model.equipStack(slot,source.getEquippedStack(slot));
        boolean still = Golem.of(source).statue();
        if (still) {
            if (!model.hasStatusEffect(Petrification.EFFECT)) model.setStatusEffect(
                    new net.minecraft.entity.effect.StatusEffectInstance(Petrification.EFFECT,-1,2,false,false),null);
            Petrification.state(model).mirrorVisualPose(Petrification.state(source));
        } else if (model.hasStatusEffect(Petrification.EFFECT)) model.removeStatusEffect(Petrification.EFFECT);
        var oldBody = physical; var oldRig = rig;
        physical = source; rig = model;
        matrices.push();
        try {
            if (body.appearance.contains("ModelWidth")) matrices.scale(body.appearance.getFloat("ModelWidth"),
                    body.appearance.getFloat("ModelHeight"),body.appearance.getFloat("ModelWidth"));
            MinecraftClient.getInstance().getEntityRenderDispatcher().getRenderer(model).render(model,yaw,still?0:delta,matrices,buffers,light);
        } finally { matrices.pop(); physical = oldBody; rig = oldRig; }
        return true;
    }
}
