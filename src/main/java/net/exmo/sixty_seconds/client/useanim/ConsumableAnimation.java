package net.exmo.sixty_seconds.client.useanim;

import static net.exmo.sixty_seconds.client.useanim.ConsumableSpec.Kind.*;

/** Solid multipart models and task-specific choreography, sharing geometry with review exports. */
public final class ConsumableAnimation extends ActionRenderer {
    private final ConsumableSpec spec;
    private final double duration;
    private static final int IVORY = 0xEEE7D3, STEEL = 0xBAC4C0, DARK = 0x4A514B;

    public ConsumableAnimation(ConsumableSpec spec, UseAnimCanvas canvas, HandMesh hand, double duration) {
        super(canvas, hand);
        this.spec = spec;
        this.duration = duration;
    }

    @Override
    public void render(double seconds) {
        UseTimeline t = new UseTimeline(duration, seconds);
        var kind = spec.kind();
        if (kind.treatment()) {
            treatment(t);
            return;
        }
        double pulse = t.pulse(), lower = t.lowering();
        boolean pickup = kind.vessel() || kind == POUCH || kind == PILLS;
        AnimPoint mouth = new AnimPoint(heldSide * .12, -1.8, -3.6);
        AnimPoint rest = new AnimPoint(heldSide * (pickup ? .85 : 1.4), -3.1, -7.7);
        double transfer = pickup ? pulse * .06 : pulse;
        AnimPoint position = AnimPoint.mix(rest, mouth, transfer)
                .add(new AnimPoint(heldSide * lower * 2, -lower * 4.2, -lower));
        AnimFrame frame = new AnimFrame(position, X, Y, Z).rotate(
                kind.drink() ? 8 + 72 * pulse : 8 + 14 * pulse, heldSide * -14, heldSide * 5);
        if (kind.drink()) canvas.vesselPose(frame);
        double remaining = 1 - t.completed() / (double) t.cycles();
        drawModel(frame, remaining, t.opening());
        grip(heldSide, frame.point(heldSide * .58, -.55, .1), -10 + pulse * 8);

        if (pickup) {
            // Opening is done by the free hand before it picks up food or a utensil.
            AnimPoint source = frame.point(-heldSide * .22, .55, .05);
            AnimPoint target = AnimPoint.mix(source, mouth, pulse);
            if (t.seconds() < t.prepareEnd()) {
                target = frame.point(-heldSide * .2, .6 + .7 * t.opening(), .15);
            } else if (pulse < .9) {
                AnimFrame tool = new AnimFrame(target, X, Y, Z).rotate(15 + 55 * pulse, 0, heldSide * -15);
                if (kind.vessel()) {
                    box(tool, -heldSide * .40, -.05, 0, .85, .085, .12, STEEL);
                    oval(tool, .08, -.02, 0, .38, .11, .28, STEEL);
                    if (t.cycle() < .65) {
                        box(tool, .08, .08, 0, .27, .12, .20, spec.food());
                        if (kind == NOODLES) for (int i = 0; i < 3; i++)
                            box(tool, i * .08, -.15 - .1 * i, 0, .04, .45 - .08 * i, .04, spec.food());
                    }
                } else if (t.cycle() < .65) {
                    oval(tool, 0, 0, 0, kind == PILLS ? .2 : .35, .19, .2, spec.food());
                }
            }
            grip(-heldSide, target.add(new AnimPoint(-heldSide * .48, -.12, .05)), 10 - 25 * pulse);
        } else if (kind.drink() && t.seconds() < t.prepareEnd()) {
            grip(-heldSide, frame.point(0, 1.0 + .65 * t.opening(), 0), -35 * t.opening());
        }
    }

    private void grip(int side, AnimPoint target, double roll) {
        // target denotes the contact edge, not the wrist centre. Keep the wide Minecraft
        // palm beside and below small objects instead of burying the model inside a hand.
        AnimPoint palm = target.add(new AnimPoint(side * .95, -.65, -.12));
        ArmRig.draw(this, ArmRig.aim(new AnimPoint(side * 4.13, -7.55, -5.69), palm, side, roll));
    }

    private void treatment(UseTimeline t) {
        var kind = spec.kind();
        double lower = t.lowering(), pulse = t.pulse();
        // Present the opposite forearm with its palm up; all treatment targets follow its frame.
        AnimFrame arm = new AnimFrame(new AnimPoint(-heldSide * .65, -2.7 - lower * 4.3, -6.9), X, Y, Z)
                .rotate(15, heldSide * 12, heldSide * 63);
        AnimFrame skinFrame = new AnimFrame(arm.point(0, 0, 0), arm.j(), arm.i().scale(-1), arm.k());
        hand.draw(canvas, heldSide > 0, skinFrame, skinFrame);
        canvas.handPosition(-heldSide, skinFrame.origin(), skinFrame.point(0, 6.36, 0));
        AnimPoint target = arm.point(.20, .85, 1.65);
        double orbit = t.work() * t.cycles() * Math.PI * 2;
        AnimPoint toolPosition;
        if (kind == BANDAGE || kind == SPLINT) {
            toolPosition = target.add(new AnimPoint(heldSide * Math.cos(orbit) * .95,
                    Math.sin(orbit) * .6, .22 * Math.sin(orbit)));
        } else {
            toolPosition = target.add(new AnimPoint(heldSide * (.25 + .35 * (1 - pulse)), .25 * pulse, .6 * (1 - pulse)));
        }
        toolPosition = toolPosition.add(new AnimPoint(heldSide * lower, -lower * 2, 0));
        AnimFrame tool = new AnimFrame(toolPosition, X, Y, Z).rotate(kind == SYRINGE ? 68 : 12, 0, heldSide * -30);
        if (kind == MEDKIT) {
            AnimFrame kit = new AnimFrame(new AnimPoint(heldSide * 1.55, -4.3 - lower * 3, -8.8), X, Y, Z).rotate(8, -15, 0);
            drawModel(kit, 1 - t.work(), t.opening());
            // Longer kits alternate cleaning swabs, gauze and pressure pads.
            int stage = t.completed() % 3;
            box(tool, 0, 0, 0, stage == 0 ? .16 : .7, stage == 0 ? 1.05 : .5, .12,
                    stage == 0 ? STEEL : IVORY);
            if (stage == 0) oval(tool, 0, .52, 0, .3, .25, .24, IVORY);
        } else if (kind == SYRINGE) {
            syringe(tool, 1 - t.work(), t.opening());
        } else if (kind == BLOOD_BAG) {
            drawModel(new AnimFrame(new AnimPoint(-heldSide * 1.6, -1.7 - lower * 4, -8), X, Y, Z),
                    1 - t.work(), t.opening());
            link(new AnimPoint(-heldSide * 1.6, -2.8 - lower * 4, -8), target.add(new AnimPoint(.3, -.8, .6)), .07, spec.accent());
            link(target.add(new AnimPoint(.3, -.8, .6)), target, .07, spec.accent());
            box(tool, 0, 0, 0, .45, .16, .3, IVORY);
        } else {
            drawModel(tool, 1 - t.work() * .7, t.opening());
        }
        // Gauze layers grow along the arm, and remain attached until the lowering motion.
        if (kind == BANDAGE || kind == MEDKIT || kind == PATCH || kind == SPLINT) {
            int strips = Math.min(7, 1 + t.completed());
            if (kind == SPLINT && t.work() > .02) {
                box(arm, 0, .65, 1.04, 2.8, .36, .18, spec.body());
                box(arm, 0, -.05, 1.04, 2.8, .28, .18, spec.body());
            }
            for (int i = 0; i < strips; i++) {
                if (t.work() <= .02) break;
                box(arm, -.78 + i * .24, .45, 1.18, .21, kind == PATCH ? .7 : 1.5, .08,
                        kind == PATCH ? spec.body() : IVORY);
            }
        } else if (kind == HERB && t.work() > .2) {
            oval(arm, .1, .7, 1.16, .75, .55, .12, spec.food());
        }
        grip(heldSide, tool.point(heldSide * .25, kind == SYRINGE ? .65 : -.36, .12), -15 + pulse * 14);
    }

    /** Used by the in-game animation and the headless preview exporter. No icon slabs. */
    public void drawModel(AnimFrame f, double remaining, double opening) {
        remaining = Math.clamp(remaining, 0, 1);
        int b = spec.body(), a = spec.accent(), food = spec.food();
        var kind = spec.kind();
        switch (kind) {
            case CAN, BOWL, NOODLES, BAMBOO -> {
                double h = kind == CAN ? 1.5 : kind == BAMBOO ? 1.25 : .9;
                double w = kind == BAMBOO ? 2.45 : kind == CAN ? 1.65 : 2.2;
                vessel(f, w, h, 1.6, b);
                if (kind == CAN) {
                    box(f, 0, -.05, .82, 1.3, .65, .025, a);
                    label(f.translate(0, -.05, .842), IVORY, .55);
                    for (int i = 0; i < 3; i++) box(f, 0, -.45 + i * .4, -.81, 1.45, .04, .025, STEEL);
                    AnimFrame lid = f.translate(0, h / 2, -.74).rotate(-115 * opening, 0, 0).translate(0, 0, .74);
                    oval(lid, 0, 0, 0, w, .075, 1.6, STEEL);
                    boxFrame(lid.translate(0, .065, .15), .38, .45, .07, .05, DARK);
                }
                if (remaining > .01) {
                    double level = -h * .42 + h * .77 * remaining;
                    oval(f, 0, level, 0, w * .83, .08, 1.3, kind == NOODLES ? 0xBA8C4D : food);
                    for (int i = 0; i < 9; i++) {
                        double x = ((i * 7 % 9) - 4) * w * .074, z = ((i * 5 % 7) - 3) * .17;
                        box(f.rotate(0, i * 37, 0), x, level + .08, z, kind == NOODLES ? .42 : .24,
                                .12, .13, i % 3 == 0 ? 0x698A43 : food);
                    }
                }
                if (kind == BAMBOO) for (int i = -1; i <= 1; i++)
                    boxFrame(f.translate(i * .9, 0, 0).rotate(0, 0, 90), h + .1, 1.7, .1, .07, a);
            }
            case BOTTLE, TONIC, PILLS, THERMOS -> {
                boolean small = kind == PILLS || kind == TONIC;
                double h = small ? 1.3 : 2.2, w = small ? 1.05 : 1.35;
                oval(f, 0, -.1, 0, w, h, w * .75, b);
                oval(f, 0, h / 2 - .08, 0, w * .65, .3, w * .55, b);
                boxFrame(f.translate(0, h / 2 + .15, 0), w * .42, w * .42, .065, .35, STEEL);
                box(f, 0, h / 2 + .29, 0, w * .29, .025, w * .29, DARK);
                // The free hand removes the cap during preparation. Once drinking starts,
                // it must not follow the tilted vessel and obstruct the open mouth.
                if (opening < .999) oval(f.translate(heldSide * 1.05 * opening, .65 * opening, 0)
                                .rotate(0, 120 * opening, 15 * opening),
                        0, h / 2 + .38, 0, w * .58, .22, w * .55, a);
                box(f, 0, -.1, w * .38 + .01, w * .8, h * .43, .035, IVORY);
                label(f.translate(0, -.1, w * .38 + .035), a, small ? .5 : .65);
                if (kind == BOTTLE || kind == TONIC) {
                    box(f, w * .49, -h * .32 + remaining * h * .27, .04, .026, h * .54 * Math.max(.02, remaining), w * .34, food);
                    for (int i = 0; i < 4; i++) box(f, -w * .36, -.42 + i * .2, w * .39, .14, .035, .028, a);
                }
                if (kind == THERMOS) {
                    boxFrame(f.translate(w * .64, 0, 0).rotate(90, 0, 0), .58, 1.1, .13, .18, DARK);
                    oval(f, 0, -.95, 0, w * 1.03, .13, w * .8, a);
                }
            }
            case CARTON -> {
                box(f, 0, -.15, 0, 1.45, 1.9, 1.0, b);
                box(f.rotate(0, 0, 30), .12, .9, 0, .82, .32, 1.0, b);
                box(f, 0, 1.12, 0, .12, .45, 1.0, a);
                box(f, 0, -.1, .51, 1.22, .9, .025, a);
                label(f.translate(0, -.1, .54), IVORY, .7);
                box(f, .42, 1.23, .16, .10, .65 * opening + .05, .10, IVORY);
                box(f.rotate(0, 0, -18), .06, 1.8, .16, .38 * opening, .09, .1, IVORY);
            }
            case CUP -> {
                vessel(f, 1.65, 1.4, 1.35, b);
                boxFrame(f.translate(1.04, .05, 0).rotate(90, 0, 0), .65, .9, .16, .2, b);
                oval(f, 0, -.5 + remaining * 1.02, 0, 1.35, .055, 1.04, food);
                box(f, -.5, .5, .7, .035, .6, .035, a);
                box(f, -.5, .1, .74, .28, .32, .04, a);
            }
            case POUCH -> {
                box(f, 0, -.1, 0, 1.65, 1.8, .7, b);
                box(f, 0, -.98, 0, 1.85, .12, .8, a);
                box(f, 0, .86, 0, 1.85, .14, .8, a);
                AnimFrame tear = f.translate(-.83, .97, 0).rotate(0, 0, -80 * opening);
                box(tear, .83, 0, 0, 1.85, .18, .75, b);
                if (opening > .15) oval(f, 0, .82, 0, 1.45, .07, .46, DARK);
                box(f, 0, -.1, .36, 1.2, .9, .025, a);
                label(f.translate(0, -.12, .39), b, .7);
                for (int i = 0; i < 5; i++) box(f, -.5 + i * .25, -.66, .37, .07, .12, .025, IVORY);
            }
            case BAR, BISCUIT, MEAT, CAKE -> {
                double w = kind == BAR ? 1.2 : kind == CAKE ? 2.0 : 1.9;
                double h = kind == BAR ? 1.8 : kind == CAKE ? 1.2 : 1.0;
                double d = kind == CAKE ? 1.35 : kind == MEAT ? .65 : .4;
                // Remove actual chunks as bites complete, retaining a jagged edge.
                for (int x = 0; x < 4; x++) for (int y = 0; y < 3; y++) {
                    if ((y * 4 + x + 1) / 12.0 > remaining + .01) continue;
                    double px = (x - 1.5) * w / 4, py = (y - 1) * h / 3;
                    box(f, px, py, 0, w / 4 + .005, h / 3 + .005, d, b);
                    if (kind == CAKE) {
                        box(f, px, py + .09, 0, w / 4, .07, d + .015, a);
                        if (y == 2 && x % 2 == 0) oval(f, px, py + .24, 0, .21, .18, .22, food);
                    } else if (kind == BAR) box(f, px, py, d / 2, w / 4 - .055, h / 3 - .055, .12, food);
                    else if (kind == BISCUIT) box(f, px, py, d / 2, .055, .055, .025, a);
                    else box(f.rotate(0, 0, -25), px, py, d / 2, .06, .3, .03, a);
                }
                if (kind == BAR) box(f, 0, -.65 - opening * .16, .03, 1.28, .52, .53, a);
                if (spec.is("catmooncake") && remaining > .8) {
                    for (int side : new int[]{-1, 1}) {
                        box(f.rotate(0, 0, side * 25), side * .6, .77, 0, .38, .42, .75, b);
                        box(f, side * .36, .24, .7, .1, .13, .03, food);
                    }
                    box(f, 0, .03, .7, .13, .10, .035, food);
                }
            }
            case TENTACLE -> {
                int count = Math.max(1, (int) Math.ceil(remaining * 7));
                for (int i = 0; i < count; i++) {
                    var segment = f.translate(Math.sin(i * .48) * .48, (i - 3) * .32, 0).rotate(0, 0, -Math.cos(i * .48) * 24);
                    oval(segment, 0, 0, 0, .75 - i * .07, .43, .55 - i * .04, b);
                    oval(segment, .15, 0, .28, .18, .18, .08, a);
                    oval(segment, -.13, 0, .28, .16, .16, .08, a);
                }
            }
            case VEGETABLE, BERRY, HERB -> {
                for (int i = 0; i < 6; i++) {
                    if (!spec.kind().treatment() && (i + 1) / 6.0 > remaining + .01) continue;
                    AnimFrame sprig = f.rotate(0, i * 61, (i - 2) * 15);
                    box(sprig, 0, 0, 0, .06, 1.5, .06, b);
                    for (int leaf = 0; leaf < 3; leaf++) {
                        var branch = sprig.translate(0, -.2 + leaf * .38, 0).rotate(0, 30 * leaf, leaf % 2 == 0 ? 40 : -40);
                        box(branch, 0, .2, 0, .32, .53, .11, a);
                        if (kind == BERRY) oval(branch, .1, .4, .12, .32, .33, .3, food);
                    }
                }
                box(f, 0, -.58, 0, .55, .15, .5, spec.kind() == HERB ? IVORY : b);
            }
            case SUSHI, MEATBALL -> {
                for (int i = 0; i < 3; i++) if ((i + 1) / 3.0 <= remaining + .01) {
                    var piece = f.translate((i - 1) * .85, 0, 0);
                    oval(piece, 0, 0, 0, .78, .65, .9, b);
                    if (kind == SUSHI) {
                        box(piece, 0, .38, 0, .8, .15, .95, food);
                        box(piece, 0, .1, .47, .24, .63, .035, a);
                    } else box(piece.rotate(0, i * 63, 0), .08, .34, 0, .33, .06, .12, food);
                }
            }
            case BANDAGE -> {
                AnimFrame roll = f.rotate(0, 0, 90);
                boxFrame(roll, 1.15, 1.15, .34, .72, b);
                boxFrame(roll, .5, .5, .07, .74, a);
                box(f, -.55, -.35 - opening * .3, 0, .65, .12, .72, IVORY);
                for (int i = 0; i < 4; i++) box(f, -.1, -.44 + i * .27, .56, .65, .025, .02, a);
            }
            case PATCH -> {
                box(f, 0, 0, 0, 1.75, .65, .09, b);
                box(f, 0, 0, .06, .65, .5, .06, a);
                for (int i = 0; i < 4; i++) for (int side : new int[]{-1, 1})
                    box(f, side * (.47 + .1 * i), .15 * (i % 2 == 0 ? -1 : 1), .05, .035, .04, .015, food);
                box(f.rotate(0, 35 * opening, 0), -.6 - opening * .6, -.07, -.09, .6, .65, .025, IVORY);
            }
            case SPLINT -> {
                for (int side : new int[]{-1, 1}) {
                    box(f, side * .42, 0, 0, .5, 2.5, .2, b);
                    box(f, side * .42, 0, .11, .025, 2.25, .02, food);
                }
                for (int i = 0; i < 3; i++) box(f, 0, -.8 + i * .8, .15, 1.5, .22, .14, a);
            }
            case MEDKIT -> {
                box(f, 0, -.3, 0, 2.45, 1.2, 1.4, b);
                boxFrame(f.translate(0, .35, 0), 2.5, 1.45, .12, .12, a);
                var lid = f.translate(0, .36, -.72).rotate(-100 * opening, 0, 0).translate(0, 0, .72);
                box(lid, 0, .1, 0, 2.5, .25, 1.45, b);
                boxFrame(lid.translate(0, .38, 0).rotate(90, 0, 0), .85, .45, .12, .15, DARK);
                label(f.translate(0, -.25, .72), spec.food(), .7);
                for (int side : new int[]{-1, 1}) box(f, side * .9, .12, .74, .19, .32, .08, a);
                if (opening > .2) {
                    box(f, -.65, .37, 0, .55, .35, .8, IVORY);
                    box(f, 0, .38, 0, .25, .35, .8, a);
                    oval(f, .65, .48, 0, .4, .45, .5, IVORY);
                }
            }
            case SYRINGE -> syringe(f, remaining, opening);
            case BLOOD_BAG -> {
                oval(f, 0, 0, 0, 1.55, 1.85, .36, b);
                box(f, 0, -.7 + remaining * .65, .2, 1.2, 1.3 * Math.max(.02, remaining), .035, food);
                box(f, 0, .95, 0, 1.65, .18, .4, a);
                boxFrame(f.translate(0, 1.16, 0).rotate(90, 0, 0), .45, .3, .08, .1, a);
                box(f, 0, .22, .23, .8, .57, .04, IVORY);
                label(f.translate(0, .22, .26), a, .38);
                link(f.point(.35, -.9, 0), f.point(.65, -1.6, 0), .08, a);
                link(f.point(.65, -1.6, 0), f.point(-.2, -1.8, .1), .08, a);
            }
        }
    }

    private void syringe(AnimFrame f, double remaining, double opening) {
        oval(f, 0, 0, 0, .42, 1.5, .42, spec.body());
        box(f, 0, -.52 + .5 * remaining, .22, .23, Math.max(.02, remaining) * 1.05, .025, spec.food());
        for (int i = 0; i < 5; i++) box(f, -.1, -.45 + i * .22, .24, .12, .025, .02, DARK);
        box(f, 0, .8, 0, .95, .1, .3, IVORY);
        box(f, 0, .8 + .6 * remaining, 0, .12, 1.2 * remaining, .12, STEEL);
        box(f, 0, .86 + 1.2 * remaining, 0, .55, .14, .36, spec.accent());
        box(f, 0, -.9, 0, .2, .25, .2, spec.accent());
        box(f, 0, -1.28, 0, .035, .6, .035, STEEL);
        if (opening < .999) box(f.translate(opening * .75, 0, 0).rotate(0, 0, opening * -55), 0, -1.27, 0,
                .17, .62, .17, spec.accent());
    }

    private void vessel(AnimFrame f, double w, double h, double d, int color) {
        box(f, 0, -h / 2, 0, w * .83, .15, d * .83, color);
        box(f, -w * .46, 0, 0, w * .09, h, d * .84, color);
        box(f, w * .46, 0, 0, w * .09, h, d * .84, color);
        box(f, 0, 0, -d * .46, w, h, d * .09, color);
        box(f, 0, 0, d * .46, w, h, d * .09, color);
        boxFrame(f.translate(0, h / 2, 0), w * 1.035, d * 1.035, .10, .09, shade(color, 1.15));
    }

    private void oval(AnimFrame f, double x, double y, double z, double w, double h, double d, int color) {
        box(f, x, y, z, w * .72, h, d, color);
        box(f, x, y, z, w, h, d * .72, color);
        box(f, x, y, z, w * .9, h, d * .9, color);
    }

    private void label(AnimFrame f, int color, double size) {
        if (spec.kind() == PILLS || spec.kind() == TONIC || spec.kind() == MEDKIT || spec.kind() == BLOOD_BAG) {
            box(f, 0, 0, 0, size * .32, size, .028, color);
            box(f, 0, 0, .003, size, size * .32, .028, color);
        } else {
            // Food labels use a leaf/grain badge; medical crosses belong to medical supplies.
            oval(f.rotate(0, 0, -30), -.12 * size, .1 * size, 0, size * .45, size * .65, .035, color);
            box(f.rotate(0, 0, 24), size * .14, -size * .05, .01, size * .12, size * .75, .04, color);
            box(f, 0, -size * .48, 0, size * .9, size * .08, .03, color);
        }
    }

    private void link(AnimPoint from, AnimPoint to, double width, int color) {
        var direction = to.subtract(from);
        double length = Math.sqrt(direction.dot(direction));
        if (length < .0001) return;
        var k = direction.scale(1 / length);
        var i = k.cross(Math.abs(k.y()) > .9 ? X : Y).normalized();
        box(new AnimFrame(AnimPoint.mix(from, to, .5), i, k.cross(i), k), 0, 0, 0, width, width, length, color);
    }
}
