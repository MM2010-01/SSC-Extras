package sscextras.entities.golem;

import java.util.List;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import sscextras.events.drakes.FeralMobBrain;
import sscextras.items.golem.GolemCoreItem;

/** Runs the donor species' native goals and brain through the same unspawned adapter as feral players. */
public final class CapturedMobMind {
    private static final Identifier CONTROLLER = new Identifier("ssc-extras", "captured_mob");
    // Physical equipment, carried items, passengers and the donor's world identity stay on its body.
    private static final List<String> BEHAVIOR = List.of("Brain", "AngerTime", "AngryAt", "Owner", "Sitting",
            "Trusted", "Trusting", "Tame", "VillagerData", "Gossips", "Variant", "Type", "Age",
            "LeftHanded", "CanBreakDoors", "Patrolling", "PatrolTarget", "HuntingCooldown", "CannotHunt");
    private final MobEntity controller;
    private final FeralMobBrain.Bridge bridge;

    private CapturedMobMind(MobEntity controller, AbstractGolemEntity body) {
        this.controller = controller;
        this.bridge = (FeralMobBrain.Bridge)controller;
        bridge.sscExtras$bindBrainBody(body, false);
    }
    public static boolean stored(ItemStack core) { return CONTROLLER.equals(GolemCoreItem.aiType(core)); }
    public static boolean canInstall(ServerWorld world, ItemStack core) {
        return stored(core) && createController(world, GolemCoreItem.aiData(core)) != null;
    }
    private static MobEntity createController(ServerWorld world, NbtCompound data) {
        var species = Identifier.tryParse(data.getString("Species"));
        var type = species == null ? null : Registries.ENTITY_TYPE.getOrEmpty(species).orElse(null);
        return type != null && type.create(world) instanceof MobEntity mob && !(mob instanceof AbstractGolemEntity) ? mob : null;
    }
    public static ItemStack extract(MobEntity mob) {
        if (!(mob.getWorld() instanceof ServerWorld world) || !mob.isAlive() || mob.isAiDisabled()) return ItemStack.EMPTY;
        var core = GolemCoreItem.aiCore(CONTROLLER, mob.getName(), snapshot(mob));
        @SuppressWarnings("unchecked") var brain = (net.minecraft.entity.ai.brain.Brain<MobEntity>)mob.getBrain();
        brain.stopAllTasks(world, mob);
        mob.getNavigation().stop();
        mob.setTarget(null);
        mob.setAttacker(null);
        mob.setAiDisabled(true);
        mob.setPersistent();
        return core;
    }
    private static NbtCompound snapshot(MobEntity mob) {
        var nativeData = new NbtCompound();
        mob.writeCustomDataToNbt(nativeData);
        var data = new NbtCompound();
        data.putString("Species", Registries.ENTITY_TYPE.getId(mob.getType()).toString());
        for (String key : BEHAVIOR) if (nativeData.contains(key)) data.put(key, nativeData.get(key));
        if (mob.getTarget() != null && mob.getTarget().isAlive()) data.putUuid("Target", mob.getTarget().getUuid());
        if (mob.getAttacker() != null && mob.getAttacker().isAlive()) data.putUuid("Attacker", mob.getAttacker().getUuid());
        return data;
    }
    static CapturedMobMind open(AbstractGolemEntity body, ItemStack core) {
        if (!(body.getWorld() instanceof ServerWorld world) || !stored(core)) return null;
        var data = GolemCoreItem.aiData(core);
        var mob = createController(world, data);
        if (mob == null) return null;
        var defaults = new NbtCompound();
        mob.writeCustomDataToNbt(defaults);
        for (String key : BEHAVIOR) if (data.contains(key)) defaults.put(key, data.get(key));
        mob.setPosition(body.getPos());
        mob.readCustomDataFromNbt(defaults);
        mob.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED).setBaseValue(body.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED));
        if (data.containsUuid("Target") && world.getEntity(data.getUuid("Target")) instanceof LivingEntity target && target != body)
            mob.setTarget(target);
        if (data.containsUuid("Attacker") && world.getEntity(data.getUuid("Attacker")) instanceof LivingEntity attacker && attacker != body)
            mob.setAttacker(attacker);
        return new CapturedMobMind(mob, body);
    }
    void think(AbstractGolemEntity body) {
        controller.setDespawnCounter(0);
        bridge.sscExtras$thinkForBody();
        body.setMovementSpeed(controller.getMovementSpeed());
        body.setForwardSpeed(controller.forwardSpeed);
        body.setSidewaysSpeed(controller.sidewaysSpeed);
        body.setUpwardSpeed(controller.upwardSpeed);
        body.setVelocity(controller.getVelocity());
        var target = controller.getTarget();
        var memory = controller.getBrain().getOptionalMemory(MemoryModuleType.ATTACK_TARGET);
        if (target == null && memory != null) target = memory.orElse(null);
        body.setTarget(target == body ? null : target);
    }
    void save(ItemStack core) { GolemCoreItem.setAiData(core, snapshot(controller)); }
    void close() {
        controller.getNavigation().stop();
        bridge.sscExtras$bindBrainBody(null, false);
        controller.discard();
    }
}
