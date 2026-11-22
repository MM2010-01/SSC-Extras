package sscextras.entities.kobold;

import java.util.List;
import java.util.LinkedHashMap;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.onixary.shapeShifterCurseFabric.event.SSCEvent;
import net.onixary.shapeShifterCurseFabric.player_form.*;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import sscextras.entities.player.AuthoredFormDimensions;
import sscextras.entities.player.SscForms;
import sscextras.entities.player.bodymorph.*;
import virtuoel.pehkui.api.ScaleType;
import virtuoel.pehkui.api.ScaleTypes;

/** Individual saved anatomy sites select the partial or finished native identity. */
public final class KoboldMorph {
    public static final int MAX = BodyMorphState.MAX_PROGRESS;
    public static final Identifier SHAPE = KoboldParts.SHAPE;
    public static IForm PARTIAL;
    public static List<IForm> BODIES = List.of();
    public static IFormGroup GROUP;
    private static ScaleType originalWidth, originalHeight;
    private KoboldMorph() {}
    private static IForm form(String name, boolean mature) {
        var form = new NormalForm(BodyParts.id(name));
        SscForms.configureStage(form, mature ? 3 : 1);
        form.applyScaleFunc(KoboldMorph::resize);
        return RegPlayerForms.registerPlayerForm(form);
    }
    public static boolean active(IForm form) { return GROUP != null && form != null && form.getFormGroup() == GROUP; }
    public static boolean supported(PlayerEntity player) {
        var form = FormUtils.getPlayerForm(player);
        return active(form) || original(form);
    }
    public static boolean original(IForm form) {
        return GROUP != null && (form == RegPlayerForms.ORIGINAL_SHIFTER || form == RegPlayerForms.ORIGINAL_BEFORE_ENABLE);
    }
    public static int units(BodyMorphState state, Identifier site) {
        return KoboldParts.units(state.entry(site), state.koboldInherited());
    }
    public static int build(PlayerEntity player) { return BodyMorphState.get(player).koboldBuild(); }
    public static int nearest(int units) { return Math.round(2f * units / MAX); }
    public static boolean edit(ServerPlayerEntity player, String row, int units) {
        var sites = KoboldParts.targets(row);
        if (sites == null || !supported(player) || units < 0 || units > MAX || !BodyMorphs.canFit(player, sites)) return false;
        if (!BodyMorphs.set(player, sites, units)) return false;
        BodyMorphState.get(player).sync(player);
        return true;
    }
    public static void selected(PlayerEntity player, IForm form) {
        if (!(player instanceof ServerPlayerEntity server) || !active(form)) return;
        var state = BodyMorphState.get(server);
        int variant = BODIES.indexOf(form);
        if (variant >= 0) state.koboldBuild(variant * MAX / 2);
        else if (started(state) && !complete(state)) return;
        var available = new LinkedHashMap<Identifier, Identifier>();
        KoboldParts.ALL.forEach((site, shape) -> {
            if (state.accepts(site, shape)) available.put(site, shape);
        });
        int assigned = variant >= 0 ? MAX : MAX / 2;
        state.koboldSurface(assigned, assigned);
        state.koboldInherited(available.size() == KoboldParts.ALL.size() ? 0 : assigned);
        BodyMorphs.set(server, available, assigned);
        state.sync(server);
    }
    private static boolean started(BodyMorphState state) {
        return state.entries().values().stream().anyMatch(entry -> SHAPE.equals(entry.shape()));
    }
    private static boolean complete(BodyMorphState state) {
        return KoboldParts.ALL.keySet().stream().allMatch(site -> units(state, site) == MAX);
    }
    private static void reconcile(PlayerEntity player) {
        if (!(player instanceof ServerPlayerEntity server) || server.networkHandler == null || !supported(player)) return;
        var current = FormUtils.getPlayerForm(player);
        var state = BodyMorphState.get(player);
        boolean any = started(state);
        if (!any && !active(current)) {
            applyOriginalBuild(player, current);
            return;
        }
        IForm next = !any ? RegPlayerForms.ORIGINAL_SHIFTER : complete(state) ? BODIES.get(nearest(build(player))) : PARTIAL;
        if (current != next) SscForms.selectAnatomy(player, next);
        else if (active(current)) resize(player);
    }
    public static float bodyScale(float build, float strong, float slender) {
        return build < .5f ? MathHelper.lerp(build * 2, strong, 1) : MathHelper.lerp(build * 2 - 1, 1, slender);
    }
    public static float widthFactor(int build) { return bodyScale(build / (float)MAX, 1.24f, .8f); }
    public static float heightFactor(int build) { return bodyScale(build / (float)MAX, 1.12f, .95f); }
    private static void applyOriginalBuild(PlayerEntity player, IForm form) {
        // The authored rig bakes the build into both endpoints. The native player uses Pehkui.
        int build = original(form) ? build(player) : MAX / 2;
        setFactor(player, originalWidth, widthFactor(build));
        setFactor(player, originalHeight, heightFactor(build));
    }
    private static void setFactor(PlayerEntity player, ScaleType type, float factor) {
        var data = type.getScaleData(player);
        if (data.getBaseScale() != factor || data.getTargetScale() != factor) data.setScale(factor);
    }
    private static void resize(PlayerEntity player) {
        var state = BodyMorphState.get(player);
        float torso = units(state, BodyParts.BODY) / (float) MAX;
        float neck = units(state, BodyParts.NECK) / (float) MAX;
        float head = units(state, BodyParts.HEAD) / (float) MAX;
        int build = state.koboldBuild();
        // Standing height is the sum of the segments between sole, hip, shoulders and crown.
        float hip = 0;
        for (int side=0; side<BodyParts.LEGS.size(); side++) {
            float legs = units(state, BodyParts.LEGS.get(side)) / (float) MAX;
            float feet = units(state, BodyParts.FEET.get(side)) / (float) MAX;
            hip = Math.max(hip, MathHelper.lerp(feet,.1125f,.075f) + MathHelper.lerp(legs,.5625f,.57f));
        }
        float neckTop = hip + MathHelper.lerp(torso, .675f, .37f) + neck*.1125f;
        float height = heightFactor(build);
        AuthoredFormDimensions.apply(player, MathHelper.lerp(torso,.6f,.62f)*widthFactor(build),
                (neckTop+MathHelper.lerp(head,.45f,.3525f))*height, (neckTop+MathHelper.lerp(head,.27f,.1625f))*height);
    }
    public static void register() {
        if (true) return; // Unreleased.
        PARTIAL = form("kobold_morph", false);
        BODIES = List.of(form("kobold_strong", true), form("kobold_normal", true), form("kobold_slender", true));
        var group = new NormalGroup(SHAPE);
        group.registerForm(2, 1, PARTIAL);
        BODIES.forEach(form -> group.registerForm(4, 1, form));
        GROUP = RegPlayerForms.registerPlayerFormGroup(group);
        originalWidth = AuthoredFormDimensions.registerMultiplier(BodyParts.id("original_build_width"), 0, ScaleTypes.WIDTH);
        originalHeight = AuthoredFormDimensions.registerMultiplier(BodyParts.id("original_build_height"), 0, ScaleTypes.HEIGHT);
        sscextras.entities.player.PlayerStance.registerNativeGroup(GROUP.getGroupID());
        BodyMorphs.registerShape(new MorphShape(SHAPE, KoboldParts.ALL.keySet(), KoboldMorph::supported, MorphRate.NONE, p -> true));
        BodyMorphs.onChange(KoboldMorph::reconcile);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> reconcile(handler.player));
        ServerPlayerEvents.AFTER_RESPAWN.register((old, player, alive) -> reconcile(player));
        SSCEvent.FORM_CHANGE_START.register((player, old, next) -> {
            if (player instanceof ServerPlayerEntity && (original(old) || original(next))) applyOriginalBuild(player, next);
            if (player instanceof ServerPlayerEntity server && active(old) && !active(next)) {
                AuthoredFormDimensions.reset(server);
                BodyMorphState.get(server).clear(SHAPE);
                BodyMorphState.get(server).sync(server);
            }
        });
    }
}
