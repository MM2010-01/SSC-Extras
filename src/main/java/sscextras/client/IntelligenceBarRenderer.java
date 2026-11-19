package sscextras.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.ShapeShifterCurseFabric;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.util.UIPositionUtils;
import sscextras.entities.player.PlayerMind;

/** INT policy and its native SSC anchor; presentation belongs to AbstractGauge. */
public final class IntelligenceBarRenderer extends AbstractGauge {
    public record Position(int x, int barY) { }
    private static final Identifier BRAINS = new Identifier("ssc-extras", "textures/gui/int_brains.png");
    private static final Icon[] ICONS = new Icon[5];
    static {
        for (int tier = 0; tier <= 4; tier++) {
            int sprite = tier == 4 ? 0 : 5 - tier;
            ICONS[tier] = Icon.texture(BRAINS, sprite % 3 * 512, sprite / 3 * 512, 512, 1536, 1024);
        }
    }
    public IntelligenceBarRenderer() {
        super("int", "hud.ssc-extras.int.", "ssc-extras:mental_hint", Mode.DEPLETING, Preset.LEFT_ICON_RIGHT_TEXT,
                PlayerMind.POINTS_PER_LEVEL, PlayerMind.POINTS_PER_LEVEL, PlayerMind.POINTS_PER_LEVEL, PlayerMind.POINTS_PER_LEVEL);
    }
    @Override protected Sample sample(PlayerEntity player) {
        if (!PlayerMind.enabled(player)) return null;
        var tier = PlayerMind.effectiveInt(player);
        return new Sample(PlayerMind.effectivePoints(player), (int)Math.round(PlayerMind.points(player) * 100), 100,
                FormUtils.getPlayerForm(player).getFormID(), tier != PlayerMind.baseInt(player), ICONS[tier.ordinal()], null,
                tier.text(player).copy().styled(style -> style.withInsertion("ssc-extras:mental_hint")), null, null);
    }
    public void render(DrawContext context, float delta) {
        var client = MinecraftClient.getInstance();
        if (!allowed(client)) { reset(); return; }
        if (!update(client.player, delta)) return;
        var position = position(context.getScaledWindowWidth(), context.getScaledWindowHeight());
        draw(context, position.x(), position.barY() - BAR_Y);
    }
    /** Shared native HUD footprint so the body list can avoid it at large GUI scales. */
    public static Position position(int windowWidth, int windowHeight) {
        var config = ShapeShifterCurseFabric.clientConfig;
        var position = UIPositionUtils.getCorrectPosition(config.instinctBarPosType, config.instinctBarPosOffsetX, config.instinctBarPosOffsetY);
        int x = Math.max(0, Math.min(windowWidth - WIDTH, position.getLeft()));
        int y = Math.max(52, Math.min(windowHeight - 5, position.getRight() - 24));
        return new Position(x, y);
    }
}
