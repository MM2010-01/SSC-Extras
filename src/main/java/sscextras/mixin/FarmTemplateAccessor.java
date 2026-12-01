package sscextras.mixin;

import java.util.List;
import net.minecraft.structure.StructureTemplate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(StructureTemplate.class)
public interface FarmTemplateAccessor {
    @Accessor("blockInfoLists")
    List<StructureTemplate.PalettedBlockInfoList> sscExtras$palettes();
}
