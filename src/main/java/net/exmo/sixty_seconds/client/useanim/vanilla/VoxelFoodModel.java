package net.exmo.sixty_seconds.client.useanim.vanilla;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.client.useanim.AnimFrame;
import net.exmo.sixty_seconds.client.useanim.AnimPoint;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 原版食物的体素模型数据，统一使用 JSON 格式：
 * {@code {"kind":"sliced|single","center":[x,y,z],"scale":s,"slices":[[[axis,side,plane,a,b,w,h,color],...],...]}}
 * 每个 {@link Quad} 保存原始体素坐标与颜色，由动作渲染时统一变换到手掌坐标系。
 */
public final class VoxelFoodModel {

    public record Quad(int axis, int side, double plane, double a, double b, double w, double h, int color) {
    }

    private static final Map<Integer, VoxelFoodModel> CACHE = new HashMap<>();

    private final List<List<Quad>> states;
    private final double centerX;
    private final double centerY;
    private final double centerZ;
    private final double scale;
    private final boolean sliced;

    private VoxelFoodModel(List<List<Quad>> states, double centerX, double centerY, double centerZ, double scale, boolean sliced) {
        this.states = states;
        this.centerX = centerX;
        this.centerY = centerY;
        this.centerZ = centerZ;
        this.scale = scale;
        this.sliced = sliced;
    }

    public static VoxelFoodModel get(VanillaFoodSpec spec) {
        if (spec == null || spec.model() == null) {
            return null;
        }
        return CACHE.computeIfAbsent(spec.index(), ignored -> load(spec));
    }

    private static VoxelFoodModel load(VanillaFoodSpec spec) {
        String path = "/assets/sixty_seconds/itemanim/vanilla/" + spec.model();
        try (InputStream stream = VoxelFoodModel.class.getResourceAsStream(path)) {
            if (stream == null) {
                SixtySeconds.LOGGER.warn("[60s] Missing vanilla food voxel model: {}", path);
                return null;
            }
            JsonObject root = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            return parse(root);
        } catch (Exception e) {
            SixtySeconds.LOGGER.warn("[60s] Failed to read vanilla food voxel model {}", path, e);
            return null;
        }
    }

    private static VoxelFoodModel parse(JsonObject root) {
        if (!root.has("center") || !root.has("scale") || !root.has("slices")) {
            return null;
        }
        JsonArray center = root.getAsJsonArray("center");
        if (center.size() < 3) {
            return null;
        }
        double centerX = center.get(0).getAsDouble();
        double centerY = center.get(1).getAsDouble();
        double centerZ = center.get(2).getAsDouble();
        double scale = root.get("scale").getAsDouble();
        String kind = root.has("kind") ? root.get("kind").getAsString() : "single";
        List<List<Quad>> states = new ArrayList<>();
        for (JsonElement sliceElement : root.getAsJsonArray("slices")) {
            List<Quad> quads = new ArrayList<>();
            if (sliceElement.isJsonArray()) {
                for (JsonElement rectElement : sliceElement.getAsJsonArray()) {
                    if (!rectElement.isJsonArray()) {
                        continue;
                    }
                    JsonArray rect = rectElement.getAsJsonArray();
                    if (rect.size() < 8) {
                        continue;
                    }
                    quads.add(new Quad(
                            rect.get(0).getAsInt(),
                            rect.get(1).getAsInt(),
                            rect.get(2).getAsDouble(),
                            rect.get(3).getAsDouble(),
                            rect.get(4).getAsDouble(),
                            rect.get(5).getAsDouble(),
                            rect.get(6).getAsDouble(),
                            rect.get(7).getAsInt()
                    ));
                }
            }
            states.add(Collections.unmodifiableList(quads));
        }
        if (states.isEmpty()) {
            return null;
        }
        boolean sliced = "sliced".equals(kind) && states.size() > 1;
        return new VoxelFoodModel(Collections.unmodifiableList(states), centerX, centerY, centerZ, scale, sliced);
    }

    public boolean isSliced() {
        return sliced;
    }

    /** 第 eaten 口之后仍存在的模型切片；sliced 模式按切片段选择，其余返回合并模型。 */
    public List<Quad> state(int eaten) {
        if (sliced) {
            return states.get(Math.min(Math.max(0, eaten), states.size() - 1));
        }
        return states.get(0);
    }

    /** 将体素原始坐标变换到当前手持坐标系。 */
    public AnimPoint transform(AnimFrame frame, double x, double y, double z, double shrink) {
        return frame.point(
                (x - centerX) * scale * shrink,
                (y - centerY) * scale * shrink,
                (z - centerZ) * scale * shrink
        );
    }
}
