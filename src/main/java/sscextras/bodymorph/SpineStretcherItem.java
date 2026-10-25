package sscextras.bodymorph;

import java.util.Map;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;

public final class SpineStretcherItem extends AbstractMoldItem {
    public static final Location BACK = new Location("chest", "back", "back", "back");
    public SpineStretcherItem() { super(new Settings().maxCount(1), BACK); }
    @Override public Map<Identifier, Identifier> targets(Location location) {
        return Map.of(BodyParts.TAIL, Stretchers.TAIL_SHAPE);
    }
    @Override public MorphRate rate(PlayerEntity player, Location location) { return new MorphRate(20, 20); }
}
