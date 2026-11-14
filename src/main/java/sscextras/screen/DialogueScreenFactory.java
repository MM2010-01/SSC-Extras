package sscextras.screen;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.*;
import net.minecraft.text.Text;

/** Marks conversation menus with no inventory slots; normal menu INT and feature policy still apply. */
public interface DialogueScreenFactory extends NamedScreenHandlerFactory {
    static DialogueScreenFactory of(Text title, ScreenHandlerFactory menu) {
        return new DialogueScreenFactory() {
            @Override public Text getDisplayName() { return title; }
            @Override public ScreenHandler createMenu(int id, PlayerInventory inventory, PlayerEntity player) {
                return menu.createMenu(id, inventory, player);
            }
        };
    }
}
