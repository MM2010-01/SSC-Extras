package sscextras.items.trainer;

import java.util.List;
import net.minecraft.item.ItemStack;
import net.minecraft.util.collection.DefaultedList;
import sscextras.items.morph.AbstractMoldItem;
import sscextras.items.morph.Stretchers;
import sscextras.entities.player.training.TrainerMorphs;

/** Immutable physical loadouts. The entity owns the stacks; existing molds own all player progression. */
public enum TrainingSetKind {
    QUAD(new Piece(QuadrupedalTrainer.MOLD, TrainerMorphs.HANDS),
            new Piece(QuadrupedalTrainer.MOLD, TrainerMorphs.FEET),
            new Piece(QuadrupedalTrainer.COLLAR, TrainerMorphs.NECK)),
    DRAKE(new Piece(QuadrupedalTrainer.MOLD, TrainerMorphs.HANDS),
            new Piece(QuadrupedalTrainer.MOLD, TrainerMorphs.FEET),
            new Piece(Stretchers.NECK, TrainerMorphs.NECK),
            new Piece(Stretchers.SNOUT, Stretchers.SNOUT.locations().get(0)),
            new Piece(Stretchers.SPINE, Stretchers.SPINE.locations().get(0)));

    public record Piece(AbstractMoldItem item, AbstractMoldItem.Location location) { }
    private final List<Piece> pieces;
    TrainingSetKind(Piece... pieces) { this.pieces = List.of(pieces); }
    public List<Piece> pieces() { return pieces; }
    public static boolean trainingPiece(ItemStack stack) {
        if (!(stack.getItem() instanceof AbstractMoldItem)) return false;
        for (var kind : values()) for (var piece : kind.pieces) if (stack.isOf(piece.item())) return true;
        return false;
    }
    public DefaultedList<ItemStack> createStacks() {
        var stacks = DefaultedList.ofSize(pieces.size(), ItemStack.EMPTY);
        for (int i = 0; i < pieces.size(); i++) stacks.set(i, pieces.get(i).item.getDefaultStack());
        return stacks;
    }
}
