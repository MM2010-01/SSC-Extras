package sscextras.items.guardian;

import net.minecraft.client.item.TooltipContext;
import net.minecraft.enchantment.EnchantmentHelper;
import sscextras.items.collar.CleansedEquipment;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.entity.EntityType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.BlockPos;
import net.minecraft.text.Text;
import net.minecraft.world.World;
import net.onixary.shapeShifterCurseFabric.items.accessory.AccessoryItem;
import sscextras.items.collar.CollarSlots;
import sscextras.items.collar.Collars;
import sscextras.items.collar.AccessoryEquipment;
import sscextras.items.drakes.DrakeEquipment;
import sscextras.items.drakes.SoulboundEquipment;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.player_form.IForm;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.TransformManager;
import net.onixary.shapeShifterCurseFabric.player_form.utils.InstinctUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.PlayerFormComponent;
import net.onixary.shapeShifterCurseFabric.status_effects.attachment.EffectManager;
import sscextras.entities.player.instinct.CreatureInstinct;
import sscextras.entities.player.instinct.InstinctTarget;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import sscextras.blocks.pedestal.GuardianOffering;
import sscextras.blocks.pedestal.GuardianPedestal;
import sscextras.entities.guardian.GuardianCores;
import sscextras.entities.guardian.RuneboundGuardian;
import sscextras.entities.cart.CartFarming;
import sscextras.events.guardian.GuardianVillages;
import sscextras.events.guardian.GuardianWorldState;
import sscextras.items.farm.FarmEquipment;

public final class GuardianEquipment {
    public static final Piece CUFFS = new Piece(false), COLLAR = new Piece(true);
    public static final int RANGE = 128;
    public static final List<String> LOCATIONS = List.of("wrist", "ankle", "necklace");
    public static final TagKey<EntityType<?>> VILLAGE_FACTION = TagKey.of(RegistryKeys.ENTITY_TYPE, RuneboundGuardian.id("village_faction"));
    private static final TagKey<Item> CUFF_PLANTABLES = TagKey.of(RegistryKeys.ITEM, RuneboundGuardian.id("cuff_plantables"));
    private GuardianEquipment() { }
    public static void register() {
        Registry.register(Registries.ITEM, RuneboundGuardian.id("guardian_cuffs"), CUFFS);
        Registry.register(Registries.ITEM, RuneboundGuardian.id("guardian_collar"), COLLAR);
        AccessoryEquipment.register(CUFFS);
        AccessoryEquipment.register(COLLAR);
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, entity) -> {
            if (!state.isOf(GuardianPedestal.BLOCK) || !(player instanceof ServerPlayerEntity wearer)) return true;
            var village = cuffBinding(wearer);
            return village == null || !village.world.equals(world.getRegistryKey())
                    || !village.pedestal.equals(GuardianPedestal.corner(pos, state));
        });
    }
    public static ItemStack equipped(PlayerEntity player, String location) {
        var io = DrakeEquipment.slots();
        if (io == null) return ItemStack.EMPTY;
        String group = group(location), name = slot(location);
        var stacks = io.getEntitySlot(player, group, name);
        if (stacks != null) for (var stack : stacks)
            if (stack.isOf(location.equals("necklace") ? COLLAR : CUFFS)) return stack;
        return ItemStack.EMPTY;
    }
    public static String group(String location) {
        return AccessoryEquipment.backend() != null ? "" : location.equals("wrist") ? "hand" : location.equals("ankle") ? "feet" : "chest";
    }
    public static String slot(String location) {
        return AccessoryEquipment.backend() == null ? location : location.equals("wrist") ? "bracelet" : location.equals("ankle") ? "anklet" : "necklace";
    }
    public static boolean complete(PlayerEntity player) {
        return !equipped(player, "wrist").isEmpty() && !equipped(player, "ankle").isEmpty() && !equipped(player, "necklace").isEmpty();
    }
    public static boolean protectsFromCursedMoon(PlayerEntity player) {
        return player instanceof ServerPlayerEntity serverPlayer
                && CreatureInstinct.progressionForm(player).getFormGroup() == RuneboundGuardian.GROUP
                && complete(player) && GuardianVillages.boundToVillage(serverPlayer);
    }
    public static int visuals(PlayerEntity player) {
        return (equipped(player,"wrist").isEmpty()?0:1) | (equipped(player,"ankle").isEmpty()?0:2) | (equipped(player,"necklace").isEmpty()?0:4);
    }
    public static boolean eligible(PlayerEntity player) {
        return player.isAlive() && !player.isSpectator() && FormUtils.getPlayerForm(player) == RegPlayerForms.ORIGINAL_SHIFTER
                && !sscextras.entities.player.SscTransforms.transforming(player) && visuals(player) == 0;
    }
    public static boolean hasSlots(PlayerEntity player) {
        for (var location : LOCATIONS) if (!hasSlot(player, location)) return false;
        return true;
    }
    public static boolean hasSlot(PlayerEntity player, String location) {
        var io = DrakeEquipment.slots();
        if (io == null) return false;
        var stacks = io.getEntitySlot(player, group(location), slot(location));
        return stacks != null && !stacks.isEmpty();
    }
    public static boolean fit(ServerPlayerEntity player, BlockPos pedestal) {
        return fit(player, pedestal, false);
    }
    /** Capture admits other living forms too; fitting and native Morphscale exceptions stay shared. */
    public static boolean fitCaptured(ServerPlayerEntity player, BlockPos pedestal) {
        return fit(player, pedestal, true);
    }
    private static boolean fit(ServerPlayerEntity player, BlockPos pedestal, boolean captured) {
        if (!(player.getWorld().getBlockEntity(pedestal) instanceof GuardianOffering offering) || offering.hasResident()) return false;
        if (!(captured ? player.isAlive() && !player.isCreative() && !player.isSpectator() : offering.accepts(player))
                || !(captured ? hasSlots(player) : offering.hasFittingSlots(player)) || !GuardianPedestal.intact(player.getWorld(), pedestal)) return false;
        boolean deposited = !captured && offering.playerStocked();
        boolean claimed = GuardianPedestal.claimedByOther(player.getServerWorld(), pedestal, captured ? player : null);
        if (claimed && !deposited) return false;
        var assignments = sscextras.events.drakes.DrakeOutpostOwnership.get(player.getServer()).assignments();
        var reserved = assignments.owner(GuardianPedestal.reservation(player.getServerWorld(), pedestal));
        if (reserved != null && (!captured || reserved != assignments.owner(player.getUuid()))) return false;
        boolean full = !deposited || offering.fullSet();
        if (full && !clearForSet(player)) return false;
        for (int i = 0; i < LOCATIONS.size(); i++) {
            var supplied = offering.placedPiece(i);
            if (supplied.isEmpty() && !full) continue;
            String location = LOCATIONS.get(deposited ? offering.fittingSlot(i, player) : i);
            var stack = supplied.isEmpty() ? (i == 2 ? COLLAR : CUFFS).getDefaultStack() : supplied.copy();
            if (full) SoulboundEquipment.enchant(stack);
            if (AccessoryEquipment.forceEquip(player, group(location), slot(location), stack,
                    worn -> false, displaced -> player.dropItem(displaced, true, false)) == null) return false;
            if (!supplied.isEmpty()) offering.takePlacedPiece(i);
        }
        if (!deposited || (!claimed && complete(player) && sscextras.items.farm.FarmEquipment.collar(player) == null
                && GuardianVillages.claim(player) == null))
            bindFittedSet(player, pedestal);
        if (!deposited) applyCurse(player);
        player.currentScreenHandler.sendContentUpdates();
        return true;
    }
    /** Remove only matching worn stacks, transferring each verified removal exactly once. */
    public static boolean remove(ServerPlayerEntity player, Predicate<ItemStack> matches, Consumer<ItemStack> displaced) {
        var io = AccessoryEquipment.slots();
        if (io == null) return false;
        for (var location : LOCATIONS) {
            var group = group(location);
            var slot = slot(location);
            var stacks = io.getEntitySlot(player, group, slot);
            if (stacks == null) continue;
            for (int i = 0; i < stacks.size(); i++) {
                if (matches.test(stacks.get(i)) && !AccessoryEquipment.clear(player, io, group, slot, i, displaced)) return false;
            }
        }
        return true;
    }
    private static boolean clearForSet(ServerPlayerEntity player) {
        // Clear all competing slots before onEquip can start any curse or transformation.
        if (!remove(player, stack -> true, stack -> player.dropItem(stack, true, false))) return false;
        for (var slot : EquipmentSlot.values()) if (slot.getType() == EquipmentSlot.Type.ARMOR) {
            var stack = player.getEquippedStack(slot);
            if (net.onixary.shapeShifterCurseFabric.additional_power.IsMorphScaleItemCondition.MSI_condition(null, stack)) continue;
            player.equipStack(slot, ItemStack.EMPTY);
            if (!stack.isEmpty()) player.dropItem(stack, true, false);
        }
        return true;
    }
    private static void bindFittedSet(ServerPlayerEntity player, BlockPos pedestal) {
        var data = GuardianWorldState.get(player.getServer());
        var village = GuardianVillages.claim(player);
        if (village == null || !village.world.equals(player.getWorld().getRegistryKey()) || !village.pedestal.equals(pedestal)) {
            village = new GuardianWorldState.Village();
            village.world = player.getWorld().getRegistryKey(); village.pedestal = pedestal.toImmutable();
            data.villages.put(player.getUuid(), village);
            player.getServerWorld().updateSleepingPlayers();
        }
        data.markDirty();
        player.sendMessage(Text.translatable("message.ssc-extras.guardian.set_bound"), false);
    }
    /** Portable body accessory records use the active backend's actual slot names. */
    public static net.minecraft.nbt.NbtList bodySet() {
        var result = new net.minecraft.nbt.NbtList();
        for (var location : LOCATIONS) {
            result.add(bodyAccessory(location, (location.equals("necklace") ? COLLAR : CUFFS).getDefaultStack()));
        }
        return result;
    }
    public static net.minecraft.nbt.NbtCompound bodyAccessory(String location, ItemStack stack) {
        return bodyAccessory(group(location), slot(location), 0, stack);
    }
    public static net.minecraft.nbt.NbtCompound bodyAccessory(String group, String slot, int index, ItemStack stack) {
        var entry = new net.minecraft.nbt.NbtCompound();
        entry.putString("Group", group); entry.putString("Slot", slot); entry.putInt("Index", index);
        entry.put("Stack", stack.writeNbt(new net.minecraft.nbt.NbtCompound()));
        return entry;
    }
    public static int bodyVisuals(net.minecraft.nbt.NbtList accessories) {
        int result = 0;
        for (int i = 0; i < accessories.size(); i++) {
            var entry = accessories.getCompound(i);
            var stack = ItemStack.fromNbt(entry.getCompound("Stack"));
            String slot = entry.getString("Slot");
            if (stack.isOf(COLLAR)) result |= 4;
            else if (stack.isOf(CUFFS)) result |= slot.equals("ankle") || slot.equals("anklet") ? 2 : 1;
        }
        return result;
    }
    private static void applyCurse(PlayerEntity player) {
        if (!player.isAlive() || player.isSpectator() || sscextras.entities.player.SscTransforms.transforming(player)
                || FormUtils.getPlayerForm(player) != RegPlayerForms.ORIGINAL_SHIFTER) return;
        var target = CreatureInstinct.getTarget(player);
        if (target != null && target.getFormGroup() == RuneboundGuardian.GROUP && EffectManager.hasTransformativeEffect(player)) return;
        var instinct = PlayerFormComponent.COMPONENT.get(player);
        if (target != null && target.getFormGroup() != RuneboundGuardian.GROUP) instinct.instinctValue = 0;
        ((InstinctTarget)instinct).sscExtras$setTarget(RuneboundGuardian.FORMS[0].getFormID());
        EffectManager.overrideEffect(player, RuneboundGuardian.CURSE);
        PlayerFormComponent.COMPONENT.sync(player);
    }
    public static float instinctRate(PlayerEntity player) {
        if (!player.isAlive() || player.isCreative() || player.isSpectator() || InstinctUtils.playerInstinctLock.getOrDefault(player.getUuid(), false)
                || sscextras.entities.player.SscTransforms.transforming(player)) return 0;
        int stage = RuneboundGuardian.stage(player);
        if (stage < 0 && (FormUtils.getPlayerForm(player) != RegPlayerForms.ORIGINAL_SHIFTER
                || CreatureInstinct.getTarget(player) != RuneboundGuardian.FORMS[0]) || stage == 3) return 0;
        return Integer.bitCount(visuals(player)) * .05f;
    }
    public static boolean protects(PlayerEntity player, Entity target) {
        if (target instanceof sscextras.entities.cart.CartEntity) return sscextras.items.farm.FarmEquipment.collar(player) != null;
        return !equipped(player, "necklace").isEmpty() && (target.getType().isIn(VILLAGE_FACTION)
                || target instanceof PlayerEntity other && RuneboundGuardian.stage(other) >= 0);
    }
    private static boolean affectedByCuffs(PlayerEntity player) {
        return !player.isCreative() && !player.isSpectator() && player.isAlive();
    }
    public static boolean confined(PlayerEntity player) {
        return affectedByCuffs(player) && (!equipped(player, "wrist").isEmpty() || !equipped(player, "ankle").isEmpty());
    }
    /** The same personal claim as the movement boundary, including a single remaining pair. */
    public static GuardianWorldState.Village cuffBinding(ServerPlayerEntity player) {
        return confined(player) && FarmEquipment.cuffs(player) == null ? GuardianVillages.claim(player) : null;
    }
    public static boolean plantable(ItemStack stack) {
        return CartFarming.seed(stack) || stack.isIn(CUFF_PLANTABLES);
    }
    public static boolean blocksPlacement(PlayerEntity player, ItemStack stack) {
        return affectedByCuffs(player) && !plantable(stack) && sscextras.items.farm.FarmEquipment.cuffs(player) != null;
    }
    /** These items place their contents without going through BlockItem.place. */
    public static boolean blocksDeployment(PlayerEntity player, ItemStack stack) {
        Item item = stack.getItem();
        return (item instanceof BoatItem || item instanceof MinecartItem || item instanceof DecorationItem
                || item instanceof ArmorStandItem || item instanceof EndCrystalItem || item instanceof SpawnEggItem
                || item instanceof FluidModificationItem && item != Items.BUCKET
                || item instanceof sscextras.items.cart.CartItem
                || item instanceof sscextras.items.statue.StatueCrateItem && sscextras.items.statue.StatueCrates.id(stack) != null)
                && blocksPlacement(player, stack);
    }
    public static boolean outside(ServerPlayerEntity player, net.minecraft.registry.RegistryKey<World> world, Vec3d pos) {
        if (!confined(player)) return false;
        var farm = sscextras.items.farm.FarmEquipment.cuffs(player);
        if (farm != null) return sscextras.items.farm.FarmEquipment.outside(player, farm, world, pos);
        var village = GuardianVillages.claim(player);
        return village != null && (!village.world.equals(world) || pos.squaredDistanceTo(GuardianPedestal.position(village.pedestal)) > RANGE * RANGE);
    }
    public static boolean blocksMovement(ServerPlayerEntity player, net.minecraft.registry.RegistryKey<World> world, Vec3d pos) {
        if (!outside(player, world, pos)) return false;
        if (sscextras.items.farm.FarmEquipment.cuffs(player) != null) sscextras.items.farm.FarmEquipment.boundaryHint(player);
        return true;
    }
    public static void tick(ServerPlayerEntity player) {
        if (!confined(player)) { RuneboundGuardian.state(player).cuffPosition = null; return; }
        var farm = sscextras.items.farm.FarmEquipment.cuffs(player);
        if (farm != null) { sscextras.items.farm.FarmEquipment.confine(player, farm); return; }
        var village = GuardianVillages.claim(player);
        if (village == null) return;
        var state = RuneboundGuardian.state(player);
        if (!outside(player, player.getWorld().getRegistryKey(), player.getPos())) { state.cuffPosition = player.getPos(); return; }
        var world = player.getServer().getWorld(village.world);
        if (world == null) return;
        var destination = state.cuffPosition;
        if (destination == null || destination.squaredDistanceTo(GuardianPedestal.position(village.pedestal)) > RANGE * RANGE)
            destination = GuardianPedestal.position(village.pedestal);
        world.getChunk(BlockPos.ofFloored(destination));
        player.stopRiding(); player.setVelocity(Vec3d.ZERO); player.fallDistance = 0;
        player.teleport(world, destination.x, destination.y, destination.z, player.getYaw(), player.getPitch());
        player.sendMessage(Text.translatable("message.ssc-extras.guardian.cuffs_boundary", RANGE), true);
    }
    public static void rememberDeath(ServerPlayerEntity player) {
        GuardianVillages.stopRepair(player);
        var state = RuneboundGuardian.state(player);
        boolean set = complete(player) && sscextras.items.farm.FarmEquipment.collar(player) == null;
        int stage = RuneboundGuardian.stage(player);
        if (stage == 2 && GuardianVillages.boundToVillage(player)) state.soulboundStage = 2;
        else state.soulboundStage = set || stage >= 0 ? -1 : -2;
        if (set) enchantSet(player);
    }
    private static IForm respawnForm(ServerPlayerEntity oldPlayer) {
        var state = RuneboundGuardian.state(oldPlayer);
        // 1.38.14 also recorded stage 2 for a destroyed permanent core.
        if (state.coreDeath || RuneboundGuardian.stage(oldPlayer) == 3) return RegPlayerForms.ORIGINAL_SHIFTER;
        if (state.soulboundStage == 2 && GuardianVillages.claim(oldPlayer) != null) return RuneboundGuardian.FORMS[2];
        if (state.soulboundStage == -1 && RuneboundGuardian.stage(oldPlayer) == 2 && GuardianVillages.boundToVillage(oldPlayer))
            return RuneboundGuardian.FORMS[2];
        return RegPlayerForms.ORIGINAL_SHIFTER;
    }
    public static void respawn(ServerPlayerEntity oldPlayer, ServerPlayerEntity player, boolean alive) {
        var oldState = RuneboundGuardian.state(oldPlayer);
        if (alive || oldState.soulboundStage < -1 && !oldState.coreDeath) return;
        var form = respawnForm(oldPlayer);
        if (oldState.coreDeath) {
            // Reassert after all native/CCA copy callbacks, before restoring powers on the new entity.
            resetDestroyedCoreForm(player);
            sscextras.entities.player.SscTransforms.cancel(player);
            GuardianCores.revert(player);
            var data = GuardianWorldState.get(player.getServer());
            data.villages.remove(player.getUuid());
            data.markDirty();
        }
        FormUtils._loadForm(player, form, true);
        FormUtils.updateFormHistory(player, form);
        if (form == RuneboundGuardian.FORMS[2]) {
            var binding = GuardianVillages.claim(player);
            binding.lastServiceTick = Long.MIN_VALUE;
            binding.eligible = false;
            binding.awaitingServiceEquipment = !complete(player);
            GuardianWorldState.get(player.getServer()).markDirty();
        }
        RuneboundGuardian.state(player).coreDeath = false;
        RuneboundGuardian.state(player).soulboundStage = -2;
        if (form == RegPlayerForms.ORIGINAL_SHIFTER && (RuneboundGuardian.stage(oldPlayer) >= 0 || oldState.soulboundStage >= -1
                || complete(player) && sscextras.items.farm.FarmEquipment.collar(player) == null)) applyCurse(player);
        // Core death is shared; Guardian curse/service policy remains specific to that form/equipment.
        RuneboundGuardian.state(player).sync();
    }

    /** State-only reset for a confirmed core death; preserves unrelated native progression/perks. */
    public static void resetDestroyedCoreForm(ServerPlayerEntity player) {
        if (RuneboundGuardian.state(player).carved != null) {
            RuneboundGuardian.state(player).carved = null;
            sscextras.entities.guardian.CarvedBody.applySpeciesHealth(player, null);
            player.calculateDimensions();
        }
        sscextras.items.potions.SizePotion.reset(player);
        var component = PlayerFormComponent.COMPONENT.get(player);
        component.setForm(RegPlayerForms.ORIGINAL_SHIFTER);
        component.fallbackFormID = RegPlayerForms.ORIGINAL_SHIFTER.getFormID();
        component.formHistory.clear();
        component.formHistory.add(RegPlayerForms.ORIGINAL_SHIFTER);
        sscextras.entities.player.SscTransforms.clearMoonInfluence(component);
        sscextras.entities.player.SscTransforms.reset(player);
    }
    private static void enchantSet(PlayerEntity player) {
        for (var location : LOCATIONS) {
            var stack = equipped(player, location);
            CleansedEquipment.binding(stack, true);
            SoulboundEquipment.enchant(stack);
        }
    }
    public static final class Piece extends AccessoryItem {
        private final boolean collar;
        Piece(boolean collar) { super(new Settings().maxCount(1)); this.collar = collar; }
        @Override public ActionResult useOnBlock(ItemUsageContext context) {
            var player = context.getPlayer();
            var world = context.getWorld();
            var pos = context.getBlockPos();
            var state = world.getBlockState(pos);
            if (player != null && player.isSneaking() && state.isOf(GuardianPedestal.BLOCK)
                    && world.getBlockEntity(GuardianPedestal.corner(pos, state)) instanceof GuardianOffering offering)
                return offering.placePiece(player, context.getStack());
            return super.useOnBlock(context);
        }
        @Override public ItemStack getDefaultStack() {
            var stack = super.getDefaultStack(); CleansedEquipment.binding(stack, true); return stack;
        }
        @Override public boolean canEquip(ItemStack stack, LivingEntity entity, SlotData slot) {
            if (!(entity instanceof PlayerEntity) || !CollarSlots.isActive(slot)) return false;
            var name = slot.slot().getPath();
            if (sscextras.items.collar.AccessoryEquipment.isFlatSlot(slot))
                return collar ? name.equals("necklace") : name.equals("bracelet") || name.equals("wrist") || name.equals("anklet");
            return collar ? name.equals("chest/necklace") : name.equals("hand/wrist") || name.equals("feet/ankle");
        }
        @Override public boolean canUnequip(ItemStack stack, LivingEntity entity, SlotData slot) {
            return entity instanceof PlayerEntity player && player.isCreative() || !EnchantmentHelper.hasBindingCurse(stack);
        }
        @Override public void onEquip(ItemStack stack, LivingEntity entity, SlotData slot) { accessoryTick(stack, entity, slot); }
        @Override public void accessoryTick(ItemStack stack, LivingEntity entity, SlotData slot) {
            if (entity.getWorld().isClient || !(entity instanceof PlayerEntity player) || !CollarSlots.isActive(slot)) return;
            CleansedEquipment.binding(stack, true);
            if (sscextras.items.farm.FarmEquipment.binding(stack) != null) return;
            stack.getOrCreateNbt().putString(Collars.INFUSION, Registries.STATUS_EFFECT.getId(RuneboundGuardian.CURSE).toString());
            if (FormUtils.getPlayerForm(player) == RegPlayerForms.ORIGINAL_SHIFTER) applyCurse(player);
            else Collars.applyCurse(player, stack);
            if (complete(player) && sscextras.items.farm.FarmEquipment.collar(player) == null) enchantSet(player);
        }
        @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
            if (sscextras.items.farm.FarmEquipment.binding(stack) != null) {
                lines.add(Text.translatable("tooltip.ssc-extras.farm_" + (collar ? "collar" : "cuffs")));
                return;
            }
            lines.add(Text.translatable("tooltip.ssc-extras.guardian_equipment"));
            if (CleansedEquipment.isCleansed(stack))
                lines.add(Text.translatable("tooltip.ssc-extras.cleansed").formatted(net.minecraft.util.Formatting.AQUA));
            lines.add(Text.translatable(collar ? "tooltip.ssc-extras.guardian_collar" : "tooltip.ssc-extras.guardian_cuffs", RANGE));
        }
    }
}
