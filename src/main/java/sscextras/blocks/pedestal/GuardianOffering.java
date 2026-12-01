package sscextras.blocks.pedestal;

import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventories;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.ActionResult;
import net.minecraft.util.ItemScatterer;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import java.util.UUID;

import sscextras.events.guardian.GuardianCaptureEvent;
import sscextras.entities.guardian.GuardianCores;
import sscextras.items.guardian.GuardianEquipment;
import sscextras.entities.guardian.GuardianShellEntity;
import sscextras.entities.guardian.RuneboundGuardian;

public final class GuardianOffering extends BlockEntity {
    public static final int DURATION = 24;
    public static final BlockEntityType<GuardianOffering> TYPE = FabricBlockEntityTypeBuilder.create(GuardianOffering::new, GuardianPedestal.BLOCK).build();
    public UUID target;
    public long started;
    private int residentKind;
    private boolean residentWeathered;
    private UUID resident;
    private sscextras.structures.farm.FarmSite farm;
    private int farmLayoutVersion = 1;
    private boolean captureFitting;
    private DefaultedList<ItemStack> placed;

    public GuardianOffering(BlockPos pos, BlockState state) { super(TYPE, pos, state); }
    public static void register() { Registry.register(Registries.BLOCK_ENTITY_TYPE, RuneboundGuardian.id("guardian_offering"), TYPE); }
    public boolean available() { return getCachedState().get(GuardianPedestal.OFFERING); }
    public boolean playerStocked() { return placed != null; }
    public boolean displays(int slot) { return available() && (placed == null || !placed.get(slot).isEmpty()); }
    public boolean fullSet() { return displays(0) && displays(1) && displays(2); }
    public ItemStack placedPiece(int slot) { return placed == null ? ItemStack.EMPTY : placed.get(slot); }
    public int fittingSlot(int slot, PlayerEntity player) {
        if (slot == 0 && placed != null && !displays(1) && !captureFitting
                && !GuardianEquipment.equipped(player, "wrist").isEmpty() && GuardianEquipment.equipped(player, "ankle").isEmpty()) return 1;
        return slot;
    }

    public ActionResult placePiece(PlayerEntity player, ItemStack held) {
        if (world == null || !player.isSneaking() || !player.isAlive() || player.isSpectator() || target != null || hasResident() || (available() && placed == null)
                || !GuardianPedestal.intact(world, pos)) return ActionResult.FAIL;
        int slot = held.isOf(GuardianEquipment.COLLAR) ? 2 : placedPiece(0).isEmpty() ? 0 : 1;
        if (!(held.isOf(GuardianEquipment.COLLAR) || held.isOf(GuardianEquipment.CUFFS)) || !placedPiece(slot).isEmpty()) return ActionResult.FAIL;
        if (world instanceof ServerWorld server) {
            if (sscextras.events.drakes.DrakeOutpostOwnership.get(server.getServer()).assignments()
                    .owner(GuardianPedestal.reservation(server, pos)) != null) return ActionResult.FAIL;
            if (placed == null) placed = DefaultedList.ofSize(GuardianEquipment.LOCATIONS.size(), ItemStack.EMPTY);
            placed.set(slot, held.copyWithCount(1));
            if (!player.getAbilities().creativeMode) held.decrement(1);
            if (pos.equals(GuardianPedestal.beneath(player))) RuneboundGuardian.state(player).pedestalBeingStocked = this;
            setDisplayed(true);
            sync();
            world.playSound(null, pos, SoundEvents.BLOCK_CHAIN_PLACE, SoundCategory.BLOCKS, .7f, 1);
        }
        return ActionResult.success(world.isClient);
    }

    public void takePlacedPiece(int slot) {
        placed.set(slot, ItemStack.EMPTY);
        sync();
    }
    void dropPlacedPieces() {
        if (placed != null) {
            ItemScatterer.spawn(world, pos, placed);
            placed = null;
        }
    }
    public boolean accepts(PlayerEntity player) {
        return placed == null ? GuardianEquipment.eligible(player)
                : player.isAlive() && !player.isSpectator() && !sscextras.entities.player.SscTransforms.transforming(player);
    }
    public boolean hasFittingSlots(PlayerEntity player) {
        if (placed == null) return GuardianEquipment.hasSlots(player);
        for (int i = 0; i < placed.size(); i++) {
            if (displays(i) && !GuardianEquipment.hasSlot(player, GuardianEquipment.LOCATIONS.get(fittingSlot(i, player)))) return false;
        }
        return true;
    }
    public boolean hasResident() { return resident != null || residentKind != 0; }
    public void prepareResident(int kind, boolean weathered) {
        if (resident != null || residentKind != 0) return;
        residentKind = kind; residentWeathered = weathered; markDirty();
    }
    public void prepareFarmResident(sscextras.structures.farm.FarmSite site) {
        prepareFarmResident(site, 1);
    }
    public void prepareFarmResident(sscextras.structures.farm.FarmSite site, int layoutVersion) {
        if (hasResident()) return;
        farmLayoutVersion = net.minecraft.util.math.MathHelper.clamp(layoutVersion, 1, sscextras.structures.farm.DrakeFarmLayout.VERSION);
        farm = site; prepareResident(1, false);
    }
    public void releaseResident(UUID id) {
        if (id.equals(resident)) { resident = null; markDirty(); }
    }
    /** A confirmed destroyed resident can be replaced only at its own vacant farm post. */
    public boolean restoreFarmGuard(ServerWorld world, sscextras.items.golem.GolemCoreItem.Post post,
            GuardianShellEntity spare, net.minecraft.item.ItemStack cube, sscextras.events.NpcEvent event) {
        if (sscextras.events.farm.FarmCommunity.abandoned(world, post.farm()) || !pos.equals(post.home()) || !post.equals(sscextras.items.golem.GolemCoreItem.post(cube, world))
                || !java.util.Arrays.asList(sscextras.structures.farm.DrakeFarmLayout.GUARDIAN_HOMES).contains(pos.subtract(post.farm().origin()))) return false;
        var state = sscextras.events.farm.FarmConversionState.get(world.getServer());
        var key = net.minecraft.util.math.GlobalPos.create(world.getRegistryKey(), pos);
        if (!post.body().equals(state.brokenGuards.get(key)) || farm != null && !farm.equals(post.farm())) return false;
        releaseResident(post.body());
        if (!GuardianPedestal.vacant(world, pos, null, event)) return false;
        var body = spare == null ? GuardianCores.SHELL.create(world) : spare;
        if (body == null || body.drake() || body.resident() || body.formerOwner != null || !body.core.isEmpty() || body.work() != 0) return false;
        var at = GuardianPedestal.position(pos);
        if (!world.isSpaceEmpty(body, body.getDimensions(body.getPose()).getBoxAt(at))) return false;
        if (spare == null) body.villageResident(pos, true, false);
        body.refreshPositionAndAngles(at.x, at.y, at.z, 0, 0);
        if (spare == null && !world.spawnEntity(body)) return false;
        body.serveFarmPost(post.farm(), pos);
        if (!body.insertCore(cube)) {
            if (spare == null) body.discard();
            return false;
        }
        farm = post.farm(); resident = body.getUuid();
        sscextras.events.farm.FarmPlots.tagResident(body, sscextras.events.farm.FarmPlots.layoutVersion(world, farm));
        state.brokenGuards.remove(key); state.markDirty(); markDirty(); return true;
    }
    private void spawnResident(ServerWorld server) {
        if (residentKind == 0 || !GuardianPedestal.intact(server, pos)) return;
        createResident(server, residentKind, residentWeathered);
    }
    /** Immediate item placement shares the world-generation spawn and ownership path. */
    public GuardianShellEntity spawnResident(ServerWorld server, int kind, boolean weathered) {
        if (hasResident() || !GuardianPedestal.vacant(server, pos, null, null)) return null;
        return createResident(server, kind, weathered);
    }
    private GuardianShellEntity createResident(ServerWorld server, int kind, boolean weathered) {
        if (kind != 1 && kind != 2) return null;
        var body = GuardianCores.SHELL.create(server);
        if (body == null) return null;
        var position = GuardianPedestal.position(pos);
        body.refreshPositionAndAngles(position.x, position.y, position.z, 0, 0);
        if (!server.isSpaceEmpty(body)) return null;
        body.villageResident(pos, kind == 2, weathered);
        if (farm != null) body.farmDuty(farm);
        if (farm != null) sscextras.events.farm.FarmPlots.tagResident(body, farmLayoutVersion);
        if (!server.spawnEntity(body)) return null;
        resident = body.getUuid(); residentKind = 0; markDirty();
        return body;
    }
    public static void standing(ServerPlayerEntity player) {
        var pos = player.isOnGround() && !player.isSpectator() ? GuardianPedestal.beneath(player) : null;
        var current = pos != null && player.getWorld().getBlockEntity(pos) instanceof GuardianOffering offering ? offering : null;
        var state = RuneboundGuardian.state(player);
        if (current == state.pedestalBeingStocked) return;
        state.pedestalBeingStocked = null;
        if (current != null) current.start(player);
    }
    public boolean start(ServerPlayerEntity player) {
        if (world == null || !available() || hasResident() || target != null || !accepts(player) || !hasFittingSlots(player)
                || !GuardianPedestal.intact(world, pos) || player.squaredDistanceTo(GuardianPedestal.position(pos)) > 64) return false;
        if (sscextras.events.drakes.DrakeOutpostOwnership.get(player.getServer()).assignments().owner(GuardianPedestal.reservation((ServerWorld)world, pos)) != null) return false;
        if (!playerStocked() && GuardianPedestal.claimedByOther((ServerWorld)world, pos, null)) return false;
        beginFlight(player);
        return true;
    }
    public void captureFlight(ServerPlayerEntity player) {
        if (target != null) return;
        captureFitting = true; beginFlight(player);
    }
    public void cancelFlight(UUID player) {
        if (captureFitting && player.equals(target)) { target = null; captureFitting = false; sync(); }
    }
    private void beginFlight(ServerPlayerEntity player) {
        target = player.getUuid(); started = world.getTime();
        sync();
        world.playSound(null, pos, SoundEvents.BLOCK_CHAIN_PLACE, SoundCategory.BLOCKS, 1, .7f);
    }
    public static void tick(World world, BlockPos pos, BlockState state, GuardianOffering offering) {
        offering.spawnResident((ServerWorld)world);
        if (offering.target == null) return;
        var player = world.getPlayerByUuid(offering.target) instanceof ServerPlayerEntity serverPlayer ? serverPlayer : null;
        if (offering.captureFitting) {
            if (player == null || !(sscextras.events.drakes.DrakeOutpostOwnership.get(player.getServer()).assignments().owner(player.getUuid()) instanceof GuardianCaptureEvent))
                offering.cancelFlight(offering.target);
            return;
        }
        if (!offering.available() || player == null || player.getWorld() != world || !offering.accepts(player)
                || player.squaredDistanceTo(GuardianPedestal.position(pos)) > 64 || !GuardianPedestal.intact(world, pos)) {
            offering.target = null; offering.sync(); return;
        }
        if (world.getTime() - offering.started < DURATION) return;
        if (GuardianEquipment.fit(player, pos)) {
            offering.consumeSet();
            world.playSound(null, player.getBlockPos(), SoundEvents.ITEM_ARMOR_EQUIP_CHAIN, SoundCategory.PLAYERS, 1, .65f);
        }
        offering.target = null; offering.sync();
    }
    public void consumeSet() {
        placed = null;
        setDisplayed(false);
        sync();
    }
    private void setDisplayed(boolean display) {
        for (int i = 0; i < 4; i++) {
            var part = GuardianPedestal.part(pos, i);
            var state = world.getBlockState(part);
            if (state.get(GuardianPedestal.OFFERING) != display)
                world.setBlockState(part, state.with(GuardianPedestal.OFFERING, display), Block.NOTIFY_ALL);
        }
    }
    private void sync() {
        markDirty();
        if (world != null) world.updateListeners(pos, getCachedState(), getCachedState(), Block.NOTIFY_LISTENERS);
    }
    @Override public void readNbt(NbtCompound nbt) {
        super.readNbt(nbt);
        placed = null;
        if (nbt.contains("Items", net.minecraft.nbt.NbtElement.LIST_TYPE)) {
            placed = DefaultedList.ofSize(GuardianEquipment.LOCATIONS.size(), ItemStack.EMPTY);
            Inventories.readNbt(nbt, placed);
        }
        // Only clients resume the visual flight. A server reload releases the unfinished fitting.
        target = world != null && world.isClient && nbt.containsUuid("Target") ? nbt.getUuid("Target") : null;
        started = nbt.getLong("Started");
        residentKind = nbt.getInt("ResidentKind"); residentWeathered = nbt.getBoolean("ResidentWeathered");
        resident = nbt.containsUuid("Resident") ? nbt.getUuid("Resident") : null;
        farm = nbt.contains("FarmOrigin") ? new sscextras.structures.farm.FarmSite(BlockPos.fromLong(nbt.getLong("FarmOrigin"))) : null;
        farmLayoutVersion = net.minecraft.util.math.MathHelper.clamp(nbt.getInt("FarmLayoutVersion"), 1, sscextras.structures.farm.DrakeFarmLayout.VERSION);
    }
    @Override protected void writeNbt(NbtCompound nbt) {
        super.writeNbt(nbt);
        if (placed != null) Inventories.writeNbt(nbt, placed);
        if (target != null) nbt.putUuid("Target", target);
        nbt.putLong("Started", started);
        nbt.putInt("ResidentKind", residentKind); nbt.putBoolean("ResidentWeathered", residentWeathered);
        if (resident != null) nbt.putUuid("Resident", resident);
        if (farm != null) nbt.putLong("FarmOrigin", farm.origin().asLong());
        if (farm != null) nbt.putInt("FarmLayoutVersion", farmLayoutVersion);
    }
    @Override public NbtCompound toInitialChunkDataNbt() { return createNbt(); }
    @Override public BlockEntityUpdateS2CPacket toUpdatePacket() { return BlockEntityUpdateS2CPacket.create(this); }
}
