package sscextras.items.trainer;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.loot.LootPool;
import net.minecraft.loot.LootTable;
import net.minecraft.loot.entry.LootTableEntry;
import net.minecraft.loot.provider.number.ConstantLootNumberProvider;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import sscextras.items.loot.ConfiguredLootChance;
import sscextras.items.collar.AccessoryEquipment;
import sscextras.items.collar.Collars;
import sscextras.items.collar.CleansedEquipment;
import sscextras.items.collar.RootChestCondition;
import static sscextras.items.trainer.QuadrupedalTrainer.*;
import sscextras.entities.player.training.TrainerMorphs;
import sscextras.entities.player.training.TrainerState;

/** A single chest roll supplies the complete set. Existing item stacks own all loot. */
public final class TrainerLoot {
    private TrainerLoot() { }
    public static void addPool(LootTable.Builder table) {
        table.pool(LootPool.builder().rolls(ConstantLootNumberProvider.create(1))
                .conditionally(() -> RootChestCondition.INSTANCE)
                .conditionally(() -> new ConfiguredLootChance("cursedTrainerLootChance"))
                .with(LootTableEntry.builder(id("cursed_trainer_set"))));
    }
    public static boolean equipCarried(PlayerEntity player) {
        if (!(player instanceof ServerPlayerEntity serverPlayer) || !Collars.canAutoEquip(player)) return false;
        var sources = new ArrayList<ItemStack>();
        for (int i = 0; i < player.getInventory().size(); i++) sources.add(player.getInventory().getStack(i));
        boolean fitted = tryEquip(serverPlayer, sources);
        if (fitted) player.getInventory().markDirty();
        return fitted;
    }
    public static boolean openedContainer(ServerPlayerEntity player) {
        var slots = player.currentScreenHandler.slots.stream()
                .filter(slot -> slot.inventory != player.getInventory() && slot.canTakeItems(player)).toList();
        if (!tryEquip(player, slots.stream().map(slot -> slot.getStack()).toList())) return false;
        slots.forEach(slot -> slot.markDirty()); player.currentScreenHandler.sendContentUpdates();
        return true;
    }
    public static boolean tryEquip(ServerPlayerEntity player, List<ItemStack> sources) {
        if (!canAutoFit(player)) return false;
        var locations = new ArrayList<Integer>();
        var selected = new ArrayList<ItemStack>();
        var counts = new java.util.IdentityHashMap<ItemStack, Integer>();
        var state = TrainerState.get(player);
        boolean refitting = equipment(player) != 0 || state.handsTicks() > 0 || state.feetTicks() > 0;
        boolean individual = !hasCompleteSet(sources);
        for (int location : automaticOrder(player)) {
            if (individual && !refitting && location == NECK) continue;
            if (!equipped(player, location, false).isEmpty()) continue;
            // Automatic loot never displaces the player's currently worn gear.
            var slots = stacks(player, location);
            if (slots.isEmpty() || slots.stream().anyMatch(stack -> !stack.isEmpty())) {
                if (refitting || individual) continue;
                return false;
            }
            ItemStack found = null;
            for (var source : sources) if (source.isOf(location == NECK ? COLLAR : MOLD)
                    && !CleansedEquipment.isCleansed(source)
                    && source.getCount() > counts.getOrDefault(source, 0)) { found = source; break; }
            if (found == null) {
                if (refitting || individual) continue;
                return false;
            }
            if (fit(player, location) != Fit.SUITABLE && (refitting || individual)) continue;
            locations.add(location);
            selected.add(found); counts.merge(found, 1, Integer::sum);
        }
        var body = locations.stream().map(location -> fit(player, location))
                .filter(value -> value != Fit.SUITABLE).findFirst().orElse(Fit.SUITABLE);
        if (locations.isEmpty()) return false;
        if (body != Fit.SUITABLE || complete(player)) {
            var form = net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils.getPlayerForm(player).getFormID();
            if (!form.equals(state.autoRejectedForm)) {
                reject(player, body == Fit.SUITABLE ? Fit.FERAL : body); state.autoRejectedForm = form;
            }
            return false;
        }
        state.autoRejectedForm = null;
        for (int i = 0; i < locations.size(); i++) {
            if (!equipPiece(player, locations.get(i), selected.get(i))) { refresh(player); return false; }
        }
        refresh(player);
        player.sendMessage(Text.translatable(fullSet(player) ? "message.ssc-extras.trainer.auto_equipped"
                : "message.ssc-extras.trainer.refitted"), false);
        player.getWorld().playSound(null, player.getBlockPos(), SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE,
                player.getSoundCategory(), 1, .65f);
        return true;
    }

    private static boolean hasCompleteSet(List<ItemStack> sources) {
        int molds = 0;
        boolean support = false;
        var counted = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<ItemStack, Boolean>());
        for (var source : sources) {
            if (!counted.add(source) || CleansedEquipment.isCleansed(source)) continue;
            if (source.isOf(MOLD)) molds += source.getCount();
            else if (source.isOf(COLLAR)) support = true;
        }
        return molds >= 2 && support;
    }

    /** Armor chooses a preference, not an equip restriction; unavailable limbs fall back to the other pair. */
    private static int[] automaticOrder(ServerPlayerEntity player) {
        boolean chest = !player.getEquippedStack(EquipmentSlot.CHEST).isEmpty();
        boolean legs = !player.getEquippedStack(EquipmentSlot.LEGS).isEmpty()
                || !player.getEquippedStack(EquipmentSlot.FEET).isEmpty();
        boolean feetFirst = chest || !legs;
        return feetFirst ? new int[]{FEET, HANDS, NECK} : new int[]{HANDS, FEET, NECK};
    }

    /** Explicit item use can fit one pair, including after completion or collar loss. */
    public static boolean equipHeld(ServerPlayerEntity player, ItemStack stack) {
        if (!stack.isOf(MOLD) && !stack.isOf(COLLAR)) return false;
        Fit rejected = null;
        for (int location : stack.isOf(COLLAR) ? new int[]{NECK} : new int[]{HANDS, FEET}) {
            var available = stacks(player, location);
            if (available.isEmpty() || available.stream().anyMatch(s -> !s.isEmpty())) continue;
            var body = fit(player, location);
            if (body != Fit.SUITABLE) { rejected = body; continue; }
            if (!equipPiece(player, location, stack)) return false;
            refresh(player);
            player.getWorld().playSound(null, player.getBlockPos(), SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE,
                    player.getSoundCategory(), 1, .65f);
            return true;
        }
        if (rejected != null) reject(player, rejected);
        return false;
    }

    private static boolean canAutoFit(ServerPlayerEntity player) {
        return Collars.canAutoEquip(player) && !fullSet(player) && !complete(player)
                && !sscextras.entities.player.PlayerStance.quadrupedal(player);
    }

    /** Mob policy: indexed hand pair, foot pair, support. Native armor is never touched. */
    public static boolean canEquipFromMob(ServerPlayerEntity player, List<ItemStack> pieces) {
        return canEquipFromMob(player, TrainingSetKind.QUAD, pieces);
    }

    public static boolean canEquipFromMob(ServerPlayerEntity player, TrainingSetKind kind, List<ItemStack> pieces) {
        if (player.isCreative() || pieces.size() != kind.pieces().size()) return false;
        if (kind == TrainingSetKind.QUAD) {
            if (!canAutoFit(player)) return false;
        } else {
            if (!Collars.canAutoEquip(player) || !sscextras.items.morph.Stretchers.originalBody(player)
                    || sscextras.entities.player.bodymorph.MoldedDrake.complete(player)) return false;
            // Finished QUAD and an existing all-fours stance do not finish the draconic anatomy.
            if (kind.pieces().stream().allMatch(piece -> piece.item().equipped(player).stream()
                    .anyMatch(worn -> worn.location().equals(piece.location())))) return false;
        }
        boolean remaining = false;
        for (int i = 0; i < pieces.size(); i++) {
            var source = pieces.get(i);
            if (source.isEmpty()) continue;
            remaining = true;
            var piece = kind.pieces().get(i);
            if (!source.isOf(piece.item()) || CleansedEquipment.isCleansed(source) || !fits(player, piece)) return false;
            var slots = piece.item().stacks(player, piece.location());
            if (slots.isEmpty() || slots.stream().anyMatch(TrainerLoot::protectedArmor)) return false;
        }
        return remaining;
    }

    private static boolean fits(ServerPlayerEntity player, TrainingSetKind.Piece piece) {
        if (piece.item() instanceof TrainerItem) {
            int location = piece.location().equals(TrainerMorphs.HANDS) ? HANDS
                    : piece.location().equals(TrainerMorphs.FEET) ? FEET : NECK;
            if (fit(player, location) != Fit.SUITABLE) return false;
        } else if (!piece.item().eligible(player, piece.location())) return false;
        return sscextras.entities.player.bodymorph.BodyMorphs.canFit(player, piece.item().targets(piece.location()));
    }

    private static boolean protectedArmor(ItemStack stack) {
        return !stack.isEmpty() && net.onixary.shapeShifterCurseFabric.additional_power.IsMorphScaleItemCondition.MSI_condition(null, stack);
    }

    /** Verified writes consume the mob's own stacks; partial failure leaves the rest with it. */
    public static boolean equipFromMob(ServerPlayerEntity player, List<ItemStack> pieces) {
        return equipFromMob(player, TrainingSetKind.QUAD, pieces);
    }

    public static boolean equipFromMob(ServerPlayerEntity player, TrainingSetKind kind, List<ItemStack> pieces) {
        return equipFromMob(player, kind, pieces, stack -> player.dropItem(stack, true, false));
    }
    public static boolean equipFromMob(ServerPlayerEntity player, TrainingSetKind kind, List<ItemStack> pieces,
            java.util.function.Consumer<ItemStack> drop) {
        if (!canEquipFromMob(player, kind, pieces)) return false;
        boolean changed = false;
        var io = AccessoryEquipment.slots();
        for (int i = 0; i < pieces.size(); i++) {
            var source = pieces.get(i);
            if (source.isEmpty()) continue;
            var piece = kind.pieces().get(i);
            if (!fits(player, piece)) break;
            var location = piece.location();
            var slots = piece.item().stacks(player, location);
            for (int index = 0; index < slots.size(); index++) {
                if (protectedArmor(slots.get(index)) || !AccessoryEquipment.clear(player, io,
                        location.activeGroup(), location.activeSlot(), index, drop)) {
                    refresh(player); return changed;
                }
            }
            if (!equipPiece(player, piece, source, drop)) break;
            changed = true;
        }
        refresh(player);
        return changed;
    }

    private static boolean equipPiece(ServerPlayerEntity player, int location, ItemStack source) {
        return equipPiece(player, location, source, player.getInventory()::offerOrDrop);
    }

    private static boolean equipPiece(ServerPlayerEntity player, int location, ItemStack source,
                                      java.util.function.Consumer<ItemStack> displaced) {
        return equipPiece(player, TrainingSetKind.QUAD.pieces().get(Integer.numberOfTrailingZeros(location)), source, displaced);
    }

    private static boolean equipPiece(ServerPlayerEntity player, TrainingSetKind.Piece piece, ItemStack source,
                                      java.util.function.Consumer<ItemStack> displaced) {
        var template = source.copyWithCount(1); binding(template, true);
        var location = piece.location();
        var fitted = AccessoryEquipment.forceEquip(player, location.activeGroup(), location.activeSlot(), template,
                stack -> stack.isOf(template.getItem()), displaced);
        if (fitted == null || !fitted.changed()) return false;
        // Consume only a verified write. No duplicate inventory or rollback state.
        source.decrement(1);
        piece.item().onEquip(fitted.stack(), player, location.data(fitted.index()));
        return true;
    }
}
