package sscextras.mixin;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(value = ModelPart.class, priority = 900)
public abstract class CarvedSocketJointMixin implements sscextras.client.CarvedSocketRenderer.Joint {
    @Unique private ModelPart carvedParent;
    @Override public ModelPart carvedParent() { return carvedParent; }
    @Override public void carvedParent(ModelPart parent) { carvedParent = parent; }
    @Inject(method="<init>",at=@At("RETURN"))
    private void carvedTree(java.util.List<ModelPart.Cuboid> cubes, java.util.Map<String,ModelPart> children, CallbackInfo ci) {
        for (var child : children.values()) ((sscextras.client.CarvedSocketRenderer.Joint)(Object)child).carvedParent((ModelPart)(Object)this);
    }
    // The optimized and vanilla renderers both pose the part before drawing its cuboids.
    @Inject(method = "rotate", at = @At("RETURN"))
    private void carvedPose(MatrixStack matrices, CallbackInfo ci) {
        sscextras.client.CarvedSocketRenderer.joint((ModelPart)(Object)this, matrices);
    }
}
