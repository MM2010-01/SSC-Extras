package sscextras.blocks.pedestal;

import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import sscextras.entities.player.bodymorph.*;
import sscextras.items.collar.*;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.events.drakes.DrakeLeashing;
import sscextras.events.AssignedNpcEvent;
import sscextras.events.VillagerWork;
import sscextras.events.farm.FarmConversions;
import sscextras.events.farm.FarmText;
import sscextras.structures.farm.FarmSite;
import sscextras.structures.farm.FarmStalls;
import sscextras.items.goggles.HypnoGoggles;
import sscextras.entities.player.*;
import sscextras.items.trainer.*;
import sscextras.entities.golem.DrakeGolem;
import sscextras.entities.golem.DrakeGolemBody;
import sscextras.entities.golem.Golem;
import sscextras.items.potions.SizePotion;
import sscextras.items.morph.Clawthorn;
import sscextras.items.morph.Stretchers;
import sscextras.blocks.fluids.MorphableFluid;

/** Native block-entity persistence owns the captive/checkpoint; native anatomy and accessory owners retain all gains. */
public final class CursedPedestalBlockEntity extends BlockEntity {
    public static final BlockEntityType<CursedPedestalBlockEntity> TYPE = FabricBlockEntityTypeBuilder
            .create(CursedPedestalBlockEntity::new, CursedDrakePedestal.BLOCK).build();
    public static final int GOGGLES = 7, TUBE = 8, CLAWTHORN = 9, POTION = 10, TRAINING = 11;
    public static final int ENLARGE = 12, SHRINK = 13;
    public static final int FIT_TICKS = 60, TUBE_TICKS = 40, FEED_TICKS = 120, DOSE_TICKS = MorphableFluid.DOSE_INTERVAL;
    public static final int FRUIT_TRAVEL_TICKS = FEED_TICKS - 20, LIQUID_TRAVEL_TICKS = DOSE_TICKS - 20;
    public static final net.minecraft.util.Identifier CONTROL = DrakeGolem.id("cursed_pedestal");
    private UUID captive, caretaker;
    private boolean praised, volunteerTrial;
    private int action, actionTicks;
    private Session session;

    public CursedPedestalBlockEntity(BlockPos pos, BlockState state) { super(TYPE, pos, state); }
    public static void register() { Registry.register(Registries.BLOCK_ENTITY_TYPE, DrakeGolem.id("cursed_drake_pedestal"), TYPE); }
    public UUID captive() { return captive; }
    public int action() { return action; }
    public int actionTicks() { return actionTicks; }
    private static boolean compatibleBody(ServerPlayerEntity player) {
        return Stretchers.originalBody(player) && !Golem.hasCoreSocket(player) && !SscTransforms.transforming(player);
    }
    public static boolean eligible(ServerPlayerEntity player) {
        // The saved anatomy can already be complete before SSC updates the form identity.
        if (!compatibleBody(player) || MoldedDrake.complete(player) || MoldedDrake.anatomyComplete(player)
                || player.isCreative() || !Collars.canAutoEquip(player) || DrakeLeashing.attached(player)
                || !PlayerControl.available(player) || PlayerControl.active(player)
                || !HypnoGoggles.CURSED.canForceFit(player)) return false;
        var missing = PedestalFitting.missing(player);
        return missing.stream().allMatch(ItemStack::isEmpty) || TrainerLoot.canEquipFromMob(player, TrainingSetKind.DRAKE, missing);
    }
    public boolean capture(ServerPlayerEntity player) {
        return capture(player, null);
    }
    /** The farmer hands off a physically escorted volunteer after releasing the lead and slab reservation. */
    public boolean captureVolunteer(ServerPlayerEntity player, UUID guide) {
        return guide != null && PlayerMind.enabled(player) && capture(player, guide);
    }
    private boolean capture(ServerPlayerEntity player, UUID guide) {
        if (!(world instanceof ServerWorld) || player.getWorld() != world || captive != null || !eligible(player)
                || DrakePedestal.restPosition(player, pos) == null) return false;
        var next = new Session(player);
        if (!next.start()) { next.finish(); return false; }
        captive = player.getUuid(); caretaker = guide; volunteerTrial = guide != null;
        action = actionTicks = 0; session = next; markDirty();
        hint(player, "capture"); sound(SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE, .65f);
        return true;
    }
    public void tick() {
        if (!(world instanceof ServerWorld server) || captive == null) return;
        var player = server.getServer().getPlayerManager().getPlayer(captive);
        if (player == null || player.isDisconnected()) { suspend(); return; }
        if (!player.isAlive() || player.isCreative() || player.isSpectator() || player.getWorld() != world
                || !compatibleBody(player) || !DrakePedestal.intact(world, pos) || volunteerTrial && !PlayerMind.enabled(player)
                || player.squaredDistanceTo(DrakePedestal.position(pos, getCachedState())) > 9) { release(); return; }
        // Completion during this course still leads to sizing. A stale form or lost mold
        // must never leave the wearer in an endless Morphable feeding loop.
        if (!MoldedDrake.complete(player) && (MoldedDrake.anatomyComplete(player)
                || action == TRAINING && actionTicks == 0 && !PedestalFitting.fullyFitted(player))) {
            release(); return;
        }
        if (session != null && session.player != player) suspend();
        if (session == null) {
            session = new Session(player);
            if (!session.start()) { suspend(); return; }
        }
        if (!session.fitting.hold(pos, action, actionTicks, true)) { suspend(); return; }
        if (PlayerMind.enabled(player) && PlayerMind.baseInt(player).compareTo(IntLevel.DUMB) <= 0) {
            var head = HypnoGoggles.stacks(player);
            for (int i = 0; i < head.size(); i++) {
                if (head.get(i).isOf(HypnoGoggles.CURSED) && AccessoryEquipment.clear(player, AccessoryEquipment.slots(),
                        HypnoGoggles.group(), HypnoGoggles.slot(), i, removed -> {})) {
                    Announce.formChangeIgnoreInt(player, Text.translatable("message.ssc-extras.cursed_pedestal.program_complete"));
                    break;
                }
            }
        }
        session.attend();
        if (!session.fitting.extended()) return;
        if (action >= POTION && MoldedDrake.complete(player)) {
            if (SizePotion.changing(player)) return;
            var dose = SizePotion.towardHeight(player, DrakeGolemBody.HEIGHT);
            if (dose == null) {
                if (volunteerTrial && HypnoGoggles.stacks(player).stream().anyMatch(stack -> stack.isOf(HypnoGoggles.CURSED))) return;
                var farm = session.farm;
                hint(player, "released");
                release();
                if (farm != null) FarmConversions.beginChamber(player, farm);
                return;
            }
            int next = dose == SizePotion.ENLARGING ? ENLARGE : SHRINK;
            if (action != next) {
                action = next; actionTicks = 0;
                hint(player, next == ENLARGE ? "enlarging" : "shrinking");
            }
            var bottle = dose.bottle();
            actionTicks++;
            PlayerConsumption.chew(player, bottle, actionTicks - LIQUID_TRAVEL_TICKS);
            if (actionTicks >= DOSE_TICKS) {
                bottle.finishUsing(world, player);
                actionTicks = 0;
            }
            markDirty();
            return;
        } else if (action == ENLARGE || action == SHRINK) {
            action = TRAINING; actionTicks = 0;
        }
        if (actionTicks == 0 && action >= GOGGLES && action <= POTION) hint(player,
                action == GOGGLES ? "goggles" : action == TUBE ? "tube" : action == CLAWTHORN ? "clawthorn" : "potion");
        actionTicks++; markDirty();
        if (action < GOGGLES && actionTicks >= FIT_TICKS) {
            if (!PedestalFitting.fit(player, action, player.getInventory()::offerOrDrop)) { release(); return; }
            sound(SoundEvents.ITEM_ARMOR_EQUIP_IRON, 1); advance();
        } else if (action == GOGGLES && actionTicks >= FIT_TICKS) {
            if (!HypnoGoggles.CURSED.forceFit(player)) { release(); return; }
            sound(SoundEvents.ITEM_ARMOR_EQUIP_IRON, .8f); advance();
        } else if (action == TUBE && actionTicks >= TUBE_TICKS) {
            sound(SoundEvents.BLOCK_PISTON_EXTEND, .7f); advance();
        } else if (action == CLAWTHORN || action == POTION) {
            var serving = action == CLAWTHORN ? Clawthorn.ITEM.getDefaultStack() : MorphTraining.potion(Items.POTION);
            int travel = action == CLAWTHORN ? FRUIT_TRAVEL_TICKS : LIQUID_TRAVEL_TICKS;
            PlayerConsumption.chew(player, serving, actionTicks - travel);
            if (actionTicks >= (action == CLAWTHORN ? FEED_TICKS : DOSE_TICKS)) {
                if (action == CLAWTHORN) {
                    if (Claws.GROWING.canGrow(player)) Clawthorn.ITEM.feedGrowth(player, player, serving);
                    else PlayerConsumption.eaten(player, player, serving);
                } else serving.finishUsing(world, player); // Internal reservoir: no inventory item is borrowed or duplicated.
                advance();
            }
        } else if (action == TRAINING) {
            if (actionTicks % 20 == 0) PlayerConsumption.chew(player, MorphTraining.potion(Items.POTION), actionTicks);
            if (actionTicks >= DOSE_TICKS) {
                MorphTraining.potion(Items.POTION).finishUsing(world, player);
                actionTicks = 0; markDirty();
            }
        }
    }
    private void advance() { action++; actionTicks = 0; markDirty(); }
    private void sound(SoundEvent sound, float pitch) { world.playSound(null, pos, sound, SoundCategory.BLOCKS, .7f, pitch); }
    private static void hint(ServerPlayerEntity player, String key) {
        Announce.formChange(player, Text.translatable("message.ssc-extras.cursed_pedestal." + key));
    }
    private void suspend() { if (session != null) session.finish(); session = null; }
    public void release() { suspend(); captive = caretaker = null; praised = volunteerTrial = false; action = actionTicks = 0; markDirty(); }
    @Override public void markRemoved() { suspend(); super.markRemoved(); }
    @Override protected void writeNbt(NbtCompound tag) {
        super.writeNbt(tag);
        if (captive != null) tag.putUuid("Captive", captive);
        if (caretaker != null) tag.putUuid("Caretaker", caretaker);
        if (praised) tag.putBoolean("Praised", true);
        if (volunteerTrial) tag.putBoolean("VolunteerTrial", true);
        tag.putInt("Action", action); tag.putInt("ActionTicks", actionTicks);
    }
    @Override public void readNbt(NbtCompound tag) {
        suspend(); super.readNbt(tag);
        captive = tag.containsUuid("Captive") ? tag.getUuid("Captive") : null;
        caretaker = tag.containsUuid("Caretaker") ? tag.getUuid("Caretaker") : null;
        praised = tag.getBoolean("Praised");
        volunteerTrial = tag.getBoolean("VolunteerTrial");
        action = Math.max(0, Math.min(SHRINK, tag.getInt("Action")));
        actionTicks = Math.max(0, Math.min(FEED_TICKS, tag.getInt("ActionTicks")));
    }
    private final class Session extends AssignedNpcEvent {
        private final ServerPlayerEntity player;
        private final PedestalFitting fitting;
        private final FarmSite farm;
        private VillagerEntity farmer;
        private long nextSearch;
        Session(ServerPlayerEntity player) {
            this.player = player;
            fitting = new PedestalFitting(player, CONTROL, this);
            farm = FarmSite.containing(player.getServerWorld(), pos);
        }
        boolean start() {
            if (!reserve(DrakeOutpostOwnership.get(player.getServer()).assignments(),
                    List.of(player.getUuid(), GuardianPedestal.reservation(player.getServerWorld(), pos)))) return false;
            if (!fitting.hold(pos, action, actionTicks, true)) return false;
            resume(); return true;
        }
        void attend() {
            if (farm == null) return;
            if (farmer != null && (farmer.isRemoved() || !farmer.isAlive() || farmer.getCustomer() != null)) {
                releaseFarmer();
                farmer = null;
            }
            if (farmer == null) {
                if (world.getTime() < nextSearch) return;
                nextSearch = world.getTime() + 20;
                var residents = FarmConversions.residents(player.getServerWorld(), farm);
                residents.sort(java.util.Comparator.comparingDouble(v -> v.getUuid().equals(caretaker) ? -1 : v.squaredDistanceTo(player)));
                for (var candidate : residents) {
                    if (!VillagerWork.canCarryProp(candidate)) continue;
                    if (!reserve(DrakeOutpostOwnership.get(player.getServer()).assignments(), List.of(candidate.getUuid()))) continue;
                    farmer = candidate;
                    if (!farmer.getUuid().equals(caretaker)) praised = false;
                    caretaker = farmer.getUuid();
                    markDirty();
                    break;
                }
                if (farmer == null) return;
            }
            var facing = getCachedState().get(DrakePedestal.FACING);
            var front = DrakePedestal.position(pos, getCachedState()).add(facing.getOffsetX() * 2.5, 0, facing.getOffsetZ() * 2.5);
            if (!VillagerWork.walk(farmer, front, .85, true)) return;
            for (var gate : FarmStalls.exitGates(player.getServerWorld(), pos)) VillagerWork.openGate(farmer, gate);
            farmer.getLookControl().lookAt(player);
            if (!praised && farmer.canSee(player)) {
                FarmText.chat(player, "pedestal_crouch");
                FarmText.chat(player, "pedestal_praise");
                FarmText.chat(player, "pedestal_tail_wag");
                praised = true;
                markDirty();
            }
        }
        private void releaseFarmer() {
            if (farmer != null && owns(farmer.getUuid())) {
                VillagerWork.releaseWorker(farmer);
                releaseParticipant(farmer.getUuid());
            }
        }
        @Override protected void releaseParticipants() { fitting.close(); releaseFarmer(); }
    }
}
