package sscextras.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.village.Merchant;
import net.minecraft.village.TradeOfferList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sscextras.events.farm.FarmerTravelOffers;

@Mixin(Merchant.class)
public interface FarmMerchantMixin {

    @ModifyExpressionValue(method = "sendOffers", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/village/Merchant;getOffers()Lnet/minecraft/village/TradeOfferList;"))
    private TradeOfferList sscExtras$visibleTravelOffers(TradeOfferList stock) {
        return FarmerTravelOffers.visible((Merchant)this, stock);
    }
}
