package sscextras.entities.guardian;

import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.World;
import net.onixary.shapeShifterCurseFabric.player_form.skin.RegPlayerSkinComponent;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import sscextras.entities.golem.DrakeGolem;
import sscextras.entities.petrification.Petrification;
import sscextras.entities.player.bodymorph.BodyMorphState;
import sscextras.entities.player.training.TrainerState;
import sscextras.items.drakes.DrakeGearVisuals;

/** An independent world entity. The profile describes its appearance and never links it to a soul. */
public final class HollowPlayerEntity extends PathAwareEntity {
    private static final TrackedData<NbtCompound> APPEARANCE = DataTracker.registerData(HollowPlayerEntity.class, TrackedDataHandlerRegistry.NBT_COMPOUND);
    private NbtList inventory = new NbtList(), accessories = new NbtList();

    public HollowPlayerEntity(EntityType<? extends HollowPlayerEntity> type, World world) {
        super(type, world);
        setPersistent();
        setAiDisabled(true);
    }
    @Override protected void initDataTracker() {
        super.initDataTracker();
        dataTracker.startTracking(APPEARANCE, new NbtCompound());
    }
    public NbtCompound appearance() { return dataTracker.get(APPEARANCE); }
    @Override public EntityDimensions getDimensions(EntityPose pose) {
        var data = dataTracker.get(APPEARANCE);
        return data != null && data.contains("Width") ? EntityDimensions.fixed(data.getFloat("Width"), data.getFloat("Height")) : super.getDimensions(pose);
    }
    @Override public void onTrackedDataSet(TrackedData<?> key) {
        super.onTrackedDataSet(key);
        if (key.equals(APPEARANCE)) calculateDimensions();
    }
    void capture(ServerPlayerEntity player) {
        var pose = Petrification.state(player);
        var effect = player.getStatusEffect(Petrification.EFFECT);
        refreshPositionAndAngles(player.getX(), player.getY(), player.getZ(), player.getYaw(), player.getPitch());
        prevBodyYaw = bodyYaw = player.bodyYaw;
        prevHeadYaw = headYaw = player.headYaw;
        var data = new NbtCompound();
        data.put("Profile", NbtHelper.writeGameProfile(new NbtCompound(), player.getGameProfile()));
        var form = FormUtils.getPlayerForm(player);
        data.putString("Form", form.getFormID().toString());
        if (GuardianCores.carvingForm(form) == DrakeGolem.FORM)
            data.put("GearVisuals", DrakeGearVisuals.of(player).write());
        var skin = new NbtCompound();
        RegPlayerSkinComponent.SKIN_SETTINGS.get(player).writeToNbt(skin);
        data.put("Skin", skin);
        data.put("Parts", BodyMorphState.get(player).snapshot());
        data.put("Training", TrainerState.get(player).snapshot());
        data.putByte("Layers", player.getDataTracker().get(sscextras.mixin.PlayerSkinLayersAccessor.sscExtras$layers()));
        data.putString("Pose", player.getPose().name());
        data.putInt("Selected", player.getInventory().selectedSlot);
        data.putFloat("Eye", player.getStandingEyeHeight());
        data.putFloat("Width", player.getWidth());
        data.putFloat("Height", player.getHeight());
        data.putFloat("ModelWidth", virtuoel.pehkui.util.ScaleUtils.getModelWidthScale(player));
        data.putFloat("ModelHeight", virtuoel.pehkui.util.ScaleUtils.getModelHeightScale(player));
        data.putBoolean("LeftHand", player.getMainArm() == net.minecraft.util.Arm.LEFT);
        dataTracker.set(APPEARANCE, data);
        setCustomName(player.getName());
        getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(player.getMaxHealth());
        setHealth(player.getHealth());
        if (effect != null) {
            addStatusEffect(new StatusEffectInstance(effect));
            var frozen = new NbtCompound();
            pose.writeToNbt(frozen);
            Petrification.state(this).readFromNbt(frozen);
        }
    }
    void takeInventory(ServerPlayerEntity player, NbtList worn) {
        // Equipped stacks are real equipment on the body. Remove them before serializing the other slots.
        for (var slot : EquipmentSlot.values()) {
            equipStack(slot, player.getEquippedStack(slot));
            player.equipStack(slot, ItemStack.EMPTY);
        }
        inventory = player.getInventory().writeNbt(new NbtList());
        player.getInventory().clear();
        accessories = worn;
        var visuals = new NbtList();
        for (var element : worn) {
            var entry = ((NbtCompound)element).copy();
            var original = ItemStack.fromNbt(entry.getCompound("Stack"));
            var visual = new ItemStack(original.getItem());
            for (String key : java.util.List.of("display", "CustomModelData", "Trim")) {
                if (original.hasNbt() && original.getNbt().contains(key)) visual.setSubNbt(key, original.getNbt().get(key).copy());
            }
            entry.put("Stack", visual.writeNbt(new NbtCompound()));
            visuals.add(entry);
        }
        var data = appearance().copy();
        data.put("Wearables", visuals);
        dataTracker.set(APPEARANCE, data);
    }
    /** Move the existing physical contents to the common player-occupation path exactly once. */
    void releaseInto(GuardianShellEntity shell) {
        shell.inventory = inventory; inventory = new NbtList();
        shell.setAccessories(accessories); accessories = new NbtList();
        int selected = appearance().getInt("Selected");
        // Older hollow saves did not record which hotbar slot held their displayed item.
        if (!appearance().contains("Selected")) {
            var used = new boolean[9];
            for (var entry : shell.inventory) { int slot = ((NbtCompound)entry).getByte("Slot") & 255; if (slot < 9) used[slot]=true; }
            while (selected < 8 && used[selected]) selected++;
        }
        var shape = CarvedBody.of(shell);
        if (shape != null) {
            shape.equipment(this);
            shape.appearance.put("Wearables", appearance().getList("Wearables", NbtElement.COMPOUND_TYPE).copy());
            shape.appearance.putInt("Selected", selected);
            shell.carved(shape);
        } else shell.selectedSlot = selected;
        for (var slot : EquipmentSlot.values()) {
            CarvedBody.putSlot(shell.inventory, getEquippedStack(slot), CarvedBody.slot(slot, selected));
            equipStack(slot, ItemStack.EMPTY);
        }
    }
    @Override public void onDeath(DamageSource source) {
        if (!getWorld().isClient) {
            for (var slot : EquipmentSlot.values()) {
                dropStack(getEquippedStack(slot));
                equipStack(slot, ItemStack.EMPTY);
            }
            GuardianCores.dropPossessions(this, inventory, accessories);
        }
        super.onDeath(source);
    }
    @Override public void writeCustomDataToNbt(NbtCompound tag) {
        super.writeCustomDataToNbt(tag);
        tag.put("Appearance", appearance().copy());
        tag.put("Inventory", inventory.copy());
        tag.put("Accessories", accessories.copy());
    }
    @Override public void readCustomDataFromNbt(NbtCompound tag) {
        super.readCustomDataFromNbt(tag);
        dataTracker.set(APPEARANCE, tag.getCompound("Appearance"));
        inventory = tag.getList("Inventory", NbtElement.COMPOUND_TYPE);
        accessories = tag.getList("Accessories", NbtElement.COMPOUND_TYPE);
        setAiDisabled(true);
    }
}
