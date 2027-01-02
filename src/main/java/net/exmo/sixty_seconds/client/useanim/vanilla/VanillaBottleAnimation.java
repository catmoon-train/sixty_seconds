package net.exmo.sixty_seconds.client.useanim.vanilla;

import net.exmo.sixty_seconds.client.useanim.ActionRenderer;
import net.exmo.sixty_seconds.client.useanim.AnimFrame;
import net.exmo.sixty_seconds.client.useanim.AnimPoint;
import net.exmo.sixty_seconds.client.useanim.ArmRig;
import net.exmo.sixty_seconds.client.useanim.HandMesh;
import net.exmo.sixty_seconds.client.useanim.UseAnimCanvas;

/**
 * 原版瓶装饮品（药水/蜂蜜瓶）的第一人称开瓶—举起—饮用—放下动作。
 * 几何、配色与时间点均与 {@link VanillaBottleSpec} 中的器形/颜色规格绑定。
 */
public final class VanillaBottleAnimation extends ActionRenderer {

    private static final double GRID = 1.0 / 6.0;
    private static final int WHITE = 16773585;
    private static final int STOPPER_DARK = 8868141;
    private static final int STOPPER_LIGHT = 12219968;

    private final VanillaBottleSpec.Vessel vessel;
    private final VanillaBottleSpec.Finish finish;
    private final boolean stoppered;
    private final double halfWidth;
    private final double halfDepth;
    private final double bottom;
    private final double shoulder;
    private final double mouth;
    private final double neck;
    private final double top;
    private final double grip;
    private final int liquid;
    private final int label;
    private final int capColor;
    private final int lightLiquid;
    private final int darkLiquid;

    public VanillaBottleAnimation(VanillaBottleSpec spec, UseAnimCanvas canvas, HandMesh hand) {
        super(canvas, hand);
        this.vessel = spec.vessel();
        this.finish = vessel.finish();
        this.stoppered = spec.stoppered();
        this.liquid = spec.liquidColor();
        this.label = spec.labelColor();
        int[] segments = vessel.segments();
        int totalHeight = 0;
        int widestStart = 0;
        int widestWidth = 0;
        int widestHeight = 0;
        for (int i = 0; i < segments.length; i += 2) {
            if (segments[i] < 0) {
                widestWidth = -segments[i];
                widestHeight = segments[i + 1];
                widestStart = totalHeight;
            }
            totalHeight += segments[i + 1];
        }
        this.bottom = -(totalHeight + vessel.neckHeight() + 2) * GRID / 2.0;
        this.shoulder = bottom + totalHeight * GRID;
        this.halfWidth = widestWidth * GRID / 2.0;
        this.halfDepth = Math.min(vessel.thickness(), widestWidth) * GRID / 2.0;
        this.grip = bottom + widestStart * GRID + widestHeight * GRID * 0.5;
        this.mouth = shoulder + vessel.neckHeight() * GRID;
        this.neck = vessel.mouthWidth() * GRID / 2.0;
        this.top = mouth + 0.095;
        this.capColor = stoppered ? STOPPER_LIGHT : label;
        this.lightLiquid = mixColor(liquid, 15399679, 0.38);
        this.darkLiquid = mixColor(liquid, 1052445, 0.32);
    }

    private static int mixColor(int from, int to, double t) {
        return tint(from, 1.0 - t, 1.0 - t, 1.0 - t) + tint(to, t, t, t);
    }

    private void layer(AnimFrame frame, double y, double halfW, double halfD, double height, int color) {
        box(frame, 0.0, y, 0.0, halfW * 2.0, height, halfD * 2.0, color);
    }

    private boolean clearGlass() {
        return finish == VanillaBottleSpec.Finish.WIDE_MOUTH || finish == VanillaBottleSpec.Finish.MEDICINE_BOTTLE;
    }

    private void renderBody(AnimFrame base) {
        boolean clearGlass = clearGlass();
        int glassTopColor = clearGlass ? 12772073 : mixColor(liquid, 11921117, 0.15);
        int[] segments = vessel.segments();
        double y = bottom;
        for (int i = 0; i < segments.length; i += 2) {
            double halfW = Math.abs(segments[i]) * GRID / 2.0;
            double halfD = Math.min(vessel.thickness() * GRID / 2.0, halfW);
            double segmentHeight = segments[i + 1] * GRID;
            int color = liquid;
            if (i == 0 && segmentHeight <= 0.5) {
                color = darkLiquid;
            }
            if (i == segments.length - 2 && clearGlass && segments[i] > 0) {
                color = glassTopColor;
            }
            if (segments[i] < 0 && i == 0) {
                layer(base, y + GRID * 0.5, halfW, halfD, GRID, darkLiquid);
                layer(base, y + (GRID + segmentHeight) * 0.5, halfW, halfD, segmentHeight - GRID, liquid);
            } else {
                layer(base, y + segmentHeight * 0.5, halfW, halfD, segmentHeight, color);
            }
            if (segments[i] < 0) {
                for (int rotation = 0; rotation < 2; rotation++) {
                    AnimFrame labelFrame = base.rotate(0.0, rotation * 180.0, 0.0).translate(0.0, grip, halfD);
                    if (clearGlass) {
                        double markHeight = Math.min(2.0 / 3.0, segmentHeight * 0.34);
                        int markColor = mixColor(liquid, 15792895, 0.74);
                        double markX = -halfW + GRID * 1.4;
                        box(labelFrame, markX, segmentHeight * 0.5 - markHeight * 0.5 - 0.1433333333333333,
                                0.006, GRID, markHeight, 0.016, markColor);
                        box(labelFrame, markX + GRID, segmentHeight * 0.5 - 0.22666666666666668,
                                0.006, GRID, GRID, 0.016, markColor);
                    }
                    renderLabel(labelFrame, halfW, segmentHeight);
                }
                if (clearGlass) {
                    for (int sx : new int[]{1, -1}) {
                        box(base, sx * (halfW + 0.01), grip - segmentHeight * 0.5 + 0.09166666666666667, 0.0,
                                0.023, 0.18333333333333335, halfD * 2.0, mixColor(liquid, 4731471, 0.23));
                    }
                }
            }
            y += segmentHeight;
        }

        double neckHeight = mouth - shoulder;
        layer(base, shoulder + (neckHeight - 0.064) * 0.5, neck, neck, neckHeight - 0.064, glassTopColor);
        if (neckHeight >= 2.0 / 3.0) {
            double ringHeight = GRID * 1.35;
            layer(base, mouth - ringHeight / 2.0 - 0.057, neck + 0.033, neck + 0.033, ringHeight,
                    stoppered ? label : capColor);
        }
        boxFrame(base.translate(0.0, mouth + 0.012, 0.0), neck * 2.0 + 0.136, neck * 2.0 + 0.136, 0.105, 0.154,
                clearGlass ? 15005431 : lightLiquid);
        layer(base, mouth - 0.06, neck - 0.036, neck - 0.036, 0.016, shade(liquid, 0.19));
        if (neckHeight > 2.0 / 3.0) {
            for (int sx : new int[]{1, -1}) {
                box(base, -neck + 0.07833333333333332, shoulder + neckHeight * 0.37, sx * (neck + 0.007),
                        0.12, neckHeight * 0.65, 0.018, lightLiquid);
            }
        }
        if (finish == VanillaBottleSpec.Finish.WIDE_MOUTH) {
            layer(base, shoulder + 0.015, neck + 0.18, neck + 0.18, 0.135, WHITE);
            for (int sx : new int[]{-1, 1}) {
                AnimFrame sideFrame = base.rotate(0.0, sx == 1 ? 0.0 : 180.0, 0.0);
                box(sideFrame, 0.0, -0.25, halfDepth + 0.018, halfWidth * 2.0, GRID, 0.04, 16760901);
                box(sideFrame, -0.19, -0.5, halfDepth + 0.023, 1.0 / 3.0, 1.0 / 3.0, 0.045, 16760901);
                box(sideFrame, 0.42, -0.41666666666666663, halfDepth + 0.023, GRID, GRID, 0.045, 16760901);
                box(sideFrame, 0.0, bottom + 0.2583333333333333, halfDepth + 0.018, halfWidth * 2.0,
                        0.18333333333333335, 0.04, 13526807);
            }
        }
    }

    /** 瓶身标签；当前原版两条规格分别使用宽口（无贴标）与药瓶（底部色带+小标）。 */
    private void renderLabel(AnimFrame frame, double halfW, double segmentHeight) {
        if (finish == VanillaBottleSpec.Finish.WIDE_MOUTH) {
            return;
        }
        box(frame, 0.0, -segmentHeight * 0.5 + 0.09166666666666667, 0.017,
                halfW * 2.0, 0.18333333333333335, 0.04, darkLiquid);
        box(frame, halfW - 0.25, -0.105, 0.017, GRID, 1.0 / 3.0, 0.04, lightLiquid);
    }

    private void renderCap(AnimFrame frame) {
        if (stoppered) {
            layer(frame, -0.192, neck - 0.061, neck - 0.061, 0.35, STOPPER_DARK);
            layer(frame, 0.067, neck + 0.016, neck + 0.016, 0.171, capColor);
            return;
        }
        double half = neck + 0.106;
        layer(frame, 0.016, half, half, 0.325, capColor);
        layer(frame, -0.15, half + 0.013, half + 0.013, 0.076, shade(capColor, 0.65));
        box(frame, 0.0, 0.185, 0.0, half * 1.35, 0.02, 0.114, WHITE);
    }

    @Override
    public void render(double seconds) {
        double approach = ramp(seconds, 0.335, 0.61);
        double tilt = ramp(seconds, 0.59, 0.747);
        double capOpen = stoppered ? 0.0 : ramp(seconds, 1.687, 1.792);
        double capSettle = stoppered ? 0.0 : ramp(seconds, 1.793, 1.91);
        double drink = ramp(seconds, 0.769, 1.134) - ramp(seconds, 1.454, 1.694);
        double sip = ramp(seconds, 0.88, 1.118) - ramp(seconds, 1.464, 1.68);
        double gulp = stoppered ? ramp(seconds, 0.47, 0.602) - ramp(seconds, 0.602, 0.685) : 0.0;
        double lift = 1.0 - ramp(seconds, 0.0, 0.277);
        double lower = ramp(seconds, stoppered ? 1.707 : 1.86, 2.0);
        double ripple = ramp(seconds, 1.14, 1.23) - ramp(seconds, 1.23, 1.36) + 0.53 * ramp(seconds, 1.36, 1.45);
        double closeAmount = approach - capSettle;
        double twist = closeAmount * (1.0 - drink);
        double gripBase = grip - 0.119;
        double armReach = halfWidth + 1.38 - 0.37 * drink;
        double armOffset = drink * (2.065 - (mouth - gripBase));
        ArmRig.Arm arm = ArmRig.bend(
                heldSide,
                60.6 + 36.0 * drink - 74.0 * (lift + lower) - 1.28 * ripple,
                armReach + lift + lower,
                0.39 + 0.27 * (1.925 - mouth) * (1.0 - drink) - 0.455 * drink - 0.106 * gulp - 0.081 * ripple,
                armOffset - 0.18,
                -8.0 + 11.0 * drink
        );
        double bottleRotX = 15.0 + 84.0 * sip - 5.0 * ripple - 3.0 * gulp;
        AnimFrame bottleFrame = new AnimFrame(arm.innerEdge(hand), X, Y, Z)
                .rotate(
                        bottleRotX,
                        heldSide * (12.0 - 12.0 * drink + 13.0 * twist),
                        heldSide * (3.0 - 5.0 * drink - 8.0 * twist)
                )
                .translate(heldSide * (-halfWidth + 0.044), -gripBase + 0.22 * (1.0 - drink), 0.0);
        canvas.vesselPose(bottleFrame);
        renderBody(bottleFrame);

        double capBob = (stoppered ? 0.84 : 0.56) * (tilt - capOpen) + (stoppered ? 0.05 : 0.177) * closeAmount;
        double capOut = ramp(seconds, 0.668, 0.939) - (stoppered ? 0.0 : ramp(seconds, 1.47, 1.713));
        double support = 1.0 - ramp(seconds, 0.089, 0.324) + (stoppered ? 0.0 : ramp(seconds, 1.898, 2.0));
        AnimPoint capOrigin = bottleFrame.point(0.0, top + capBob, 0.0);
        AnimPoint capPosition = AnimPoint.mix(capOrigin, new AnimPoint(-heldSide * 4.36, -5.83, -7.56), capOut)
                .add(new AnimPoint(
                        -heldSide * 0.797 * Math.sin(Math.PI * capOut),
                        1.265 * Math.sin(Math.PI * capOut),
                        -0.158 * Math.sin(Math.PI * capOut)
                ));
        AnimFrame capFrame = new AnimFrame(capPosition, X, Y, Z)
                .rotate(
                        bottleRotX * (1.0 - capOut) - 19.0 * capOut,
                        heldSide * (12.0 + 13.0 * twist) * (1.0 - capOut),
                        heldSide * ((3.0 - 8.0 * twist) * (1.0 - capOut) - 28.0 * capOut)
                );
        if (capOut < 1.0) {
            renderCap(capFrame.rotate(0.0, heldSide * (stoppered ? 18.0 : 118.0) * closeAmount, 0.0));
        }
        ArmRig.draw(this, arm);
        if (capOut < 1.0) {
            ArmRig.support(
                    this,
                    -heldSide,
                    capFrame.point(-heldSide * neck * 0.54, 0.084, 0.018),
                    support,
                    9.0 - 34.0 * closeAmount,
                    0.8
            );
        }
    }
}
