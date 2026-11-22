package sscextras.client;

import java.util.*;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.joml.Quaternionf;
import sscextras.entities.player.bodymorph.*;
import sscextras.items.morph.BodyMorphScroll;
import sscextras.entities.kobold.KoboldAppearance;
import sscextras.entities.kobold.KoboldMorph;

/** Native SSC color-menu framing and native entity rendering; edits travel through the server. */
public final class BodyMorphScreen extends Screen {
    private static final Identifier FRAME = new Identifier("shape-shifter-curse", "textures/gui/v2_form_color_select_menu.png");
    private static final int WIDTH = 420, HEIGHT = 251, VISIBLE = 4, ROW_HEIGHT = 44, ICON_SIZE = 22;
    private UUID targetId;
    private int firstRow, cooldown, settle, pendingRow = -1, pendingUnits;
    private float rotation = 155, tilt, zoom = 1;
    private boolean rotating;
    private BodyMorphEditor.Target morphTarget;
    private boolean chooseMorph;
    private MorphSlider draggingSlider;
    private List<BodyMorphEditor.Row> rows = List.of();
    private final List<MorphSlider> sliders = new ArrayList<>();
    private ButtonWidget targetButton, previousRows, nextRows;
    private CyclingButtonWidget<Integer> paletteButton;
    private Text status = Text.empty();

    public BodyMorphScreen(UUID target) { super(text("title")); targetId = target; }
    public static void register() {
        net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry.ITEM.register(
                (stack, tint) -> 0x7842a0, BodyMorphScroll.ITEM);
        ClientPlayNetworking.registerGlobalReceiver(BodyMorphScroll.REPLY, (client, handler, buffer, sender) -> {
            UUID target = buffer.readUuid(); int result = buffer.readUnsignedByte();
            client.execute(() -> {
                if (result == 1) {
                    if (client.currentScreen instanceof BodyMorphScreen screen) screen.select(target);
                    else client.setScreen(new BodyMorphScreen(target));
                } else if (client.currentScreen instanceof BodyMorphScreen screen && screen.targetId.equals(target)) {
                    if (result == 0) { screen.close(); if (client.player != null) client.player.sendMessage(text("denied"), true); }
                    else { screen.settle = 4; screen.status = result == 3 ? text("rejected") : Text.empty(); }
                }
            });
        });
    }
    private static Text text(String suffix) { return Text.translatable("gui.ssc-extras.morph." + suffix); }
    private float scale() { return Math.min(1, Math.min((width - 8) / (float)WIDTH, (height - 8) / (float)HEIGHT)); }
    private float left() { return (width - WIDTH * scale()) / 2; }
    private float top() { return (height - HEIGHT * scale()) / 2; }
    private double localX(double x) { return (x - left()) / scale(); }
    private double localY(double y) { return (y - top()) / scale(); }
    private PlayerEntity target() { return client == null || client.world == null ? null : client.world.getPlayerByUuid(targetId); }
    private boolean viewport(double x, double y) { return x >= 20 && x < 162 && y >= (paletteButton == null ? 34 : 53) && y < 215; }
    private void select(UUID target) {
        pendingRow = -1; draggingSlider = null; rotating = false; targetId = target;
        status = Text.empty(); settle = 0; refreshRows(); rebuild();
    }
    @Override protected void init() {
        var player = target();
        if (morphTarget == null) morphTarget = player != null && sscextras.entities.kobold.KoboldMorph.active(
                net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils.getPlayerForm(player))
                ? BodyMorphEditor.Target.KOBOLD : BodyMorphEditor.Target.DRAKE;
        refreshRows(); rebuild();
    }
    private void refreshRows() { var player = target(); rows = player == null ? List.of() : BodyMorphEditor.rows(player, morphTarget); }
    private void rebuild() {
        clearChildren(); sliders.clear();
        paletteButton=null;
        button(20, 17, 14, 14, Text.literal("<"), () -> cycleTarget(-1));
        targetButton = button(35, 17, 112, 14, Text.empty(), () -> { if (client.player != null) request(client.player.getUuid(), BodyMorphScroll.SELECT, 0); });
        targetButton.setTooltip(Tooltip.of(text("select_help")));
        button(148, 17, 14, 14, Text.literal(">"), () -> cycleTarget(1));
        button(20, 220, 142, 14, text("reset_view"), () -> { rotation = 155; tilt = 0; zoom = 1; });
        if (KoboldMorph.GROUP != null) {
            button(273, 17, 123, 16, text("target_" + morphTarget.name().toLowerCase(Locale.ROOT)).copy().append(" ▾"), () -> {
                flush(); draggingSlider = null; chooseMorph = !chooseMorph; rebuild();
            });
        }
        if (chooseMorph) {
            int y = 34;
            for (var option : BodyMorphEditor.Target.values()) {
                button(273, y, 123, 17, text("target_" + option.name().toLowerCase(Locale.ROOT)), () -> {
                    morphTarget = option; chooseMorph = false; firstRow = 0; settle = 0; status = Text.empty();
                    refreshRows(); rebuild();
                });
                y += 17;
            }
        }
        for (int i = firstRow; i < Math.min(rows.size(), firstRow + VISIBLE); i++) {
            var slider = new MorphSlider(i, 176, 61 + (i - firstRow) * ROW_HEIGHT, 220);
            sliders.add(addDrawableChild(slider));
        }
        previousRows = button(176, 220, 20, 14, Text.literal("<"), () -> scrollRows(-VISIBLE));
        if (morphTarget==BodyMorphEditor.Target.KOBOLD && !chooseMorph && target()!=null) {
            paletteButton=addDrawableChild(CyclingButtonWidget.<Integer>builder(this::paletteLabel)
                    .values(java.util.stream.IntStream.rangeClosed(0,KoboldAppearance.count()).boxed().toList())
                    .initially(BodyMorphState.get(target()).koboldPalette())
                    .build(20,35,142,16,text("scale_palette"),(button,choice) -> {
                        flush(); settle=4;
                        request(targetId,BodyMorphEditor.KOBOLD_PALETTE,choice);
                    }));
            paletteButton.setTooltip(Tooltip.of(text("scale_palette_help")));
        }
        nextRows = button(252, 220, 20, 14, Text.literal(">"), () -> scrollRows(VISIBLE));
        button(302, 220, 94, 14, Text.translatable("gui.done"), this::close);
        updateWidgets();
    }
    private ButtonWidget button(int x, int y, int width, int height, Text label, Runnable action) {
        return addDrawableChild(ButtonWidget.builder(label, b -> action.run()).dimensions(x, y, width, height).build());
    }
    private void updateWidgets() {
        var player = target();
        targetButton.setMessage(player == null ? text("unavailable") : Text.literal(textRenderer.trimToWidth(player.getGameProfile().getName(), 104)));
        previousRows.active = firstRow > 0; nextRows.active = firstRow + VISIBLE < rows.size();
        if (paletteButton!=null) {
            paletteButton.active=player!=null && sscextras.entities.kobold.KoboldMorph.supported(player);
            if (player!=null && settle==0) paletteButton.setValue(BodyMorphState.get(player).koboldPalette());
        }
        for (var slider : sliders) {
            if (slider.index >= rows.size()) { slider.active = false; continue; }
            var row = rows.get(slider.index); slider.active = row.editable() && !chooseMorph;
            slider.visible = !chooseMorph;
            if (slider != draggingSlider && pendingRow != morphTarget.wireRow(slider.index) && settle == 0) slider.synchronize(row.units());
            Text hint = !row.editable() ? text(row.reason())
                    : morphTarget == BodyMorphEditor.Target.DRAKE && Set.of("arms", "hands", "legs", "feet", "quad").contains(row.id()) ? text("linked")
                    : row.id().equals("pads") ? text("pads") : text("live");
            slider.setTooltip(Tooltip.of(row.target().copy().append(Text.literal("\n")).append(hint)));
        }
    }
    private Text paletteLabel(int choice) {
        var color=KoboldAppearance.preset(KoboldAppearance.palette(targetId,choice));
        var label=text("palette."+color.id());
        return choice==0 ? Text.translatable("gui.ssc-extras.morph.palette.natural",label) : label;
    }
    private void cycleTarget(int direction) {
        flush();
        var players = client.world.getPlayers().stream().filter(p -> p.isAlive() && p.squaredDistanceTo(client.player) <= 128 * 128)
                .sorted(Comparator.comparing(p -> p.getGameProfile().getName(), String.CASE_INSENSITIVE_ORDER)).toList();
        if (players.isEmpty()) return;
        int index = 0;
        for (int i = 0; i < players.size(); i++) if (players.get(i).getUuid().equals(targetId)) index = i;
        request(players.get(Math.floorMod(index + direction, players.size())).getUuid(), BodyMorphScroll.SELECT, 0);
    }
    private void scrollRows(int amount) {
        flush(); draggingSlider = null;
        firstRow = MathHelper.clamp(firstRow + amount, 0, Math.max(0, rows.size() - VISIBLE)); rebuild();
    }
    private static void request(UUID target, int row, int units) {
        var buffer = PacketByteBufs.create(); buffer.writeUuid(target); buffer.writeByte(row); buffer.writeInt(units);
        ClientPlayNetworking.send(BodyMorphScroll.REQUEST, buffer);
    }
    private void flush() {
        if (pendingRow < 0) return;
        request(targetId, pendingRow, pendingUnits); pendingRow = -1; cooldown = 3; settle = 4;
    }
    @Override public void tick() {
        if (client.player == null || !client.player.isAlive()
                || !(client.player.getMainHandStack().isOf(BodyMorphScroll.ITEM) || client.player.getOffHandStack().isOf(BodyMorphScroll.ITEM))) {
            pendingRow = -1; close(); return;
        }
        if (cooldown > 0) cooldown--;
        if (settle > 0) settle--;
        if (cooldown == 0) flush();
        refreshRows(); updateWidgets();
    }
    @Override public boolean shouldPause() { return false; }
    @Override public void close() { flush(); super.close(); }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        int mx = (int)localX(mouseX), my = (int)localY(mouseY);
        var matrices = context.getMatrices(); matrices.push(); matrices.translate(left(), top(), 0); matrices.scale(scale(), scale(), 1);
        context.drawTexture(FRAME, 0, 0, 169, 237, 0, 0, 169, 213, 420, 427);
        // Replace the color controls with a matching dark panel; keep SSC's native left preview frame.
        context.fill(169, 14, 403, 237, 0xff151019);
        context.drawBorder(169, 14, 234, 223, 0xff8b7751);
        context.drawTextWithShadow(textRenderer, text(KoboldMorph.GROUP != null ? "morph_target" : "target_drake"), 177, 21, 0xe4cc8b);
        context.enableScissor((int)(left() + 20 * scale()), (int)(top() + 34 * scale()),
                (int)(left() + 162 * scale()), (int)(top() + 215 * scale()));
        try { if (target() != null) drawPlayer(context, target()); }
        finally { context.disableScissor(); }
        for (int i = firstRow; !chooseMorph && i < Math.min(rows.size(), firstRow + VISIBLE); i++) {
            var row = rows.get(i); int y = 37 + (i - firstRow) * ROW_HEIGHT;
            Text from = Text.translatable(row.id().equals("quad") ? "hud.ssc-extras.quad.biped" : "hud.ssc-extras.body." + row.id() + ".from");
            Text to = Text.translatable(row.id().equals("quad") ? "hud.ssc-extras.quad.quad" : "hud.ssc-extras.body." + row.id() + ".to");
            if (morphTarget == BodyMorphEditor.Target.KOBOLD && row.id().equals("arms")) to = text("kobold_part.arms");
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            GaugeGlyphs.icon(row.id(), false).draw(context, 176, y, ICON_SIZE);
            GaugeGlyphs.icon(row.id(), true).draw(context, 396 - ICON_SIZE, y, ICON_SIZE);
            RenderSystem.disableBlend();
            endpoint(context, from, 202, y + 1, false);
            context.drawCenteredTextWithShadow(textRenderer, Text.literal("→"), 286, y + 1, 0xe8e0ed);
            endpoint(context, to, 294, y + 1, true);
            context.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(Text.translatable("gui.ssc-extras.morph.target", row.target()).getString(), 168), 286, y + 13,
                    row.editable() ? 0xbb99d1 : 0x88818c);
        }
        context.drawCenteredTextWithShadow(textRenderer, Text.literal(Math.min(rows.size(), firstRow + 1) + "–" + Math.min(rows.size(), firstRow + VISIBLE) + "/" + rows.size()), 224, 223, 0xc1b3cd);
        context.drawCenteredTextWithShadow(textRenderer, status.getString().isEmpty() ? text("controls") : status, WIDTH / 2, 240, 0xc6b4d0);
        super.render(context, mx, my, delta);
        matrices.pop();
    }
    /** Keep translated endpoint names beside their icons without crossing the centered arrow. */
    private void endpoint(DrawContext context, Text label, int x, int y, boolean right) {
        int width = textRenderer.getWidth(label);
        float fit = Math.min(1, 76f / Math.max(1, width));
        var matrices = context.getMatrices(); matrices.push();
        matrices.translate(x + (right ? 76 - width * fit : 0), y + (1 - fit) * 4, 0);
        matrices.scale(fit, fit, 1);
        context.drawTextWithShadow(textRenderer, label, 0, 0, 0xe8e0ed);
        matrices.pop();
    }
    private void drawPlayer(DrawContext context, PlayerEntity player) {
        float body = player.bodyYaw, previousBody = player.prevBodyYaw, yaw = player.getYaw(), previousYaw = player.prevYaw;
        float head = player.headYaw, previousHead = player.prevHeadYaw, pitch = player.getPitch(), previousPitch = player.prevPitch;
        try {
            player.bodyYaw = player.prevBodyYaw = player.headYaw = player.prevHeadYaw = rotation;
            player.setYaw(rotation); player.prevYaw = rotation; player.setPitch(0); player.prevPitch = 0;
            int size = Math.max(1, (int)(Math.min(65, 133 / Math.max(1.8f, player.getHeight())) * zoom));
            InventoryScreen.drawEntity(context, 91, 206, size,
                    new Quaternionf().rotateZ((float)Math.PI).rotateX((float)Math.toRadians(tilt)),
                    new Quaternionf().rotateX((float)Math.toRadians(tilt)), player);
        } finally {
            player.bodyYaw = body; player.prevBodyYaw = previousBody; player.headYaw = head; player.prevHeadYaw = previousHead;
            player.setYaw(yaw); player.prevYaw = previousYaw; player.setPitch(pitch); player.prevPitch = previousPitch;
        }
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        double mx = localX(x), my = localY(y);
        if (button == 0 && viewport(mx, my)) { rotating = true; setFocused(null); return true; }
        draggingSlider = button == 0 ? sliders.stream().filter(s -> s.active && s.isMouseOver(mx, my)).findFirst().orElse(null) : null;
        return super.mouseClicked(mx, my, button);
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (rotating && button == 0) {
            rotation = MathHelper.wrapDegrees(rotation - (float)(dx / scale()) * 1.2f);
            tilt = MathHelper.clamp(tilt - (float)(dy / scale()) * .6f, -45, 45); return true;
        }
        return super.mouseDragged(localX(x), localY(y), button, dx / scale(), dy / scale());
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        rotating = false; draggingSlider = null; flush();
        return super.mouseReleased(localX(x), localY(y), button);
    }
    @Override public boolean mouseScrolled(double x, double y, double amount) {
        double mx = localX(x), my = localY(y);
        if (viewport(mx, my)) { zoom = MathHelper.clamp(zoom * (float)Math.pow(1.12, amount), .5f, 2.5f); return true; }
        if (mx >= 169 && mx < 403 && my >= 34 && my < 217) { scrollRows(amount > 0 ? -1 : 1); return true; }
        return super.mouseScrolled(mx, my, amount);
    }
    private final class MorphSlider extends SliderWidget {
        final int index;
        MorphSlider(int index, int x, int y, int width) {
            super(x, y, width, 13, Text.empty(), rows.get(index).units() / (double)BodyMorphState.MAX_PROGRESS);
            this.index = index; updateMessage();
        }
        void synchronize(int units) { value = units / (double)BodyMorphState.MAX_PROGRESS; updateMessage(); }
        @Override public void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
            int x = getX(), y = getY(), thumb = x + 4 + (int)Math.round(value * (width - 8));
            context.fill(x, y, x + width, y + height, 0xff241a2d);
            context.fill(x + 1, y + 1, thumb, y + height - 1, active ? 0xff653d80 : 0xff38303e);
            context.drawBorder(x, y, width, height, active && (isHovered() || isFocused()) ? 0xffd4bbeb : 0xff77617e);
            context.fill(thumb - 3, y + 1, thumb + 3, y + height - 1, active ? 0xffb795d0 : 0xff655c6c);
            context.drawCenteredTextWithShadow(textRenderer, getMessage(), x + width / 2, y + (height - 8) / 2,
                    active ? 0xfff5edfa : 0xff918798);
        }
        @Override protected void updateMessage() { setMessage(Text.literal(String.format(Locale.ROOT, "%.1f%%", value * 100))); }
        @Override protected void applyValue() {
            if (index >= rows.size()) return;
            int wireRow = morphTarget.wireRow(index);
            if (pendingRow >= 0 && pendingRow != wireRow) flush();
            int units = Math.max(rows.get(index).minimum(), (int)Math.round(value * BodyMorphState.MAX_PROGRESS));
            value = units / (double)BodyMorphState.MAX_PROGRESS;
            pendingRow = wireRow; pendingUnits = units; status = Text.empty();
        }
    }
}
