package sscextras.entities.guardian;

import io.github.apace100.apoli.power.Power;
import io.github.apace100.apoli.power.PowerType;
import io.github.apace100.apoli.power.factory.PowerFactory;
import io.github.apace100.calio.data.SerializableData;
import io.github.apace100.calio.data.SerializableDataTypes;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import virtuoel.pehkui.api.ScaleTypes;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import sscextras.events.guardian.GuardianVillages;

public final class GuardianBodyPower extends Power {
    private final int stage;
    private static final EntityAttribute[] ATTRIBUTES = {EntityAttributes.GENERIC_ARMOR, EntityAttributes.GENERIC_MAX_HEALTH,
            EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, EntityAttributes.GENERIC_MOVEMENT_SPEED,
            EntityAttributes.GENERIC_ATTACK_DAMAGE, EntityAttributes.GENERIC_ATTACK_SPEED};
    private static final double[] ARMOR = {1, 5, 10, 15}, RESISTANCE = {.1, .35, .6, 1}, DAMAGE = {1, 4, 7, 9},
            SUN_SPEED = {.85, .75, .65, .5}, SHADE_SPEED = {.95, .9, .85, .85};
    private static final UUID[][] MODIFIERS = new UUID[ATTRIBUTES.length][2];
    static {
        for (int i = 0; i < MODIFIERS.length; i++) for (int j = 0; j < 2; j++)
            MODIFIERS[i][j] = UUID.nameUUIDFromBytes(("ssc-extras:guardian/" + i + "/" + (j == 0 ? "base" : "boost"))
                    .getBytes(StandardCharsets.UTF_8));
    }

    public GuardianBodyPower(PowerType<?> type, LivingEntity entity, int stage) {
        super(type, entity); this.stage = stage; setTicking();
    }
    @Override public void onAdded() { enableCoreSlot(); refresh(); resize(); }
    @Override public void onRespawn() { enableCoreSlot(); refresh(); resize(); }
    @Override public void tick() { refresh(); }

    private void enableCoreSlot() {
        if (stage == 3 && entity instanceof PlayerEntity player) GuardianCores.setSlotEnabled(player, true);
    }

    public void resize() {
        if (entity.getWorld().isClient) return;
        // The mesh retains its authored proportions; these scales control only physical reach and clearance.
        float[] height = {1.8f, 1.95f, 2.15f, 2.7f};
        float[] width = {.6f, .72f, .9f, 1.1f};
        boolean quad = entity instanceof PlayerEntity player && sscextras.entities.player.PlayerStance.requested(player);
        float currentHeight = quad ? new float[]{1.3f, 1.4f, 1.5f, 1.55f}[stage] : height[stage];
        sscextras.entities.player.AuthoredFormDimensions.apply(entity, width[stage], currentHeight, currentHeight * (quad ? .78f : .91f));
    }
    public void refresh() {
        if (entity.getWorld().isClient || !(entity instanceof PlayerEntity player)) return;
        var state = RuneboundGuardian.state(player);
        boolean charged = stage >= 2 && state.energyFraction() > .8;
        boolean overdrive = stage == 3 && state.overdrive && state.energy > 0;
        boolean protecting = stage == 3 && player.isSprinting() && GuardianVillages.sprintingToHelp(player);
        double speed = (sunlit(player) ? SUN_SPEED : SHADE_SPEED)[stage];
        if (protecting) speed = 1.2;
        if (stage >= 2 && state.energy <= 0) speed = .25;
        if (state.deactivated) speed = 0;
        if (overdrive) speed *= 2;
        set(0, armor(stage), false, "base");
        set(1, stage * 2, false, "base");
        set(2, RESISTANCE[stage], false, "base");
        set(3, speed - 1, true, "base");
        set(4, player.getInventory().getMainHandStack().isEmpty() ? DAMAGE[stage] : 0, false, "base");
        set(4, (charged ? 1.5 : 1) * (overdrive ? 2 : 1) - 1, true, "boost");
        double efficiency = GuardianCombat.toolEfficiency(player, player.getInventory().getMainHandStack());
        set(5, efficiency * (charged ? 1.3 : 1) * (overdrive ? 2 : 1) - 1, true, "base");
    }
    public static double armor(int stage) { return ARMOR[stage]; }
    private static UUID modifier(int index, String name) {
        return MODIFIERS[index][name.equals("boost") ? 1 : 0];
    }
    private void set(int index, double amount, boolean multiply, String name) {
        var attribute = entity.getAttributeInstance(ATTRIBUTES[index]);
        if (attribute == null) return;
        UUID id = modifier(index, name);
        var old = attribute.getModifier(id);
        if (old != null && old.getValue() == amount) return;
        attribute.removeModifier(id);
        if (amount != 0) attribute.addTemporaryModifier(new EntityAttributeModifier(id, "Runebound Guardian", amount,
                multiply ? EntityAttributeModifier.Operation.MULTIPLY_TOTAL : EntityAttributeModifier.Operation.ADDITION));
    }
    @Override public void onRemoved() {
        if (entity.getWorld().isClient) return;
        for (int i = 0; i < ATTRIBUTES.length; i++) {
            var attribute = entity.getAttributeInstance(ATTRIBUTES[i]);
            if (attribute != null) { attribute.removeModifier(modifier(i, "base")); attribute.removeModifier(modifier(i, "boost")); }
        }
        sscextras.entities.player.AuthoredFormDimensions.reset(entity);
        if (entity instanceof PlayerEntity player) flight(player, false);
    }
    public static boolean sunlit(net.minecraft.entity.LivingEntity player) {
        var world = player.getWorld();
        var head = BlockPos.ofFloored(player.getX(), player.getEyeY(), player.getZ());
        return world.getDimension().hasSkyLight() && world.isDay() && !world.isRaining()
                && !world.getLevelProperties().isRaining() && !world.isThundering()
                && world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING, head.getX(), head.getZ()) <= head.getY()
                && world.isSkyVisible(head);
    }
    public static void flight(PlayerEntity player, boolean enabled) {
        if (player.getWorld().isClient) return;
        var state = RuneboundGuardian.state(player);
        for (var power : io.github.apace100.apoli.component.PowerHolderComponent.KEY.get(player).getPowers(io.github.apace100.apoli.power.PlayerAbilityPower.class, true)) {
            if (!power.getType().getIdentifier().equals(RuneboundGuardian.id("guardian/flight"))) continue;
            if (enabled && !power.hasAbility()) power.grantAbility();
            else if (!enabled && power.hasAbility()) power.revokeAbility();
        }
        state.flightGranted = enabled;
    }
    public static PowerFactory<GuardianBodyPower> factory() {
        return new PowerFactory<>(RuneboundGuardian.id("guardian_body"), new SerializableData().add("stage", SerializableDataTypes.INT),
                data -> (type, entity) -> new GuardianBodyPower(type, entity, data.getInt("stage")));
    }
}
