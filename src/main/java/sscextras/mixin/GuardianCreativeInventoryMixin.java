package sscextras.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.client.GuardianClient;

@Mixin(CreativeInventoryScreen.class)
public abstract class GuardianCreativeInventoryMixin {
    @Inject(method = "onMouseClick", at = @At("HEAD"))
    private void sscExtras$beforeCoreClick(Slot slot, int index, int button, SlotActionType action, CallbackInfo ci) {
        // A pickup while this tab is open can leave the listener's last slot snapshot empty.
        // Let vanilla see the core before lifting it, so it sends the subsequent empty slot.
        if (slot != null && ((CreativeInventoryScreen)(Object)this).isInventoryTabSelected()
                && GuardianClient.hasPlayerCore(slot.getStack()))
            MinecraftClient.getInstance().player.playerScreenHandler.sendContentUpdates();
    }
}
