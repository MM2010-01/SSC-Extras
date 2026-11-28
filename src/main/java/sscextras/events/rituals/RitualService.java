package sscextras.events.rituals;

import static net.minecraft.SharedConstants.TICKS_PER_IN_GAME_DAY;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** Shared timing math; the existing claim owners retain eligibility, clocks and persistence. */
public record RitualService(int ticks) {
    public static final int DAY_TICKS = TICKS_PER_IN_GAME_DAY;
    public static final int DEFAULT_TICKS = 10 * DAY_TICKS;
    public static final int MAX_DAYS = Integer.MAX_VALUE / DAY_TICKS;

    public RitualService {
        if (ticks <= 0) throw new IllegalArgumentException("Service duration must be positive");
    }

    /** Round upward so a reminder never precedes its percentage of the required service. */
    public int threshold(int percent) {
        if (percent < 0 || percent > 100) throw new IllegalArgumentException("Invalid service percentage");
        return (int)((ticks * (long)percent + 99) / 100);
    }

    public int milestone(long progress) {
        return progress >= ticks ? 100 : progress >= threshold(80) ? 80 : progress >= threshold(50) ? 50 : 0;
    }

    public String days() { return days(ticks); }

    public static String days(long ticks) {
        return BigDecimal.valueOf(ticks).divide(BigDecimal.valueOf(DAY_TICKS), 4, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString();
    }
}
