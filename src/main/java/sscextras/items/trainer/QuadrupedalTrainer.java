package sscextras.items.trainer;

import sscextras.entities.player.Announce;
import java.util.List;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.PlayerFormBodyType;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import sscextras.items.collar.AccessoryEquipment;
import sscextras.entities.drakes.EarthenDrake;
import sscextras.entities.player.PlayerStance;
import sscextras.entities.player.bodymorph.MorphProgression.Milestone;
import sscextras.entities.player.training.TrainerMorphs;
import sscextras.entities.player.training.TrainerState;

public final class QuadrupedalTrainer {
    public static final int MAX_PROGRESS = 24000, HANDS = 1, FEET = 2, NECK = 4;
    public static final TrainerItem MOLD = new TrainerItem(false), COLLAR = new TrainerItem(true);
    private static final Identifier STANCE = id("quadrupedal_trainer");
    private static final java.util.Set<net.minecraft.item.Item> NECK_SUPPORTS = new java.util.HashSet<>();
    private static final int[] LOCATIONS = {HANDS, FEET, NECK};
    private static final List<Milestone> MILESTONES = List.of(
            new Milestone(MAX_PROGRESS / 20, 0, "message.ssc-extras.trainer.first_change", false),
            new Milestone(MAX_PROGRESS / 2, 1, "message.ssc-extras.trainer.halfway", false),
            new Milestone(MAX_PROGRESS, 2, "message.ssc-extras.trainer.complete", false));
    private static final int RELEASED = 1 << 3;
    private record Equipment(List<ItemStack> hands, List<ItemStack> feet, List<ItemStack> neck) {
        List<ItemStack> stacks(int location) { return location == HANDS ? hands : location == FEET ? feet : neck; }
        ItemStack equipped(int location) {
            for (var stack : stacks(location)) if (location == NECK ? neckSupport(stack) : stack.isOf(MOLD)) return stack;
            return ItemStack.EMPTY;
        }
        int mask() { return (equipped(HANDS).isEmpty() ? 0 : HANDS) | (equipped(FEET).isEmpty() ? 0 : FEET)
                | (equipped(NECK).isEmpty() ? 0 : NECK); }
    }
    private static Equipment readEquipment(PlayerEntity player) {
        return new Equipment(stacks(player, HANDS), stacks(player, FEET), stacks(player, NECK));
    }
    private QuadrupedalTrainer() { }
    public static Identifier id(String path) { return new Identifier("ssc-extras", path); }
    /** Adds support/stance recognition; the item's own mold still owns binding and completion. */
    public static void registerNeckSupport(net.minecraft.item.Item item) { NECK_SUPPORTS.add(item); }
    public static boolean neckSupport(ItemStack stack) { return stack.isOf(COLLAR) || NECK_SUPPORTS.contains(stack.getItem()); }
    public static void register() {
        TrainerMorphs.register();
        Registry.register(Registries.ITEM, id("digitigrade_mold"), MOLD);
        Registry.register(Registries.ITEM, id("feral_neck_support"), COLLAR);
        // Two arguments select register(Item, AccessoryItem), which would give
        // the mold the collar's necklace-only rules. Register each item itself.
        AccessoryEquipment.register(MOLD);
        AccessoryEquipment.register(COLLAR);
        ServerPlayerEvents.COPY_FROM.register((oldPlayer, player, alive) -> {
            var nbt = new net.minecraft.nbt.NbtCompound();
            if (alive || sscextras.entities.player.bodymorph.MoldedDrake.complete(oldPlayer)
                    || player.getWorld().getGameRules().getBoolean(sscextras.config.SscExtrasGameRules.RESPAWN_RESET_QUAD))
                TrainerState.get(oldPlayer).write(nbt);
            TrainerState.get(player).read(nbt);
            TrainerState.get(player).sync(player, 0);
        });
    }
    public static String group(int location) {
        return AccessoryEquipment.backend() != null ? "" : location == HANDS ? "hand" : location == FEET ? "feet" : "chest";
    }
    public static String slot(int location) {
        return location == NECK ? "necklace" : AccessoryEquipment.backend() != null
                ? location == HANDS ? "hands" : "feet" : location == HANDS ? "glove" : "shoes";
    }
    public static List<ItemStack> stacks(PlayerEntity player, int location) {
        var io = AccessoryEquipment.slots();
        var stacks = io == null ? null : io.getEntitySlot(player, group(location), slot(location));
        return stacks == null ? List.of() : stacks;
    }
    public static ItemStack equipped(PlayerEntity player, int location, boolean visible) {
        var stacks = stacks(player, location);
        for (int i = 0; i < stacks.size(); i++)
            if ((location == NECK ? neckSupport(stacks.get(i)) : stacks.get(i).isOf(MOLD))
                    && (!visible || AccessoryEquipment.backend() == null || AccessoryEquipment.backend().visible(player, slot(location), i))) return stacks.get(i);
        return ItemStack.EMPTY;
    }
    public static int equipment(PlayerEntity player) {
        if (player.getWorld().isClient) return ((TrainerState.Owner)player).sscExtras$trainerEquipment();
        return (equipped(player, HANDS, false).isEmpty() ? 0 : HANDS)
                | (equipped(player, FEET, false).isEmpty() ? 0 : FEET)
                | (equipped(player, NECK, false).isEmpty() ? 0 : NECK);
    }
    public static boolean nativeQuadruped(PlayerEntity player) {
        // SSC's FERAL rigs already own their anatomy and animation. The upright
        // stage-two drake is the explicit exception in the installed dependency.
        var form = FormUtils.getPlayerForm(player);
        return form.getBodyType() == PlayerFormBodyType.FERAL && EarthenDrake.stage(player) != 2
                && form.getFormGroup() != net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms.BAT_FORM
                && form.getFormGroup() != net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms.SPIDER_FORM;
    }
    public static boolean nativeDigitigrade(PlayerEntity player) {
        var form = FormUtils.getPlayerForm(player);
        return nativeQuadruped(player) || EarthenDrake.stage(player) >= 2
                || sscextras.entities.guardian.RuneboundGuardian.stage(player) >= 2
                || form == net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms.BAT_3_SUB_AVALI
                || form == net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms.OCELOT_2
                || form == net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms.SNOW_FOX_2
                || form == net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms.FAMILIAR_FOX_2
                || form == net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms.ANUBIS_WOLF_2;
    }
    public enum Fit { SUITABLE, FRAME, EXOTIC, FERAL, DIGITIGRADE, MORPH_CONFLICT }
    public static Fit fit(PlayerEntity player) {
        var form = FormUtils.getPlayerForm(player);
        if (form.getFormGroup() == net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms.SPIDER_FORM
                || form == net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms.ALLAY_SP) return Fit.EXOTIC;
        if (form == net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms.BAT_2
                || form == net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms.BAT_3
                || form == net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms.BAT_3_SUB_AVALI
                || sscextras.entities.guardian.RuneboundGuardian.stage(player) == 3) return Fit.FRAME;
        if (EarthenDrake.stage(player) == 3) return Fit.FERAL;
        if (EarthenDrake.stage(player) == 2 || sscextras.entities.guardian.RuneboundGuardian.stage(player) == 2) return Fit.DIGITIGRADE;
        if (nativeQuadruped(player) || sscextras.events.drakes.DrakeFeralization.permanent(player)) return Fit.SUITABLE;
        if (PlayerStance.quadrupedal(player)) return Fit.SUITABLE;
        if (nativeDigitigrade(player)) return Fit.DIGITIGRADE;
        if (!PlayerStance.supports(player, PlayerStance.Stance.QUADRUPEDAL)) return Fit.EXOTIC;
        return Fit.SUITABLE;
    }
    public static Fit fit(PlayerEntity player,int location) {
        if (location != NECK && !sscextras.entities.player.bodymorph.BodyMorphs.canFit(player,
                MOLD.targets(location == HANDS ? TrainerMorphs.HANDS : TrainerMorphs.FEET))) return Fit.MORPH_CONFLICT;
        if(location==HANDS&&sscextras.entities.guardian.RuneboundGuardian.stage(player)==1)return Fit.FRAME;
        return fit(player);
    }
    public static float quadProgress(PlayerEntity player) {
        if (nativeQuadruped(player) || sscextras.events.drakes.DrakeFeralization.permanent(player)
                || sscextras.events.drakes.DrakeSoulbinding.bound(player)) return 1;
        return (player.getWorld().isClient ? ((TrainerState.Owner)player).sscExtras$trainerQuad() : TrainerState.get(player).quad()) / (float)MAX_PROGRESS;
    }
    public static void reject(PlayerEntity player, Fit fit) {
        if (player.getWorld().isClient) return;
        var state = TrainerState.get(player);
        if (state.lastHint != Integer.MIN_VALUE && player.age - state.lastHint < 100) return;
        state.lastHint = player.age;
        player.sendMessage(Text.translatable("message.ssc-extras.trainer.reject_" + fit.name().toLowerCase(java.util.Locale.ROOT)), false);
    }
    public static float progress(PlayerEntity player, int location) {
        if (location == HANDS && nativeQuadruped(player) || location == FEET && nativeDigitigrade(player)) return 1;
        if (player.getWorld().isClient) return (location == HANDS ? ((TrainerState.Owner)player).sscExtras$trainerHands()
                : ((TrainerState.Owner)player).sscExtras$trainerFeet()) / 1200f;
        var state = TrainerState.get(player);
        return (location == HANDS ? state.handsTicks() : state.feetTicks()) / (float)MAX_PROGRESS;
    }
    public static boolean complete(PlayerEntity player) { return quadProgress(player) >= 1; }
    public static boolean fullSet(PlayerEntity player) { return equipment(player) == (HANDS | FEET | NECK); }
    /** Individual molds bind only until their own anatomy is complete; a full course binds as a set. */
    public static boolean bound(PlayerEntity player, int location) {
        return bound(player, location, equipment(player), equipped(player, location, false));
    }
    private static boolean bound(PlayerEntity player, int location, int worn, ItemStack stack) {
        if (sscextras.items.collar.CleansedEquipment.isCleansed(stack)) return false;
        if (complete(player)) return false;
        if(player.getWorld().isClient)return EnchantmentHelper.hasBindingCurse(stack);
        if(PlayerStance.quadrupedal(player)&&PlayerStance.snapshot(player).sources().stream().anyMatch(source->!source.equals(STANCE)))return false;
        return worn == (HANDS | FEET | NECK) || location == NECK || progress(player, location) < 1;
    }
    public static boolean mouth(PlayerEntity player) {
        return (equipment(player) & HANDS) != 0 || (player.getWorld().isClient
                ? ((TrainerState.Owner)player).sscExtras$trainerHands() > 0 : TrainerState.get(player).handsTicks() > 0);
    }
    public static boolean reshapes(PlayerEntity player, int location) {
        // Already digitigrade species retain all of their authored limbs, including
        // forepaws. Training still owns posture and mouth handling, never a replacement rig.
        Fit fit = fit(player,location);
        if (nativeDigitigrade(player) || fit == Fit.FRAME || fit == Fit.EXOTIC) return false;
        return progress(player, location) > 0;
    }
    public static boolean neckLocked(PlayerEntity player) {
        // Pitch is also assigned during player construction, before the server game-mode manager exists.
        return (((TrainerState.Owner)player).sscExtras$trainerEquipment() & NECK) != 0 && player.isAlive() && !player.isSpectator();
    }
    public static float pitch(PlayerEntity player) {
        return PlayerStance.quadrupedal(player) || nativeQuadruped(player) || player.isSwimming() || player.isFallFlying() ? 0 : -90;
    }
    public static float clampPitch(PlayerEntity player, float requested) {
        float center = pitch(player);
        return net.minecraft.util.math.MathHelper.clamp(requested, Math.max(-90, center - 45), Math.min(90, center + 45));
    }
    /** Continuous walking starts at ten seconds; the inverse delay governs standing recovery. */
    public static int walkingDelay(PlayerEntity player) { return (int)Math.ceil(200 * (1 - quadProgress(player))); }
    public static int standingDelay(PlayerEntity player) { return (int)Math.ceil(200 * quadProgress(player)); }
    private static boolean gaitApplies(PlayerEntity player) { return sscextras.entities.guardian.RuneboundGuardian.stage(player) != 2; }
    private static boolean stanceApplies(PlayerEntity player) {
        int guardian=sscextras.entities.guardian.RuneboundGuardian.stage(player);
        return guardian!=1&&guardian!=2;
    }
    private static boolean gaitEligible(PlayerEntity player, TrainerState state, int worn) {
        return stanceApplies(player) && ((worn & (HANDS | FEET)) != 0 || state.handsTicks() > 0 || state.feetTicks() > 0 || state.quad() > 0)
                && !player.hasVehicle() && !player.isSwimming() && !player.isFallFlying()
                && !player.isSleeping() && !player.getAbilities().flying;
    }
    public static void refresh(ServerPlayerEntity player) {
        refresh(player, readEquipment(player));
    }
    private static Equipment refresh(ServerPlayerEntity player, Equipment gear) {
        var state = TrainerState.get(player); int worn = gear.mask();
        if (worn != 0 && player.isAlive() && !player.isSpectator()) {
            boolean released = false;
            for(int location:LOCATIONS)if((worn&location)!=0&&fit(player,location)!=Fit.SUITABLE)
                if(release(player,location)>0){reject(player,fit(player,location));released=true;}
            if (released) { gear = readEquipment(player); worn = gear.mask(); }
        }
        state.morph(worn);
        TrainerMorphs.refreshBoots(player);
        boolean require = stanceApplies(player) && player.isAlive() && !player.isSpectator() && (worn == (HANDS | FEET | NECK)
                || state.quad() == MAX_PROGRESS
                || (worn & (HANDS | FEET)) != 0 && player.isSprinting()
                || gaitEligible(player, state, worn) && (state.walkingTicks >= walkingDelay(player)
                        && (state.moving || state.standingTicks <= 2)
                    || state.stance != null && state.stance.active()
                        && (state.moving || state.walkingTicks > 0 && state.standingTicks <= 2
                            || !player.isOnGround() || state.standingTicks < standingDelay(player))));
        var previousStance = PlayerStance.current(player);
        boolean hadRequest = state.stance != null && state.stance.active();
        if (require && !nativeQuadruped(player)) {
            if (state.stance == null || !state.stance.active()) state.stance = PlayerStance.request(player, STANCE, PlayerStance.Stance.QUADRUPEDAL);
        } else if (state.stance != null) { state.stance.close(); state.stance = null; }
        // Roll only on the actual timed posture edge. Repeated accessory/tick
        // refreshes and other sources retaining all fours cannot repeat a hint.
        if (player.isAlive() && !player.isSpectator() && worn != (HANDS | FEET | NECK)
                && player.isOnGround() && !player.isSprinting() && gaitEligible(player, state, worn)) {
            var currentStance = PlayerStance.current(player);
            float quad = quadProgress(player);
            String hint = null;
            if (previousStance == PlayerStance.Stance.UPRIGHT && currentStance == PlayerStance.Stance.QUADRUPEDAL
                    && state.moving && state.walkingTicks >= walkingDelay(player) && quad <= .25f)
                hint = "trembling";
            else if (hadRequest && !require && previousStance == PlayerStance.Stance.QUADRUPEDAL
                    && currentStance == PlayerStance.Stance.UPRIGHT && !state.moving
                    && state.standingTicks >= standingDelay(player) && quad >= .9f && quad < 1)
                hint = "standing_effort";
            if (hint != null && player.getRandom().nextFloat() < .1f)
                Announce.formChange(player, Text.translatable("message.ssc-extras.trainer." + hint));
        }
        var formBeforeSync = FormUtils.getPlayerForm(player);
        state.sync(player, worn);
        // Completion callbacks can transform the wearer and change native accessory slots.
        if (FormUtils.getPlayerForm(player) != formBeforeSync) { gear = readEquipment(player); worn = gear.mask(); }
        if (((worn & HANDS) != 0 || state.handsTicks() > 0) && !player.isSpectator() && !player.getOffHandStack().isEmpty()) {
            var previous = player.getOffHandStack(); player.setStackInHand(Hand.OFF_HAND, ItemStack.EMPTY);
            player.getInventory().offerOrDrop(previous); player.currentScreenHandler.sendContentUpdates();
        }
        for (int location : LOCATIONS) for (var stack : gear.stacks(location)) {
            if (stack.isOf(location == NECK ? COLLAR : MOLD)) binding(stack, bound(player, location, worn, gear.equipped(location)));
        }
        if (neckLocked(player)) player.setPitch(clampPitch(player, player.getPitch()));
        return gear;
    }
    /** Verified removal uses the shared active accessory backend, preserving every item. */
    public static int release(ServerPlayerEntity player) {
        return release(player,HANDS|FEET|NECK);
    }
    public static int release(ServerPlayerEntity player,int locations) {
        var io = AccessoryEquipment.slots(); if (io == null) return 0;
        int removed = 0;
        for (int location : new int[]{HANDS, FEET, NECK}) {
            if((locations&location)==0)continue;
            var stacks = stacks(player, location);
            for (int i = 0; i < stacks.size(); i++) {
                if (!stacks.get(i).isOf(location == NECK ? COLLAR : MOLD)) continue;
                if (AccessoryEquipment.clear(player, io, group(location), slot(location), i, stack -> {
                    binding(stack, false); player.getInventory().offerOrDrop(stack);
                })) removed++;
            }
        }
        return removed;
    }
    public static void tick(ServerPlayerEntity player) {
        var state = TrainerState.get(player);
        if (state.lastTick == player.age) return;
        state.lastTick = player.age;
        var gear = readEquipment(player);
        double distance = state.previousPosition == null ? 0 : player.getPos().subtract(state.previousPosition).horizontalLengthSquared();
        state.previousPosition = player.getPos();
        state.moving = distance > .000001 && distance < 1
                && !player.hasVehicle() && !player.isSwimming() && !player.isFallFlying() && !player.getAbilities().flying;
        if (!player.isAlive() || player.isSpectator() || !gaitEligible(player, state, gear.mask())) {
            state.walkingTicks = state.standingTicks = 0;
        } else if (state.moving) {
            // Movement packets can straddle a server tick while the player keeps
            // walking. Bridge at most two empty samples, using the same idle
            // counter; an actual stop still resets the continuous interval.
            int gap=state.walkingTicks > 0 && state.standingTicks <= 2 ? state.standingTicks : 0;
            state.walkingTicks = player.isOnGround() ? Math.min(200, state.walkingTicks + gap + 1) : 0;
            state.standingTicks = 0;
        } else {
            if (player.isOnGround()) state.standingTicks = Math.min(200, state.standingTicks + 1);
            if (state.standingTicks > 2 || !player.isOnGround()) state.walkingTicks = 0;
        }
        gear = refresh(player, gear);
        if (!player.isAlive() || player.isSpectator()) return;
        // Stage two keeps its native stance. Retain the saved course for other
        // forms without charging upright effort, training or recovering its QUAD.
        if (!gaitApplies(player)) { state.resetActivity(); state.recoveryTicks = 0; return; }
        // Holding an upright body becomes tiring as its gait adapts to all fours.
        // Native exhaustion preserves saturation, hunger rules and creative immunity.
        if (PlayerStance.current(player) == PlayerStance.Stance.UPRIGHT && player.isOnGround()
                && !player.hasVehicle() && !player.isSwimming() && !player.isFallFlying()
                && !player.isSleeping() && !player.getAbilities().flying) {
            float effort = Math.max(0, quadProgress(player) * 2 - 1);
            if (effort > 0) player.addExhaustion(.002f * effort);
        }
        int worn = gear.mask();
        int previousHands = state.handsQuad, previousFeet = state.feetQuad;
        if ((worn & (HANDS | FEET)) != 0 && fit(player) == Fit.SUITABLE) {
            // Mounted transport, swimming, flying and teleports do not train a walking gait.
            int mode = trainingActivity(player);
            var rate = sscextras.entities.player.bodymorph.MorphTraining.rate(trainingRate(player));
            state.activityTicks[mode] += sscextras.entities.player.bodymorph.MorphTraining.clockTicks(player);
            if (state.activityTicks[mode] >= rate.interval()) {
                int steps = state.activityTicks[mode] / rate.interval();
                state.activityTicks[mode] %= rate.interval();
                advance(player, rate.units() * steps, true);
            }
            state.recoveryTicks = 0;
        } else {
            state.resetActivity();
            boolean upright = worn == 0 && PlayerStance.current(player) == PlayerStance.Stance.UPRIGHT
                    && !player.isSneaking() && !player.isSwimming() && !player.isFallFlying()
                    && !player.isSleeping() && !player.hasVehicle() && player.isOnGround();
            if (upright && state.quad() > 0 && state.quad() < MAX_PROGRESS) {
                if (++state.recoveryTicks >= 100) {
                    state.recoveryTicks = 0;
                    int hands = Math.min(state.handsQuad, 48), feet = Math.min(state.feetQuad, 96 - hands);
                    hands = Math.min(state.handsQuad, 96 - feet);
                    state.quad(state.handsQuad - hands, state.feetQuad - feet);
                }
            } else state.recoveryTicks = 0;
        }
        if (state.handsQuad != previousHands || state.feetQuad != previousFeet) refresh(player);
        if (sscextras.entities.player.PlayerMouth.preventsUse(player, player.getActiveItem())) player.clearActiveItem();
    }
    /** One activity policy for the paw molds and the accompanying draconic stretchers. */
    public static int trainingActivity(PlayerEntity player) {
        return !TrainerState.get(player).moving || !player.isOnGround() ? 0 : player.isSprinting() || player.isSneaking() ? 2 : 1;
    }
    public static sscextras.entities.player.bodymorph.MorphRate trainingRate(PlayerEntity player) { return MOLD.rate(player, trainingActivity(player)); }
    private static void advance(ServerPlayerEntity player, int amount, boolean molds) {
        var state = TrainerState.get(player);
        int trained = molds ? equipment(player) : HANDS | FEET;
        applyTraining(player, state.handsQuad + ((trained & HANDS) != 0 ? amount : 0),
                state.feetQuad + ((trained & FEET) != 0 ? amount : 0), equipment(player), molds);
    }
    private static void applyTraining(ServerPlayerEntity player, int hands, int feet, int create, boolean molds) {
        var state = TrainerState.get(player); int previous = state.quad();
        state.quad(hands, feet);
        state.morph(create);
        int current = state.quad();
        if (molds) {
            for (var milestone : MILESTONES) if (milestone.crossed(previous, current) && (state.milestones & milestone.mask()) == 0) {
                state.milestones |= milestone.mask();
                Announce.formChange(player, Text.translatable(milestone.messageKey()));
            }
        }
        if (previous < MAX_PROGRESS && current == MAX_PROGRESS && fullSet(player) && (state.milestones & RELEASED) == 0) {
            // Only the completion crossing releases a course. Voluntary re-equipping
            // must stay equipped, including after ritual or native quadrupedal changes.
            state.milestones |= RELEASED;
            if(release(player)>0) {
                Announce.formChange(player, Text.translatable("message.ssc-extras.trainer.released"));
                player.getWorld().playSound(null,player.getBlockPos(),net.minecraft.sound.SoundEvents.BLOCK_IRON_TRAPDOOR_OPEN,player.getSoundCategory(),.8f,.7f);
            }
        }
    }
    /** Debug adjustment uses the same anatomy, stance, milestones and sync owner. */
    public static void adjustTraining(ServerPlayerEntity player, int amount) {
        var state = TrainerState.get(player); int worn = equipment(player);
        amount = net.minecraft.util.math.MathHelper.clamp(amount, -MAX_PROGRESS, MAX_PROGRESS);
        advance(player, amount, (worn & (HANDS | FEET)) != 0);
        finishEdit(player, state, amount < 0);
    }
    /** Absolute operator edit of gait contributions, optionally creating their linked molded limbs. */
    public static void setProgress(ServerPlayerEntity player, int locations, int units, boolean anatomy) {
        if (locations == 0 || (locations & ~(HANDS | FEET)) != 0) return;
        var state = TrainerState.get(player); int previous = state.quad();
        units = net.minecraft.util.math.MathHelper.clamp(units, 0, MAX_PROGRESS);
        applyTraining(player, (locations & HANDS) != 0 ? units : state.handsQuad,
                (locations & FEET) != 0 ? units : state.feetQuad,
                equipment(player) | (anatomy ? locations : 0), anatomy);
        finishEdit(player, state, state.quad() < previous);
    }
    /** Reconstruct only delivered progress hints when loading saves that predate their bit field. */
    public static int reachedMilestones(int progress) {
        int bits = 0;
        for (var milestone : MILESTONES) if (progress >= milestone.threshold()) bits |= milestone.mask();
        return bits;
    }
    private static void finishEdit(ServerPlayerEntity player, TrainerState state, boolean lowered) {
        if (lowered) {
            int progress = state.quad();
            for (var milestone : MILESTONES) if (progress < milestone.threshold()) state.milestones &= ~milestone.mask();
            if (progress < MAX_PROGRESS) state.milestones &= ~RELEASED;
        }
        state.resetActivity(); state.resetGait(); state.recoveryTicks = 0;
        refresh(player);
    }
    /** Called once after a ritual dose is swallowed; only mold-shaped limbs follow the gain. */
    public static void ritualCatalyst(ServerPlayerEntity player) { advance(player, (MAX_PROGRESS + 8) / 9, false); refresh(player); }
    public static void ritualComplete(ServerPlayerEntity player) { advance(player, MAX_PROGRESS, false); refresh(player); }
    public static void binding(ItemStack stack, boolean bound) {
        sscextras.items.morph.AbstractMoldItem.binding(stack, bound);
    }
    public static void cure(ServerPlayerEntity player) {
        var state = TrainerState.get(player);
        if (state.handsTicks() == 0 && state.feetTicks() == 0 && state.quad() == 0) return;
        state.anatomy(0, 0); state.milestones = 0;
        state.quad(0, 0);
        state.resetActivity(); state.resetGait(); state.recoveryTicks = 0;
        refresh(player);
        Announce.formChange(player, Text.translatable("message.ssc-extras.trainer.cured"));
    }
}
