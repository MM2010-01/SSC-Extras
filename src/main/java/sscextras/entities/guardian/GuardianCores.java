package sscextras.entities.guardian;

import sscextras.items.collar.AccessoryEquipment;
import sscextras.entities.golem.GolemDesignations;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import dev.emi.trinkets.api.TrinketsApi;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.*;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.network.packet.s2c.play.UpdateSelectedSlotS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.onixary.shapeShifterCurseFabric.player_form.IForm;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.TransformManager;
import sscextras.entities.drakes.EarthenDrake;
import sscextras.items.drakes.DrakeEquipment;
import sscextras.entities.golem.AbstractGolemForm;
import sscextras.entities.golem.Golem;
import sscextras.entities.golem.DrakeGolem;
import sscextras.entities.golem.DrakeGolemBody;
import sscextras.entities.petrification.Petrification;
import sscextras.entities.player.Announce;
import sscextras.entities.player.ItemBoundCamera;
import sscextras.entities.player.bodymorph.BodyMorphState;
import sscextras.entities.player.bodymorph.MoldedDrake;
import sscextras.entities.player.training.TrainerState;
import sscextras.items.trainer.QuadrupedalTrainer;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import sscextras.items.golem.GolemChiselItem;
import sscextras.items.golem.GolemCoreItem;
import sscextras.items.golem.SoulSiphonerItem;
import sscextras.items.golem.CoreSwitcherItem;
import sscextras.items.golem.HeldEntityTool;
import sscextras.items.inventory.NestedItemStacks;
import sscextras.entities.golem.CapturedMobMind;
import sscextras.events.guardian.GuardianRecovery;
import sscextras.events.guardian.GuardianRitual;
import sscextras.events.guardian.GuardianVillages;
import sscextras.events.guardian.GuardianWorldState;

public final class GuardianCores {
    public static final net.minecraft.util.Identifier GIVE_UP = RuneboundGuardian.id("guardian_give_up");
    public static final Item INACTIVE_CORE = new Item(new Item.Settings().maxCount(16));
    public static final GolemCoreItem CORE = new GolemCoreItem();
    public static final GolemChiselItem CHISEL = new GolemChiselItem();
    public static final SoulSiphonerItem SIPHONER = new SoulSiphonerItem();
    public static final CoreSwitcherItem SWITCHER = new CoreSwitcherItem();
    public static final EntityType<HollowPlayerEntity> HOLLOW_PLAYER = FabricEntityTypeBuilder.create(SpawnGroup.MISC, HollowPlayerEntity::new)
            .dimensions(EntityDimensions.fixed(.6f, 1.8f)).trackRangeBlocks(96).trackedUpdateRate(2).build();
    public static final EntityType<GuardianShellEntity> SHELL = FabricEntityTypeBuilder.create(SpawnGroup.MISC, GuardianShellEntity::new)
            .dimensions(EntityDimensions.fixed(1.1f, 2.7f)).trackRangeBlocks(96).trackedUpdateRate(2).build();
    public static final EntityType<GuardianAnchorEntity> ANCHOR = FabricEntityTypeBuilder.create(SpawnGroup.MISC, GuardianAnchorEntity::new)
            .dimensions(EntityDimensions.fixed(.05f, .05f)).trackRangeBlocks(96).trackedUpdateRate(1).build();
    private static final Set<UUID> TRANSFERRING = new HashSet<>();
    private static final UUID SLOT_VISIBILITY = UUID.fromString("eadf266f-0e09-4370-951b-6ab1ebc42ad1");
    private static final boolean NATIVE_TRINKETS = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("trinkets")
            && !net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("tclayer");
    private GuardianCores() { }

    public static void register() {
        CreativeCoreRemoval.register();
        ServerPlayNetworking.registerGlobalReceiver(GIVE_UP, (server, player, handler, buffer, sender) ->
                server.execute(() -> GuardianRecovery.giveUp(player)));
        Registry.register(Registries.ITEM, RuneboundGuardian.id("inactive_golem_core"), INACTIVE_CORE);
        Registry.register(Registries.ITEM, RuneboundGuardian.id("golem_core"), CORE);
        Registry.register(Registries.ITEM, RuneboundGuardian.id("golem_chisel"), CHISEL);
        Registry.register(Registries.ITEM, RuneboundGuardian.id("soul_siphoner"), SIPHONER);
        Registry.register(Registries.ITEM, RuneboundGuardian.id("core_switcher"), SWITCHER);
        net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(entries -> {
            entries.add(CHISEL); entries.add(SIPHONER); entries.add(SWITCHER);
        });
        Registry.register(Registries.ENTITY_TYPE, RuneboundGuardian.id("hollow_player"), HOLLOW_PLAYER);
        FabricDefaultAttributeRegistry.register(HOLLOW_PLAYER, net.minecraft.entity.mob.MobEntity.createMobAttributes());
        Registry.register(Registries.ENTITY_TYPE, RuneboundGuardian.id("guardian_shell"), SHELL);
        Registry.register(Registries.ENTITY_TYPE, RuneboundGuardian.id("guardian_anchor"), ANCHOR);
        FabricDefaultAttributeRegistry.register(SHELL, GuardianShellEntity.attributes());
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof sscextras.entities.golem.AbstractGolemEntity golem) golem.residentLoaded();
            // A Creative drop and the cursor reply can both arrive before the first item tick.
            if (entity instanceof ItemEntity item && item.getStack().hasNbt()) observe(item);
        });
        AccessoryEquipment.register(CORE);
        var siphonPhase = RuneboundGuardian.id("soul_siphoner_use");
        UseEntityCallback.EVENT.addPhaseOrdering(siphonPhase, Petrification.id("petrification_interaction"));
        UseEntityCallback.EVENT.addPhaseOrdering(siphonPhase, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
        UseEntityCallback.EVENT.register(siphonPhase, (actor, world, hand, target, hit) -> {
            var toolHand = hand == Hand.MAIN_HAND && actor.getMainHandStack().isEmpty() ? Hand.OFF_HAND : hand;
            var item = actor.getStackInHand(toolHand).getItem();
            if (!(item instanceof HeldEntityTool tool)) return ActionResult.PASS;
            return tool.use(actor, target, toolHand);
        });
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (!(entity instanceof ServerPlayerEntity player)) return true;
            var state = RuneboundGuardian.state(player);
            if (!Golem.hasCoreSocket(player) && !state.siphoned) return true;
            var record = record(player);
            if (record != null && record.destroyed) { invalidate(player); return true; }
            if (state.detached) {
                player.setHealth(player.getMaxHealth());
                if (source.isOf(net.minecraft.entity.damage.DamageTypes.GENERIC_KILL))
                    CreativeCoreRemoval.checkFormerCarrier(player, record);
                return false;
            }
            if (record == null) initialize(player);
            breakBody(player); return false;
        });
        var corePhase = RuneboundGuardian.id("golem_core_exchange");
        UseEntityCallback.EVENT.addPhaseOrdering(Petrification.id("petrification_interaction"), corePhase);
        UseEntityCallback.EVENT.addPhaseOrdering(corePhase, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
        UseEntityCallback.EVENT.register(corePhase, (actor, world, hand, target, hit) -> {
            if (!(target instanceof PlayerEntity guardian) || actor.isSpectator() || hand != Hand.MAIN_HAND) return ActionResult.PASS;
            var held = actor.getStackInHand(hand);
            if (!held.isOf(CORE) || GuardianCombat.locked(guardian)) return ActionResult.PASS;
            var golem = Golem.of(guardian);
            if (golem == null || !golem.hasCoreSocket()) return ActionResult.PASS;
            if (!CapturedMobMind.stored(held) && !(world.isClient ? id(held) != null : valid(actor.getServer(), held))) return ActionResult.PASS;
            if (world.isClient) return ActionResult.SUCCESS;
            return golem.insertCore(held) ? ActionResult.SUCCESS : ActionResult.FAIL;
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            removeAnchor(handler.player); GuardianRecovery.suspend(handler.player);
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> updateSlot(handler.player));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> updateSlot(newPlayer));
    }

    public static void updateSlot(PlayerEntity player) {
        setSlotEnabled(player, Golem.hasCoreSocket(player));
    }

    public static void beforeSpawn(ServerPlayerEntity player) {
        updateSlot(player);
        var body = CarvedBody.of(player);
        if (body != null) {
            CarvedBody.applySpeciesHealth(player, body);
            player.calculateDimensions();
        }
        if (AccessoryEquipment.backend() == null && NATIVE_TRINKETS
                && player.playerScreenHandler instanceof dev.emi.trinkets.TrinketPlayerScreenHandler handler)
            handler.trinkets$updateTrinketSlots(false);
    }

    public static void setSlotEnabled(PlayerEntity player, boolean enabled) {
        if (player.getWorld().isClient) return;
        // Keep the registered capacity so existing saved cores survive inventory loading.
        double amount = enabled ? 0 : -1;
        if (AccessoryEquipment.backend() != null) {
            AccessoryEquipment.backend().setSlotModifier(player, "core", SLOT_VISIBILITY, amount);
            return;
        }
        TrinketsApi.getTrinketComponent(player).ifPresent(component -> {
            var chest = component.getInventory().get("chest");
            var inventory = chest == null ? null : chest.get("core");
            if (inventory == null) return;
            var old = inventory.getModifiers().get(SLOT_VISIBILITY);
            if (old != null && old.getValue() == amount || old == null && amount == 0) return;
            inventory.removeModifier(SLOT_VISIBILITY);
            if (amount != 0) inventory.addPersistentModifier(new EntityAttributeModifier(SLOT_VISIBILITY,
                    "Guardian core slot", amount, EntityAttributeModifier.Operation.ADDITION));
            inventory.update();
            // TCLayer's modifiers already notify Accessories, which owns its packets and screens.
            if (!NATIVE_TRINKETS) return;
            if (player instanceof ServerPlayerEntity serverPlayer && serverPlayer.networkHandler != null) {
                var buffer = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
                var updates = new NbtCompound(); updates.put("chest/core", inventory.getSyncTag());
                buffer.writeInt(player.getId()); buffer.writeNbt(updates); buffer.writeNbt(new NbtCompound());
                ServerPlayNetworking.send(serverPlayer, dev.emi.trinkets.TrinketsNetwork.SYNC_INVENTORY, buffer);
            }
            if (player.playerScreenHandler instanceof dev.emi.trinkets.TrinketPlayerScreenHandler handler)
                handler.trinkets$updateTrinketSlots(false);
        });
    }

    public static UUID id(ItemStack stack) {
        return stack.isOf(CORE) && stack.hasNbt() && stack.getNbt().containsUuid("GuardianCore") ? stack.getNbt().getUuid("GuardianCore") : null;
    }
    public static GuardianWorldState.Core record(PlayerEntity player) {
        var id = RuneboundGuardian.state(player).coreId;
        return id == null || player.getServer() == null ? null : GuardianWorldState.get(player.getServer()).cores.get(id);
    }
    /** A successful personal rest sets the soul's delivery address. The native respawn belongs to the player. */
    public static void rememberDrakePedestal(ServerPlayerEntity player, BlockPos corner) {
        if (!DrakeGolem.is(player) || RuneboundGuardian.state(player).detached) return;
        var world = player.getWorld().getRegistryKey();
        var stall = sscextras.structures.farm.FarmStalls.claim(player);
        if (stall != null && stall.world().equals(world) && stall.farm().contains(corner)
                || sscextras.structures.farm.FarmSite.containing(player.getServerWorld(), corner) != null) return;
        var core = record(player);
        if (core == null) {
            initialize(player);
            core = record(player);
        }
        var pedestal = net.minecraft.util.math.GlobalPos.create(world, corner.toImmutable());
        if (!core.destroyed && !pedestal.equals(core.drakePedestal)) {
            core.drakePedestal = pedestal;
            GuardianWorldState.get(player.getServer()).markDirty();
        }
    }
    /** Link paid freedom to the same identity that retains the worker's designation. */
    public static void setFarmRelease(ServerPlayerEntity player, boolean released) {
        var core = released ? create(player) : record(player);
        if (core != null && core.releasedFromFarm != released) {
            core.releasedFromFarm = released;
            GuardianWorldState.get(player.getServer()).markDirty();
        }
    }
    public static boolean valid(MinecraftServer server, ItemStack stack) {
        var id = id(stack); if (id == null || server == null) return false;
        var record = GuardianWorldState.get(server).cores.get(id);
        return record != null && !record.destroyed && !record.location.equals("carved_resident");
    }
    public static ServerPlayerEntity owner(MinecraftServer server, ItemStack stack) {
        if (!valid(server, stack)) return null;
        return server.getPlayerManager().getPlayer(GuardianWorldState.get(server).cores.get(id(stack)).owner);
    }
    public static ItemStack stack(GuardianWorldState.Core record) {
        var stack = new ItemStack(CORE); var nbt = stack.getOrCreateNbt();
        nbt.putUuid("GuardianCore", record.id); nbt.putUuid("SoulOwner", record.owner); nbt.putString("GuardianName", record.name); return stack;
    }
    private static List<ItemStack> coreSlot(PlayerEntity player) {
        var io = DrakeEquipment.slots(); if (io == null) return List.of();
        var stacks = io.getEntitySlot(player, AccessoryEquipment.backend() == null ? "chest" : "", "core");
        return stacks == null ? List.of() : stacks;
    }
    public static ItemStack equipped(PlayerEntity player) {
        var stacks = coreSlot(player);
        return stacks.isEmpty() ? ItemStack.EMPTY : stacks.get(0);
    }
    private static boolean equip(PlayerEntity player, ItemStack stack) {
        var io = DrakeEquipment.slots(); if (io == null) return false;
        String group = AccessoryEquipment.backend() == null ? "chest" : "";
        var slots = io.getEntitySlot(player, group, "core");
        if (slots == null || slots.isEmpty()) return false;
        io.setEntitySlot(player, group, "core", 0, stack);
        // A same-tick stack write can consume Accessories' pending resize notification.
        if (AccessoryEquipment.backend() == null && !NATIVE_TRINKETS)
            TrinketsApi.getTrinketComponent(player).ifPresent(component ->
                    component.getInventory().get("chest").get("core").markUpdate());
        player.currentScreenHandler.sendContentUpdates(); return true;
    }
    public static GuardianWorldState.Core create(ServerPlayerEntity player) {
        return create(player, sscextras.entities.golem.DrakeGolem.is(player) ? "Drake #" : "Guardian #");
    }
    private static GuardianWorldState.Core create(ServerPlayerEntity player, String prefix) {
        var current = record(player); if (current != null && !current.destroyed) return current;
        var data = GuardianWorldState.get(player.getServer()); var record = new GuardianWorldState.Core();
        record.id = UUID.randomUUID(); record.owner = player.getUuid(); record.holder = player.getUuid();
        record.world = player.getWorld().getRegistryKey(); record.pos = player.getBlockPos(); record.previousMode = player.interactionManager.getGameMode().getName();
        var farmClaim=sscextras.structures.farm.FarmStalls.claim(player);
        record.name = prefix == null ? player.getGameProfile().getName() : farmClaim != null ? farmClaim.designation() : prefix + GolemDesignations.reserve(
                player.getServer(), player.getUuid(), RuneboundGuardian.state(player).guardianName, player.getRandom());
        data.cores.put(record.id, record); data.markDirty(); RuneboundGuardian.state(player).coreId = record.id; return record;
    }
    public static void initialize(ServerPlayerEntity player) {
        updateSlot(player);
        var record = create(player); var state = RuneboundGuardian.state(player);
        if (!equip(player, stack(record))) {
            throw new IllegalStateException("Golem requires its registered core accessory slot");
        }
        state.guardianName = record.name; state.sync(); refreshName(player);
    }

    public static void tick(ServerPlayerEntity player) {
        if (!player.isAlive()) return;
        var state = RuneboundGuardian.state(player);
        if (state.detached && record(player) == null) {
            restoreControl(player, null);
            state.coreId = null;
            state.guardianName = "";
            state.sync(); refreshName(player);
        }
        if (Golem.hasCoreSocket(player) && state.coreId == null && !state.detached) initialize(player);
        var record = record(player); if (record == null) return;
        if (record.destroyed) { destroyOwner(player); return; }
        if (!state.detached && Golem.hasCoreSocket(player) && !TRANSFERRING.contains(player.getUuid())) {
            var socket = equipped(player);
            if (!record.id.equals(id(socket))) {
                var incoming = socket.copy(); equip(player, ItemStack.EMPTY);
                var shell = detach(player, false);
                if (shell != null && valid(player.getServer(), incoming)) shell.insertCore(incoming);
                return;
            }
            update(record, player.getServerWorld(), "body", player.getBlockPos(), player.getUuid());
        }
        if (!state.detached) return;
        // Repair saves made while a detached player had a playable game mode.
        if (!player.isSpectator()) player.changeGameMode(GameMode.SPECTATOR);
        if (state.ritualTicks > 1 || sscextras.events.rituals.RitualView.active(player)) {
            GuardianRecovery.tickGiveUp(player);
            if (player.getCameraEntity() != player) player.setCameraEntity(player);
            removeAnchor(player);
            player.setVelocity(Vec3d.ZERO); player.fallDistance = 0;
            return;
        }
        follow(player, record);
        var claim = !state.siphoned && RuneboundGuardian.stage(player) >= 0 ? GuardianVillages.claim(player) : null;
        if (state.siphoned || claim != null && claim.ritualTicks > 0) GuardianRecovery.tickGiveUp(player);
        else GuardianRecovery.tick(player, claim);
    }

    /** Release an installed soul core intact, including from an unpowered/statue body. */
    public static boolean extract(ServerPlayerEntity player) {
        return extract(player, null) != null;
    }
    public static boolean canExtract(ServerPlayerEntity player) {
        var state = RuneboundGuardian.state(player);
        var record = record(player);
        return player.isAlive() && !player.isSpectator() && Golem.hasCoreSocket(player)
                && !state.detached && state.ritualTicks <= 0 && !sscextras.events.rituals.RitualView.active(player)
                && !sscextras.events.drakes.DrakeSoulbinding.ritualActive(player) && !sscextras.items.statue.StatueCrates.packed(player)
                && record != null && !record.destroyed && record.owner.equals(player.getUuid()) && record.id.equals(id(equipped(player)));
    }
    /** Exchange an embodied player's core for a compatible captured mind or an online detached soul. */
    static boolean replaceCore(ServerPlayerEntity player, ItemStack offered) {
        if (!canExtract(player) || GuardianCombat.locked(player)) return false;
        if (CapturedMobMind.stored(offered)) {
            if (!CapturedMobMind.canInstall(player.getServerWorld(), offered)) return false;
            var shell = detach(player, false);
            return shell != null && shell.insertCore(offered);
        }
        var soul = owner(player.getServer(), offered);
        if (soul == null || soul == player) return false;
        var incoming = RuneboundGuardian.state(soul);
        if (!incoming.detached || !Objects.equals(incoming.coreId, id(offered))) return false;
        var shell = detach(player, false);
        return shell != null && shell.insertCore(offered);
    }
    /** A chisel can hand the installed cube directly to its bearer. A null bearer drops it at the body. */
    public static GuardianShellEntity extract(ServerPlayerEntity player, Consumer<ItemStack> bearer) {
        return canExtract(player) ? detach(player, false, player.getYaw(), bearer) : null;
    }
    /** Hand the same released soul to the destination after detachment has released its transfer lock. */
    public static boolean switchBody(ServerPlayerEntity player, Entity target) {
        var destination = Golem.of(target);
        if (destination == null || target == player || target.getWorld() != player.getWorld() || !target.isAlive()
                || target.isRemoved() || target.isSpectator() || !destination.canFillSocket()) return false;
        var released = new org.apache.commons.lang3.mutable.MutableObject<ItemStack>();
        var source = extract(player, released::setValue);
        if (source == null) return false;
        var core = released.getValue();
        var state = RuneboundGuardian.state(player);
        state.switchingBody = true;
        try {
            if (destination.canFillSocket() && target.isAlive() && destination.insertCore(core)) return true;
            // A spawn or equipment callback can invalidate the destination during detachment.
            if (!source.insertCore(core)) dropSoul(player, core);
            return false;
        } finally { state.switchingBody = false; }
    }
    /** The farm changes a standard model prefix while retaining the soul and its serial. */
    public static void designateDrake(ServerPlayerEntity player) {
        var record = record(player);
        if (!sscextras.entities.golem.DrakeGolem.is(player) || !canExtract(player) || !record.name.startsWith("Guardian #")) return;
        record.name = "Drake #" + record.name.substring("Guardian #".length());
        equipped(player).getOrCreateNbt().putString("GuardianName", record.name);
        var state = RuneboundGuardian.state(player);
        state.guardianName = record.name;
        state.sync(); GuardianWorldState.get(player.getServer()).markDirty(); refreshName(player);
    }

    public static GuardianShellEntity detach(ServerPlayerEntity player, boolean broken) {
        return detach(player, broken, player.getYaw(), null);
    }
    public static boolean canSiphon(ServerPlayerEntity player) {
        var state = RuneboundGuardian.state(player);
        return player.isAlive() && !player.isSpectator() && !player.isCreative() && !state.detached
                && state.ritualTicks <= 0 && !sscextras.events.rituals.RitualView.active(player)
                && !sscextras.events.drakes.DrakeSoulbinding.ritualActive(player) && !sscextras.items.statue.StatueCrates.packed(player)
                && (Golem.hasCoreSocket(player) ? canExtract(player) : state.coreId == null);
    }
    public static boolean siphon(ServerPlayerEntity player, Consumer<ItemStack> bearer) {
        Objects.requireNonNull(bearer);
        if (!canSiphon(player)) return false;
        if (!Golem.hasCoreSocket(player)) return leaveOrdinaryBody(player, bearer);
        var shell = extract(player, bearer);
        if (shell == null) return false;
        shell.dropInactiveCore();
        var state = RuneboundGuardian.state(player);
        state.siphoned = true;
        state.sync();
        return true;
    }
    static boolean carveOccupied(ServerPlayerEntity player) {
        if (!canSiphon(player)) return false;
        IForm form;
        if (EarthenDrake.stage(player) == 3 || MoldedDrake.complete(player)) form = DrakeGolem.FORM;
        else if (RuneboundGuardian.stage(player) == 2) form = RuneboundGuardian.FORMS[3];
        else return leaveOrdinaryBody(player, null);

        var shell = finishCarving(player, form);
        if (shell == null) return false;
        shell.retainOriginal(record(player).id);
        var state = RuneboundGuardian.state(player);
        state.siphoned = true;
        state.sync();
        return true;
    }
    /** Without a siphoner to receive the soul, carve its socket and keep the original mind inside. */
    private static boolean leaveOrdinaryBody(ServerPlayerEntity player, Consumer<ItemStack> bearer) {
        if (!TRANSFERRING.add(player.getUuid())) return false;
        try {
            boolean carving = bearer == null;
            var state = RuneboundGuardian.state(player);
            var world = player.getServerWorld();
            var body = HOLLOW_PLAYER.create(world);
            if (body == null) return false;
            body.capture(player);
            var vessel = carving ? CarvedBody.prepare(player, new CarvedBody(body.appearance().copy())) : null;
            if (carving && vessel == null || !world.spawnEntity(carving ? vessel : body)) return false;
            player.closeHandledScreen();
            player.stopRiding(); player.removeAllPassengers();
            if (player.isSleeping()) player.wakeUp();
            GuardianVillages.stopProtecting(player);
            GuardianVillages.stopRepair(player);
            body.takeInventory(player, takeAccessories(player));
            var record = create(player, null);
            state.siphoned = true;
            if (carving) {
                body.releaseInto(vessel);
                enterCore(player, record, ItemStack.EMPTY, ignored -> vessel.retainOriginal(record.id));
            } else enterCore(player, record, stack(record), bearer);
            return true;
        } finally { TRANSFERRING.remove(player.getUuid()); }
    }
    /** Acquisition rituals place the one physical soul directly into a reserved bearer. */
    public static GuardianShellEntity sealForRitual(ServerPlayerEntity player, Consumer<ItemStack> bearer) {
        return sealForRitual(player, player.getYaw(), bearer);
    }
    /** Preserve a staged body's heading when the frozen head or the player's look points elsewhere. */
    public static GuardianShellEntity sealForRitual(ServerPlayerEntity player, float facing, Consumer<ItemStack> bearer) {
        java.util.Objects.requireNonNull(bearer);
        return detach(player, false, facing, bearer);
    }
    /** Seal the soul while the actual petrified drake still supplies the statue being carved. */
    public static boolean sealPetrifiedDrake(ServerPlayerEntity player, Consumer<ItemStack> bearer) {
        Objects.requireNonNull(bearer);
        if (!Petrification.stone(player) || record(player) != null
                || RuneboundGuardian.state(player).detached) return false;
        var record = create(player, "Drake #");
        bearer.accept(stack(record));
        RuneboundGuardian.state(player).sync();
        return true;
    }
    /** Transfer inventory and body once the carving is finished. The bearer already holds the physical soul. */
    public static GuardianShellEntity finishCarvedBody(ServerPlayerEntity player, ItemStack sealedCore) {
        var record = record(player);
        if (record == null || record.destroyed || !record.id.equals(id(sealedCore)) || record.location.equals("body")) return null;
        return finishCarving(player, DrakeGolem.FORM);
    }
    /** The farm has already sealed the soul. Manual carving keeps it in the finished vessel. */
    private static GuardianShellEntity finishCarving(ServerPlayerEntity player, IForm form) {
        if (!Petrification.stone(player) || RuneboundGuardian.state(player).detached || TRANSFERRING.contains(player.getUuid())) return null;
        float facing = Petrification.state(player).bodyYaw;
        TransformManager.immediatelyTransform(player, form);
        if (form == DrakeGolem.FORM) DrakeGolemBody.get(player).appearance(false, false, false);
        return detach(player, false, facing, null);
    }
    private static GuardianShellEntity detach(ServerPlayerEntity player, boolean broken, float facing, Consumer<ItemStack> bearer) {
        var state = RuneboundGuardian.state(player);
        if (state.detached || !TRANSFERRING.add(player.getUuid())) return null;
        try {
            GuardianShellEntity shell = broken ? null : SHELL.create(player.getServerWorld());
            if (!broken && shell == null) return null;
            var record = create(player);
            GuardianVillages.stopProtecting(player);
            GuardianVillages.stopRepair(player);
            if (player.isSleeping()) player.wakeUp();
            ItemStack physical = takeCore(player, record.id);
            // A ritual may seal a newly created soul; an existing cube elsewhere must be recovered, never copied.
            if (bearer != null && physical.isEmpty() && !record.location.equals("body")) return null;
            player.closeHandledScreen();
            if (shell != null) shell.captureForm(player);
            var accessories = takeAccessories(player);
            if (broken) {
                if (state.carved != null) state.carved.destroyed(player);
                player.getInventory().dropAll();
                for (int i = 0; i < accessories.size(); i++) player.dropItem(ItemStack.fromNbt(accessories.getCompound(i).getCompound("Stack")), true);
            } else {
                shell.refreshPositionAndAngles(player.getX(), player.getY(), player.getZ(), facing, 0);
                shell.prevBodyYaw = shell.bodyYaw = shell.prevHeadYaw = shell.headYaw = facing;
                shell.formerOwner = player.getUuid(); shell.stage(AbstractGolemForm.stage(player)); shell.restoreEnergy(state.energy);
                shell.weatherTicks = state.weatherTicks; shell.setHealth(Math.max(1, player.getHealth()));
                shell.setCustomName(player.getName()); shell.inventory = player.getInventory().writeNbt(new NbtList()); shell.setAccessories(accessories);
                shell.bodyParts(BodyMorphState.get(player).snapshot());
                if (!player.getServerWorld().spawnEntity(shell)) {
                    restoreAccessories(player, accessories);
                    if (!physical.isEmpty() && !equip(player, physical)) dropSoul(player, physical);
                    return null;
                }
                player.getInventory().clear();
                var claim = GuardianVillages.claim(player);
                if (claim != null) { claim.body = shell.getUuid(); claim.bodyPos = shell.getBlockPos(); claim.recoveryTicks = 0; }
            }
            if (physical.isEmpty() && record.location.equals("body"))
                update(record, player.getServerWorld(), "item", player.getBlockPos(), null);
            if (DrakeGolem.is(player) && sscextras.structures.farm.FarmStalls.claim(player) != null) {
                sscextras.events.farm.FarmLabor.interrupt(player);
                record.farmVessel = shell == null ? null : shell.getUuid();
                record.farmVesselBroken = broken;
                record.farmReplacement = false; record.farmCrate = null;
            }
            if (state.carved != null) {
                if (!broken) state.carved.follow(shell);
                if (state.carved.hasCustomShape()) state.siphoned = true;
                state.carved = null;
                CarvedBody.applySpeciesHealth(player, null);
                player.calculateDimensions();
            }
            enterCore(player, record, physical, bearer);
            return shell;
        } finally { TRANSFERRING.remove(player.getUuid()); }
    }
    private static void enterCore(ServerPlayerEntity player, GuardianWorldState.Core record, ItemStack physical, Consumer<ItemStack> bearer) {
        var state = RuneboundGuardian.state(player);
        state.detached = true; state.overdrive = false; state.protecting = false; state.deactivated = false; state.statueMode = false;
        var trainer = TrainerState.get(player);
        trainer.restoreTraining(new NbtCompound());
        BodyMorphState.get(player).readSnapshot(new NbtCompound());
        trainer.sync(player, 0);
        state.recoveryHintPending = false;
        state.traderRecoveryHint = false; state.resetGiveUp(); state.coreDeath = false;
        record.traderTicks = 0; record.traderReturned = false;
        record.farmReturnByPlayer = false;
        record.previousMode = player.interactionManager.getGameMode().getName();
        player.setHealth(Math.max(1, player.getMaxHealth())); player.clearStatusEffects(); player.extinguish();
        // Lock client use before vanilla sends the separate player-list and interaction-mode packets.
        state.sync();
        player.changeGameMode(GameMode.SPECTATOR); player.setVelocity(Vec3d.ZERO); player.fallDistance = 0;
        if (bearer != null) {
            bearer.accept(physical.isEmpty() ? stack(record) : physical);
        } else if (!physical.isEmpty()) dropSoul(player, physical);
        player.currentScreenHandler.syncState(); GuardianWorldState.get(player.getServer()).markDirty();
    }
    /** Spectator owns the detached camera. Remember the last requested playable mode for release. */
    public static boolean deferGameMode(ServerPlayerEntity player, GameMode requested) {
        if (requested == GameMode.SPECTATOR || !RuneboundGuardian.state(player).detached) return false;
        var record = record(player);
        if (record == null) return false;
        record.previousMode = requested.getName();
        GuardianWorldState.get(player.getServer()).markDirty();
        return true;
    }
    private static void dropSoul(ServerPlayerEntity player, ItemStack physical) {
        var item = new ItemEntity(player.getWorld(), player.getX(), player.getY() + .5, player.getZ(), physical);
        item.setVelocity(Vec3d.ZERO); item.setNeverDespawn(); player.getWorld().spawnEntity(item); observe(physical, item, "item");
    }
    public static void breakBody(ServerPlayerEntity player) {
        var claim = GuardianVillages.claim(player); if (claim != null) { claim.body = null; claim.bodyPos = null; claim.rebuildTicks = claim.recoveryTicks = 0; }
        detach(player, true);
        if (RuneboundGuardian.state(player).detached) sscextras.entities.petrification.PetrificationMining.bodyBroken(player);
        player.getServerWorld().spawnParticles(new net.minecraft.particle.BlockStateParticleEffect(net.minecraft.particle.ParticleTypes.BLOCK,
                net.minecraft.block.Blocks.STONE.getDefaultState()), player.getX(), player.getY() + 1, player.getZ(), 80, .5, 1, .5, .15);
        player.sendMessage(Text.translatable("message.ssc-extras.guardian.body_broken"), false);
    }

    public static boolean occupy(ServerPlayerEntity player, GuardianShellEntity shell, ItemStack core) {
        var record = record(player);
        if (record == null || !record.id.equals(id(core)) || record.destroyed || record.location.equals("carved_resident")
                || !RuneboundGuardian.state(player).detached
                || !shell.isAlive() || shell.work() != 0 || !shell.core.isEmpty() && !record.id.equals(id(shell.core))
                || !TRANSFERRING.add(player.getUuid())) return false;
        try {
            // Verify the physical slot before the transfer touches the destination's form or possessions.
            setSlotEnabled(player, true);
            if (coreSlot(player).isEmpty()) {
                updateSlot(player);
                return false;
            }
            if (shell.capture != null) shell.capture.finish();
            GuardianRecovery.stop(player);
            var state = RuneboundGuardian.state(player);
            ItemBoundCamera.release(player);
            player.teleport((ServerWorld)shell.getWorld(), shell.getX(), shell.getY(), shell.getZ(), shell.getYaw(), 0);
            boolean sameForm = FormUtils.getPlayerForm(player) == shell.bodyForm();
            state.carved = shell.carved();
            net.onixary.shapeShifterCurseFabric.player_form.utils.TransformManager.immediatelyTransform(player, shell.bodyForm());
            shell.restoreForm(player);
            updateSlot(player);
            if (!equip(player, core.copyWithCount(1))) return false;
            player.getInventory().readNbt(shell.inventory); restoreAccessories(player, shell.takeAccessories());
            if (state.carved != null) CarvedBody.applySpeciesHealth(player, state.carved);
            shell.restoreTraining(player, sameForm);
            BodyMorphState.get(player).readSnapshot(shell.bodyParts().snapshot());
            state.detached = false; state.siphoned = false; state.deactivated = false; state.statueMode = false;
            player.calculateDimensions();
            if (state.carved != null) state.carved.follow(player);
            state.energy = GuardianEnergy.clamp(shell.energy(), state.capacity()); state.weatherTicks = shell.weatherTicks;
            state.resetGiveUp();
            state.guardianName = record.name; state.ritualTicks = 0;
            record.farmVessel = null; record.farmVesselBroken = false;
            record.farmReplacement = false; record.farmCrate = null;
            player.changeGameMode(GameMode.byName(record.previousMode, GameMode.SURVIVAL));
            QuadrupedalTrainer.refresh(player);
            record.farmReturnByPlayer = false;
            player.setHealth(Math.min(player.getMaxHealth(), Math.max(1, shell.getHealth()))); player.fallDistance = 0;
            update(record, player.getServerWorld(), "body", player.getBlockPos(), player.getUuid());
            if (shell.resident()) {
                shell.releaseHome();
                var previous = GuardianVillages.claim(player);
                var binding = previous == null ? new GuardianWorldState.Village() : previous;
                binding.world = shell.getWorld().getRegistryKey(); binding.pedestal = shell.home();
                GuardianWorldState.get(player.getServer()).villages.put(player.getUuid(), binding);
                GuardianWorldState.get(player.getServer()).markDirty();
                player.getServerWorld().updateSleepingPlayers();
            }
            shell.inventory = new NbtList(); shell.core = ItemStack.EMPTY; shell.discard();
            if (state.recoveryHintPending) {
                state.recoveryHintPending = false;
                player.sendMessage(Text.translatable("message.ssc-extras.guardian."
                        + (state.traderRecoveryHint ? "trader_village" : "blackout_recovery")), false);
            }
            state.traderRecoveryHint = false;
            state.sync(); refreshName(player); player.currentScreenHandler.syncState();
            player.networkHandler.sendPacket(new UpdateSelectedSlotS2CPacket(player.getInventory().selectedSlot));
            player.sendAbilitiesUpdate();
            var claim = GuardianVillages.claim(player); if (claim != null) { claim.body = null; claim.bodyPos = null; claim.rebuildTicks = claim.recoveryTicks = 0; }
            return true;
        } finally { TRANSFERRING.remove(player.getUuid()); }
    }
    private static ItemStack takeCore(ServerPlayerEntity player, UUID id) {
        ItemStack found = ItemStack.EMPTY;
        var socket = equipped(player);
        if (id.equals(id(socket))) { found = socket; equip(player, ItemStack.EMPTY); }
        var cursor = player.currentScreenHandler.getCursorStack();
        if (id.equals(id(cursor))) { found = cursor; player.currentScreenHandler.setCursorStack(ItemStack.EMPTY); }
        for (int i = 0; i < player.getInventory().size(); i++) if (id.equals(id(player.getInventory().getStack(i)))) {
            found = player.getInventory().removeStack(i);
        }
        return found;
    }

    private static NbtList takeAccessories(PlayerEntity player) {
        var result = new NbtList(); var io = DrakeEquipment.slots(); if (io == null) return result;
        var slots = AccessoryEquipment.backend() != null ? AccessoryEquipment.backend().allSlots(player) : io.getEntitySlots(player);
        for (var entry : slots.entrySet()) for (int i = 0; i < entry.getValue().size(); i++) {
            var stack = entry.getValue().get(i); if (stack.isEmpty()) continue;
            var nbt = new NbtCompound(); nbt.putString("Group", entry.getKey().getLeft()); nbt.putString("Slot", entry.getKey().getRight());
            nbt.putInt("Index", i); nbt.put("Stack", stack.writeNbt(new NbtCompound())); result.add(nbt);
            io.setEntitySlot(player, entry.getKey().getLeft(), entry.getKey().getRight(), i, ItemStack.EMPTY);
        }
        return result;
    }
    static void dropPossessions(LivingEntity body, NbtList inventory, NbtList accessories) {
        for (int i = 0; i < inventory.size(); i++) body.dropStack(ItemStack.fromNbt(inventory.getCompound(i)));
        for (int i = 0; i < accessories.size(); i++) body.dropStack(ItemStack.fromNbt(accessories.getCompound(i).getCompound("Stack")));
        inventory.clear(); accessories.clear();
    }
    private static void restoreAccessories(PlayerEntity player, NbtList list) {
        var io = DrakeEquipment.slots(); if (io == null) return;
        for (int i = 0; i < list.size(); i++) {
            var nbt = list.getCompound(i); var stack = ItemStack.fromNbt(nbt.getCompound("Stack"));
            var slots = io.getEntitySlot(player, nbt.getString("Group"), nbt.getString("Slot")); int index = nbt.getInt("Index");
            if (slots != null && index >= 0 && index < slots.size() && slots.get(index).isEmpty())
                io.setEntitySlot(player, nbt.getString("Group"), nbt.getString("Slot"), index, stack);
            else if (!player.getInventory().insertStack(stack)) player.dropItem(stack, false);
        }
    }

    public static void observe(ItemStack stack, Entity holder, String location) {
        if (!(holder.getWorld() instanceof ServerWorld world)
                || GuardianWorldState.get(world.getServer()).cores.isEmpty()) return;
        sscextras.items.inventory.TrackedItemLocations.observe(stack, holder, location, true, false);
    }
    public static void observe(ItemEntity item) {
        if (!(item.getWorld() instanceof ServerWorld world)) return;
        sscextras.items.inventory.TrackedItemLocations.observe(item.getStack(), item, "item", true, false);
    }
    public static void observeIdentity(UUID id, Entity holder, String location) {
        if (!(holder.getWorld() instanceof ServerWorld world)) return;
        var record = GuardianWorldState.get(world.getServer()).cores.get(id);
        if (record == null) return;
        if (record.destroyed) { emptyHeldCore(holder, id); return; }
        if (!record.location.equals("carved_resident") && !bodyStillHolds(record, world.getServer())) {
            if (holder instanceof PlayerEntity && !record.owner.equals(holder.getUuid()) && !record.farmReturnByPlayer) {
                record.farmReturnByPlayer = true;
                GuardianWorldState.get(world.getServer()).markDirty();
            }
            update(record, world, location, holder.getBlockPos(), holder.getUuid());
        }
    }
    public static void observe(BlockEntity block) {
        if (!(block.getWorld() instanceof ServerWorld world) || !(block instanceof Inventory inventory)
                || GuardianWorldState.get(world.getServer()).cores.isEmpty()) return;
        updateInventory(inventory, outer -> NestedItemStacks.map(outer, item -> id(item) != null, stack -> {
            var record = GuardianWorldState.get(world.getServer()).cores.get(id(stack));
            if (record == null) return stack;
            if (record.destroyed) return INACTIVE_CORE.getDefaultStack();
            if (!record.location.equals("carved_resident") && !bodyStillHolds(record, world.getServer()))
                update(record, world, "block", block.getPos(), null);
            return stack;
        }));
    }
    /** Follow the physical vessel, including when the native statue crate carries it. */
    public static void trackResident(UUID soul, ServerWorld world, BlockPos pos, UUID holder) {
        var record = GuardianWorldState.get(world.getServer()).cores.get(soul);
        if (record != null && !record.destroyed) update(record, world, "carved_resident", pos, holder);
    }
    /** Only the physical vessel can turn its dormant resident into a transferable core. */
    public static ItemStack releaseResident(UUID soul, ServerWorld world) {
        var record = GuardianWorldState.get(world.getServer()).cores.get(soul);
        if (record == null || record.destroyed || !record.location.equals("carved_resident")) return ItemStack.EMPTY;
        update(record, world, "item", record.pos, null);
        return stack(record);
    }
    private static boolean bodyStillHolds(GuardianWorldState.Core core, MinecraftServer server) {
        if (!core.location.equals("body")) return false;
        var player = server.getPlayerManager().getPlayer(core.owner);
        return player != null && !RuneboundGuardian.state(player).detached && core.id.equals(id(equipped(player)));
    }
    private static void update(GuardianWorldState.Core record, ServerWorld world, String location, BlockPos pos, UUID holder) {
        if (location.equals("item") && (!record.location.equals(location) || !Objects.equals(record.holder, holder))) {
            record.traderTicks = 0;
            record.traderReturned = false;
        }
        if (!record.world.equals(world.getRegistryKey()) || !record.pos.equals(pos) || !record.location.equals(location) || !Objects.equals(record.holder, holder)) {
            record.world = world.getRegistryKey(); record.pos = pos.toImmutable(); record.location = location; record.holder = holder;
            GuardianWorldState.get(world.getServer()).markDirty();
        }
        record.lastSeen = world.getTime();
    }
    public static void forEachCore(ItemStack stack, Consumer<ItemStack> callback, int depth) {
        NestedItemStacks.visit(stack, item -> id(item) != null, callback, depth);
    }

    private static void updateInventory(Inventory inventory, UnaryOperator<ItemStack> update) {
        boolean changed = false;
        for (int i = 0; i < inventory.size(); i++) {
            var before = inventory.getStack(i);
            if (!before.hasNbt()) continue;
            var after = update.apply(before);
            if (after == before) continue;
            inventory.setStack(i, after);
            changed = true;
        }
        if (changed) inventory.markDirty();
    }
    private static void emptyHeldCore(Entity holder, UUID soul) {
        UnaryOperator<ItemStack> empty = stack -> NestedItemStacks.map(stack,
                item -> soul.equals(id(item)), item -> INACTIVE_CORE.getDefaultStack());
        if (holder instanceof ItemEntity drop) {
            var before = drop.getStack();
            var after = empty.apply(before);
            if (after != before) drop.setStack(after);
        } else if (holder instanceof ServerPlayerEntity carrier) {
            updateInventory(carrier.getInventory(), empty);
            updateInventory(carrier.getEnderChestInventory(), empty);
            var screen = carrier.currentScreenHandler;
            var cursor = screen.getCursorStack();
            var after = empty.apply(cursor);
            if (after != cursor) screen.setCursorStack(after);
            for (var slot : screen.slots) {
                if (slot.inventory == carrier.getInventory() || slot.inventory == carrier.getEnderChestInventory()) continue;
                var before = slot.getStack();
                if (!before.hasNbt() || !slot.canInsert(before)) continue;
                var replacement = empty.apply(before);
                if (replacement != before) slot.setStack(replacement);
            }
            screen.sendContentUpdates();
        } else {
            if (holder instanceof InventoryOwner owner) updateInventory(owner.getInventory(), empty);
            else if (holder instanceof Inventory inventory) updateInventory(inventory, empty);
            if (holder instanceof LivingEntity living) for (var slot : EquipmentSlot.values()) {
                var before = living.getEquippedStack(slot);
                var after = empty.apply(before);
                if (after != before) living.equipStack(slot, after);
            }
        }
    }
    /** Invalidate immediately. An offline carrier or a Creative cursor can return the physical cube later. */
    public static void abandon(ServerPlayerEntity player) {
        var record = record(player);
        if (record == null || record.destroyed) return;
        boolean detached = RuneboundGuardian.state(player).detached;
        if (!detached) {
            // Keep the body and its inventory. Never spawn a live soul for another player to pick up.
            var shell = extract(player, ignored -> {});
            if (shell == null) return;
            shell.dropInactiveCore();
        }
        var server = player.getServer();
        record.destroyed = true;
        GuardianWorldState.get(server).markDirty();
        var world = server.getWorld(record.world);
        if (detached && world != null) {
            if ("block".equals(record.location) && world.isChunkLoaded(record.pos)) {
                var block = world.getBlockEntity(record.pos);
                if (block != null) observe(block);
            } else if (record.holder != null) {
                var holder = world.getEntity(record.holder);
                if (holder == null) holder = server.getPlayerManager().getPlayer(record.holder);
                if (holder != null) emptyHeldCore(holder, record.id);
            }
        }
        Announce.notice(player, Text.translatable("message.ssc-extras.guardian.give_up"));
        destroyOwner(player);
    }

    public static void destroyed(ItemStack stack, MinecraftServer server) {
        if (server == null) return;
        forEachCore(stack, core -> destroyCore(server, id(core)), 0);
    }
    static void destroyCore(MinecraftServer server, UUID id) {
        var data = GuardianWorldState.get(server); var record = data.cores.get(id);
        if (record == null || record.destroyed || record.location.equals("carved_resident") || bodyStillHolds(record, server)) return;
        record.destroyed = true; data.markDirty();
        var player = server.getPlayerManager().getPlayer(record.owner);
        if (player != null && record(player) == record) destroyOwner(player);
    }
    public static void destroyOwner(ServerPlayerEntity player) {
        var record = record(player); if (record == null) return;
        if (RuneboundGuardian.state(player).siphoned && !Golem.hasCoreSocket(player)) {
            invalidate(player);
            player.damage(player.getDamageSources().genericKill(), Float.MAX_VALUE);
            return;
        }
        restoreControl(player, record);
        RuneboundGuardian.state(player).coreDeath = true;
        RuneboundGuardian.state(player).sync();
        // Keep the destroyed record through ALLOW_DEATH so true core death cannot break another body.
        player.damage(player.getDamageSources().genericKill(), Float.MAX_VALUE);
    }
    /** Destruction of an enclosing occupied statue destroys its installed soul as well as its body. */
    public static void destroyPackagedSoul(ServerPlayerEntity player) {
        var record = record(player);
        if (record == null) { initialize(player); record = record(player); }
        if (record == null) return;
        record.destroyed = true; GuardianWorldState.get(player.getServer()).markDirty();
        destroyOwner(player);
    }
    private static void invalidate(ServerPlayerEntity player) {
        GuardianRecovery.stop(player);
        var record = record(player);
        if (record != null) {
            record.destroyed = true; GuardianWorldState.get(player.getServer()).markDirty();
            takeCore(player, record.id);
        }
        restoreControl(player, record);
        var state = RuneboundGuardian.state(player);
        state.coreId = null; state.guardianName = "";
        state.sync(); refreshName(player);
    }
    private static void restoreControl(ServerPlayerEntity player, GuardianWorldState.Core record) {
        var village = GuardianVillages.claim(player);
        if (village != null && village.ritualTicks > 0) GuardianRitual.cancel(player, village);
        GuardianRecovery.stop(player);
        var state = RuneboundGuardian.state(player);
        if (state.detached) {
            state.detached = false;
            ItemBoundCamera.release(player);
            player.changeGameMode(GameMode.byName(record == null ? "survival" : record.previousMode, GameMode.SURVIVAL));
            player.setVelocity(Vec3d.ZERO); player.fallDistance = 0;
        }
        state.siphoned = false; state.deactivated = false; state.statueMode = false; state.ritualTicks = 0; state.ritualGuideId = 0;
        state.recoveryBlackout = 0; state.recoveryHintPending = false;
        state.traderRecoveryHint = false; state.resetGiveUp();
    }
    public static void revert(ServerPlayerEntity player) {
        var state = RuneboundGuardian.state(player); var record = record(player);
        GuardianRecovery.stop(player);
        restoreControl(player, record);
        if (record != null && !record.destroyed) {
            GolemDesignations.reserve(player.getServer(), record.owner, record.name, player.getRandom());
            record.destroyed = true;
        }
        state.coreId = null; state.guardianName = "";
        if (id(equipped(player)) != null) equip(player, ItemStack.EMPTY);
        GuardianWorldState.get(player.getServer()).markDirty(); state.sync(); refreshName(player);
    }

    private static void refreshName(ServerPlayerEntity player) {
        sscextras.entities.player.PlayerNames.refresh(player);
    }

    private static void follow(ServerPlayerEntity player, GuardianWorldState.Core record) {
        var world = player.getServer().getWorld(record.world); if (world == null) return;
        // The soul's position keeps its current core chunk loaded, including hopper/chest transfers.
        if (player.getWorld() != world) { ItemBoundCamera.release(player); player.teleport(world, record.pos.getX() + .5, record.pos.getY() + .5, record.pos.getZ() + .5, player.getYaw(), player.getPitch()); }
        Entity holder = record.holder == null ? null : world.getEntity(record.holder);
        if (holder == null && record.location.equals("entity") && record.holder != null) holder = player.getServer().getPlayerManager().getPlayer(record.holder);
        if (player.getUuid().equals(record.holder)) {
            // A displaced core can arrive from Curios after detachment. The soul must not carry itself.
            var physical = takeCore(player, record.id);
            holder = null;
            if (!physical.isEmpty()) {
                var item = new ItemEntity(world, player.getX(), player.getY(), player.getZ(), physical);
                item.setVelocity(Vec3d.ZERO); item.setNeverDespawn(); world.spawnEntity(item);
                observe(item); holder = item;
            }
        }
        if (holder != null && holder.getWorld() instanceof ServerWorld holderWorld && holderWorld != world) { update(record, holderWorld, record.location, holder.getBlockPos(), holder.getUuid()); return; }
        Vec3d target = holder == null ? Vec3d.ofCenter(record.pos).add(0, record.location.equals("block") ? .7 : 0, 0)
                : holder.getPos().add(0, holder instanceof LivingEntity ? holder.getStandingEyeHeight() : .25, 0);
        if (record.location.equals("block") && world.isChunkLoaded(record.pos)) {
            var block = world.getBlockEntity(record.pos); if (block != null) observe(block);
        }
        ItemBoundCamera.follow(player, world, target, holder);
    }

    private static void removeAnchor(ServerPlayerEntity player) {
        ItemBoundCamera.remove(player);
    }
}
