package sscextras.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.gui.screen.ingame.HandledScreens;
import net.minecraft.text.TranslatableTextContent;
import sscextras.config.SscExtrasGameRules;
import sscextras.items.collar.CollarItem;
import sscextras.items.collar.Collars;
import sscextras.blocks.effigy.FeralEffigy;

public final class SscExtrasClient implements ClientModInitializer {
    private static boolean removeBlackoutDuringTransformation = true;

    @Override public void onInitializeClient() {
        TrackedComponentSyncClient.register();
        ControlledMovement.register();
        MorphableClient.register();
        net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry.ITEM.register(
                (stack,tint)->sscextras.items.morph.MagicBeans.ITEM.getColor(stack),sscextras.items.morph.MagicBeans.ITEM);
        net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry.ITEM.register(
                (stack,tint)->tint==1?sscextras.items.morph.Clawthorn.ITEM.getColor(stack):-1,sscextras.items.morph.Clawthorn.ITEM);
        net.fabricmc.fabric.api.resource.ResourceManagerHelper.get(net.minecraft.resource.ResourceType.CLIENT_RESOURCES).registerReloadListener(
                new net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener(){
                    public net.minecraft.util.Identifier getFabricId(){return sscextras.entities.player.bodymorph.BodyParts.id("body_part_surfaces");}
                    public void reload(net.minecraft.resource.ResourceManager manager){
                        sscextras.client.bodymorph.NativeBodySurfaces.clear();
                        sscextras.client.bodymorph.StretcherMeshes.clear();
                        sscextras.client.bodymorph.ClawDeformation.clear();
                        HypnoGogglesModel.clear();
                        CursedPedestalRenderer.clear();
                        CartRenderer.reload();
                    }
                });
        if (sscextras.items.collar.AccessoryEquipment.usesAccessories()) AccessoriesClientIntegration.register();
        BodyMorphScreen.register();
        MentalPerception.register();
        var intelligenceBar = new IntelligenceBarRenderer();
        var bodyGauges = new BodyGaugeList();
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                sscextras.entities.trainer.EnchantedTrainingSet.TYPE, EnchantedTrainingSetRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                sscextras.entities.trainer.EnchantedTrainingSet.DRAKE_TYPE, EnchantedTrainingSetRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                sscextras.blocks.trainer.PackagedDrakeTrainingSet.PROJECTILE, net.minecraft.client.render.entity.FlyingItemEntityRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register(bodyGauges::render);
        net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register(intelligenceBar::render);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) { intelligenceBar.reset(); bodyGauges.reset(); }
            else if (client.options.hudHidden) { intelligenceBar.reset(); bodyGauges.updateHidden(client.player, 0); }
        });
        PetrificationClient.register();
        net.minecraft.client.item.ModelPredicateProviderRegistry.register(sscextras.items.statue.StatueCrates.ITEM,
                sscextras.entities.petrification.Petrification.id("filled"),
                (stack, world, entity, seed) -> sscextras.items.statue.StatueCrates.id(stack) == null ? 0 : 1);
        ClientPlayNetworking.registerGlobalReceiver(SscExtrasGameRules.TRANSFORMATION_BLACKOUT_SYNC, (client, handler, buf, sender) -> {
            boolean removeBlackout = buf.readBoolean();
            client.execute(() -> removeBlackoutDuringTransformation = removeBlackout);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> removeBlackoutDuringTransformation = true);
        ClientPlayNetworking.registerGlobalReceiver(SscExtrasGameRules.PERMANENT_PROGRESSION_SYNC, (client, handler, buf, sender) -> {
            boolean unlocked = buf.readBoolean();
            var exceptions = java.util.Set.copyOf(buf.readList(net.minecraft.network.PacketByteBuf::readIdentifier));
            client.execute(() -> SscExtrasGameRules.setClientPermanentProgression(unlocked, exceptions));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                SscExtrasGameRules.setClientPermanentProgression(true, java.util.Set.of()));
        ClientPlayNetworking.registerGlobalReceiver(SscExtrasGameRules.ANATOMY_GROWTH_SYNC, (client, handler, buf, sender) -> {
            var claws = new java.util.HashSet<>(buf.readList(net.minecraft.network.PacketByteBuf::readString));
            var pads = new java.util.HashSet<>(buf.readList(net.minecraft.network.PacketByteBuf::readString));
            client.execute(() -> SscExtrasGameRules.setClientGrowthWhitelists(claws, pads));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                SscExtrasGameRules.setClientGrowthWhitelists(java.util.Set.of(), java.util.Set.of()));
        GuardianClient.register();
        FarmClient.register();
        ClientPlayNetworking.registerGlobalReceiver(SscExtrasGameRules.CONDITIONER_RULES_SYNC, (client, handler, buf, sender) -> {
            boolean craft = buf.readBoolean(), use = buf.readBoolean();
            client.execute(() -> SscExtrasGameRules.setClientConditionerRules(craft, use));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> SscExtrasGameRules.setClientConditionerRules(true, false));
        GolemStatueControls.register();
        for (int stage = 0; stage < 4; stage++) {
            int index = stage;
            FormPlayerModels.register(sscextras.entities.guardian.RuneboundGuardian.FORMS[stage].getFormID(), () -> new GuardianPlayerModel(index));
        }
        FormPlayerModels.register(sscextras.entities.golem.DrakeGolem.FORM.getFormID(), DrakeGolemPlayerModel::new);
        if (sscextras.entities.kobold.KoboldMorph.PARTIAL != null) {
            FormPlayerModels.register(sscextras.entities.kobold.KoboldMorph.PARTIAL.getFormID(), KoboldPlayerModel::new);
            sscextras.entities.kobold.KoboldMorph.BODIES.forEach(form -> FormPlayerModels.register(form.getFormID(), KoboldPlayerModel::new));
        }
        if (sscextras.entities.kobold.KoboldEntity.TYPE != null) {
            net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(sscextras.entities.kobold.KoboldEntity.TYPE, KoboldRenderer::new);
            HandledScreens.register(sscextras.entities.kobold.KoboldConversation.TYPE, KoboldConversationScreen::new);
        }
        if (sscextras.blocks.warren.HumanityTable.SCREEN != null)
            HandledScreens.register(sscextras.blocks.warren.HumanityTable.SCREEN, HumanityWagerScreen::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(sscextras.structures.farm.DrakeFarms.WORKER, DrakeWorkerRenderer::new);
        DrakeEquipmentClient.register();
        DrakeCameraControl.register();
        FeralPerception.register();
        DrakeLeashRenderer.register();
        DrakeSoulRenderer.register();
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                sscextras.structures.drakes.DrakeStable.DRAKE, StableDrakeRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                sscextras.structures.drakes.DrakeStable.VISITOR, net.minecraft.client.render.entity.PillagerEntityRenderer::new);
        net.onixary.shapeShifterCurseFabric.render.form_render.FormRenderUtils.register_MAS(
                sscextras.entities.drakes.EarthenDrake.id("earthen_drake"), EarthenDrakeAnimation::new);
        HandledScreens.register(FeralEffigy.SCREEN, EffigyScreen::new);
        HandledScreens.register(sscextras.entities.cart.Carts.SCREEN, CartScreen::new);
        sscextras.entities.cart.Carts.TYPES.values().forEach(type->net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(type,CartRenderer::new));
        sscextras.entities.cart.Carts.ITEMS.forEach((kind,item)->
                net.fabricmc.fabric.api.client.rendering.v1.BuiltinItemRendererRegistry.INSTANCE.register(item,
                        (stack,mode,matrices,buffers,light,overlay)->CartRenderer.renderItem(kind,matrices,buffers,light,overlay)));
        HandledScreens.register(sscextras.blocks.trashcan.Trashcan.SCREEN, TrashcanScreen::new);
        HandledScreens.register(sscextras.entities.drakes.MountMerchants.SCREEN, MountMerchantScreen::new);
        HandledScreens.register(sscextras.events.farm.FarmMarket.SCREEN, FarmMerchantScreen::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(sscextras.entities.drakes.MountMerchants.MERCHANT, MountMerchantRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(sscextras.entities.drakes.MountMerchants.BUYER, net.minecraft.client.render.entity.PillagerEntityRenderer::new);
        ItemTooltipCallback.EVENT.register((stack, context, lines) -> {
            if (stack.getItem() instanceof net.minecraft.item.PotionItem
                    && net.minecraft.potion.PotionUtil.getPotionEffects(stack).stream()
                    .anyMatch(effect -> effect.getEffectType() == sscextras.entities.player.bodymorph.MorphTraining.MORPHABLE))
                lines.add(net.minecraft.text.Text.translatable("tooltip.ssc-extras.morph_flexibility")
                        .formatted(net.minecraft.util.Formatting.DARK_PURPLE));
        });
        ItemTooltipCallback.EVENT.register((stack, context, lines) -> {
            if (!(stack.getItem() instanceof CollarItem)) return;
            var player = MinecraftClient.getInstance().player;
            if (player != null && Collars.isCursed(player)) {
                lines.removeIf(line -> line.getContent() instanceof TranslatableTextContent text
                        && text.getKey().equals("tooltip.ssc-extras.collar.infused"));
            }
        });
        ItemTooltipCallback.EVENT.register((stack, context, lines) -> {
            if (!(stack.getItem() instanceof sscextras.items.morph.AbstractMoldItem mold) || !mold.usesDefaultProgression()) return;
            var player = MinecraftClient.getInstance().player; if (player == null) return;
            for (var location : mold.locations()) for (var target : mold.targets(location).entrySet()) {
                int percent = Math.round(sscextras.entities.player.bodymorph.BodyMorphs.progress(player, target.getKey(), target.getValue()) * 100);
                lines.add(net.minecraft.text.Text.translatable("tooltip.ssc-extras.body_morph.progress",
                        net.minecraft.text.Text.translatable("shape." + target.getValue().getNamespace() + "." + target.getValue().getPath()), percent)
                        .formatted(net.minecraft.util.Formatting.DARK_PURPLE));
            }
        });
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof PlayerEntityRenderer playerRenderer) {
                helper.register(new GuardianFeatureRenderer(playerRenderer));
                DrakeSoulRenderer.initialize(context);
                helper.register(new CollarFeatureRenderer(playerRenderer));
                helper.register(new HypnoGogglesFeatureRenderer(playerRenderer));
                helper.register(new CuffsFeatureRenderer(playerRenderer));
                helper.register(new TrainerFeatureRenderer(playerRenderer));
                helper.register(new FarmFittingRenderer(playerRenderer));
                helper.register(new sscextras.client.bodymorph.BodyMorphFeatureRenderer(playerRenderer));
                helper.register(new DrakeGearFeatureRenderer(playerRenderer));
                helper.register(new DrakeShoesFeatureRenderer(playerRenderer));
            }
        });
    }

    public static boolean removeBlackoutDuringTransformation() { return removeBlackoutDuringTransformation; }
}
