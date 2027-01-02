package net.exmo.sixty_seconds.client.useanim;

import static net.exmo.sixty_seconds.client.useanim.ConsumableSpec.Kind.*;

/** Solid multipart models and task-specific choreography, sharing geometry with review exports. */
public final class ConsumableAnimation extends ConsumableGeometry {
    private final ConsumableSpec spec;
    private final double duration;
    private final ConsumableArtwork artwork;
    private static final int IVORY = 0xEEE7D3, STEEL = 0xBAC4C0, DARK = 0x4A514B;

    public ConsumableAnimation(ConsumableSpec spec, UseAnimCanvas canvas, HandMesh hand, double duration) {
        super(canvas, hand);
        this.spec = spec;
        this.duration = duration;
        this.artwork = ConsumableArtwork.of(spec);
    }

    @Override
    public void render(double seconds) {
        var kind = spec.kind();
        if (kind.treatment()) {
            new MedicalAnimation(spec, canvas, hand, duration, heldSide).render(seconds);
            return;
        }
        UseTimeline t = new UseTimeline(duration, seconds);
        double lower = t.lowering();
        boolean pickup = kind.vessel() || kind == POUCH || kind == PILLS;
        double sip = kind.drink() ? t.window(.04, .40, .65, .98) : 0;
        double bite = !pickup && !kind.drink() ? t.window(.04, .38, .56, .87) : 0;
        double dip = pickup ? t.window(0, .14, .25, .48) : 0;
        double transfer = pickup ? t.window(.22, .53, .62, .96) : 0;
        AnimPoint mouth = new AnimPoint(heldSide * .12, -1.72, -3.72);
        AnimPoint rest = new AnimPoint(heldSide * (pickup ? .94 : 1.4), -3.1, -7.7);
        boolean opens = kind == CAN || kind == POUCH || kind == BAR || kind == CARTON || capped(kind) && !loosePills();
        double prep = opens ? UseTimeline.envelope(t.preparation(), .09, .40, .73, 1) : 0;
        double opening = opens ? t.opening() : 1;
        double tilt = kind == CARTON ? 49 : kind == CUP ? 62 : kind == THERMOS ? 67 : 74;
        double chew = kind.drink() || pickup ? 0 : t.window(.38, .44, .49, .62) * .10;
        AnimFrame axes = AnimFrame.IDENTITY.rotate(kind.drink() ? 8 + tilt * sip : 8 + 16 * bite - 7 * dip,
                heldSide * (-14 + 10 * sip - 8 * prep), heldSide * (5 - 8 * bite - 9 * prep));
        AnimPoint sipPoint = mouth.subtract(axes.point(kind == CARTON ? .42 : 0, drinkLip(kind), 0));
        AnimPoint target = kind.drink() ? sipPoint : mouth.add(new AnimPoint(heldSide * .35, -.36 - chew, -.28));
        AnimPoint position = AnimPoint.mix(rest, target, kind.drink() ? sip : bite)
                .add(new AnimPoint(heldSide * lower * 2 - heldSide * prep * .25, -lower * 4.2 + prep * .18, -lower));
        AnimFrame frame = new AnimFrame(position, axes.i(), axes.j(), axes.k());
        if (kind.drink()) canvas.vesselPose(frame);
        double remaining = 1 - t.consumed(kind.drink() ? .40 : pickup ? .17 : .40,
                kind.drink() ? .67 : pickup ? .33 : .54);
        double slosh = kind == CUP ? Math.clamp(-.26 * sip + .08 * t.window(.62, .78, .84, 1), -.26, .08) : 0;
        drawModel(frame, remaining, opening, slosh);
        double graspX = kind == POUCH || kind.vessel() ? .62 : kind == BAR ? .32 : .48;
        grip(heldSide, frame.point(heldSide * graspX, -.55, .1), -10 + (sip + bite) * 13 - prep * 18);

        if (pickup) pickup(t, frame, mouth, dip, transfer);
        if (!pickup && opens && t.preparation() < 1) {
            double approach = ramp(t.preparation(), .04, .27), stow = ramp(t.preparation(), .73, 1);
            AnimPoint parked = parkedFree();
            AnimPoint contact;
            if (capped(kind)) {
                AnimFrame cap = capPose(frame, opening);
                contact = AnimPoint.mix(cap.origin(), parked, stow);
                if (opening > 0) drawCap(new AnimFrame(contact, cap.i(), cap.j(), cap.k()));
            } else if (kind == CARTON) {
                contact = AnimPoint.mix(frame.point(.42, .90 + .80 * opening, 0), parked, stow);
            } else {
                AnimFrame wrapper = barStrip(frame, opening);
                contact = AnimPoint.mix(wrapper.origin(), parked, stow);
                if (opening > 0) drawBarStrip(new AnimFrame(contact, wrapper.i(), wrapper.j(), wrapper.k()));
            }
            grip(-heldSide, AnimPoint.mix(parked, contact, approach), -9 - 34 * opening);
        }
    }

    private AnimPoint parkedFree() { return new AnimPoint(-heldSide * 6.4, -8.0, -6.5); }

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
        AnimPoint handle = tool.point(-heldSide * (kind.vessel() ? .68 : .17), -.045, 0);
        AnimPoint freeGrip = handle;
        if (preparing < 1) {
            double stow = ramp(preparing, .68, 1);
            double opening = t.opening();
            AnimPoint opener = handle;
            if (kind == CAN) opener = canTab(frame, opening).point(0, .025, .24);
            if (kind == POUCH) {
                var seal = pouchSeal(frame, opening);
                var carried = new AnimFrame(AnimPoint.mix(seal.origin(), parkedFree(), stow), seal.i(), seal.j(), seal.k());
                opener = carried.point(heldSide * .53, 0, .08);
                if (opening > 0) drawPouchSeal(carried, pouchWidth(), pouchDepth());
            }
            if (kind == PILLS && !loosePills()) {
                var cap = capPose(frame, opening);
                opener = AnimPoint.mix(cap.origin(), parkedFree(), stow);
                if (opening > 0) drawCap(new AnimFrame(opener, cap.i(), cap.j(), cap.k()));
            }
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

    private AnimFrame canLid(AnimFrame f, double opening, double depth) {
        double hinge = depth * .49;
        return f.translate(0, .79, -hinge).rotate(-116 * ramp(opening, .30, 1), 0, 0).translate(0, 0, hinge);
    }

    private AnimFrame canTab(AnimFrame f, double opening) {
        return canLid(f, opening, canWidth() * .91).translate(0, .084, -.11)
                .rotate(-37 * ramp(opening, 0, .31) * (1 - .64 * ramp(opening, .35, 1)), 0, 0);
    }

    private AnimFrame pouchSeal(AnimFrame f, double opening) {
        double pull = ramp(opening, .20, 1);
        return f.translate(-heldSide * .54 * pull, .95 + .44 * pull, .12 * pull)
                .rotate(-16 * pull, heldSide * 28 * pull, -heldSide * 32 * opening);
    }

    private AnimFrame capPose(AnimFrame f, double opening) {
        double top = spec.kind() == PILLS || spec.kind() == TONIC ? 1.06 : 1.51;
        double lift = ramp(opening, .38, 1);
        return f.translate(-heldSide * .72 * lift, top + .09 * opening + .32 * lift, .10 * lift)
                .rotate(18 * lift, heldSide * 235 * opening, heldSide * 22 * lift);
    }

    private AnimFrame barStrip(AnimFrame f, double opening) {
        double lift = ramp(opening, .16, 1);
        return f.translate(-heldSide * .37 * lift, .65 + .42 * lift, .10 * lift)
                .rotate(-20 * lift, 25 * heldSide * lift, 39 * heldSide * lift);
    }

    private void drawBarStrip(AnimFrame strip) {
        // Keep the wrapper visually attached to the bar; accent-colored full boxes read as floating yellow chunks.
        box(strip, 0, -.05, 0, .93, .22, .45, shade(spec.body(), .72));
        box(strip, 0, .066, 0, .83, .018, .39, shade(spec.body(), .9));
    }

    private double pouchWidth() {
        return spec.is("trail_mix") ? 1.78 : spec.is("seeds_pack") ? 1.32 : spec.is("mre") ? 1.72 : 1.57;
    }

    private double pouchDepth() {
        return spec.is("bagged_biscuit") ? .51 : spec.path().equals("shore_ration") ? .76 : .66;
    }

    private double canWidth() { return spec.is("canned_soup") ? 1.47 : 1.76; }

    private void drawPouchSeal(AnimFrame tear, double w, double d) {
        box(tear, 0, -.045, 0, w * 1.09, .12, d * 1.10, spec.body());
        for (int i = -4; i <= 4; i++)
            box(tear, i * w * .103, -.047, d * .556, .026, .085, .014, shade(spec.accent(), .77));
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


    public void drawModel(AnimFrame f, double remaining, double opening) {
        drawModel(f, remaining, opening, 0);
    }

    private void drawModel(AnimFrame f, double remaining, double opening, double slosh) {
        remaining = Math.clamp(remaining, 0, 1);
        if (spec.kind().treatment()) {
            new MedicalAnimation(spec, canvas, hand, duration, heldSide).drawModel(f, remaining, opening);
            return;
        }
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
                motif(f.translate(0, -.12, .503), w * .91, 1.27);
                motif(f.translate(0, -.12, -.503).rotate(0, 180, 0), w * .91, 1.27);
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
                if (coffee) motif(f.translate(0, -.203, d * .466).rotate(Math.toDegrees(Math.atan(d * .073 / 1.18)), 0, 0), w * .37, .49);
                else vesselPrint(f, w * .37, .83, 1.4, d, taper, -.11);
            }
            case POUCH -> {
                double w = pouchWidth(), d = pouchDepth();
                vessel(f.translate(0, .033, 0), w, 1.56, d, .86, b);
                box(f, 0, -.83, 0, w * 1.03, .14, d * 1.08, a);
                band(f, .78, .82, w * 1.025, d * 1.025, w * 1.035, d * 1.035, shade(a, .84));
                if (opening == 0) drawPouchSeal(pouchSeal(f, 0), w, d);
                for (int i = -4; i <= 4; i++) box(f, i * w * .103, -.834, d * .556, .026, .085, .014, shade(a, .77));
                for (int side : new int[]{-1, 1}) {
                    box(f, side * w * .467, .0, 0, .085, 1.22, d * .58, shade(b, .77));
                    box(f, side * w * .505, -.08, 0, .032, 1.08, d * .56, shade(a, .71));
                }
                if (remaining > .04 && opening > .46) for (int i = -1; i <= 1; i++)
                    oval(f, i * w * .20, .52 + .13 * remaining, .015, .255, .13, d * .43,
                            i == 0 ? food : shade(food, .82 + i * .14));
                vesselPrint(f.translate(0, .033, 0), w * .36, 1.10, 1.56, d, .86, -.03);
            }
            case BAR -> {
                if (opening == 0) drawBarStrip(barStrip(f, 0));
                if (opening > 0) artwork.relief(this, f.translate(0, .09, 0), 1.68, .38, remaining, heldSide, food);
                double height = 1.33 - 1.09 * ramp(opening, .14, .88);
                double center = -.69 + height * .5;
                box(f, 0, center, 0, 1.02, height, .47, a);
                motif(f.translate(0, center, .238), .95, height * .89);
            }
            case BISCUIT, CAKE, MEAT, TENTACLE, VEGETABLE, SUSHI, MEATBALL -> {
                double depth = switch (kind) {
                    case CAKE, MEATBALL, SUSHI -> .82;
                    case MEAT -> spec.is("jerky") ? .33 : .63;
                    case TENTACLE, VEGETABLE -> .48;
                    default -> .28;
                };
                double size = kind == CAKE || kind == MEAT || kind == TENTACLE ? 2.04 : 1.68;
                artwork.relief(this, f.rotate(kind == BISCUIT ? 36 : 8, 0, heldSide * -7), size, depth, remaining, heldSide, food);
            }
            case BERRY -> {
                int count = (int) Math.ceil(remaining * 5);
                for (int i = 0; i < count; i++) {
                    double angle = i * 2.3999632297;
                    AnimFrame fruit = f.translate(Math.cos(angle) * .43, Math.sin(angle) * .49, .10).rotate(0, i * 18, i * 11);
                    oval(fruit, 0, 0, 0, .54, .58, .50, b);
                    motif(fruit.translate(0, 0, .253), .23, .35);
                    for (int leaf = 0; leaf < 3; leaf++) oval(fruit.rotate(0, leaf * 120, -30), .13, .35, 0, .23, .19, .12, 0x527A45);
                }
            }
            case BANDAGE, PATCH, SPLINT, MEDKIT, SYRINGE, BLOOD_BAG, HERB -> throw new AssertionError(kind);
        }
    }

    private void meal(AnimFrame f, double remaining, double opening) {
        int b = spec.body(), a = spec.accent(), food = spec.food();
        var kind = spec.kind();
        double h = kind == CAN ? 1.5 : kind == BAMBOO ? 1.25 : spec.is("instant_noodles") ? 1.22 : .94;
        double w = kind == BAMBOO ? 2.45 : kind == CAN ? canWidth()
                : spec.is("instant_noodles") ? 1.72 : spec.is("luxury_stew") ? 2.36 : 2.12;
        double d = kind == CAN ? w * .91 : 1.65;
        double taper = kind == CAN ? .98 : kind == BAMBOO ? .84 : kind == NOODLES ? .64 : .74;
        vessel(f, w, h, d, taper, b);
        if (kind == CAN) {
            band(f, -.52, .47, w * 1.004, d * 1.004, w * 1.009, d * 1.009, a);
            for (int i = 0; i < 2; i++) band(f, -.68 + i * 1.28, -.64 + i * 1.28,
                    w * 1.02, d * 1.02, w * 1.02, d * 1.02, shade(STEEL, .83));
            AnimFrame lid = canLid(f, opening, d);
            oval(lid, 0, 0, 0, w * 1.02, .084, d * 1.04, STEEL);
            oval(lid, 0, .046, 0, w * .84, .026, d * .87, shade(STEEL, .76));
            boxFrame(canTab(f, opening).translate(0, .02, .22), .38, .40, .075, .066, shade(STEEL, .69));
            oval(lid, 0, .087, -.11, .13, .036, .13, STEEL);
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
        if (kind == CAN) {
            motif(f.translate(0, -.025, d * .506 + .003), w * .39, .87);
            motif(f.translate(0, -.025, -d * .506 - .003).rotate(0, 180, 0), w * .39, .87);
        } else vesselPrint(f, w * .31, Math.min(.69, h * .57), h, d, taper, .02);
    }

    private void bottle(AnimFrame f, double remaining, double opening) {
        var kind = spec.kind();
        int b = spec.body(), a = spec.accent();
        if (loosePills()) {
            artwork.relief(this, f.rotate(20, 0, spec.is("charcoal_pill") ? -28 : -15), 1.20, .32, remaining, heldSide, spec.food());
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
        motif(f.translate(0, y, d * .5 + .016), w * .37, .48);
        motif(f.translate(0, y, -d * .5 - .016).rotate(0, 180, 0), w * .37, .48);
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

    private void vesselPrint(AnimFrame f, double printWidth, double printHeight,
                             double height, double depth, double taper, double y) {
        double wallRise = height - .19;
        double slope = depth * (1 - taper) / (2 * wallRise);
        double z = depth * taper / 2 + slope * (y + height / 2 - .12) + .004;
        motif(f.translate(0, y, z).rotate(Math.toDegrees(Math.atan(slope)), 0, 0), printWidth, printHeight);
    }

    private void motif(AnimFrame f, double w, double h) {
        artwork.stamp(canvas, f, w, h, 0xF5F5F5);
    }


    private void neck(AnimFrame f, double y, double w, int color) {
        band(f, y - .18, y + .02, w, w, w, w, color);
        band(f, y + .02, y + .04, w, w, w * .70, w * .70, shade(color, 1.15));
        band(f, y + .04, y - .16, w * .70, w * .70, w * .70, w * .70, DARK);
        for (int i = 0; i < 2; i++) band(f, y - .13 + i * .07, y - .10 + i * .07,
                w * 1.08, w * 1.08, w * 1.08, w * 1.08, shade(color, .76));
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
