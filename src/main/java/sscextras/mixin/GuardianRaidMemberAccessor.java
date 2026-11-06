package sscextras.mixin;

import net.minecraft.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "net.minecraft.village.raid.Raid$Member")
public interface GuardianRaidMemberAccessor {
    @Accessor("type") EntityType<?> guardianEntityType();
}
