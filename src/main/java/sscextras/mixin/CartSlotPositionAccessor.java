package sscextras.mixin;

import net.minecraft.screen.slot.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Client layout only; retains the native slot objects, IDs and drag/sync ownership. */
@Mixin(Slot.class)
public interface CartSlotPositionAccessor {
    @Mutable @Accessor("x") void sscExtras$cartX(int value);
    @Mutable @Accessor("y") void sscExtras$cartY(int value);
}
