package sscextras.mixin;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.AnimalModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
@Mixin(AnimalModel.class)
public interface CarvedAnimalParts {
    @Invoker("getBodyParts") Iterable<ModelPart> carvedBodyParts();
}
