package sscextras.client;

import sscextras.entities.golem.Golem;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.client.rendering.v1.*;
import net.fabricmc.fabric.api.resource.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.*;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.resource.*;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import sscextras.entities.guardian.*;
import java.util.*;
import sscextras.blocks.pedestal.GuardianOffering;
import sscextras.items.guardian.GuardianSpawnEgg;
import sscextras.events.guardian.GuardianRitual;
import sscextras.events.guardian.GuardianVillages;
import sscextras.items.guardian.GuardianEquipment;
import sscextras.items.inventory.NestedItemStacks;
import sscextras.items.inventory.TrackedItemLocations;

public final class GuardianClient {
    private record Threat(UUID villager, UUID attacker, long until) { }
    private static final List<Threat> THREATS = new ArrayList<>();
    private static final Set<UUID> cursorChecks = new HashSet<>();
    private static final NestedItemStacks.IdentityScanner CURSOR_CORES = TrackedItemLocations.coreScanner();
    private static Entity owner;
    private static boolean detached, freeLook, independentLook;
    private static Perspective previous;
    public static float yaw, pitch;
    private GuardianClient() { }
    public static boolean hasPlayerCore(ItemStack stack) {
        return !CURSOR_CORES.scan(stack).isEmpty();
    }
    public static int coreToolBar(net.minecraft.item.ItemStack stack) {
        var player = MinecraftClient.getInstance().player;
        return player != null && player.isUsingItem() && player.getActiveItem() == stack
                ? ((sscextras.items.golem.HeldEntityTool.Progress)player).coreToolBar() : -1;
    }
    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(CreativeCoreRemoval.CURSOR, (client, handler, buf, sender) -> {
            var id = buf.readUuid();
            client.execute(() -> {
                if (client.getNetworkHandler() == handler) cursorChecks.add(id);
            });
        });
        EntityOutlines.register(GuardianClient::outline);
        net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents.MODIFY_CHAT.register(message -> {
            var player = MinecraftClient.getInstance().player;
            return player != null && RuneboundGuardian.stage(player) == 3
                    ? net.minecraft.util.StringHelper.truncateChat(message.toUpperCase(Locale.ROOT)) : message;
        });
        net.minecraft.client.render.block.entity.BlockEntityRendererFactories.register(GuardianOffering.TYPE, GuardianOfferingRenderer::new);
        for (var item : new net.minecraft.item.Item[]{GuardianEquipment.CUFFS, GuardianEquipment.COLLAR})
            net.fabricmc.fabric.api.client.rendering.v1.BuiltinItemRendererRegistry.INSTANCE.register(item, (stack, mode, matrices, buffers, light, overlay) -> {
                matrices.push(); matrices.translate(.5, .35, .5);
                matrices.scale(1.7f, 1.7f, 1.7f);
                if (stack.isOf(GuardianEquipment.COLLAR)) GuardianAdornmentMesh.render("display/collar", matrices, buffers, light);
                else {
                    matrices.translate(-.19,0,-.14); GuardianAdornmentMesh.render("display/wrist", matrices, buffers, light);
                    matrices.translate(.38,0,.28); GuardianAdornmentMesh.render("display/wrist", matrices, buffers, light);
                }
                matrices.pop();
            });
        net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry.ITEM.register((stack,tint)->0x35e8ee,GuardianCores.CORE);
        for (var egg : GuardianSpawnEgg.ALL) ColorProviderRegistry.ITEM.register((stack, tint) -> egg.getColor(tint), egg);
        for (var egg : sscextras.items.golem.DrakeGolemSpawnEgg.ALL) ColorProviderRegistry.ITEM.register((stack, tint) -> egg.getColor(tint), egg);
        if(!GuardianForgeHud.register()) HudRenderCallback.EVENT.register((context,delta)->{
            var client=MinecraftClient.getInstance();
            if(client.player!=null&&!client.options.hudHidden&&!client.player.isCreative()&&!client.player.isSpectator())
                energyBar(context,client.getWindow().getScaledWidth(),client.getWindow().getScaledHeight());
        });
        EntityRendererRegistry.register(GuardianCores.SHELL, GuardianShellRenderer::new);
        EntityRendererRegistry.register(GuardianCores.HOLLOW_PLAYER, HollowPlayerRenderer::new);
        EntityRendererRegistry.register(GuardianCores.ANCHOR, context -> new EntityRenderer<GuardianAnchorEntity>(context) {
            @Override public Identifier getTexture(GuardianAnchorEntity entity) { return GuardianMesh.permanentTexture(false, true, false); }
        });
        ResourceManagerHelper.get(ResourceType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override public Identifier getFabricId() { return RuneboundGuardian.id("guardian_meshes"); }
            @Override public void reload(ResourceManager manager) { GuardianMesh.reload(); GuardianAdornmentMesh.reload(); FormPlayerModels.reload(); }
        });
        ClientPlayNetworking.registerGlobalReceiver(GuardianVillages.VISION, (client, handler, buffer, sender) -> {
            int count = buffer.readVarInt(); var entries = new ArrayList<Threat>();
            for (int i = 0; i < count; i++) entries.add(new Threat(buffer.readUuid(), buffer.readUuid(), buffer.readVarInt()));
            client.execute(() -> {
                THREATS.clear(); if (client.world == null) return;
                for (var t : entries) THREATS.add(new Threat(t.villager, t.attacker, client.world.getTime() + t.until));
            });
        });
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            updateCamera(client);
            var player = client.player;
            if (player == null) return;
            // Creative shares the player cursor even across screen changes. Reply only after
            // the core leaves it and vanilla has sent any destination or drop packets.
            if (!cursorChecks.isEmpty()) {
                var held = CURSOR_CORES.scan(player.playerScreenHandler.getCursorStack());
                cursorChecks.removeIf(id -> {
                    if (held.stream().anyMatch(core -> id.equals(core.id()))) return false;
                    var reply = PacketByteBufs.create();
                    reply.writeUuid(id);
                    ClientPlayNetworking.send(CreativeCoreRemoval.CURSOR, reply);
                    return true;
                });
            }
            var state = RuneboundGuardian.state(player);
            boolean giveUp = player.isAlive() && (state.detached || state.deactivated) && state.canGiveUp && state.ritualTicks == 0;
            if (giveUp && client.currentScreen == null) client.setScreen(new GuardianCoreScreen());
            else if (!giveUp && client.currentScreen instanceof GuardianCoreScreen) client.setScreen(null);
            if (state.deactivated) {
                player.setYaw(state.frozenYaw); player.setHeadYaw(state.frozenYaw); player.setPitch(state.frozenPitch);
                player.bodyYaw = state.frozenYaw;
            }
            if (detached && !sscextras.items.statue.StatueCrates.packed(player)) client.options.setPerspective(Perspective.THIRD_PERSON_BACK);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            cursorChecks.clear();
            restore(client); THREATS.clear(); owner = null; FormTailPhysics.clear();
        });
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof net.minecraft.entity.player.PlayerEntity player)
                FormTailPhysics.reset(player);
        });
        WorldRenderEvents.AFTER_ENTITIES.register(context -> {
            if (context.consumers() == null) return;
            for (var player : context.world().getPlayers()) {
                var state = RuneboundGuardian.state(player); int ticks = state.ritualTicks;
                if (ticks < 2 || ticks > GuardianRitual.SCULPTED || player.squaredDistanceTo(context.camera().getPos()) > 4096) continue;
                var matrices = context.matrixStack(); var position = player.getLerpedPos(context.tickDelta()).subtract(context.camera().getPos());
                if (!state.detached) {
                    matrices.push(); matrices.translate(position.x, position.y, position.z);
                    var lines = context.consumers().getBuffer(RenderLayer.getLines());
                    for (int side : new int[]{-1, 1}) {
                        var matrix = matrices.peek().getPositionMatrix(); var normal = matrices.peek().getNormalMatrix();
                        lines.vertex(matrix, side * .5f, 1.25f, 0).color(.3f,.32f,.34f,1).normal(normal,side, -1,0).next();
                        lines.vertex(matrix, side * .9f, -.05f, 0).color(.3f,.32f,.34f,1).normal(normal,side, -1,0).next();
                    }
                    matrices.pop();
                }
                if (ticks >= GuardianRitual.SOUL_START && ticks < GuardianRitual.SOUL_SEALED) {
                    float t = (ticks + context.tickDelta() - GuardianRitual.SOUL_START) / (GuardianRitual.SOUL_SEALED - GuardianRitual.SOUL_START);
                    float scale = 1 - .9f*t;
                    matrices.push(); matrices.translate(position.x, position.y + 1.2*t, position.z - 2*t);
                    matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180-player.bodyYaw));
                    matrices.scale(-.9375f*scale,-.9375f*scale,.9375f*scale); matrices.translate(0,-1.501,0);
                    GuardianMesh.get(2).render(matrices,context.consumers(),LightmapTextureManager.MAX_LIGHT_COORDINATE,null,true,false,.55f,null);
                    matrices.pop();
                }
            }
        });
    }
    private static void restore(MinecraftClient client) {
        if (previous != null) client.options.setPerspective(previous);
        previous = null; detached = freeLook = independentLook = false;
    }
    private static void updateCamera(MinecraftClient client) {
        var player = client.player;
        if (owner != player) { restore(client); owner = player; }
        if (player == null) return;
        var state = RuneboundGuardian.state(player);
        boolean nextDetached = state.detached && state.ritualTicks <= 1 && !DrakeCameraControl.externalRitual() || sscextras.items.statue.StatueCrates.packed(player);
        boolean nextIndependentLook = sscextras.entities.player.PlayerControl.independentLook(player);
        // Leawind's isFirstPerson hook calls camera() while deciding availability.
        boolean nextFreeLook = !DrakeCameraControl.externalRitual() && state.ritualTicks <= 1
                && (nextDetached || nextIndependentLook && client.options.getPerspective() != Perspective.FIRST_PERSON
                    || state.deactivated || sscextras.entities.petrification.StatueBodies.locked(player));
        if (independentLook && !nextIndependentLook && !nextFreeLook && freeLook) {
            player.setYaw(yaw); player.prevYaw = yaw; player.setPitch(pitch); player.prevPitch = pitch;
        }
        if (nextFreeLook && !freeLook) { yaw = player.getYaw(); pitch = player.getPitch(); }
        if (nextDetached && !detached) previous = client.options.getPerspective();
        if (!nextDetached && detached) {
            if (previous != null) client.options.setPerspective(previous);
            previous = null;
        }
        detached = nextDetached; freeLook = nextFreeLook; independentLook = nextIndependentLook;
    }
    public static boolean camera() {
        updateCamera(MinecraftClient.getInstance());
        return freeLook;
    }
    public static boolean detachedCamera() { return detached; }
    public static boolean look(Entity entity, double dx, double dy) {
        if (entity != MinecraftClient.getInstance().player) return false;
        if (!camera()) return independentLook;
        yaw += dx*.15f; pitch = MathHelper.clamp(pitch+(float)dy*.15f,-90,90); return true;
    }
    public static int outline(Entity entity) {
        var client = MinecraftClient.getInstance(); var player = client.player;
        if (player == null || entity.getWorld() != client.world || RuneboundGuardian.stage(player) < 2 || !RuneboundGuardian.state(player).vision) return -1;
        long now = client.world.getTime();
        for (var threat : THREATS) if (threat.until >= now) {
            if (threat.villager.equals(entity.getUuid())) return 0xffd940;
            if (RuneboundGuardian.stage(player) == 3 && threat.attacker.equals(entity.getUuid())) return 0xff3434;
        }
        if (RuneboundGuardian.stage(player) == 3 && (entity.getType().isIn(net.minecraft.registry.tag.EntityTypeTags.RAIDERS)
                || entity instanceof net.minecraft.entity.mob.IllagerEntity
                || entity instanceof sscextras.entities.guardian.GuardianMonsterWave.Member member && member.guardianRaidId() != 0)) return 0xff3434;
        return entity instanceof VillagerEntity ? 0x35edee : -1;
    }
    public static boolean energy() {
        var player = MinecraftClient.getInstance().player;
        return player != null && Golem.usesEnergy(player) && !RuneboundGuardian.state(player).detached;
    }
    public static void energyBar(DrawContext context, int width, int height) {
        if (!energy()) return;
        var state = RuneboundGuardian.state(MinecraftClient.getInstance().player);
        int x=width/2+10, y=height-38, fill=(int)Math.round(78*state.energyFraction());
        context.fill(x-1,y-1,x+80,y+8,0xff374852); context.fill(x,y,x+79,y+7,0xff081b22);
        if (fill>0) { context.fill(x+1,y+1,x+1+fill,y+6,state.overdrive?0xff72ffff:0xff10bfcc); context.fill(x+1,y+1,x+1+fill,y+2,0xffbcffff); }
        for (int i=1;i<10;i++) context.fill(x+i*8,y+1,x+i*8+1,y+6,0x80334950);
    }
}
