package sscextras.client;

import java.util.WeakHashMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.skin.RegPlayerSkinComponent;
import net.onixary.shapeShifterCurseFabric.player_form.utils.PlayerFormComponent;
import sscextras.entities.guardian.HollowPlayerEntity;
import sscextras.entities.petrification.Petrification;
import sscextras.entities.player.bodymorph.BodyMorphState;
import sscextras.entities.player.training.TrainerState;
import sscextras.items.drakes.DrakeEquipment;

/** Render the saved player through their native skin, form rig and equipment layers, even after logout. */
public final class HollowPlayerRenderer extends EntityRenderer<HollowPlayerEntity> {
    private record Appearance(NbtCompound source, OtherClientPlayerEntity model) { }
    private final WeakHashMap<HollowPlayerEntity, Appearance> models = new WeakHashMap<>();
    public HollowPlayerRenderer(EntityRendererFactory.Context context) { super(context); }
    @Override public Identifier getTexture(HollowPlayerEntity entity) { return DefaultSkinHelper.getTexture(entity.getUuid()); }

    static OtherClientPlayerEntity model(NbtCompound data, net.minecraft.entity.LivingEntity body) {
        var profile = NbtHelper.toGameProfile(data.getCompound("Profile"));
        if (profile == null) return null;
        var skin = new PlayerListEntry(profile, false);
        var player = new OtherClientPlayerEntity(MinecraftClient.getInstance().world, profile) {
            @Override protected PlayerListEntry getPlayerListEntry() { return skin; }
            @Override public boolean isSpectator() { return false; }
            @Override public boolean isCreative() { return false; }
        };
        player.setUuid(body.getUuid());
        player.setId(body.getId());
        PlayerFormComponent.COMPONENT.get(player).setForm(new Identifier(data.getString("Form")));
        RegPlayerSkinComponent.SKIN_SETTINGS.get(player).readFromNbt(data.getCompound("Skin"));
        BodyMorphState.get(player).readSnapshot(data.getCompound("Parts"));
        TrainerState.get(player).restoreTraining(data.getCompound("Training"));
        player.getDataTracker().set(sscextras.mixin.PlayerSkinLayersAccessor.sscExtras$layers(), data.getByte("Layers"));
        player.setMainArm(data.getBoolean("LeftHand") ? Arm.LEFT : Arm.RIGHT);
        player.setPose(EntityPose.valueOf(data.getString("Pose")));
        var io = DrakeEquipment.slots();
        if (io != null) for (var element : data.getList("Wearables", NbtElement.COMPOUND_TYPE)) {
            var entry = (NbtCompound)element;
            String group = entry.getString("Group"), slot = entry.getString("Slot");
            int index = entry.getInt("Index");
            var slots = io.getEntitySlot(player, group, slot);
            if (slots != null && index >= 0 && index < slots.size())
                io.setEntitySlot(player, group, slot, index, ItemStack.fromNbt(entry.getCompound("Stack")));
        }
        return player;
    }
    @Override public void render(HollowPlayerEntity body, float yaw, float delta, MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        var data = body.appearance();
        if (!data.contains("Profile")) return;
        var saved = models.get(body);
        if (saved == null || saved.source != data) {
            saved = new Appearance(data, model(data, body));
            models.put(body, saved);
        }
        var player = saved.model;
        if (player == null) return;
        player.setPosition(body.getPos());
        player.setYaw(body.getYaw()); player.prevYaw = body.prevYaw;
        player.setPitch(body.getPitch()); player.prevPitch = body.prevPitch;
        player.bodyYaw = body.bodyYaw; player.prevBodyYaw = body.prevBodyYaw;
        player.headYaw = body.headYaw; player.prevHeadYaw = body.prevHeadYaw;
        for (var slot : EquipmentSlot.values()) if (player.getEquippedStack(slot) != body.getEquippedStack(slot))
            player.equipStack(slot, body.getEquippedStack(slot));
        var effect = body.getStatusEffect(Petrification.EFFECT);
        var current = player.getStatusEffect(Petrification.EFFECT);
        if (effect != null && (current == null || current.getAmplifier() != effect.getAmplifier()))
            player.setStatusEffect(new StatusEffectInstance(effect), null);
        else if (effect == null && current != null) player.removeStatusEffect(Petrification.EFFECT);
        if (effect != null) Petrification.state(player).mirrorVisualPose(Petrification.state(body));
        matrices.push();
        matrices.scale(data.getFloat("ModelWidth"), data.getFloat("ModelHeight"), data.getFloat("ModelWidth"));
        dispatcher.getRenderer(player).render(player, yaw, 0, matrices, buffers, light);
        matrices.pop();
    }
}
