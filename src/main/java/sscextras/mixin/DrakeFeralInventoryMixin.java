package sscextras.mixin;

import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.slot.SlotActionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.events.drakes.DrakeFeralization;

@Mixin(ClientPlayerInteractionManager.class)
public abstract class DrakeFeralInventoryMixin {
    @Inject(method = "clickSlot", at = @At("HEAD"), cancellable = true)
    private void sscExtras$foodInventory(int syncId, int slot, int button, SlotActionType action, PlayerEntity player, CallbackInfo ci) {
        if (sscextras.entities.petrification.Petrification.frozen(player)
                || !DrakeFeralization.allowInventoryClick(player, slot, button, action)) ci.cancel();
    }
    @Inject(method = {"clickCreativeStack", "dropCreativeStack"}, at = @At("HEAD"), cancellable = true)
    private void sscExtras$frozenCreativeInventory(CallbackInfo ci) {
        var player = net.minecraft.client.MinecraftClient.getInstance().player;
        if (player != null && sscextras.entities.petrification.Petrification.frozen(player)) ci.cancel();
    }
}
