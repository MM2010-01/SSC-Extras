package sscextras.entities.player.bodymorph;

import java.util.Objects;
import net.minecraft.util.Identifier;

/** A semantic site, independent of client classes. Coordinates use its rig's rest-model pixel convention. */
public record BodyPart(Identifier id, Identifier parent, Kind kind, Attachment attachment) {
    public enum Kind { BODY, HEAD, NECK, LIMB, HAND, FOOT, DIGIT, CLAW, PAD, HORN, WING, FACE, TAIL }
    public record Attachment(String joint, float x, float y, float z) {
        public Attachment {
            Objects.requireNonNull(joint);
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) throw new IllegalArgumentException("Non-finite attachment");
        }
        public Attachment(String joint) { this(joint, 0, 0, 0); }
    }
    public BodyPart { Objects.requireNonNull(id); Objects.requireNonNull(kind); Objects.requireNonNull(attachment); }
}
