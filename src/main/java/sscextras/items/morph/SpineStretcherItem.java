package sscextras.items.morph;

import java.util.Map;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import sscextras.entities.player.bodymorph.BodyParts;
import sscextras.entities.player.bodymorph.MorphRate;

public final class SpineStretcherItem extends AbstractMoldItem {
    public static final Location SPINE = new Location("chest", "spine", "spine", "spine");
    public SpineStretcherItem() { super(new Settings().maxCount(1), SPINE); }
    @Override public Map<Identifier, Identifier> targets(Location location) {
        return Map.of(BodyParts.TAIL, Stretchers.TAIL_SHAPE);
    }
    @Override public MorphRate rate(PlayerEntity player, Location location) { return Stretchers.trainingRate(player); }
    @Override public int clockTicks(PlayerEntity player) { return Stretchers.clockTicks(player); }
}
