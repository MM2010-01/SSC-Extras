package sscextras.items.morph;

import java.util.Map;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import sscextras.entities.player.bodymorph.BodyParts;
import sscextras.entities.player.bodymorph.MorphRate;

public final class SnoutStretcherItem extends AbstractMoldItem {
    public static final Location FACE = new Location("head", "face", "head", "face");
    public SnoutStretcherItem() { super(new Settings().maxCount(1), FACE); }
    @Override public Map<Identifier, Identifier> targets(Location location) {
        return Map.of(BodyParts.FACE, Stretchers.SNOUT_SHAPE);
    }
    @Override public MorphRate rate(PlayerEntity player, Location location) { return Stretchers.trainingRate(player); }
    @Override public int clockTicks(PlayerEntity player) { return Stretchers.clockTicks(player); }
}
