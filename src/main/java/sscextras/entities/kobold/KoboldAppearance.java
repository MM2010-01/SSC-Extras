package sscextras.entities.kobold;

import com.google.gson.Gson;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.util.math.random.Random;

/** A character's UUID supplies independent, repeatable palette, physique and personal name draws. */
public final class KoboldAppearance {
    public record Preset(String id, String scales, String belly, List<List<String>> names) {}
    private record Catalog(List<List<String>> neutral, List<Preset> presets) {}
    private static final Catalog CATALOG;
    static {
        try (var reader = new InputStreamReader(Objects.requireNonNull(KoboldAppearance.class.getResourceAsStream(
                "/data/ssc-extras/kobold_names.json")), StandardCharsets.UTF_8)) {
            CATALOG = new Gson().fromJson(reader, Catalog.class);
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    private KoboldAppearance() {}
    public static Preset preset(int index) { return CATALOG.presets().get(index); }
    public static int palette(UUID id) { return Math.floorMod(Long.hashCode(id.getLeastSignificantBits()), CATALOG.presets().size()); }
    public static int palette(UUID id,int choice) { return choice>0 && choice<=count() ? choice-1 : palette(id); }
    public static int body(UUID id) { return Math.floorMod(Long.hashCode(id.getMostSignificantBits()), 3); }
    public static String name(UUID id, int color, int body) {
        var draw = Random.create(id.getLeastSignificantBits() ^ Long.rotateLeft(id.getMostSignificantBits(), 19));
        var pool = (draw.nextInt(5) == 0 ? CATALOG.neutral() : preset(color).names()).get(body);
        return pool.get(draw.nextInt(pool.size()));
    }
    public static int count() { return CATALOG.presets().size(); }
}
