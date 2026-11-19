package sscextras.mixin;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.world.ChunkHolder;
import net.minecraft.server.world.ThreadedAnvilChunkStorage;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.chunk.WrapperProtoChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.structures.farm.DrakeFarmPiece;

/** Only fresh proto-to-full conversion, after neighboring feature generation has finished. */
@Mixin(ThreadedAnvilChunkStorage.class)
public abstract class FarmChunkGenerationMixin {
    @Shadow @Final private ServerWorld world;

    // convertToFullChunk's mapLeft lambda, before WorldChunk copies the proto's heightmaps and block entities.
    @Inject(method = "method_17227", at = @At("HEAD"))
    private void sscExtras$placeFarm(ChunkHolder holder, Chunk chunk, CallbackInfoReturnable<Chunk> cir) {
        if (chunk instanceof ProtoChunk proto && !(proto instanceof WrapperProtoChunk))
            DrakeFarmPiece.placeGeneratedChunk(world, proto);
    }
}
