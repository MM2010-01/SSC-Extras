package sscextras.entities.kobold;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.entity.*;
import net.minecraft.entity.ai.goal.*;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.data.*;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.world.World;

public final class KoboldEntity extends PathAwareEntity {
    public static EntityType<KoboldEntity> TYPE;
    private static final TrackedData<Integer> COLOR = DataTracker.registerData(KoboldEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> BUILD = DataTracker.registerData(KoboldEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private WarrenRole role = WarrenRole.RESIDENT;
    private int visitors;
    public KoboldEntity(EntityType<? extends PathAwareEntity> type, World world) {
        super(type, world);
        if (!world.isClient) {
            dataTracker.set(COLOR,KoboldAppearance.palette(getUuid()));
            dataTracker.set(BUILD,KoboldAppearance.body(getUuid()));
        }
    }
    public static void register() {
        if (true) return; // Unreleased.
        TYPE = Registry.register(Registries.ENTITY_TYPE, KoboldMorph.SHAPE,
                FabricEntityTypeBuilder.create(SpawnGroup.CREATURE, KoboldEntity::new)
                        .dimensions(EntityDimensions.changing(.62f, 1.48f)).trackRangeBlocks(80).build());
        FabricDefaultAttributeRegistry.register(TYPE, createMobAttributes().add(EntityAttributes.GENERIC_MOVEMENT_SPEED,.27));
        Registry.register(Registries.SCREEN_HANDLER, new net.minecraft.util.Identifier("ssc-extras", "kobold_conversation"),
                KoboldConversation.TYPE);
    }
    @Override protected void initDataTracker() {
        super.initDataTracker(); dataTracker.startTracking(COLOR,-1); dataTracker.startTracking(BUILD,-1);
    }
    public int palette() { int color = dataTracker.get(COLOR); return color < 0 ? KoboldAppearance.palette(getUuid()) : color; }
    public int physique() { int body = dataTracker.get(BUILD); return body < 0 ? KoboldAppearance.body(getUuid()) : body; }
    @Override protected Text getDefaultName() { return Text.literal(KoboldAppearance.name(getUuid(), palette(), physique())); }
    @Override protected void initGoals() {
        goalSelector.add(0,new SwimGoal(this));
        goalSelector.add(3,new WanderAroundFarGoal(this,.8) {
            @Override public boolean canStart() { return visitors == 0 && super.canStart(); }
        });
        goalSelector.add(4,new LookAtEntityGoal(this, PlayerEntity.class,8));
        goalSelector.add(5,new LookAroundGoal(this));
    }
    @Override protected ActionResult interactMob(PlayerEntity player, Hand hand) {
        if (hand != Hand.MAIN_HAND || !player.getMainHandStack().isEmpty() || player.isSneaking() || player.isSpectator()) {
            return super.interactMob(player, hand);
        }
        if (player instanceof ServerPlayerEntity visitor) KoboldConversation.open(visitor, this);
        return ActionResult.success(getWorld().isClient);
    }

    WarrenRole role() { return role; }
    void startConversation(PlayerEntity visitor) {
        visitors++;
        getNavigation().stop();
        getLookControl().lookAt(visitor);
    }
    void endConversation() { visitors--; }

    @Override public void writeCustomDataToNbt(NbtCompound tag) {
        super.writeCustomDataToNbt(tag); tag.putInt("ScalePreset",palette()); tag.putInt("BodyVariant",physique());
        tag.putString("WarrenRole", role.id());
    }
    @Override public void readCustomDataFromNbt(NbtCompound tag) {
        super.readCustomDataFromNbt(tag);
        role = WarrenRole.fromId(tag.getString("WarrenRole"));
        dataTracker.set(COLOR, readIndex(tag,"ScalePreset",KoboldAppearance.count(),KoboldAppearance.palette(getUuid())));
        dataTracker.set(BUILD, readIndex(tag,"BodyVariant",3,KoboldAppearance.body(getUuid())));
        calculateDimensions();
    }
    private static int readIndex(NbtCompound tag,String key,int count,int fallback) {
        int index=tag.getInt(key);
        return tag.contains(key,net.minecraft.nbt.NbtElement.NUMBER_TYPE) && index >= 0 && index < count ? index : fallback;
    }
    @Override public EntityDimensions getDimensions(EntityPose pose) {
        var base=super.getDimensions(pose);
        if (dataTracker == null || !dataTracker.containsKey(BUILD)) return base;
        int build=physique()*KoboldMorph.MAX/2;
        return base.scaled(KoboldMorph.widthFactor(build),KoboldMorph.heightFactor(build));
    }
    @Override public void onTrackedDataSet(TrackedData<?> data) {
        super.onTrackedDataSet(data);
        if (BUILD.equals(data)) calculateDimensions();
    }
}
