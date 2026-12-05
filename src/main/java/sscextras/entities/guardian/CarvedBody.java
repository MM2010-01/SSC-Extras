package sscextras.entities.guardian;

import java.util.UUID;
import net.minecraft.entity.*;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.network.packet.s2c.play.EntityTrackerUpdateS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import sscextras.entities.drakes.StableDrakeEntity;
import sscextras.entities.golem.CapturedMobMind;
import sscextras.entities.golem.Golem;
import sscextras.entities.petrification.Petrification;
import sscextras.items.statue.StatueCrates;

/** The vessel's anatomy and original, passive occupant travel with its existing shell inventory. */
public final class CarvedBody {
    private static final UUID SPECIES_HEALTH = UUID.fromString("2b7fd082-f8d7-48bd-9fa3-7dbc88a53dee");
    public final NbtCompound appearance;
    private UUID resident;
    private ItemStack originalMind = ItemStack.EMPTY;
    private NbtList cargo = new NbtList();
    final CarvedPedestals charging = new CarvedPedestals();

    public CarvedBody(NbtCompound appearance) { this.appearance = appearance; }
    // Native Drake and Guardian vessels retain a mind without overriding their own shape.
    boolean hasCustomShape() { return appearance.contains("Width"); }
    public static CarvedBody of(Entity entity) {
        var body = attached(entity);
        return body != null && body.hasCustomShape() ? body : null;
    }
    public static CarvedBody attached(Entity entity) {
        if (entity instanceof GuardianShellEntity shell) return shell.carved();
        // Minecraft asks for eye height while the Entity constructor is still building its CCA container.
        if (entity instanceof PlayerEntity player && ((dev.onyxstudios.cca.api.v3.component.ComponentProvider)player).getComponentContainer() != null) {
            var state = GuardianComponents.KEY.maybeGet(player).orElse(null);
            return state == null ? null : state.carved;
        }
        return null;
    }
    public static boolean canCarve(Entity target) {
        if (!(target instanceof LivingEntity body) || !Petrification.stone(body) || Golem.hasCoreSocket(body)
                || StatueCrates.packed(body) || body.hasVehicle() || body.hasPassengers()) return false;
        if (body instanceof PlayerEntity player) return !player.isCreative() && !RuneboundGuardian.state(player).detached
                && (!(player instanceof ServerPlayerEntity server) || GuardianCores.canSiphon(server));
        return body instanceof MobEntity && !(body instanceof sscextras.entities.golem.AbstractGolemEntity);
    }
    public static boolean canCarve(ServerPlayerEntity actor, Entity target) {
        return actor.getWorld() == target.getWorld() && canCarve(target)
                && (!(target instanceof ServerPlayerEntity player) || actor.getServer().isPvpEnabled() && actor.shouldDamagePlayer(player));
    }
    public static boolean carve(ServerPlayerEntity actor, Entity target) {
        if (!canCarve(actor, target) || !GuardianCores.CHISEL.inReach(actor, target)) return false;
        if (target instanceof ServerPlayerEntity player) return GuardianCores.carveOccupied(player);
        var mob = (MobEntity)target;
        GuardianShellEntity shell;
        if (mob instanceof HollowPlayerEntity hollow) shell = GuardianShellEntity.fromHollow(hollow);
        else if (mob instanceof StableDrakeEntity drake) shell = GuardianShellEntity.fromStableDrake(drake);
        else shell = prepare(mob, fromMob(mob));
        if (shell == null || !actor.getServerWorld().spawnEntity(shell)) return false;
        if (mob instanceof HollowPlayerEntity hollow) hollow.releaseInto(shell);
        else {
            var mind = CapturedMobMind.extract(mob);
            if (!mind.isEmpty()) {
                var body = shell.carved() == null ? new CarvedBody(new NbtCompound()) : shell.carved();
                body.originalMind = mind;
                shell.carved(body);
            }
            if (mob instanceof StableDrakeEntity drake) {
                shell.takeStableEquipment(drake);
                drake.releaseMount();
            } else transferMobItems(mob, shell);
        }
        mob.detachLeash(true, true);
        mob.discard();
        return true;
    }
    static GuardianShellEntity prepare(LivingEntity source, CarvedBody body) {
        var world = (ServerWorld)source.getWorld();
        var shell = GuardianCores.SHELL.create(world);
        if (shell == null) return null;
        if (!body.appearance.contains("Eye")) body.appearance.putFloat("Eye", source.getStandingEyeHeight());
        body.appearance.putFloat("MaxHealth", source.getMaxHealth());
        body.equipment(source);
        shell.carved(body);
        shell.refreshPositionAndAngles(source.getX(), source.getY(), source.getZ(), source.getYaw(), source.getPitch());
        shell.prevHeadYaw = shell.headYaw = source.headYaw;
        shell.prevBodyYaw = shell.bodyYaw = source.bodyYaw;
        shell.setCustomName(source.getName());
        shell.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(source.getMaxHealth());
        shell.setHealth(source.getHealth());
        shell.restoreEnergy(100);
        var frozen = new NbtCompound();
        Petrification.state(source).writeToNbt(frozen);
        Petrification.state(shell).readFromNbt(frozen);
        shell.bodyParts(body.appearance.getCompound("Parts"));
        return shell;
    }
    private static CarvedBody fromMob(MobEntity mob) {
        var look = new NbtCompound();
        look.putString("Species", Registries.ENTITY_TYPE.getId(mob.getType()).toString());
        look.putFloat("Width", mob.getWidth()); look.putFloat("Height", mob.getHeight());
        look.putFloat("ModelWidth", virtuoel.pehkui.util.ScaleUtils.getModelWidthScale(mob));
        look.putFloat("ModelHeight", virtuoel.pehkui.util.ScaleUtils.getModelHeightScale(mob));
        look.putString("Form", RegPlayerForms.ORIGINAL_SHIFTER.getFormID().toString());
        var entries = mob.getDataTracker().getChangedEntries();
        if (entries != null) {
            var buffer = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
            try {
                new EntityTrackerUpdateS2CPacket(0, entries).write(buffer);
                byte[] data = new byte[buffer.readableBytes()]; buffer.readBytes(data);
                look.putByteArray("Tracked", data);
            } finally { buffer.release(); }
        }
        return new CarvedBody(look);
    }
    static void putSlot(NbtList list, ItemStack stack, int index) {
        if (stack.isEmpty()) return;
        var data = stack.writeNbt(new NbtCompound());
        data.putByte("Slot", (byte)index); list.add(data);
    }
    static int slot(EquipmentSlot slot, int selected) {
        return switch (slot) {
            case MAINHAND -> selected;
            case OFFHAND -> 150;
            default -> 100 + slot.getEntitySlotId();
        };
    }
    private static void transferMobItems(MobEntity mob, GuardianShellEntity shell) {
        Inventory storage = mob instanceof InventoryOwner owner ? owner.getInventory() : mob instanceof Inventory inv ? inv : null;
        if (mob instanceof net.minecraft.entity.passive.AbstractHorseEntity horse)
            storage = ((sscextras.mixin.CarvedHorseInventoryAccessor)horse).carvedInventory();
        // Horse armor in storage slot 1 is the very same physical stack exposed as chest equipment.
        boolean sharedChest = storage != null && storage.size() > 1 && !storage.getStack(1).isEmpty()
                && storage.getStack(1) == mob.getEquippedStack(EquipmentSlot.CHEST);
        takeEquipment(mob, (slot, stack) -> putSlot(shell.inventory, stack, slot(slot, 0)));
        if (storage != null) for (int i=0; i<storage.size(); i++) {
            var stack = storage.removeStack(i);
            if (i == 1 && sharedChest) continue;
            if (i < 35) putSlot(shell.inventory, stack, i+1);
            else if (!stack.isEmpty()) shell.carved().cargo.add(stack.writeNbt(new NbtCompound()));
        }
    }
    static void takeEquipment(MobEntity mob, java.util.function.BiConsumer<EquipmentSlot, ItemStack> receive) {
        for (var slot : EquipmentSlot.values()) {
            var stack = mob.getEquippedStack(slot);
            if (stack.isEmpty()) continue;
            receive.accept(slot, stack);
            mob.equipStack(slot, ItemStack.EMPTY);
        }
    }
    void retain(UUID original, LivingEntity holder) {
        resident = original;
        follow(holder);
    }
    public UUID residentId() { return resident; }
    public void follow(LivingEntity holder) {
        if (resident != null && holder.getWorld() instanceof ServerWorld world)
            GuardianCores.trackResident(resident, world, holder.getBlockPos(), holder.getUuid());
    }
    public boolean hasOriginal() { return resident != null || !originalMind.isEmpty() || appearance.getBoolean("HasOriginal"); }
    public ItemStack releaseOriginal(ServerWorld world) {
        ItemStack result = originalMind;
        if (resident != null) result = GuardianCores.releaseResident(resident, world);
        resident = null; originalMind = ItemStack.EMPTY;
        return result;
    }
    public void destroyed(LivingEntity holder) {
        if (!(holder.getWorld() instanceof ServerWorld world)) return;
        if (resident != null) {
            var core = releaseOriginal(world);
            GuardianCores.destroyed(core, world.getServer());
        }
        GuardianCores.dropPossessions(holder, cargo, new NbtList());
    }
    public int selected() { return appearance.getInt("Selected"); }
    /** Use the animal's physical health while embodied, leaving the player's own base attribute intact. */
    public static void applySpeciesHealth(PlayerEntity player, CarvedBody body) {
        var health = player.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
        health.removeModifier(SPECIES_HEALTH);
        if (body == null || !body.appearance.contains("Species") || !body.appearance.contains("MaxHealth")) return;
        double difference = body.appearance.getFloat("MaxHealth") - health.getBaseValue();
        if (difference != 0) health.addTemporaryModifier(new net.minecraft.entity.attribute.EntityAttributeModifier(
                SPECIES_HEALTH, "Carved animal health", difference, net.minecraft.entity.attribute.EntityAttributeModifier.Operation.ADDITION));
    }
    void equipment(LivingEntity source) {
        var slots = new NbtCompound();
        for (var slot : EquipmentSlot.values()) {
            var actual = source.getEquippedStack(slot);
            if (actual.isEmpty()) continue;
            var visual = new ItemStack(actual.getItem());
            for (String key : java.util.List.of("display", "Trim", "CustomModelData"))
                if (actual.hasNbt() && actual.getNbt().contains(key)) visual.setSubNbt(key, actual.getNbt().get(key).copy());
            slots.put(slot.getName(), visual.writeNbt(new NbtCompound()));
        }
        appearance.put("Gear", slots);
    }
    public NbtCompound visual() {
        var result = appearance.copy();
        result.putBoolean("HasOriginal", resident != null || !originalMind.isEmpty());
        return result;
    }
    public NbtCompound write() {
        var tag = new NbtCompound();
        tag.put("Look", appearance.copy());
        if (resident != null) tag.putUuid("Resident", resident);
        if (!originalMind.isEmpty()) tag.put("Mind", originalMind.writeNbt(new NbtCompound()));
        if (!cargo.isEmpty()) tag.put("Cargo", cargo.copy());
        return tag;
    }
    public static CarvedBody read(NbtCompound tag) {
        if (!tag.contains("Look", NbtElement.COMPOUND_TYPE)) return null;
        var body = new CarvedBody(tag.getCompound("Look"));
        body.resident = tag.containsUuid("Resident") ? tag.getUuid("Resident") : null;
        body.originalMind = ItemStack.fromNbt(tag.getCompound("Mind"));
        body.cargo = tag.getList("Cargo", NbtElement.COMPOUND_TYPE);
        return body;
    }
}
