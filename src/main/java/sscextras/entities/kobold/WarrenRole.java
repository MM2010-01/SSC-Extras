package sscextras.entities.kobold;

import java.util.Locale;
import net.minecraft.text.Text;

public enum WarrenRole {
    RESIDENT, GUIDE, DEALER, CASHIER, GUARD, QUARTERMASTER, BUNKMATE, COOK, ARCHIVIST,
    BREWER, GARDENER, DRUMMER, SURVEYOR, KEEPER, SMITH, ARMORER, LAMPLIGHTER;

    private final String id = name().toLowerCase(Locale.ROOT);

    public String id() { return id; }

    public static WarrenRole fromId(String id) {
        for (var role : values()) if (role.id.equals(id)) return role;
        return RESIDENT;
    }

    public Text line(String topic) {
        return Text.translatable("dialogue.ssc-extras.warren." + id + "." + topic);
    }
}
