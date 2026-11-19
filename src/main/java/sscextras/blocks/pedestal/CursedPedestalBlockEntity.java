package sscextras.blocks.pedestal;

import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.*;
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
import sscextras.events.AssignedNpcEvent;
import sscextras.items.goggles.HypnoGoggles;
import sscextras.entities.player.*;
import sscextras.items.trainer.*;
import sscextras.entities.golem.DrakeGolem;
import sscextras.entities.golem.DrakeGolemBody;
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
    public static final net.minecraft.util.Identifier CONTROL = DrakeGolem.id("cursed_pedestal");
    private UUID captive;
    private int action, actionTicks;
    private Session session;

    public CursedPedestalBlockEntity(BlockPos pos, BlockState state) { super(TYPE, pos, state); }
    public static void register() { Registry.register(Registries.BLOCK_ENTITY_TYPE, DrakeGolem.id("cursed_drake_pedestal"), TYPE); }
    public UUID captive() { return captive; }
    public int action() { return action; }
    public int actionTicks() { return actionTicks; }
    public static boolean eligible(ServerPlayerEntity player) {
        if (player.isCreative() || !Collars.canAutoEquip(player) || !Stretchers.originalBody(player)
                || MoldedDrake.complete(player) || !PlayerControl.available(player) || PlayerControl.active(player)
                || !HypnoGoggles.CURSED.canForceFit(player)) return false;
        var missing = PedestalFitting.missing(player);
        return missing.stream().allMatch(ItemStack::isEmpty) || TrainerLoot.canEquipFromMob(player, TrainingSetKind.DRAKE, missing);
    }
    public boolean capture(ServerPlayerEntity player) {
        if (!(world instanceof ServerWorld) || captive != null || !eligible(player)
                || DrakePedestal.restPosition(player, pos) == null) return false;
        var next = new Session(player);
        if (!next.start()) { next.finish(); return false; }
        captive = player.getUuid(); action = actionTicks = 0; session = next; markDirty();
        hint(player, "capture"); sound(SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE, .65f);
        return true;
    }
    public void tick() {
        if (!(world instanceof ServerWorld server) || captive == null) return;
        var player = server.getServer().getPlayerManager().getPlayer(captive);
        if (player == null || player.isDisconnected()) { suspend(); return; }
        if (!player.isAlive() || player.isCreative() || player.isSpectator() || player.getWorld() != world
                || !Stretchers.originalBody(player) || !DrakePedestal.intact(world, pos)
                || player.squaredDistanceTo(DrakePedestal.position(pos, getCachedState())) > 9) { release(); return; }
        if (session != null && session.player != player) suspend();
        if (session == null) {
            session = new Session(player);
            if (!session.start()) { suspend(); return; }
        }
        if (!session.fitting.hold(pos, action, actionTicks, true)) { suspend(); return; }
        if (!session.fitting.extended()) return;
        if (action >= POTION && MoldedDrake.complete(player)) {
            if (SizePotion.changing(player)) return;
            var dose = SizePotion.towardHeight(player, DrakeGolemBody.HEIGHT);
            if (dose == null) { hint(player, "released"); release(); return; }
            int next = dose == SizePotion.ENLARGING ? ENLARGE : SHRINK;
            if (action != next) {
                action = next; actionTicks = 0;
                hint(player, next == ENLARGE ? "enlarging" : "shrinking");
            }
            var bottle = dose.bottle();
            if (++actionTicks >= DOSE_TICKS - 20) PlayerConsumption.chew(player, bottle, actionTicks);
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
            // The serving reaches the real mouth only at the end of the visible transit.
            int transit = action == CLAWTHORN ? FEED_TICKS : DOSE_TICKS;
            if (actionTicks >= transit - 20) PlayerConsumption.chew(player, serving, actionTicks);
            if (actionTicks >= transit) {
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
        player.sendMessage(Text.translatable("message.ssc-extras.cursed_pedestal." + key), false);
    }
    private void suspend() { if (session != null) session.finish(); session = null; }
    public void release() { suspend(); captive = null; action = actionTicks = 0; markDirty(); }
    @Override public void markRemoved() { suspend(); super.markRemoved(); }
    @Override protected void writeNbt(NbtCompound tag) {
        super.writeNbt(tag);
        if (captive != null) tag.putUuid("Captive", captive);
        tag.putInt("Action", action); tag.putInt("ActionTicks", actionTicks);
    }
    @Override public void readNbt(NbtCompound tag) {
        suspend(); super.readNbt(tag);
        captive = tag.containsUuid("Captive") ? tag.getUuid("Captive") : null;
        action = Math.max(0, Math.min(SHRINK, tag.getInt("Action")));
        actionTicks = Math.max(0, Math.min(FEED_TICKS, tag.getInt("ActionTicks")));
    }
    private final class Session extends AssignedNpcEvent {
        private final ServerPlayerEntity player;
        private final PedestalFitting fitting;
        Session(ServerPlayerEntity player) { this.player = player; fitting = new PedestalFitting(player, CONTROL, this); }
        boolean start() {
            if (!reserve(DrakeOutpostOwnership.get(player.getServer()).assignments(),
                    List.of(player.getUuid(), GuardianPedestal.reservation(player.getServerWorld(), pos)))) return false;
            if (!fitting.hold(pos, action, actionTicks, true)) return false;
            resume(); return true;
        }
        @Override protected void releaseParticipants() { fitting.close(); }
    }
}
