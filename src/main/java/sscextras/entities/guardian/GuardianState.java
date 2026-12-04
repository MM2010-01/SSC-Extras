package sscextras.entities.guardian;

import dev.onyxstudios.cca.api.v3.component.sync.AutoSyncedComponent;
import dev.onyxstudios.cca.api.v3.component.tick.ServerTickingComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import java.util.UUID;
import java.util.Locale;
import sscextras.entities.golem.AbstractGolemForm;
import sscextras.entities.golem.DrakeGolemBody;
import sscextras.entities.golem.Golem;
import net.minecraft.item.ItemStack;
import sscextras.blocks.pedestal.GuardianOffering;
import sscextras.blocks.pedestal.GuardianPedestal;
import sscextras.events.guardian.GuardianDialogue;
import sscextras.events.guardian.GuardianRepairEvent;
import sscextras.events.guardian.GuardianRecovery;
import sscextras.events.guardian.GuardianRitual;
import sscextras.events.guardian.GuardianVillages;
import sscextras.items.guardian.GuardianEquipment;

/** Shared player golem energy/core data; keeps its original CCA key for save compatibility. */
public final class GuardianState implements Golem, AutoSyncedComponent, ServerTickingComponent {
    private static final int SUNLIGHT_ESCALATION_TICKS = GuardianEnergy.SUNLIGHT_ESCALATION_TICKS;
    public final PlayerEntity owner;
    public double energy = 100;
    public boolean vision = true, overdrive, detached, protecting, flightGranted, deactivated, statueMode;
    public float frozenYaw, frozenPitch;
    public int recoveryBlackout;
    public boolean recoveryHintPending;
    public boolean traderRecoveryHint, canGiveUp, coreDeath, siphoned;
    public int giveUpTicks;
    boolean switchingBody;
    public CarvedBody carved;
    public GuardianRepairEvent repair;
    public String guardianName = "";
    public UUID coreId;
    public UUID loadingCoreId;
    public int ritualTicks, weatherTicks, sleepTicks;
    long nightVote = Long.MIN_VALUE;
    public long lastNullifiedMoon = Long.MIN_VALUE;
    public boolean pedestalSleeping, daySleep;
    /** Transient until the placer steps off the pedestal they are stocking. */
    public GuardianOffering pedestalBeingStocked;
    public double foodRemainder;
    public int previousFood = 20;
    public float previousSaturation = 5;
    public boolean replacedHunger;
    public long magicInstinctAt = Long.MIN_VALUE;
    public long nextClawSwipe;
    public int lastStage = -1;
    private net.minecraft.util.Identifier lastForm;
    public boolean stageTwoHintShown;
    public Vec3d previousPosition;
    public Vec3d cuffPosition;
    public int cuffPortalHintAge = Integer.MIN_VALUE;
    public long lastFarmBoundaryHint = Integer.MIN_VALUE;
    public int soulboundStage = -2;
    public GuardianProtectBrain brain;
    public GuardianEscort escort;
    public int ritualGuideId;
    private int lastEnergy = -1, lastWeather = -1;
    private int sunlightTicks;
    private boolean lastDetached, lastProtecting, lastDeactivated, lastFlying, syncedFlying;

    public GuardianState(PlayerEntity owner) { this.owner = owner; }
    @Override public boolean drake() { return DrakeGolemBody.get(owner) != null; }
    @Override public boolean eyeless() {
        var body = DrakeGolemBody.get(owner);
        return body != null && body.eyeless();
    }
    @Override public void eyeless(boolean value) {
        var body = DrakeGolemBody.get(owner);
        if (body != null) body.eyeless(value);
    }
    @Override public boolean hasCoreSocket() { return AbstractGolemForm.stage(owner) == 3; }
    @Override public boolean corePresent() {
        return owner.getWorld().isClient ? !detached && hasCoreSocket() && coreId != null : !installedCore().isEmpty();
    }
    @Override public ItemStack installedCore() {
        return owner instanceof ServerPlayerEntity && !detached && hasCoreSocket() ? GuardianCores.equipped(owner) : ItemStack.EMPTY;
    }
    @Override public boolean canChiselCore() {
        return owner instanceof ServerPlayerEntity player && GuardianCores.canExtract(player);
    }
    @Override public boolean chiselCore(ServerPlayerEntity actor) {
        return owner instanceof ServerPlayerEntity player && player != actor && actor.getWorld() == player.getWorld()
                && GuardianCores.extract(player);
    }
    @Override public boolean insertCore(ItemStack offered) {
        return owner instanceof ServerPlayerEntity player && GuardianCores.replaceCore(player, offered);
    }
    @Override public boolean statue() {
        var form = AbstractGolemForm.get(owner);
        return form != null && form.statue(owner);
    }
    @Override public double energyCapacity() {
        var form = AbstractGolemForm.get(owner);
        return form == null ? 0 : form.reserveCapacity();
    }
    @Override public double energy() { return !detached && energyCapacity() > 0 ? energy : 0; }
    @Override public boolean chargeEnergy(double amount) {
        if (!(owner instanceof ServerPlayerEntity) || detached || !Double.isFinite(amount) || amount <= 0) return false;
        double capacity = energyCapacity();
        if (capacity <= 0 || energy >= capacity) return false;
        double before = energy;
        charge(amount);
        if (energy == before) return false;
        sync(); return true;
    }
    @Override public void spendEnergy(double amount) {
        if (owner instanceof ServerPlayerEntity && !detached && energyCapacity() > 0 && Double.isFinite(amount) && amount > 0)
            spend(amount);
    }
    public double capacity() {
        double capacity = energyCapacity();
        return capacity > 0 ? capacity : 100;
    }
    public void charge(double amount) { energy = MathHelper.clamp(energy + amount, 0, capacity()); }
    public boolean rechargeOnPedestal(long ticks) {
        var form = AbstractGolemForm.get(owner);
        if (ticks <= 0 || !(owner instanceof ServerPlayerEntity player) || !owner.isAlive() || owner.isCreative() || owner.isSpectator()
                || detached || owner.hasVehicle() || sscextras.items.statue.StatueCrates.packed(owner)
                || form == null || form.golemStage() < 2 || energy >= capacity()
                || !form.resting(owner) || !form.canRechargeHere(player)) return false;
        double before = energy;
        charge(ticks * GuardianEnergy.PEDESTAL_RECHARGE);
        return energy != before;
    }
    public void spend(double amount) { charge(-amount * (overdrive ? 2 : 1)); }
    public void sync() { if (!owner.getWorld().isClient) GuardianComponents.KEY.sync(owner); }
    public void resetGiveUp() { giveUpTicks = 0; canGiveUp = false; }
    public boolean ritualRestrained() { return ritualTicks > 1 || ritualTicks == 1 && ritualGuideId != 0; }
    public boolean flying() {
        return RuneboundGuardian.stage(owner) >= 2 && energy > 0 && !GuardianCombat.locked(owner)
                && !owner.isSleeping() && !pedestalSleeping && !owner.isSpectator()
                && (owner.getWorld().isClient ? syncedFlying : owner.getAbilities().flying);
    }

    public boolean toggleStatueMode() {
        if (!(owner instanceof ServerPlayerEntity player) || RuneboundGuardian.stage(player) != 3
                || sscextras.items.statue.StatueCrates.packed(player)
                || !player.isAlive() || player.isSpectator() || player.isSleeping()
                || detached || ritualTicks > 0 || player.hasVehicle() || player.hasPassengers()) return false;
        if (!statueMode) {
            var claim = GuardianVillages.claim(player);
            if (claim == null || !claim.world.equals(player.getWorld().getRegistryKey())
                    || !GuardianPedestal.standing(player) || !claim.pedestal.equals(GuardianPedestal.beneath(player))) return false;
        }
        statueMode = !statueMode;
        if (statueMode) deactivate(player);
        else if (energy >= GuardianEnergy.RESTART || player.isCreative()) deactivated = false;
        systemMessage(player, statueMode ? "statue_on" : "statue_off");
        if (!statueMode && deactivated) systemMessage(player, "power_empty");
        sync();
        return true;
    }

    void restartIfCharged(ServerPlayerEntity player, AbstractGolemForm form) {
        if (!deactivated || !form.canPowerOn(player) || energy < GuardianEnergy.RESTART && !player.isCreative()) return;
        deactivated = false;
        systemMessage(player, "power_online", (guardianName.isBlank() ? player.getName().getString() : guardianName).toUpperCase(Locale.ROOT));
    }

    private void deactivate(ServerPlayerEntity player) {
        if (!deactivated) { frozenYaw = player.getYaw(); frozenPitch = player.getPitch(); }
        deactivated = true; overdrive = false;
        player.clearActiveItem(); player.closeHandledScreen(); player.setSprinting(false); player.setSneaking(false);
        player.setVelocity(0, player.getVelocity().y, 0);
        GuardianBodyPower.flight(player, false);
        GuardianVillages.stopProtecting(player);
    }

    private void systemMessage(ServerPlayerEntity player, String line, Object... arguments) {
        player.sendMessage(Text.translatable("message.ssc-extras.guardian." + line, arguments).formatted(Formatting.AQUA), false);
    }

    @Override public void serverTick() {
        if (!(owner instanceof ServerPlayerEntity player)) return;
        if (sscextras.items.statue.StatueCrates.packed(player)) {
            if (canGiveUp || giveUpTicks > 0) GuardianRecovery.tickGiveUp(player);
            return;
        }
        if (carved != null) carved.follow(player);
        if (detached && siphoned) { GuardianCores.tick(player); return; }
        GuardianEquipment.tick(player);
        GuardianOffering.standing(player);
        int guardianStage = RuneboundGuardian.stage(player);
        var form = AbstractGolemForm.get(player);
        int stage = AbstractGolemForm.stage(player);
        var formId = form == null ? null : form.getFormID();
        var drakeBody = sscextras.entities.golem.DrakeGolemBody.get(player);
        if (drakeBody != null) drakeBody.migrateEnergy();
        if (stage < 2) sunlightTicks = 0;
        if (stage < 0 && lastStage < 0 && coreId == null && !detached && !flightGranted && !replacedHunger) return;
        if (stage < 0 && coreId != null && sscextras.events.farm.FarmConversions.carvingStatue(player)) {
            GuardianCores.tick(player);
            return;
        }
        if (stage != lastStage || !java.util.Objects.equals(formId, lastForm)) {
            GuardianVillages.stopRepair(player);
            GuardianDialogue.stop(player);
            if (stage < 2) stageTwoHintShown = false;
            var service = GuardianVillages.claim(player);
            if (service != null) { service.lastServiceTick = Long.MIN_VALUE; service.eligible = false; }
            if (stage >= 2 && lastStage < 2 && !replacedHunger) {
                previousFood = player.getHungerManager().getFoodLevel();
                previousSaturation = player.getHungerManager().getSaturationLevel();
                replacedHunger = true;
            }
            if (stage < 2 && replacedHunger) {
                player.getHungerManager().setFoodLevel(previousFood);
                player.getHungerManager().setSaturationLevel(previousSaturation);
                replacedHunger = false;
            }
            if (stage < 3) { overdrive = false; deactivated = false; statueMode = false; GuardianVillages.stopProtecting(player); }
            if (stage < 2 && ritualTicks > 0) {
                var village=GuardianVillages.claim(player);
                if(village!=null) GuardianRitual.cancel(player,village);
                else { GuardianRitual.stopEscort(player); ritualTicks=0; }
            }
            if (stage < 3 && coreId != null && ritualTicks == 0) GuardianCores.revert(player);
            if (stage < 0) { weatherTicks = 0; vision = true; GuardianCores.revert(player); }
            GuardianCores.updateSlot(player);
            if (stage >= 2) energy = GuardianEnergy.clamp(energy, capacity());
            if (guardianStage < 3) { overdrive = false; statueMode = false; }
            previousPosition = null;
            lastStage = stage;
            lastForm = formId;
            sync();
        }
        if (stage < 0) {
            if (detached) GuardianCores.revert(player);
            GuardianBodyPower.flight(player, false); return;
        }
        if (!player.isAlive()) { sunlightTicks = 0; GuardianDialogue.stop(player); return; }
        if (recoveryBlackout > 0) { recoveryBlackout--; if (recoveryBlackout == 0) sync(); }
        GuardianCores.tick(player);
        if (detached) {
            sunlightTicks = 0;
            var village = guardianStage >= 0 ? GuardianVillages.claim(player) : null;
            if (village != null && village.ritualTicks > 0) GuardianRitual.tick(player, village);
            syncChanged(player); return;
        }
        if (player.isSpectator()) statueMode = false;
        if (stage >= 2) {
            player.getHungerManager().setFoodLevel(20);
            player.getHungerManager().setSaturationLevel(0);
            if (!player.isCreative() && !player.isSpectator()) {
                double distance = previousPosition != null && previousPosition.squaredDistanceTo(player.getPos()) < 16
                        ? player.getPos().subtract(previousPosition).length() : 0;
                double cost = GuardianEnergy.activity(stage, distance, player.isSprinting(), player.getAbilities().flying);
                if (protecting && player.isSprinting()) cost *= 1.2;
                boolean pedestal = form.onPedestal(player);
                boolean sunlit = form.sunlightDrainsEnergy() && GuardianBodyPower.sunlit(player);
                sunlightTicks = sunlit && !pedestal ? Math.min(sunlightTicks + 1, SUNLIGHT_ESCALATION_TICKS + 1) : 0;
                if (!pedestal && !deactivated && !form.statue(player)) spend(cost);
                if (sunlightTicks > 0) charge(-GuardianEnergy.sunlight(capacity(), sunlightTicks));
                if (stage == 3 && energy <= 0 && !deactivated) {
                    deactivate(player);
                    systemMessage(player, "power_empty");
                }
                if (pedestal) rechargeOnPedestal(1);
                restartIfCharged(player, form);
                if (energy <= 0) {
                    overdrive = false;
                    if (stage == 2 && !pedestal && player.age % 80 == 0 && player.getHealth() > 1)
                        player.setHealth(Math.max(1, player.getHealth() - 1));
                }
            } else {
                sunlightTicks = 0;
                deactivated = statueMode && !player.isSpectator();
            }
            if (deactivated) {
                player.setYaw(frozenYaw); player.setHeadYaw(frozenYaw); player.setPitch(frozenPitch);
                player.bodyYaw = frozenYaw;
                player.setVelocity(0, player.getVelocity().y, 0);
            }
            GuardianBodyPower.flight(player, guardianStage >= 2 && energy > 0 && !deactivated && !ritualRestrained() && !player.isSleeping());
        } else GuardianBodyPower.flight(player, false);
        if (deactivated || canGiveUp || giveUpTicks > 0) GuardianRecovery.tickGiveUp(player);
        previousPosition = player.getPos();
        if (guardianStage >= 0) GuardianVillages.tick(player);
        GuardianSleep.tick(player);
        if (guardianStage == 3 && player.age % 20 == 0 && GuardianBodyPower.sunlit(player)) {
            var biome = player.getWorld().getBiome(player.getBlockPos()).value();
            if (biome.hasPrecipitation() && biome.getTemperature() > .15f && biome.getTemperature() < 1)
                weatherTicks = Math.min(72000, weatherTicks + 20);
        }
        syncChanged(player);
    }

    private void syncChanged(ServerPlayerEntity player) {
        int rounded = (int)(energy * 10);
        boolean flying = flying();
        if (flying != lastFlying || detached != lastDetached || protecting != lastProtecting || deactivated != lastDeactivated || player.age % 20 == 0
                && (rounded != lastEnergy || ritualTicks > 0 || weatherTicks != lastWeather)) {
            lastEnergy = rounded; lastWeather = weatherTicks;
            lastDetached = detached; lastProtecting = protecting; lastDeactivated = deactivated; lastFlying = flying; sync();
        }
    }

    @Override public void writeSyncPacket(PacketByteBuf buffer, ServerPlayerEntity recipient) {
        var packet = new NbtCompound();
        writeState(packet, true);
        buffer.writeNbt(packet);
        if (recipient == owner && nightVote != Long.MIN_VALUE) buffer.writeLong(nightVote);
    }
    @Override public void applySyncPacket(PacketByteBuf buffer) {
        AutoSyncedComponent.super.applySyncPacket(buffer);
        nightVote = buffer.isReadable() ? buffer.readLong() : Long.MIN_VALUE;
    }
    @Override public void readFromNbt(NbtCompound nbt) {
        var body = nbt.getCompound("CarvedBody");
        if (!owner.getWorld().isClient || carved == null || !carved.appearance.equals(body.getCompound("Look"))) {
            boolean resize = carved != null || body.contains("Look");
            carved = CarvedBody.read(body);
            if (resize) owner.calculateDimensions();
        }
        lastNullifiedMoon = nbt.contains("LastNullifiedMoon") ? nbt.getLong("LastNullifiedMoon") : Long.MIN_VALUE;
        energy = nbt.contains("Energy") ? nbt.getDouble("Energy") : 100;
        if (!Double.isFinite(energy)) energy = 100;
        energy = MathHelper.clamp(energy, 0, 200);
        sunlightTicks = MathHelper.clamp(nbt.getInt("SunlightTicks"), 0, SUNLIGHT_ESCALATION_TICKS + 1);
        vision = !nbt.contains("Vision") || nbt.getBoolean("Vision");
        overdrive = nbt.getBoolean("Overdrive"); detached = nbt.getBoolean("Detached"); siphoned = nbt.getBoolean("Siphoned");
        deactivated = nbt.getBoolean("Deactivated"); frozenYaw = nbt.getFloat("FrozenYaw"); frozenPitch = nbt.getFloat("FrozenPitch");
        statueMode = nbt.getBoolean("StatueMode");
        recoveryBlackout = nbt.getInt("RecoveryBlackout");
        recoveryHintPending = nbt.getBoolean("RecoveryHintPending");
        traderRecoveryHint = nbt.getBoolean("TraderRecoveryHint");
        canGiveUp = nbt.getBoolean("CanGiveUp"); coreDeath = nbt.getBoolean("CoreDeath");
        giveUpTicks = nbt.getInt("GiveUpTicks");
        flightGranted = nbt.getBoolean("FlightGranted");
        syncedFlying = owner.getWorld().isClient && nbt.getBoolean("Flying");
        protecting = nbt.getBoolean("Protecting"); guardianName = nbt.getString("Name");
        coreId = nbt.containsUuid("Core") ? nbt.getUuid("Core") : null;
        ritualTicks = nbt.getInt("RitualTicks"); weatherTicks = MathHelper.clamp(nbt.getInt("WeatherTicks"), 0, 72000);
        ritualGuideId = owner.getWorld().isClient && ritualTicks == 1 ? nbt.getInt("RitualGuide") : 0;
        previousFood = nbt.contains("PreviousFood") ? nbt.getInt("PreviousFood") : 20;
        previousSaturation = nbt.getFloat("PreviousSaturation"); replacedHunger = nbt.getBoolean("ReplacedHunger");
        foodRemainder = nbt.getDouble("FoodRemainder");
        soulboundStage = nbt.contains("SoulboundStage") ? MathHelper.clamp(nbt.getInt("SoulboundStage"), -2, 3) : -2;
        stageTwoHintShown = nbt.getBoolean("StageTwoHintShown");
        pedestalSleeping = nbt.getBoolean("PedestalSleeping"); daySleep = nbt.getBoolean("DaySleep");
    }
    @Override public void writeToNbt(NbtCompound nbt) {
        writeState(nbt, false);
    }
    private void writeState(NbtCompound nbt, boolean forClient) {
        if (carved != null) {
            if (forClient) {
                var visual = new NbtCompound();
                visual.put("Look", carved.visual());
                nbt.put("CarvedBody", visual);
            } else nbt.put("CarvedBody", carved.write());
        }
        if (lastNullifiedMoon != Long.MIN_VALUE) nbt.putLong("LastNullifiedMoon", lastNullifiedMoon);
        nbt.putDouble("Energy", energy); nbt.putBoolean("Vision", vision); nbt.putBoolean("Overdrive", overdrive);
        nbt.putInt("SunlightTicks", sunlightTicks);
        nbt.putBoolean("FlightGranted", flightGranted);
        nbt.putBoolean("Flying", flying());
        nbt.putBoolean("Detached", detached); nbt.putBoolean("Protecting", protecting); nbt.putString("Name", guardianName);
        if (siphoned) nbt.putBoolean("Siphoned", true);
        nbt.putBoolean("Deactivated", deactivated); nbt.putFloat("FrozenYaw", frozenYaw); nbt.putFloat("FrozenPitch", frozenPitch);
        nbt.putBoolean("StatueMode", statueMode);
        nbt.putInt("RecoveryBlackout", recoveryBlackout);
        nbt.putBoolean("RecoveryHintPending", recoveryHintPending);
        nbt.putBoolean("TraderRecoveryHint", traderRecoveryHint);
        nbt.putBoolean("CanGiveUp", canGiveUp); nbt.putBoolean("CoreDeath", coreDeath);
        if (!forClient && giveUpTicks > 0) nbt.putInt("GiveUpTicks", giveUpTicks);
        if (coreId != null) nbt.putUuid("Core", coreId);
        nbt.putInt("RitualTicks", ritualTicks); nbt.putInt("WeatherTicks", weatherTicks);
        nbt.putInt("RitualGuide", ritualGuideId);
        nbt.putInt("PreviousFood", previousFood); nbt.putFloat("PreviousSaturation", previousSaturation);
        nbt.putBoolean("ReplacedHunger", replacedHunger); nbt.putDouble("FoodRemainder", foodRemainder);
        nbt.putInt("SoulboundStage", soulboundStage);
        nbt.putBoolean("StageTwoHintShown", stageTwoHintShown);
        nbt.putBoolean("PedestalSleeping", pedestalSleeping); nbt.putBoolean("DaySleep", daySleep);
    }
}
