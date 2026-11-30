package sscextras.client;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.InvalidateRenderStateCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.FarmlandBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.*;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.*;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;
import org.joml.Matrix4f;
import sscextras.blocks.pedestal.DrakePedestal;
import sscextras.entities.cart.CartFarming;
import sscextras.events.farm.FarmPresentation;

/** A sealed Golem Core can pick out work in the fog. All geometry and color are private to its client. */
public final class FarmSight {
    public static final int CROP = 0x75ed78, SOIL = 0xe89949, UNSEEDED = 0xffe45c;
    public static final int CART = 0x57d4ff, PEDESTAL = 0xbc93ff, FARMER = 0xac704b, PLAYER = 0xffffff, HOSTILE = 0xff3434;
    private static final Map<ChunkSectionPos, FieldMesh> fields = new HashMap<>();
    private static final Direction[] faces = Direction.values();
    private static ClientWorld world;
    private static PlayerEntity observer;
    private static ChunkSectionPos center;
    private static boolean dirty;
    private static VertexBuffer pedestalRim;
    private static Box pedestal;
    private FarmSight() { }

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(FarmSight::tick);
        ClientChunkEvents.CHUNK_LOAD.register(FarmSight::chunkChanged);
        ClientChunkEvents.CHUNK_UNLOAD.register(FarmSight::chunkChanged);
        InvalidateRenderStateCallback.EVENT.register(FarmSight::clear);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
        WorldRenderEvents.LAST.register(FarmSight::draw);
    }
    static boolean active(PlayerEntity player) { return player != null && player == observer && player.getWorld() == world; }
    private static boolean soil(BlockState state) { return state.getBlock() instanceof FarmlandBlock; }
    private static boolean irrigated(BlockState state) { return state.getFluidState().isIn(FluidTags.WATER); }

    private static final class FieldMesh {
        VertexBuffer perimeter, cells;
        boolean perimeterDirty = true, cellsDirty = true;

        void update(MinecraftClient client, ChunkSectionPos key, ChunkSection section) {
            // A block update can arrive between a client tick and a draw. Keep the last complete buffer until its replacement is uploaded.
            if (perimeterDirty) {
                var previous = perimeter;
                perimeter = section != null && section.hasAny(FarmSight::soil) ? bakePerimeter(client, key, section) : null;
                close(previous);
                perimeterDirty = false;
            }
            if (cellsDirty) {
                var previous = cells;
                cells = section != null && section.hasAny(state -> soil(state) || CartFarming.ripeCrop(state) != null)
                        ? bakeCells(client, key, section) : null;
                close(previous);
                cellsDirty = false;
            }
        }
        void release() { close(perimeter); close(cells); }
    }

    public static void blockChanged(BlockPos pos, BlockState old, BlockState next) {
        if (center == null || old == next) return;
        boolean soilChanged = soil(old) != soil(next);
        if (soilChanged || irrigated(old) != irrigated(next)) {
            // A one-block irrigation channel also depends on the soil across it, even across a section seam.
            int y = ChunkSectionPos.getSectionCoord(pos.getY());
            for (int x = ChunkSectionPos.getSectionCoord(pos.getX() - 2); x <= ChunkSectionPos.getSectionCoord(pos.getX() + 2); x++)
                for (int z = ChunkSectionPos.getSectionCoord(pos.getZ() - 2); z <= ChunkSectionPos.getSectionCoord(pos.getZ() + 2); z++) {
                    var mesh = fields.get(ChunkSectionPos.from(x, y, z));
                    if (mesh != null) { mesh.perimeterDirty = true; dirty = true; }
                }
        }
        if (soilChanged) invalidateCells(pos.up());
        if (soilChanged || CartFarming.ripeCrop(old) != null || CartFarming.ripeCrop(next) != null) invalidateCells(pos);
        if (old.isAir() != next.isAir()) {
            var below = pos.down();
            if (soil(world.getBlockState(below))) invalidateCells(below);
        }
    }
    private static void invalidateCells(BlockPos pos) {
        var mesh = fields.get(ChunkSectionPos.from(pos));
        if (mesh != null) { mesh.cellsDirty = true; dirty = true; }
    }
    private static void chunkChanged(ClientWorld changed, WorldChunk chunk) {
        if (world != changed || center == null) return;
        fields.forEach((key, mesh) -> {
            int dx = key.getSectionX() - chunk.getPos().x, dz = key.getSectionZ() - chunk.getPos().z;
            if (Math.abs(dx) > 1 || Math.abs(dz) > 1) return;
            mesh.perimeterDirty = true;
            if (dx == 0 && dz == 0) mesh.cellsDirty = true;
            dirty = true;
        });
    }
    private static void close(VertexBuffer mesh) { if (mesh != null) mesh.close(); }
    private static void clear() {
        fields.values().forEach(FieldMesh::release); fields.clear();
        close(pedestalRim); pedestalRim = null; pedestal = null;
        center = null; world = null; observer = null; dirty = false;
    }
    private static void tick(MinecraftClient client) {
        if (client.world == null || !RestrictedVision.eyeless() || RestrictedVision.crated()) {
            if (observer != null) clear();
            return;
        }
        if (!active(client.player)) clear();
        observer = client.player; world = client.world;
        var here = ChunkSectionPos.from(observer);
        if (!here.equals(center)) {
            center = here;
            fields.entrySet().removeIf(entry -> {
                var key = entry.getKey();
                if (Math.abs(key.getSectionX()-here.getSectionX()) <= 1 && Math.abs(key.getSectionY()-here.getSectionY()) <= 1
                        && Math.abs(key.getSectionZ()-here.getSectionZ()) <= 1) return false;
                entry.getValue().release(); return true;
            });
            dirty = true;
        }
        if (dirty) {
            dirty = false;
            for (int x = here.getSectionX()-1; x <= here.getSectionX()+1; x++)
                for (int z = here.getSectionZ()-1; z <= here.getSectionZ()+1; z++) {
                    var chunk = world.getChunkManager().getChunk(x, z, ChunkStatus.FULL, false);
                    for (int y = here.getSectionY()-1; y <= here.getSectionY()+1; y++) {
                        var key = ChunkSectionPos.from(x, y, z);
                        var mesh = fields.computeIfAbsent(key, ignored -> new FieldMesh());
                        if (!mesh.perimeterDirty && !mesh.cellsDirty) continue;
                        int index = world.sectionCoordToIndex(y);
                        var section = chunk != null && index >= 0 && index < chunk.getSectionArray().length ? chunk.getSection(index) : null;
                        mesh.update(client, key, section);
                    }
                }
        }
        var home = ((FarmPresentation)observer).sscExtras$sightPedestal();
        pedestal = home != null && home.getDimension().equals(world.getRegistryKey()) && world.isChunkLoaded(home.getPos())
                && DrakePedestal.intact(world, home.getPos()) ? DrakePedestal.clearance(home.getPos(), world.getBlockState(home.getPos())) : null;
        if (pedestal != null && pedestalRim == null) {
            var buffer = begin(); rim(buffer, 0, 0, 0, 1, .055f, PEDESTAL, opaqueUv(client));
            pedestalRim = upload(buffer);
        }
    }
    private static BufferBuilder begin() {
        var buffer = Tessellator.getInstance().getBuffer();
        buffer.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR_TEXTURE);
        return buffer;
    }
    private static VertexBuffer upload(BufferBuilder buffer) {
        var data = buffer.endNullable();
        if (data == null) return null;
        var mesh = new VertexBuffer(VertexBuffer.Usage.STATIC);
        mesh.bind(); mesh.upload(data); VertexBuffer.unbind();
        return mesh;
    }
    private static Vec2f opaqueUv(MinecraftClient client) {
        // The native outline shader uses only atlas alpha. The missing sprite always has opaque pixels.
        var sprite = client.getBakedModelManager().getMissingModel().getParticleSprite();
        return new Vec2f((sprite.getMinU() + sprite.getMaxU()) * .5f, (sprite.getMinV() + sprite.getMaxV()) * .5f);
    }
    private static boolean soilOrUnloaded(BlockPos pos) {
        return !world.isChunkLoaded(pos) || soil(world.getBlockState(pos));
    }
    private static boolean plotCell(BlockPos pos, BlockState state) {
        return soil(state) || irrigated(state)
                && (soilOrUnloaded(pos.west()) && soilOrUnloaded(pos.east())
                || soilOrUnloaded(pos.north()) && soilOrUnloaded(pos.south()));
    }
    private static boolean outsidePlot(BlockPos pos) {
        return world.isChunkLoaded(pos) && !plotCell(pos, world.getBlockState(pos));
    }
    private static VertexBuffer bakePerimeter(MinecraftClient client, ChunkSectionPos key, ChunkSection section) {
        var buffer = begin();
        var uv = opaqueUv(client);
        var pos = new BlockPos.Mutable();
        float width = .045f;
        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            var state = section.getBlockState(x, y, z);
            if (!soil(state) && !irrigated(state)) continue;
            pos.set(key.getMinX() + x, key.getMinY() + y, key.getMinZ() + z);
            if (!plotCell(pos, state)) continue;
            // Align the plot outline with the surrounding path and the tops of waterlogged crossings.
            float top = y + 1.004f;
            if (outsidePlot(pos.north())) strip(buffer, x, top, z, x + 1, z + width, SOIL, uv);
            if (outsidePlot(pos.south())) strip(buffer, x, top, z + 1 - width, x + 1, z + 1, SOIL, uv);
            if (outsidePlot(pos.west())) strip(buffer, x, top, z, x + width, z + 1, SOIL, uv);
            if (outsidePlot(pos.east())) strip(buffer, x + 1 - width, top, z, x + 1, z + 1, SOIL, uv);
        }
        return upload(buffer);
    }
    private static VertexBuffer bakeCells(MinecraftClient client, ChunkSectionPos key, ChunkSection section) {
        var buffer = begin(); var uv = opaqueUv(client);
        var pose = new MatrixStack(); var random = Random.create(0); var pos = new BlockPos.Mutable();
        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            var state = section.getBlockState(x, y, z);
            if (soil(state)) {
                pos.set(key.getMinX() + x, key.getMinY() + y + 1, key.getMinZ() + z);
                if (world.getBlockState(pos).isAir())
                    rim(buffer, x + .055f, y + .941f, z + .055f, .89f, .026f, UNSEEDED, uv);
                continue;
            }
            if (CartFarming.ripeCrop(state) == null) continue;
            pos.set(key.getMinX() + x, key.getMinY() + y, key.getMinZ() + z);
            if (soil(world.getBlockState(pos.down())))
                rim(buffer, x + .055f, y - .059f, z + .055f, .89f, .026f, SOIL, uv);
            var offset = state.getModelOffset(world, pos);
            pose.push(); pose.translate(x + offset.x, y + offset.y, z + offset.z);
            var model = client.getBlockRenderManager().getModel(state);
            long seed = state.getRenderingSeed(pos);
            for (int i = 0; i <= faces.length; i++) {
                random.setSeed(seed);
                for (var quad : model.getQuads(state, i == faces.length ? null : faces[i], random))
                    buffer.quad(pose.peek(), quad, (CROP >> 16) / 255f, (CROP >> 8 & 255) / 255f, (CROP & 255) / 255f,
                            LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV);
            }
            pose.pop();
        }
        return upload(buffer);
    }
    private static void rim(BufferBuilder b, float x, float y, float z, float size, float width, int color, Vec2f uv) {
        strip(b, x, y, z, x+size, z+width, color, uv);
        strip(b, x, y, z+size-width, x+size, z+size, color, uv);
        strip(b, x, y, z+width, x+width, z+size-width, color, uv);
        strip(b, x+size-width, y, z+width, x+size, z+size-width, color, uv);
    }
    private static void strip(BufferBuilder b, float x, float y, float z, float x1, float z1, int color, Vec2f uv) {
        int argb = 0xff000000 | color;
        b.vertex(x,y,z).color(argb).texture(uv.x,uv.y).next();
        b.vertex(x,y,z1).color(argb).texture(uv.x,uv.y).next();
        b.vertex(x1,y,z1).color(argb).texture(uv.x,uv.y).next();
        b.vertex(x1,y,z).color(argb).texture(uv.x,uv.y).next();
    }
    private static void draw(WorldRenderContext context) {
        if (observer == null || world != context.world()) return;
        var camera = context.camera().getPos();
        var view = context.matrixStack().peek().getPositionMatrix();
        var transform = new Matrix4f();
        var shader = GameRenderer.getRenderTypeOutlineProgram();
        RenderSystem.setShaderTexture(0, SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
        RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc(); RenderSystem.setShaderColor(1,1,1,.78f);
        RenderSystem.enableDepthTest(); RenderSystem.depthMask(false);
        RenderSystem.enablePolygonOffset(); RenderSystem.polygonOffset(-1,-1);
        try {
            for (var entry : fields.entrySet()) {
                var mesh = entry.getValue();
                if (mesh.perimeter == null && mesh.cells == null) continue;
                var key = entry.getKey();
                if (context.frustum() != null && !context.frustum().isVisible(new Box(key.getMinPos(), key.getMinPos().add(16,16,16)).expand(0, .06, 0))) continue;
                transform.set(view).translate((float)(key.getMinX()-camera.x), (float)(key.getMinY()-camera.y), (float)(key.getMinZ()-camera.z));
                if (mesh.perimeter != null) {
                    mesh.perimeter.bind(); mesh.perimeter.draw(transform, context.projectionMatrix(), shader);
                }
                if (mesh.cells != null) {
                    mesh.cells.bind(); mesh.cells.draw(transform, context.projectionMatrix(), shader);
                }
            }
            if (pedestal != null && pedestalRim != null) {
                RenderSystem.disableDepthTest();
                transform.set(view).translate((float)(pedestal.minX-camera.x), (float)(pedestal.minY-camera.y), (float)(pedestal.minZ-camera.z))
                        .scale((float)pedestal.getXLength(), 1, (float)pedestal.getZLength());
                pedestalRim.bind(); pedestalRim.draw(transform, context.projectionMatrix(), shader);
            }
        } finally {
            VertexBuffer.unbind(); RenderSystem.polygonOffset(0,0); RenderSystem.disablePolygonOffset();
            RenderSystem.enableDepthTest(); RenderSystem.depthMask(true); RenderSystem.disableBlend(); RenderSystem.setShaderColor(1,1,1,1);
        }
    }
}
