package sscextras.entities.kobold;

import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import sscextras.screen.DialogueScreenFactory;

public final class KoboldConversation extends ScreenHandler {
    public static final ExtendedScreenHandlerType<KoboldConversation> TYPE =
            new ExtendedScreenHandlerType<>((id, inventory, buf) -> new KoboldConversation(id, null, buf.readEnumConstant(WarrenRole.class)));
    private KoboldEntity speaker;
    public final WarrenRole role;

    private KoboldConversation(int id, KoboldEntity speaker, WarrenRole role) {
        super(TYPE, id);
        this.speaker = speaker;
        this.role = role;
    }

    private interface Factory extends DialogueScreenFactory, ExtendedScreenHandlerFactory {}

    static void open(ServerPlayerEntity visitor, KoboldEntity kobold) {
        visitor.openHandledScreen(new Factory() {
            @Override public Text getDisplayName() { return kobold.getDisplayName(); }
            @Override public void writeScreenOpeningData(ServerPlayerEntity player, PacketByteBuf buf) {
                buf.writeEnumConstant(kobold.role());
            }
            @Override public ScreenHandler createMenu(int id, PlayerInventory inventory, PlayerEntity player) {
                kobold.startConversation(player);
                return new KoboldConversation(id, kobold, kobold.role());
            }
        });
    }

    @Override public boolean canUse(PlayerEntity visitor) {
        return speaker != null && speaker.isAlive() && visitor.isAlive() && !visitor.isSpectator()
                && speaker.getWorld() == visitor.getWorld() && speaker.squaredDistanceTo(visitor) <= 64;
    }
    @Override public ItemStack quickMove(PlayerEntity player, int slot) { return ItemStack.EMPTY; }
    @Override public void onClosed(PlayerEntity player) {
        super.onClosed(player);
        if (speaker != null) {
            speaker.endConversation();
            speaker = null;
        }
    }
}
