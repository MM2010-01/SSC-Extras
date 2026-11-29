package sscextras.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.screen.MerchantScreenHandler;
import net.minecraft.village.Merchant;
import net.minecraft.village.TradeOfferList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sscextras.events.farm.FarmerTravelOffers;

@Mixin(MerchantScreenHandler.class)
public abstract class FarmMerchantScreenHandlerMixin {
    @Shadow @Final private Merchant merchant;

    @ModifyExpressionValue(method = "getRecipes", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/village/Merchant;getOffers()Lnet/minecraft/village/TradeOfferList;"))
    private TradeOfferList sscExtras$visibleTravelOffers(TradeOfferList stock) {
        return FarmerTravelOffers.visible(merchant, stock);
    }
}
