package net.exmo.sixty_seconds.client.useanim;

import static net.exmo.sixty_seconds.client.useanim.ConsumableSpec.Kind.*;

/** Solid multipart models and task-specific choreography, sharing geometry with review exports. */
public final class ConsumableAnimation extends ConsumableGeometry {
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
        double lower = t.lowering();
        boolean pickup = kind.vessel() || kind == POUCH || kind == PILLS;
        double sip = kind.drink() ? t.window(.04, .40, .65, .98) : 0;
        double bite = !pickup && !kind.drink() ? t.window(.04, .38, .56, .87) : 0;
        double dip = pickup ? t.window(0, .14, .25, .48) : 0;
        double transfer = pickup ? t.window(.22, .53, .62, .96) : 0;
        AnimPoint mouth = new AnimPoint(heldSide * .12, -1.72, -3.72);
        AnimPoint rest = new AnimPoint(heldSide * (pickup ? .94 : 1.4), -3.1, -7.7);
        double prep = kind == CAN || kind == POUCH || capped(kind)
                ? UseTimeline.envelope(t.preparation(), .13, .52, .70, 1) : 0;
        double tilt = kind == CARTON ? 49 : kind == CUP ? 62 : 74;
        AnimFrame axes = AnimFrame.IDENTITY.rotate(kind.drink() ? 8 + tilt * sip : 8 + 16 * bite - 7 * dip,
                heldSide * (-14 + 10 * sip - 8 * prep), heldSide * (5 - 8 * bite - 9 * prep));
        AnimPoint sipPoint = mouth.subtract(axes.point(kind == CARTON ? .42 : 0, drinkLip(kind), 0));
        AnimPoint position = AnimPoint.mix(rest, kind.drink() ? sipPoint : mouth, kind.drink() ? sip : bite)
                .add(new AnimPoint(heldSide * lower * 2 - heldSide * prep * .25, -lower * 4.2 + prep * .18, -lower));
        AnimFrame frame = new AnimFrame(position, axes.i(), axes.j(), axes.k());
        if (kind.drink()) canvas.vesselPose(frame);
        double remaining = 1 - t.consumed(kind.drink() ? .40 : pickup ? .17 : .40,
                kind.drink() ? .67 : pickup ? .33 : .54);
        double slosh = kind == CUP ? Math.clamp(-.26 * sip + .08 * t.window(.62, .78, .84, 1), -.26, .08) : 0;
        drawModel(frame, remaining, t.opening(), slosh);
        grip(heldSide, frame.point(heldSide * .58, -.55, .1), -10 + (sip + bite) * 13 - prep * 18);

        if (pickup) pickup(t, frame, mouth, dip, transfer);
        if (capped(kind) && !loosePills()) {
            // Once loose, the cap moves with the off-hand to the edge of the screen.
            double approach = ramp(t.preparation(), .02, .25);
            double stow = ramp(t.preparation(), .68, 1);
            AnimFrame cap = capPose(frame, t.opening());
            AnimPoint parked = new AnimPoint(-heldSide * 6.4, -8.0, -6.5);
            AnimPoint capPosition = AnimPoint.mix(cap.origin(), parked, stow);
            if (t.opening() > 0 && stow < 1) drawCap(new AnimFrame(capPosition, cap.i(), cap.j(), cap.k()));
            if (kind != PILLS && stow < 1) grip(-heldSide,
                    AnimPoint.mix(parked, capPosition, approach), -9 - 34 * t.opening());
        }
    }

    private static boolean capped(ConsumableSpec.Kind kind) {
        return kind == BOTTLE || kind == THERMOS || kind == TONIC || kind == PILLS;
    }

    private static double drinkLip(ConsumableSpec.Kind kind) {
        return switch (kind) {
            case CUP -> .735;
            case CARTON -> 1.83;
            case TONIC -> 1.06;
            default -> 1.51;
        };
    }

    private boolean loosePills() {
        return spec.is("medicine") || spec.is("painkillers") || spec.is("purification_tablet")
                || spec.is("charcoal_pill") || spec.is("sanity_pill");
    }

    private void pickup(UseTimeline t, AnimFrame frame, AnimPoint mouth, double dip, double transfer) {
        var kind = spec.kind();
        double phase = t.cycle(), preparing = t.preparation();
        double height = kind == CAN ? .81 : kind == BAMBOO ? .66 : kind == POUCH ? .94
                : kind == PILLS ? (loosePills() ? .17 : 1.11) : .48;
        AnimPoint ready = frame.point(-heldSide * .36, height + .30, .10);
        AnimPoint source = frame.point(0, height - .20, -.10);
        AnimPoint scoop = AnimPoint.mix(ready, source, dip);
        AnimPoint head = AnimPoint.mix(scoop, mouth, transfer)
                .add(new AnimPoint(0, .29 * Math.sin(Math.PI * transfer), 0));
        AnimFrame tool = new AnimFrame(head, X, Y, Z).rotate(12 - 25 * dip + 52 * transfer, 0, heldSide * -12);
        AnimPoint handle = tool.point(-heldSide * .68, -.045, 0);
        AnimPoint freeGrip = handle;
        if (preparing < 1) {
            AnimPoint opener = switch (kind) {
                case CAN -> canLid(frame, t.opening()).point(0, .10, .15);
                case POUCH -> pouchSeal(frame, t.opening()).point(heldSide * .74, 0, .11);
                case PILLS -> loosePills() ? handle : AnimPoint.mix(capPose(frame, t.opening()).origin(),
                        new AnimPoint(-heldSide * 6.4, -8, -6.5), ramp(preparing, .68, 1));
                default -> handle;
            };
            AnimPoint parked = ready.add(new AnimPoint(-heldSide * 1.2, -2.0, 0));
            freeGrip = AnimPoint.mix(AnimPoint.mix(parked, opener, ramp(preparing, 0, .25)), handle,
                    ramp(preparing, .72, 1));
        }
        double reveal = ramp(preparing, .72, 1);
        if (kind.vessel() && reveal > 0) {
            // Utensil stays in hand while eating; only the bite disappears at contact.
            AnimFrame spoon = new AnimFrame(AnimPoint.mix(freeGrip, head, reveal), tool.i(), tool.j(), tool.k());
            box(spoon, -heldSide * .43, -.045, 0, .76, .073, .125, STEEL);
            oval(spoon, -heldSide * .74, -.043, 0, .24, .086, .17, shade(STEEL, .76));
            tapered(spoon, -.11, .04, .28, .18, .43, .29, STEEL);
            oval(spoon, 0, .04, 0, .34, .018, .22, shade(STEEL, .74));
            if (phase > .18 && phase < .58 && t.work() < 1) {
                oval(spoon, 0, .076, 0, .29, .11, .23, spec.food());
                if (kind == NOODLES) for (int i = 0; i < 3; i++) {
                    AnimPoint start = spoon.point((i - 1) * .10, .09, .11);
                    AnimPoint bend = start.add(new AnimPoint(.04 * i, -.14, .11));
                    link(start, bend, .045, spec.food());
                    link(bend, bend.add(new AnimPoint(heldSide * transfer * .12, -.16 - i * .04, -.04)), .04, spec.food());
                }
            }
        } else if (!kind.vessel() && phase > .20 && phase < .58 && t.work() < 1) {
            oval(tool, 0, 0, 0, kind == PILLS ? .2 : .36, .17, .24, spec.food());
            if (kind == PILLS) oval(tool, 0, 0, 0, .205, .085, .245, IVORY);
        }
        grip(-heldSide, freeGrip, 10 - 30 * transfer + 16 * dip);
    }

    private AnimFrame canLid(AnimFrame f, double opening) {
        return f.translate(0, .79, -.76).rotate(-116 * opening, 0, 0).translate(0, 0, .76);
    }

    private AnimFrame pouchSeal(AnimFrame f, double opening) {
        return f.translate(-heldSide * .83, .97, 0).rotate(-18 * opening, 0, 80 * heldSide * opening)
                .translate(heldSide * .83, 0, 0);
    }

    private AnimFrame capPose(AnimFrame f, double opening) {
        double top = spec.kind() == PILLS || spec.kind() == TONIC ? 1.06 : 1.51;
        return f.translate(-heldSide * .72 * opening, top + .32 * opening, .10 * opening)
                .rotate(22 * opening, heldSide * 180 * opening, heldSide * 22 * opening);
    }

    private void drawCap(AnimFrame cap) {
        double w = (spec.kind() == PILLS || spec.kind() == TONIC) ? .65 : .79;
        oval(cap, 0, 0, 0, w, .22, w * .87, spec.accent());
        oval(cap, 0, .113, 0, w * .82, .035, w * .68, shade(spec.accent(), 1.21));
        for (int i = -2; i <= 2; i++) for (int side : new int[]{-1, 1})
            box(cap, i * w * .087, -.009, side * w * .434, .024, .158, .016, shade(spec.accent(), .68));
    }

    private void grip(int side, AnimPoint target, double roll) {
        // The edge of the palm is the contact point; offset narrower skins less.
        AnimPoint palm = target.add(new AnimPoint(side * hand.armWidth() * hand.scale() * .42, -.58, -.10));
        ArmRig.draw(this, ArmRig.aim(new AnimPoint(side * 4.13, -7.55, -5.69), palm, side, roll));
    }

    private void treatment(UseTimeline t) {
        var kind = spec.kind();
        double lower = t.lowering(), pulse = t.pulse();
        AnimFrame arm = new AnimFrame(new AnimPoint(-heldSide * .65, -2.7 - lower * 4.3, -6.9), X, Y, Z)
                .rotate(15, heldSide * 12, heldSide * 63);
        AnimFrame skinFrame = new AnimFrame(arm.point(0, 0, 0), arm.j(), arm.i().scale(-1), arm.k());
        hand.draw(canvas, heldSide > 0, skinFrame, skinFrame);
        canvas.handPosition(-heldSide, skinFrame.origin(), skinFrame.point(0, 6.36, 0));
        AnimPoint target = arm.point(.20, .85, 1.65);
        double phase = t.cycle();
        double unwrap = UseTimeline.envelope(phase, .00, .12, .36, .56);
        double swab = t.window(.04, .20, .75, .96);
        double press = t.window(.10, .30, .69, .94);
        AnimPoint toolPosition;
        if (kind == BANDAGE || kind == SPLINT) {
            double orbit = phase * Math.PI * 2;
            double travel = Math.min(1, t.work() * t.cycles());
            toolPosition = target.add(new AnimPoint(heldSide * Math.cos(orbit) * (.80 - .32 * travel),
                    Math.sin(orbit) * (.48 - .16 * travel), .28 * Math.sin(orbit)));
        } else if (kind == PATCH) {
            toolPosition = target.add(new AnimPoint(heldSide * (.5 - .5 * t.window(.12, .40, .70, .96)),
                    .26 * t.window(.02, .24, .66, .96), .20 + .12 * t.window(.20, .52, .68, .94)));
        } else if (kind == HERB) {
            toolPosition = target.add(new AnimPoint(heldSide * (.55 - .42 * swab), .28 + .12 * press, .18 - .1 * swab));
        } else if (kind == SYRINGE) {
            double inject = t.consumed(.20, .75);
            toolPosition = target.add(new AnimPoint(heldSide * (.40 - .25 * press), .14 + .14 * pulse, -.16 * press));
            toolPosition = toolPosition.add(new AnimPoint(heldSide * lower, -lower * 2, 0));
            AnimFrame syringe = new AnimFrame(toolPosition, X, Y, Z).rotate(68 + 10 * press, 0, heldSide * -30);
            syringe(syringe, 1 - inject, t.opening());
            link(syringe.point(0, -1.28, 0), target.add(new AnimPoint(-heldSide * .13, .17, .35)), .027, STEEL);
            grip(heldSide, syringe.point(heldSide * .24, .64, .15), -15 + press * 10);
            if (press > .72) oval(arm, .19, .88, 1.69, .18, .12, .08, shade(spec.body(), 1.14));
            return;
        } else if (kind == BLOOD_BAG) {
            double amount = t.consumed(.16, .78);
            AnimFrame bag = new AnimFrame(new AnimPoint(-heldSide * 1.6, -1.7 - lower * 4, -8), X, Y, Z)
                    .rotate(-6 + 5 * Math.sin(t.seconds() * 2.4), 0, heldSide * 7);
            drawModel(bag, 1 - amount, t.opening());
            AnimPoint port = bag.point(.30, -.86 + amount * .6, .22);
            AnimPoint tubing = target.add(new AnimPoint(.34, -.8, .6));
            link(port, tubing, .068, spec.accent());
            link(tubing, target, .068, shade(spec.accent(), .84));
            AnimFrame clamp = new AnimFrame(AnimPoint.mix(tubing, target, .64), X, Y, Z).rotate(0, 0, heldSide * 18);
            box(clamp, 0, 0, 0, .32, .12, .20, IVORY);
            toolPosition = target.add(new AnimPoint(heldSide * .14, .02, .35));
        } else {
            toolPosition = target.add(new AnimPoint(heldSide * (.42 - .32 * swab), .12 * press, -.06 * press));
        }
        toolPosition = toolPosition.add(new AnimPoint(heldSide * lower, -lower * 2, 0));
        AnimFrame tool = new AnimFrame(toolPosition, X, Y, Z).rotate(kind == SYRINGE ? 68 : 12, 0, heldSide * -30);
        if (kind == MEDKIT) {
            double gather = Math.min(1, t.preparation() * 1.65);
            AnimFrame kit = new AnimFrame(new AnimPoint(heldSide * (1.55 + .4 * gather), -4.3 - lower * 3,
                    -8.8 + .3 * gather), X, Y, Z).rotate(8, -15 - 25 * gather, 0);
            double stock = 1 - t.consumed(.13, .77);
            drawModel(kit, stock, t.opening());
            int stage = t.completed() % 3;
            AnimFrame supply = new AnimFrame(AnimPoint.mix(toolPosition.add(new AnimPoint(-heldSide * 1.3, -.4, -.1)),
                    target.add(new AnimPoint(0, .3, .15)), t.window(.30, .64, .78, .98)), X, Y, Z)
                    .rotate(0, 0, heldSide * -12);
            if (stage == 0) {
                box(supply, 0, 0, 0, .18, 1.1, .16, IVORY);
                oval(supply, 0, .55, 0, .25, .19, .24, shade(IVORY, .82));
            } else if (stage == 1) {
                box(supply, 0, 0, 0, .67, .48, .12, IVORY);
                box(supply, 0, 0, .07, .30, .36, .015, spec.accent());
            } else {
                box(supply, 0, 0, 0, .76, .38, .15, IVORY);
                box(supply, 0, .18, 0, .64, .05, .16, shade(IVORY, 1.2));
            }
            grip(heldSide, supply.point(heldSide * .16, -.42, .05), -14 + pulse * 15);
        } else if (kind == BANDAGE || kind == SPLINT) {
            double applied = t.consumed(.22, .73);
            double angle = t.work() * t.cycles() * Math.PI * 2;
            AnimFrame roll = new AnimFrame(toolPosition, X, Y, Z).rotate(0, 0, 90 + heldSide * 7);
            oval(roll, 0, 0, 0, .78, .78, .58, spec.body());
            oval(roll, 0, 0, .30, .34, .34, .18, spec.accent());
            box(roll, heldSide * .12, -.27 - unwrap * .26, .38, .82, .07, .075, IVORY);
            link(roll.point(heldSide * .22, -.24, .41),
                    target.add(new AnimPoint(heldSide * Math.cos(angle) * .80, Math.sin(angle) * .45, .14)), .055, IVORY);
            if (kind == SPLINT && t.work() > .02) {
                box(arm, 0, .65, 1.04, 2.8, .36, .18, spec.body());
                box(arm, 0, -.05, 1.04, 2.8, .28, .18, spec.body());
            }
            for (int i = 0; i < Math.min(7, 1 + t.completed() + (t.cycle() > .58 ? 1 : 0)); i++) {
                box(arm, -.78 + i * .24, .45, 1.18, .21, kind == SPLINT ? .38 : 1.5, .09,
                        kind == SPLINT ? spec.accent() : IVORY);
            }
            if (applied > .95) box(arm, -.78 + Math.min(6, t.cycles()) * .24, .45, 1.20, .18, 1.42, .08,
                    kind == SPLINT ? spec.body() : IVORY);
            grip(heldSide, roll.point(-heldSide * .2, -.17, .10), -8 + Math.sin(angle) * 18);
        } else if (kind == PATCH) {
            drawModel(tool, 1 - t.work(), unwrap);
            if (press > .68) oval(arm, .20, .86, 1.75, .50, .13, .10, shade(spec.body(), .82));
            grip(heldSide, tool.point(heldSide * .16, -.34, .11), -18 + pulse * 14);
        } else if (kind == HERB) {
            drawModel(tool, 1 - t.consumed(.22, .70), t.opening());
            if (swab > .42) {
                oval(arm, .18, .85, 1.70, .74, .11, .14, spec.food());
                for (int i = -1; i <= 1; i++) link(arm.point(.18 + i * .15, .88, 1.77),
                        arm.point(.21 + i * .17, .97 + .05 * Math.sin(i + phase * 6), 1.77), .045, shade(spec.food(), 1.2));
            }
            grip(heldSide, tool.point(heldSide * .20, -.30, .09), -12 + pulse * 9);
        } else if (kind != BLOOD_BAG) {
            drawModel(tool, 1 - t.work() * .7, t.opening());
            grip(heldSide, tool.point(heldSide * .25, -.36, .12), -15 + pulse * 14);
        }
    }

    /** Used by the in-game animation and the headless preview exporter. No icon slabs. */
    private void meat(AnimFrame f, double remaining) {
        boolean crab = spec.is("raw_crab_meat") || spec.is("cooked_crab_meat");
        boolean raw = spec.is("raw_shark_steak") || spec.is("raw_crab_meat");
        double width = crab ? 1.25 : 1.88, depth = crab ? .56 : .73;
        AnimFrame cut = f.rotate(crab ? 12 : -9, 0, crab ? 18 : -7);
        oval(cut, 0, 0, 0, width, .64, depth, shade(spec.body(), raw ? .87 : 1.04));
        tapered(cut.translate(0, -.18, 0), -.12, .17, width * .88, depth * .76, width * .71, depth * .72, spec.body());
        for (int i = 0; i < (crab ? 2 : 5); i++) {
            double x = (i - (crab ? .5 : 2)) * (crab ? .40 : .29);
            double curve = .10 * Math.cos(i * 1.25);
            int seam = raw ? (i % 2 == 0 ? 0x754E49 : 0xA97569) : 0x8C433A;
            link(cut.point(x, curve - .22, depth * .39), cut.point(x + .035, curve + .21, depth * .40), crab ? .032 : .040, seam);
        }
        if (!crab && raw) for (int side : new int[]{-1, 1}) {
            AnimFrame fin = cut.rotate(side * 17, 0, side * 28);
            oval(fin, side * .62, -.23, .02, .48, .19, .48, spec.body());
        }
        for (int bite = 0; bite < 3 && remaining < .95 - bite * .19; bite++)
            box(cut.translate(width * .37, -.20 + bite * .15, depth * .25), .20, .06, 0, .20, .32, depth * .65, IVORY);
        motif(cut.translate(0, .015, depth * .40).rotate(-2.5, 0, 0), crab ? .55 : .75, .35);
    }

    private void tentacle(AnimFrame f, double remaining) {
        int count = Math.max(1, (int) Math.ceil(remaining * 7));
        for (int i = 0; i < count; i++) {
            AnimFrame segment = f.translate(Math.sin(i * .48) * .48, (i - 3) * .32, 0).rotate(0, 0, -Math.cos(i * .48) * 24);
            oval(segment, 0, 0, 0, .68 - i * .065, .36, .46 - i * .035, spec.body());
            if (i < count - 1) {
                link(segment.point(0, -.10, .21), segment.point(.12, -.40, .23), .13 - i * .012, shade(spec.body(), .84));
                link(segment.point(.12, -.40, .23), segment.point(.04, -.68, .19), .10 - i * .009, spec.body());
                for (int suction = 0; suction < 3; suction++)
                    oval(segment.rotate(0, 0, -38), .13, -.20 - suction * .16, .295, .09, .075, .055, spec.accent());
            } else oval(segment, 0, .015, .22, .37, .3, .15, shade(spec.accent(), .93));
        }
    }

    private void plant(AnimFrame f, double remaining) {
        if (spec.kind() == BERRY) {
            for (int i = 0; i < 6; i++) if ((i + 1) / 6.0 <= remaining + .01) {
                double angle = i * 2.3999632297;
                AnimFrame fruit = f.translate(Math.cos(angle) * .48, Math.sin(angle) * .55, .10).rotate(0, i * 60, i * 11);
                int berry = spec.is("shimmer_berry") ? 0xB0C9D8 : spec.body();
                oval(fruit, 0, 0, 0, .54, .58, .50, berry);
                oval(fruit, .04, .04, .21, .34, .37, .12, spec.body());
                for (int glint = -1; glint <= 1; glint++)
                    box(fruit, glint * .12, .03, .277, .055, .17 - Math.abs(glint) * .035, .025,
                            spec.is("shimmer_berry") ? 0xF0E8B3 : spec.accent());
                for (int leaf = 0; leaf < 3; leaf++) oval(fruit.rotate(0, leaf * 120, -30), .13, .35, 0, .23, .19, .12, 0x527A45);
            }
            return;
        }
        for (int i = 0; i < 6; i++) if ((i + 1) / 6.0 <= remaining + .01) {
            AnimFrame sprig = f.rotate(0, i * 61, (i - 2) * 15);
            box(sprig, 0, 0, 0, .06, 1.5, .06, spec.body());
            for (int leaf = 0; leaf < 3; leaf++) {
                AnimFrame branch = sprig.translate(0, -.2 + leaf * .38, 0).rotate(0, 30 * leaf, leaf % 2 == 0 ? 40 : -40);
                oval(branch, 0, .2, 0, .32, .53, .11, spec.accent());
                link(branch.point(0, .0, .061), branch.point(0, .38, .061), .018, shade(spec.accent(), .68));
            }
        }
        oval(f, 0, -.58, 0, .55, .15, .5, spec.kind() == HERB ? IVORY : spec.body());
    }

    public void drawModel(AnimFrame f, double remaining, double opening) {
        drawModel(f, remaining, opening, 0);
    }

    private void drawModel(AnimFrame f, double remaining, double opening, double slosh) {
        remaining = Math.clamp(remaining, 0, 1);
        int b = spec.body(), a = spec.accent(), food = spec.food();
        var kind = spec.kind();
        switch (kind) {
            case CAN, BOWL, NOODLES, BAMBOO -> meal(f, remaining, opening);
            case BOTTLE, TONIC, PILLS, THERMOS -> bottle(f, remaining, opening);
            case CARTON -> {
                double w = spec.is("water_pack") ? 1.59 : 1.34;
                tapered(f, -1.10, -.91, w * .95, .88, w, 1, shade(b, .8));
                box(f, 0, -.10, 0, w, 1.62, 1, b);
                tapered(f, .71, 1.04, w, 1.0, .14, .91, b);
                box(f, 0, 1.12, 0, .14, .22, .93, a);
                box(f, 0, -.1, .505, w * .86, .98, .023, a);
                motif(f.translate(0, -.10, .526), w * .75, .91);
                for (int i = -1; i <= 1; i++) box(f, .29 * i, -.88, .509, .19, .034, .016, shade(a, .75));
                oval(f, .42, .83, 0, .26, .07, .25, IVORY);
                if (opening > 0) {
                    box(f, .42, .85 + .49 * opening, 0, .075, .98 * opening, .075, IVORY);
                    box(f, .42, .85 + .98 * opening, .10, .075, .077, .24 * opening, IVORY);
                }
            }
            case CUP -> {
                boolean coffee = spec.is("coffee");
                double w = coffee ? 1.6 : spec.is("soothing_tea") ? 1.32 : 1.72;
                double d = coffee ? 1.28 : 1.37, taper = coffee ? .86 : .74;
                vessel(f, w, 1.4, d, taper, b);
                boxFrame(f.translate(w * .61, .10, 0).rotate(90, 0, 0), .57, .81, .12, .17, b);
                if (remaining > .024) liquid(f, -.55 + remaining * 1.02, -.57, .735, w, d, taper, slosh, food);
                if (!coffee) {
                    link(f.point(-w * .36, .44, .455), f.point(-w * .30, .71, .58), .035, IVORY);
                    link(f.point(-w * .30, .71, .58), f.point(-w * .30, .15, .67), .035, IVORY);
                    box(f, -w * .30, .13, .665, .26, .27, .034, a);
                } else band(f, -.50, .09, w * .889, d * .889, w * .962, d * .962, a);
                motif(f.translate(.08, -.10, d * .464).rotate(-Math.toDegrees(Math.atan(d * (1 - taper) / 2.44)), 0, 0),
                        w * .35, .50);
            }
            case POUCH -> {
                double w = spec.is("trail_mix") ? 1.78 : spec.is("seeds_pack") ? 1.32 : spec.is("mre") ? 1.72 : 1.57;
                double d = spec.is("bagged_biscuit") ? .51 : spec.path().equals("shore_ration") ? .76 : .66;
                box(f, 0, -.05, 0, w * .88, 1.52, d * .67, shade(b, .86));
                oval(f, 0, .23, 0, w, 1.37, d, b);
                box(f, 0, -.83, 0, w * 1.03, .14, d * 1.08, a);
                box(f, 0, .78, 0, w * 1.02, .11, d * 1.06, shade(a, .84));
                boxFrame(f.translate(0, -.82, 0), w * 1.03, d * 1.08, .06, .14, shade(a, .76));
                var tear = pouchSeal(f, opening);
                box(tear, 0, -.045, 0, w * 1.09, .12, d * 1.10, b);
                for (int i = -4; i <= 4; i++) {
                    box(tear, i * w * .103, -.047, d * .556, .026, .085, .014, shade(a, .77));
                    box(f, i * w * .103, -.834, d * .556, .026, .085, .014, shade(a, .77));
                }
                for (int side : new int[]{-1, 1}) {
                    box(f, side * w * .467, .0, 0, .085, 1.22, d * .58, shade(b, .77));
                    box(f, side * w * .505, -.08, 0, .032, 1.08, d * .56, shade(a, .71));
                }
                if (remaining > .04) for (int i = -1; i <= 1; i++)
                    oval(f, i * w * .20, .62 + .12 * remaining, .015, .255, .13, d * .43,
                            i == 0 ? food : shade(food, .82 + i * .14));
                motif(f.translate(0, -.05, d * .485).rotate(-1.3, 0, 0), w * .36, .82);
            }
            case BAR, BISCUIT, CAKE -> {
                double w = kind == BAR ? (spec.is("chocolate_bar") ? 1.0 : 1.23) : kind == CAKE ? 2.0 : 1.55;
                double h = kind == BAR ? 1.62 : kind == CAKE ? 1.22 : .32;
                double d = kind == CAKE ? 1.35 : kind == BAR ? .48 : 1.12;
                if (kind == BAR) {
                    box(f, 0, 0, 0, w, h, d, b);
                    for (int i = 0; i < 3; i++) box(f, -.37 + i * .37, 0, d * .5 + .018, .025, h * .8, .018, shade(b, 1.32));
                    box(f, 0, -.64 - opening * .12, d * .5, w * .89, .27, .028, a);
                    box(f.rotate(0, 0, -12), .04, -.50 - opening * .22, d * .5 + .01, w * .17, .19, .035, IVORY);
                } else if (kind == BISCUIT) {
                    oval(f, 0, 0, 0, w, h, d, b);
                    for (int row = -1; row <= 1; row++) for (int col = -2; col <= 2; col++)
                        oval(f, col * .24, row * .065, d * .486, .055, .035, .018, shade(a, .72));
                    box(f, -.69, -.04, d * .47, .12, .08, .025, shade(food, .82));
                } else {
                    oval(f, 0, -.37, 0, w, .30, d, shade(b, .79));
                    if (spec.is("catmooncake")) {
                        oval(f, 0, -.08, 0, w * 1.01, .36, d * 1.01, a);
                        for (int side : new int[]{-1, 1}) {
                            AnimFrame ear = f.rotate(0, 0, side * 24);
                            oval(ear, side * .66, .42, 0, .44, .47, .73, b);
                            oval(ear, side * .67, .43, d * .435, .23, .27, .035, food);
                            oval(f, side * .32, .11, d * .51, .075, .10, .025, IVORY);
                            oval(f, side * .33, .11, d * .525, .028, .046, .014, DARK);
                        }
                        link(f.point(-.13, -.22, d * .525), f.point(0, -.25, d * .55), .035, DARK);
                        link(f.point(0, -.25, d * .55), f.point(.13, -.22, d * .525), .035, DARK);
                        oval(f, 0, .39, d * .48, .2, .18, .13, IVORY);
                    } else {
                        oval(f, 0, .10, 0, w, .48, d, b);
                        oval(f.rotate(10, 0, 0), .06, .22, d * .24, w * .78, .14, d * .43, shade(a, .86));
                        for (int i = -1; i <= 1; i++) oval(f, i * .37, -.31, d * .506, .13, .11, .045, food);
                    }
                    if (remaining < .96) oval(f.rotate(0, 0, -22), .66, -.02, d * .18, .33 * Math.max(.1, remaining), .28, d * .34, shade(b, .77));
                }
            }
            case MEAT -> meat(f, remaining);
            case TENTACLE -> tentacle(f, remaining);
            case VEGETABLE, BERRY, HERB -> plant(f, remaining);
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

    private void meal(AnimFrame f, double remaining, double opening) {
        int b = spec.body(), a = spec.accent(), food = spec.food();
        var kind = spec.kind();
        double h = kind == CAN ? 1.5 : kind == BAMBOO ? 1.25 : spec.is("instant_noodles") ? 1.22 : .94;
        double w = kind == BAMBOO ? 2.45 : kind == CAN ? (spec.is("canned_soup") ? 1.47 : 1.76)
                : spec.is("instant_noodles") ? 1.72 : spec.is("luxury_stew") ? 2.36 : 2.12;
        double d = kind == CAN ? w * .91 : 1.65;
        double taper = kind == CAN ? .98 : kind == BAMBOO ? .84 : kind == NOODLES ? .64 : .74;
        vessel(f, w, h, d, taper, b);
        if (kind == CAN) {
            band(f, -.52, .47, w * 1.004, d * 1.004, w * 1.009, d * 1.009, a);
            for (int i = 0; i < 2; i++) band(f, -.68 + i * 1.28, -.64 + i * 1.28,
                    w * 1.02, d * 1.02, w * 1.02, d * 1.02, shade(STEEL, .83));
            AnimFrame lid = canLid(f, opening);
            oval(lid, 0, 0, 0, w * 1.02, .084, d * 1.04, STEEL);
            oval(lid, 0, .046, 0, w * .84, .026, d * .87, shade(STEEL, .76));
            boxFrame(lid.translate(0, .104, .15), .38, .45, .075, .066, shade(STEEL, .69));
            oval(lid, 0, .087, -.13, .13, .036, .13, STEEL);
        }
        double floor = -h * .5 + .13;
        double level = floor + .04 + (h - .27) * .81 * remaining;
        if (remaining > .025) {
            liquid(f, level, floor, h * .5 + .035, w, d, taper, 0, kind == NOODLES ? 0xBA8C4D : food);
            for (int i = 0; i < (int) Math.ceil(8 * remaining); i++) {
                double x = ((i * 7 % 9) - 4) * w * .056, z = ((i * 5 % 7) - 3) * .135;
                AnimFrame bit = f.translate(x, level + .07, z).rotate(0, i * 49, 0);
                if (kind == NOODLES) {
                    box(bit, 0, 0, 0, .41, .085, .085, shade(food, 1.22));
                    box(bit, .13, 0, .09, .09, .08, .24, food);
                } else if (spec.is("rice_soup") || kind == BAMBOO) {
                    oval(bit, -.05, 0, 0, .18, .09, .085, IVORY);
                    oval(bit.rotate(0, 59, 0), .08, 0, .04, .16, .08, .08, shade(IVORY, .89));
                } else if (spec.is("bone_soup") && i % 3 == 0) {
                    box(bit, 0, .045, 0, .29, .10, .09, IVORY);
                    oval(bit, -.15, .043, 0, .15, .13, .15, IVORY);
                    oval(bit, .15, .043, 0, .15, .13, .15, IVORY);
                } else {
                    oval(bit, 0, 0, 0, i % 3 == 0 ? .29 : .22, .095, .15,
                            i % 3 == 0 ? 0x698A43 : i % 2 == 0 ? a : shade(food, 1.29));
                }
            }
        }
        if (kind == BAMBOO) for (int i = -1; i <= 1; i++) {
            box(f, i * .29, -.14, d * .449, .065, h * .69, .045, shade(a, .76));
            box(f, i * .29 + .06, -.14, d * .449, .027, h * .67, .046, shade(b, 1.28));
        }
        double wallAngle = Math.atan(d * (1 - taper) / (2 * (h - .19)));
        motif(f.translate(0, .02, d * (kind == CAN ? .513 : (1 + taper) * .26)).rotate(-Math.toDegrees(wallAngle), 0, 0),
                w * .36, Math.min(.69, h * .57));
    }

    private void bottle(AnimFrame f, double remaining, double opening) {
        var kind = spec.kind();
        int b = spec.body(), a = spec.accent();
        if (loosePills()) {
            if (remaining > .012) {
                var tablet = f.rotate(20, 0, spec.is("charcoal_pill") ? -28 : -15);
                if (spec.is("sanity_pill")) {
                    oval(tablet, -.36, 0, 0, .62, .49, .31, b);
                    oval(tablet, .33, .18, 0, .62, .49, .31, a);
                } else {
                    double w = spec.is("charcoal_pill") ? 1.38 : 1.04;
                    oval(tablet.rotate(90, 0, 0), 0, 0, 0, w, .29, spec.is("purification_tablet") ? .88 : .63, b);
                    motif(tablet.translate(0, 0, .154), w * .75, .45);
                }
            }
            return;
        }
        boolean small = kind == PILLS || kind == TONIC;
        boolean flask = spec.is("sanity_med") || spec.is("sedative") || spec.is("potion_cleanser");
        double w = kind == THERMOS ? 1.23 : spec.is("sports_drink") ? 1.51 : spec.is("water_small") ? .99
                : spec.is("water_medium") ? 1.19 : spec.is("water_high") ? 1.46 : flask ? .85 : small ? 1.18 : 1.31;
        double d = w * (kind == THERMOS ? .91 : .78);
        double lo = small ? -.70 : -1.15, shoulder = small ? .38 : .88;
        double neckY = small ? 1.02 : 1.47, neckW = small ? .49 : .60;
        tapered(f, lo, lo + .13, w * .85, d * .86, w, d, shade(b, .84));
        band(f, lo + .13, shoulder, w, d, w, d, b);
        band(f, shoulder, neckY - .15, w, d, neckW, neckW, shade(b, 1.09));
        neck(f, neckY, neckW, kind == THERMOS ? STEEL : shade(b, 1.15));
        if (opening == 0) drawCap(capPose(f, 0));
        double y = small ? -.11 : -.16;
        band(f, y - .25, y + .25, w + .026, d + .026, w + .026, d + .026, kind == THERMOS ? a : IVORY);
        motif(f.translate(0, y, d * .5 + .016), w * .37, .49);
        if (kind == BOTTLE || kind == TONIC) {
            double fill = Math.max(.02, remaining) * (small ? .64 : 1.04);
            box(f, w * .502, lo + .21 + fill * .5, 0, .022, fill, d * .36, spec.food());
            for (int i = 0; i < 3; i++) box(f, w * .521, lo + .32 + i * .18, 0, .016, .028, d * .27, a);
        }
        if (kind == THERMOS) {
            boxFrame(f.translate(w * .65, 0, 0).rotate(90, 0, 0), .56, 1.06, .105, .17, DARK);
            for (int i = 0; i < 3; i++) band(f, lo + .12 + i * .14, lo + .16 + i * .14,
                    w * 1.045, d * 1.045, w * 1.045, d * 1.045, shade(a, .82));
        }
    }

    private void motif(AnimFrame f, double w, double h) {
        if (spec.kind().treatment()) {
            box(f, 0, 0, -.018, w * .58, h * .76, .045, 0xD3C5A2);
            int symbol = spec.kind() == SYRINGE || spec.kind() == BLOOD_BAG ? 0xA53E46 : 0x9D4B43;
            box(f, 0, 0, .011, w * .10, h * .54, .014, symbol);
            box(f, 0, 0, .012, w * .48, h * .12, .015, symbol);
        } else {
            int badge = spec.food();
            if (spec.is("water_high") || spec.is("water_medium") || spec.is("water_small") || spec.is("purified_water")) {
                oval(f, 0, 0, .008, w * .45, h * .38, .022, shade(badge, .8));
                link(f.point(-w * .15, 0, .03), f.point(0, h * .24, .03), .055, shade(badge, 1.20));
                link(f.point(0, h * .24, .03), f.point(w * .15, 0, .03), .055, shade(badge, 1.20));
            } else if (spec.kind() == TONIC || spec.kind() == PILLS || spec.is("coffee")
                    || spec.is("detox_tea") || spec.is("herbal_tea") || spec.is("soothing_tea")) {
                oval(f, 0, 0, .008, w * .66, h * .62, .022, shade(badge, .86));
                if (spec.is("sanity_pill")) box(f, 0, 0, .024, w * .50, h * .075, .017, spec.accent());
                else if (spec.is("coffee")) for (int i = -1; i <= 1; i++)
                    oval(f, i * w * .15, 0, .024, w * .10, h * .33, .016, spec.accent());
                else box(f, 0, 0, .024, w * .095, h * .45, .016, spec.accent());
            } else if (spec.kind() == CARTON || spec.kind() == CUP || spec.kind() == CAN
                    || spec.kind() == BOWL || spec.kind() == POUCH || spec.kind() == THERMOS) {
                box(f, 0, 0, -.012, w * .92, h * .88, .025, spec.accent());
                box(f, 0, 0, .007, w * .73, h * .68, .018, shade(badge, 1.11));
                oval(f, -w * .16, 0, .018, w * .22, h * .31, .018, spec.food());
                link(f.point(-w * .17, -h * .14, .035), f.point(w * .17, h * .12, .035), .024, spec.accent());
            } else {
                oval(f, 0, 0, .008, w * .54, h * .64, .022, badge);
                for (int i = -1; i <= 1; i++) {
                    box(f, i * w * .13, 0, .022, w * .055, h * .42, .018, shade(spec.accent(), .9 + .16 * i));
                    box(f, 0, i * h * .20, .023, w * .42, h * .045, .018, shade(spec.food(), .86 + .12 * i));
                }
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

    private void neck(AnimFrame f, double y, double w, int color) {
        band(f, y - .18, y + .02, w, w, w, w, color);
        band(f, y + .02, y + .04, w, w, w * .70, w * .70, shade(color, 1.15));
        band(f, y + .04, y - .16, w * .70, w * .70, w * .70, w * .70, DARK);
        for (int i = 0; i < 2; i++) band(f, y - .13 + i * .07, y - .10 + i * .07,
                w * 1.08, w * 1.08, w * 1.08, w * 1.08, shade(color, .76));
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
