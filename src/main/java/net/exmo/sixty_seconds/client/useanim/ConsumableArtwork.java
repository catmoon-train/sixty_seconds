package net.exmo.sixty_seconds.client.useanim;

import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Maps the project's existing item icons to packaging ink and volumetric food silhouettes. */
final class ConsumableArtwork {
    private static final Map<String, ConsumableArtwork> CACHE = new HashMap<>();
    final ResourceLocation texture;
    private final int width, height, left, top, right, bottom;
    private final int[][] pixels;
    private final float stampU, stampV, stampW, stampH;

    static ConsumableArtwork of(ConsumableSpec spec) {
        return CACHE.computeIfAbsent(spec.itemId(), ConsumableArtwork::load);
    }

    private static ConsumableArtwork load(String id) {
        ResourceLocation item = ResourceLocation.parse(id);
        String model = "/assets/" + item.getNamespace() + "/models/item/" + item.getPath() + ".json";
        try (var stream = ConsumableArtwork.class.getResourceAsStream(model)) {
            if (stream == null) throw new IllegalStateException("Missing item model " + model);
            var json = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            ResourceLocation sprite = ResourceLocation.parse(json.getAsJsonObject("textures").get("layer0").getAsString());
            var texture = sprite.withPath(path -> "textures/" + path + ".png");
            try (var png = ConsumableArtwork.class.getResourceAsStream("/assets/" + texture.getNamespace() + "/" + texture.getPath())) {
                // Vanilla art can live outside the mod jar; the GPU resolves it from the game resource pack.
                if (png == null && !texture.getNamespace().equals(item.getNamespace())) return new ConsumableArtwork(texture, null);
                var image = png == null ? null : ImageIO.read(png);
                if (image == null) throw new IllegalStateException("Missing item art " + texture);
                int[][] pixels = new int[image.getHeight()][image.getWidth()];
                for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) pixels[y][x] = image.getRGB(x, y);
                return new ConsumableArtwork(texture, pixels);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read consumable sprite " + id, e);
        }
    }

    private ConsumableArtwork(ResourceLocation texture, int[][] pixels) {
        this.texture = texture;
        this.pixels = pixels;
        width = pixels == null ? 16 : pixels[0].length;
        height = pixels == null ? 16 : pixels.length;
        int x0 = width, x1 = -1, y0 = height, y1 = -1;
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) if (solid(x, y)) {
            x0 = Math.min(x0, x); x1 = Math.max(x1, x);
            y0 = Math.min(y0, y); y1 = Math.max(y1, y);
        }
        if (pixels != null && x1 < 0) throw new IllegalStateException("Empty item art " + texture);
        left = pixels == null ? 2 : x0;
        right = pixels == null ? 13 : x1;
        top = pixels == null ? 2 : y0;
        bottom = pixels == null ? 13 : y1;
        // Sample the central print, excluding the icon's black silhouette and transparent corners.
        int sx = (right - left + 1) / 5, sy = (bottom - top + 1) / 5;
        stampU = (left + sx + .02F) / width;
        stampV = (top + sy + .02F) / height;
        stampW = (right - left + 1 - 2 * sx - .04F) / width;
        stampH = (bottom - top + 1 - 2 * sy - .04F) / height;
    }

    private boolean solid(int x, int y) {
        return pixels != null && x >= 0 && x < width && y >= 0 && y < height && (pixels[y][x] >>> 24) >= 128;
    }

    void stamp(UseAnimCanvas canvas, AnimFrame frame, double w, double h, int color) {
        quad(canvas, frame.point(-w / 2, h / 2, 0), frame.point(w / 2, h / 2, 0),
                frame.point(w / 2, -h / 2, 0), frame.point(-w / 2, -h / 2, 0), color, stampU, stampV, stampW, stampH);
    }

    private static void quad(UseAnimCanvas canvas, AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d,
                             int color, float u, float v, float w, float h) {
        if (d.subtract(a).cross(b.subtract(a)).dot(a) < 0) canvas.itemTexturedFace(a, b, c, d, color, u, v, w, h);
    }

    /** Closed relief: full-color front/back, stepped thickness, and flesh-colored bite edges. */
    void relief(ConsumableGeometry out, AnimFrame f, double size, double depth, double remaining, int side, int inside) {
        if (pixels == null || remaining <= 0) return;
        int cols = right - left + 1, rows = bottom - top + 1;
        double step = size / Math.max(cols, rows);
        for (int y = top; y <= bottom; y++) for (int x = left; x <= right; x++) {
            if (!kept(x, y, remaining, side)) continue;
            double x0 = (x - left - cols * .5) * step, x1 = x0 + step;
            double y1 = (rows * .5 - (y - top)) * step, y0 = y1 - step;
            double z = thickness(x, y, depth);
            float u = (x + .02F) / width, v = (y + .02F) / height, du = .96F / width, dv = .96F / height;
            quad(out.canvas, f.point(x0, y1, z), f.point(x1, y1, z), f.point(x1, y0, z), f.point(x0, y0, z), 0xFFFFFF, u, v, du, dv);
            quad(out.canvas, f.point(x1, y1, -z), f.point(x0, y1, -z), f.point(x0, y0, -z), f.point(x1, y0, -z), 0xD6D6D6, u + du, v, -du, dv);
            int skin = pixels[y][x] & 0xFFFFFF;
            edge(out, f, x - 1, y, remaining, side, depth, z, x0, y0, x0, y1, skin, inside);
            edge(out, f, x + 1, y, remaining, side, depth, z, x1, y1, x1, y0, skin, inside);
            edge(out, f, x, y - 1, remaining, side, depth, z, x0, y1, x1, y1, skin, inside);
            edge(out, f, x, y + 1, remaining, side, depth, z, x1, y0, x0, y0, skin, inside);
        }
    }

    private boolean kept(int x, int y, double remaining, int side) {
        if (!solid(x, y)) return false;
        if (remaining >= .999) return true;
        double across = (side > 0 ? x - left : right - x) / (double) Math.max(1, right - left);
        double down = (y - top) / (double) Math.max(1, bottom - top);
        // The mouth is inward from the held object, so the bite starts at its upper inner corner.
        return Math.hypot(across * .80, down) + .045 * ((x + 2 * y) % 3) > 1.22 * (1 - remaining);
    }

    private double thickness(int x, int y, double depth) {
        if (!solid(x - 1, y) || !solid(x + 1, y) || !solid(x, y - 1) || !solid(x, y + 1)) return depth * .29;
        return depth * .5;
    }

    private void edge(ConsumableGeometry out, AnimFrame f, int nx, int ny, double remaining, int side, double depth,
                      double z, double ax, double ay, double bx, double by, int skin, int inside) {
        double neighbor = kept(nx, ny, remaining, side) ? thickness(nx, ny, depth) : -z;
        if (neighbor >= z) return;
        int color = solid(nx, ny) && neighbor < 0 ? inside : ActionRenderer.shade(skin, .82);
        out.face(f.point(ax, ay, z), f.point(bx, by, z), f.point(bx, by, neighbor), f.point(ax, ay, neighbor), color);
        if (neighbor > 0) out.face(f.point(ax, ay, -neighbor), f.point(bx, by, -neighbor),
                f.point(bx, by, -z), f.point(ax, ay, -z), color);
    }
}
