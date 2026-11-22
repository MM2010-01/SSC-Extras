package sscextras.blocks.warren;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.*;
import net.minecraft.screen.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import sscextras.entities.kobold.KoboldMorph;
import sscextras.entities.player.bodymorph.BodyMorphState;

public final class HumanityWager extends ScreenHandler {
    private final ScreenHandlerContext table;
    private final String stake;
    private boolean settled;

    public HumanityWager(int id, PlayerInventory inventory) { this(id, ScreenHandlerContext.EMPTY, null); }
    HumanityWager(int id, ScreenHandlerContext table, String stake) {
        super(HumanityTable.SCREEN, id);
        this.table = table;
        this.stake = stake;
    }
    @Override public boolean canUse(PlayerEntity player) {
        return player.isAlive() && !player.isSpectator()
                && table.get((world, pos) -> world == player.getWorld(), true)
                && canUse(table, player, HumanityTable.BLOCK);
    }
    @Override public ItemStack quickMove(PlayerEntity player, int slot) { return ItemStack.EMPTY; }

    @Override public boolean onButtonClick(PlayerEntity player, int button) {
        if (button != 0 || settled || !(player instanceof ServerPlayerEntity server)
                || player.currentScreenHandler != this || !canUse(player)) return false;
        settled = true;
        server.closeHandledScreen();
        if (stake == null || !stake.equals(HumanityTable.nextStake(server))) {
            server.sendMessage(Text.translatable("wager.ssc-extras.changed"), false);
            return false;
        }
        int die = server.getRandom().nextInt(6) + 1;
        if (die >= 4) {
            server.getInventory().offerOrDrop(new ItemStack(Items.EMERALD, HumanityTable.PRIZE));
            server.sendMessage(Text.translatable("wager.ssc-extras.win", die, HumanityTable.PRIZE), false);
        } else if (KoboldMorph.edit(server, stake, KoboldMorph.MAX)) {
            var body = BodyMorphState.get(server);
            if (body.koboldSurface(stake.equals("torso") ? KoboldMorph.MAX : body.koboldScales(),
                    stake.equals("head") ? KoboldMorph.MAX : body.koboldEyes())) body.sync(server);
            server.sendMessage(Text.translatable("wager.ssc-extras.loss", die, HumanityTable.part(stake)), false);
        }
        return true;
    }
}
