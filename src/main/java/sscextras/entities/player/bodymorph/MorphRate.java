package sscextras.entities.player.bodymorph;

/** Integer progress units per online server ticks; no wall-clock or offline catch-up. */
public record MorphRate(int units, int interval) {
    public static final MorphRate NONE = new MorphRate(0, 1);
    public MorphRate {
        if (units < 0 || interval < 1) throw new IllegalArgumentException("Invalid morph rate");
    }
}
