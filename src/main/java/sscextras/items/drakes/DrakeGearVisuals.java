package sscextras.items.drakes;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;

/** Read-only appearance of retained Drake equipment; inventories remain with their native owner. */
public record DrakeGearVisuals(boolean reins, boolean blinkers, boolean closed, boolean chest,
        boolean handShoes, boolean footShoes, boolean handClaws, boolean footClaws,
        boolean saddle, boolean vanillaSaddle) {
    public static DrakeGearVisuals of(PlayerEntity player) {
        return new DrakeGearVisuals(DrakeEquipment.visible(player, DrakeEquipment.REINS),
                DrakeEquipment.visible(player, DrakeEquipment.BLINDING_REIN),
                BlindingRein.closed(DrakeEquipment.equipped(player, DrakeEquipment.BLINDING_REIN)),
                DrakeEquipment.visible(player, DrakeEquipment.RIDERS_CHEST),
                DrakeShoes.visible(player, false), DrakeShoes.visible(player, true),
                DrakeEquipment.visible(player, DrakeEquipment.CLAW_TIPS), DrakeEquipment.footClawsVisible(player),
                DrakeEquipment.visible(player, DrakeEquipment.SADDLE), DrakeEquipment.saddle(player).isOf(Items.SADDLE));
    }
    public NbtCompound write() {
        var tag = new NbtCompound();
        tag.putBoolean("Reins", reins); tag.putBoolean("Blinkers", blinkers); tag.putBoolean("Closed", closed);
        tag.putBoolean("Chest", chest); tag.putBoolean("HandShoes", handShoes); tag.putBoolean("FootShoes", footShoes);
        tag.putBoolean("HandClaws", handClaws); tag.putBoolean("FootClaws", footClaws);
        tag.putBoolean("Saddle", saddle); tag.putBoolean("VanillaSaddle", vanillaSaddle);
        return tag;
    }
    public static DrakeGearVisuals read(NbtCompound tag) {
        return new DrakeGearVisuals(tag.getBoolean("Reins"), tag.getBoolean("Blinkers"), tag.getBoolean("Closed"),
                tag.getBoolean("Chest"), tag.getBoolean("HandShoes"), tag.getBoolean("FootShoes"),
                tag.getBoolean("HandClaws"), tag.getBoolean("FootClaws"), tag.getBoolean("Saddle"), tag.getBoolean("VanillaSaddle"));
    }
}
