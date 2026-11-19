package sscextras.entities.golem;

import net.minecraft.util.math.random.Random;

/** Shared saved-designation suffix; callers choose a role and retain the generated value. */
public final class GolemDesignations {
    private GolemDesignations() { }
    public static String suffix(Random random) {
        return String.format(java.util.Locale.ROOT, "%02d", random.nextInt(100)) + (char)('A' + random.nextInt(26));
    }
}
