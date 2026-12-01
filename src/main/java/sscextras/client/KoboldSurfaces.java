package sscextras.client;

import com.mojang.blaze3d.platform.GlStateManager;
import java.util.Arrays;
import java.util.LinkedHashMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.texture.*;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.ColorHelper;
import net.minecraft.util.math.MathHelper;
import net.onixary.shapeShifterCurseFabric.util.FormTextureUtils;
import org.lwjgl.opengl.GL11;
import sscextras.entities.kobold.KoboldMorph;
import sscextras.entities.player.bodymorph.BodyMorphState;

/** The same pigment and painted eyes on the native skin and the authored Kobold UVs. */
public final class KoboldSurfaces {
    private static final int MAX = BodyMorphState.MAX_PROGRESS;
    private static final int EYE_X_SAMPLES = 4;
    private static final int FACE_STRIDE = 32 * EYE_X_SAMPLES;
    private static final int PUPIL = 0xff000000;
    private record Key(AbstractTexture skin, AbstractTexture atlas, int scales, int eyes, int eyeLift, boolean human) {}
    private record Pixels(int width, int height, int[] colors) {
        int at(int x, int y, int gridWidth, int gridHeight) {
            return colors[(y * height / gridHeight) * width + x * width / gridWidth];
        }
        static Pixels copy(NativeImage image) {
            return new Pixels(image.getWidth(), image.getHeight(), image.copyPixelsRgba());
        }
    }
    private static final LinkedHashMap<AbstractTexture, Pixels> SOURCES = new LinkedHashMap<>(16, .75f, true);
    private static final LinkedHashMap<Key, Identifier> SURFACES = new LinkedHashMap<>(32, .75f, true);

    private KoboldSurfaces() {}
    public static Identifier originalSkin(AbstractClientPlayerEntity player, Identifier skin) {
        var state = BodyMorphState.get(player);
        if (state.koboldScales() == 0 && state.koboldEyes() == 0
                || !KoboldMorph.original(FormTextureUtils.getPlayerForm_Render(player))
                || sscextras.entities.petrification.Petrification.replaceTexture(player)) return skin;
        var atlas = KoboldTextures.player(player, KoboldMorph.nearest(state.koboldBuild()));
        return texture(skin, atlas, state.koboldScales(), state.koboldEyes(), 0, true);
    }
    static Identifier texture(Identifier skin, Identifier atlas, int scales, int eyes, int eyeLift, boolean human) {
        if (human && scales == 0 && eyes == 0 && eyeLift == 0) return skin;
        var manager = MinecraftClient.getInstance().getTextureManager();
        // Full pigment and full eyes on the authored material can share one result per palette.
        var source = !human && scales == MAX && eyes == MAX ? atlas : skin;
        var key = new Key(manager.getTexture(source), manager.getTexture(atlas), scales, eyes, eyeLift, human);
        var existing = SURFACES.get(key);
        if (existing != null) return existing;
        var skinPixels = pixels(key.skin);
        var atlasPixels = pixels(key.atlas);
        if (skinPixels == null || atlasPixels == null) return human ? skin : atlas;
        var image = paint(skinPixels, atlasPixels, scales / (float)MAX, eyes, eyeLift, human);
        if (SURFACES.size() == 32) manager.destroyTexture(SURFACES.remove(SURFACES.keySet().iterator().next()));
        var id = manager.registerDynamicTexture("ssc_extras_kobold_surface", new NativeImageBackedTexture(image));
        SURFACES.put(key, id);
        return id;
    }
    private static Pixels pixels(AbstractTexture texture) {
        var known = SOURCES.get(texture);
        if (known != null) return known;
        Pixels pixels;
        if (texture instanceof NativeImageBackedTexture dynamic && dynamic.getImage() != null) {
            pixels = Pixels.copy(dynamic.getImage());
        } else {
            // Downloaded and legacy skins are already processed by Minecraft at this point.
            // Read a source once, including textures supplied by another skin loader.
            int binding = GlStateManager._getInteger(GL11.GL_TEXTURE_BINDING_2D);
            int alignment = GlStateManager._getInteger(GL11.GL_PACK_ALIGNMENT);
            try {
                texture.bindTexture();
                int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
                int height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
                if (width == 0 || height == 0) return null;
                try (var image = new NativeImage(width, height, false)) {
                    image.loadFromTextureImage(0, false);
                    pixels = Pixels.copy(image);
                }
            } finally {
                GlStateManager._pixelStore(GL11.GL_PACK_ALIGNMENT, alignment);
                GlStateManager._bindTexture(binding);
            }
        }
        if (SOURCES.size() == 32) SOURCES.remove(SOURCES.keySet().iterator().next());
        SOURCES.put(texture, pixels);
        return pixels;
    }
    private static NativeImage paint(Pixels skin, Pixels atlas, float scales, int eyes, int eyeLift, boolean human) {
        int uvWidth = human ? 256 : 128, faceU = human ? 32 : 96;
        int baseWidth = human ? (eyes > 0 || eyeLift > 0 ? Math.max(256, skin.width) : skin.width) : atlas.width;
        int height = human ? baseWidth * skin.height / skin.width : atlas.height;
        // Only the horizontal axis needs finer samples for a moving, hard pupil edge.
        int width = eyes > 0 ? Math.max(baseWidth, uvWidth * EYE_X_SAMPLES) : baseWidth;
        var result = new NativeImage(width, height, false);
        int pigment = atlas.at(0, 0, 128, 96);
        int complexion = ColorHelper.Argb.lerp(.5f, skin.at(9, 14, 64, 64), skin.at(14, 14, 64, 64));
        int skinLight = FormTextureUtils.getGreyScale(complexion), scaleLight = FormTextureUtils.getGreyScale(pigment);
        int[] eyesOnly = eyes > 0 ? eyePixels(skin, atlas, (eyes - 1) / (float)(MAX - 1), eyeLift) : null;
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int source, color, faceX, faceY;
            if (human) {
                int u = x * 256 / width, v = y * 256 / height;
                source = skin.at(x, y, width, height);
                faceX = u - 32;
                faceY = v - 32;
                color = ColorHelper.Argb.lerp(scales, source, shade(pigment, source, skinLight));
            } else {
                int u = x * 128 / width, v = y * 96 / height;
                faceX = u - 96;
                faceY = v;
                source = atlas.at(x, y, width, height);
                color = ColorHelper.Argb.lerp(scales, shade(complexion, source, scaleLight), source);
            }
            // The authored eyes occupy these two strips on the front face only.
            if (faceY >= 10 && faceY < 25 && (faceX >= 2 && faceX < 12 || faceX >= 20 && faceX < 30)) {
                boolean skinEyeColumn = faceX >= 4 && faceX < 28;
                if (eyesOnly != null) {
                    int fineX = x * (uvWidth * EYE_X_SAMPLES) / width - faceU * EYE_X_SAMPLES;
                    int eyeColor = eyesOnly[faceY * FACE_STRIDE + fineX];
                    if (eyeColor != 0) {
                        result.setColor(x, y, eyeColor);
                        continue;
                    }
                }
                if (!human) {
                    // The first tile is the same face shading before the eyes are painted.
                    int scalesOnly = atlas.at(faceX, faceY, 128, 96);
                    color = ColorHelper.Argb.lerp(scales, shade(complexion, scalesOnly, scaleLight), scalesOnly);
                } else if ((eyesOnly != null || eyeLift > 0) && skinEyeColumn && faceY >= 16 && faceY < 24) {
                    // Cover only pixels exposed when the two-row SSC eye rises or narrows.
                    int cheek = skin.at(x, y + height / 32, width, height);
                    color = ColorHelper.Argb.lerp(scales, cheek, shade(pigment, cheek, skinLight));
                }
                int skinY = faceY + eyeLift;
                if (eyesOnly == null && skinEyeColumn && skinY >= 16 && skinY < 24) {
                    color = human ? skin.at(x, y + eyeLift * height / 256, width, height)
                            : skin.at(32 + faceX, 32 + skinY, 256, 256);
                }
            }
            result.setColor(x, y, source & 0xff000000 | color & 0x00ffffff);
        }
        return result;
    }
    private static int[] eyePixels(Pixels skin, Pixels atlas, float progress, int eyeLift) {
        // SSC paints each eye as a 2 × 2 square at skin (9,12) and (13,12).
        // Muzzle growth positions the socket. The eye slider keeps its gaze fixed.
        int[] face = new int[32 * FACE_STRIDE];
        int muzzleOffset = Math.round(eyeLift * .5f);
        int top = 16 - eyeLift - muzzleOffset, width = 8 + muzzleOffset;
        int irisWidth = Math.round(width * .5f);
        int contraction = Math.round(progress * EYE_X_SAMPLES);
        int pupilWidth = 2 * EYE_X_SAMPLES - contraction;
        int atlasWhite = atlas.at(98, 10, 128, 96);
        for (int side = 0; side < 2; side++) {
            boolean left = side == 0;
            int start = left ? 12 - width : 20, irisX = left ? 12 - irisWidth : 20;
            int wideX = irisX + (irisWidth - 2 + (left ? 1 : 0)) / 2;
            int slitX = irisX + (irisWidth - 1 + (left ? 1 : 0)) / 2;
            int pupilX = wideX * EYE_X_SAMPLES + (slitX > wideX ? contraction : 0);
            int irisU = left ? 103 : 116;
            int white = ColorHelper.Argb.lerp(progress, skin.at(left ? 38 : 58, 50, 256, 256), atlasWhite);
            int iris = ColorHelper.Argb.lerp(progress, skin.at(left ? 42 : 54, 50, 256, 256), atlas.at(irisU, 10, 128, 96));
            int irisStart = irisX * EYE_X_SAMPLES, irisEnd = (irisX + irisWidth) * EYE_X_SAMPLES;
            rectangle(face, start * EYE_X_SAMPLES, top, width * EYE_X_SAMPLES, 6, white);
            rectangle(face, irisStart, top, irisEnd - irisStart, 6, iris);
            int irisLight = FormTextureUtils.getGreyScale(iris);
            if (irisLight < 64) {
                int rim = ColorHelper.Argb.lerp((64 - irisLight) / 128f, iris, atlasWhite);
                int rimStart = Math.max(irisStart, pupilX - EYE_X_SAMPLES);
                int rimEnd = Math.min(irisEnd, pupilX + pupilWidth + EYE_X_SAMPLES);
                rectangle(face, rimStart, top, rimEnd - rimStart, 5, rim);
            }
            rectangle(face, pupilX, top, pupilWidth, 5, PUPIL);
            int glintX = left ? irisStart : irisEnd - EYE_X_SAMPLES;
            int glint = ColorHelper.Argb.lerp(progress, 0xffffffff, atlas.at(irisU + 1, 11, 128, 96));
            int glintContrast = FormTextureUtils.getGreyScale(glint) - irisLight;
            if (glintContrast < 32) {
                // A single shadow pixel outlines the catchlight on a very pale iris.
                int shadow = ColorHelper.Argb.lerp(Math.min(.5f, (32 - glintContrast) / 128f), iris, PUPIL);
                rectangle(face, glintX, top + 2, EYE_X_SAMPLES, 1, shadow);
            }
            rectangle(face, glintX, top + 1, EYE_X_SAMPLES, 1, glint);
        }
        return face;
    }
    private static void rectangle(int[] face, int x, int y, int width, int height, int color) {
        for (int row = y; row < y + height; row++)
            Arrays.fill(face, row * FACE_STRIDE + x, row * FACE_STRIDE + x + width, color | 0xff000000);
    }
    private static int shade(int tone, int detail, int referenceLight) {
        int shift = (FormTextureUtils.getGreyScale(detail) - referenceLight) / 2;
        return 0xff000000 | (MathHelper.clamp((tone >> 16 & 255) + shift, 0, 255) << 16)
                | (MathHelper.clamp((tone >> 8 & 255) + shift, 0, 255) << 8) | MathHelper.clamp((tone & 255) + shift, 0, 255);
    }
    static void clear() {
        var manager = MinecraftClient.getInstance().getTextureManager();
        SURFACES.values().forEach(manager::destroyTexture);
        SURFACES.clear();
        SOURCES.clear();
    }
}
