package net.exmo.sixty_seconds.client.useanim;

/** A single treatment sequence, separate from the repeatable eating/drinking timeline. */
final class MedicalAnimation extends MedicalModels {
    enum KitStage { LIFT, OPEN, TAKE, PLACE, PRESS, STOW }

    record KitMotion(double phase, boolean hard) {
        double raise() { return ramp(phase, 0, .13); }
        double extracted() { return ramp(phase, .29, .64); }
        double caseAway() { return ramp(phase, .55, .69); }
        double unlock() { return ramp(phase, .11, hard ? .22 : .25) * (1 - ramp(phase, .51, .58)); }
        double open() { return ramp(phase, hard ? .22 : .24, .33) * (1 - ramp(phase, .45, .54)); }
        double place() { return ramp(phase, .52, .68); }
        double press() { return ramp(phase, .68, .74) * (1 - ramp(phase, .86, .91)); }
        double recover() { return ramp(phase, .88, 1); }
        KitStage stage() {
            if (phase < .11) return KitStage.LIFT;
            if (phase < .32) return KitStage.OPEN;
            if (phase < .52) return KitStage.TAKE;
            if (phase < .68) return KitStage.PLACE;
            if (phase < .88) return KitStage.PRESS;
            return KitStage.STOW;
        }
    }

    private final double duration;

    MedicalAnimation(ConsumableSpec spec, UseAnimCanvas canvas, HandMesh hand, double duration, int side) {
        super(spec, canvas, hand);
        this.duration = Math.max(.05, duration);
        heldSide = side;
    }

    // Keep fast, readable transitions in long holds; only the middle gains most of the extra time.
    static double kitPhase(double duration, double seconds) {
        double total = Math.max(.05, duration);
        double time = Math.clamp(seconds, 0, total);
        double lead = Math.min(4.00, total * .65);
        double tail = Math.min(.60, total * .12);
        if (time <= lead) return .65 * time / lead;
        if (time < total - tail) return .65 + .23 * (time - lead) / (total - lead - tail);
        return .88 + .12 * ((time - (total - tail)) / tail);
    }

    @Override public void render(double seconds) {
        double p = Math.clamp(seconds / duration, 0, 1);
        switch (spec.kind()) {
            case MEDKIT -> useKit(new KitMotion(kitPhase(duration, seconds), hardCase()));
            case BANDAGE -> wrap(p);
            case PATCH -> applyPatch(p);
            case SPLINT -> fitSplint(p);
            case SYRINGE -> inject(p);
            case BLOOD_BAG -> transfuse(p);
            case HERB -> applyFern(p);
            default -> throw new IllegalStateException("Not a treatment: " + spec.itemId());
        }
    }

    void drawModel(AnimFrame f, double remaining, double opening) {
        switch (spec.kind()) {
            case MEDKIT -> kit(f, opening, opening, true, true, heldSide);
            case BANDAGE -> {
                roll(f, 1 - remaining);
                box(f.rotate(0, 0, -18 * opening), 0, -.38, .32, .73, .075, .38 + .29 * opening, spec.food());
            }
            case PATCH -> { patch(f); backing(f, heldSide, opening); }
            case SPLINT -> splint(f, opening, 1.65);
            case SYRINGE -> { syringe(f, remaining); if (opening < .95) syringeCap(f.translate(0, -.49 * opening, 0)); }
            case BLOOD_BAG -> {
                bag(f, remaining);
                AnimPoint a = bagPort(f, heldSide), b = f.point(heldSide * .30, -1.32, .06);
                link(a, b, .053, STEEL);
                link(b, f.point(heldSide * .05, -1.51, .09), .053, STEEL);
            }
            case HERB -> fern(f, opening);
            default -> throw new IllegalStateException("Not a treatment: " + spec.itemId());
        }
    }

    private void useKit(KitMotion t) {
        double p = t.phase(), away = t.caseAway(), carry = t.extracted();
        AnimFrame f = at(mirror(-.84 - 1.35 * away, -3.48 - 4.7 * (1 - t.raise() + away), -7.24 - .57 * away))
                .rotate(22 + 7 * t.open(), heldSide * (hardCase() ? -8 : -15), heldSide * (-4 + 8 * away));
        if (away < 1) kit(f, t.unlock(), t.open(), true, carry == 0, heldSide);

        double armIn = ramp(p, .44, .60);
        ArmRig.Arm receiver = forearm(armIn, t.recover(), .024 * Math.sin(p * 23));
        AnimPoint support = f.point(-heldSide * .94, -.41, .38);
        AnimPoint offWrist = AnimPoint.mix(edgeArm(-heldSide, support, 14).palm(), receiver.palm(), armIn);
        ArmRig.Arm off = ArmRig.aim(AnimPoint.mix(workingElbow(-heldSide), receiver.elbow(), armIn),
                offWrist, -heldSide, 14 + (receiverRoll() - 14) * armIn);
        ArmRig.draw(this, off);

        AnimFrame slot = dressingSlot(f, heldSide);
        double stockLift = Math.sin(Math.PI * carry);
        double receive = t.place(), press = t.press();
        AnimFrame padAnchor = off.frame().translate(0, 2.13, surface() + .082);
        AnimPoint padOrigin = AnimPoint.mix(slot.origin(), mirror(.63, -2.94, -6.03), carry)
                .add(new AnimPoint(0, .48 * stockLift, .27 * stockLift));
        padOrigin = AnimPoint.mix(padOrigin, padAnchor.origin(), receive);
        AnimFrame transit = at(padOrigin).rotate(-24 - (hardCase() ? 24 : 9) * (1 - carry), heldSide * 14, heldSide * -12);
        AnimFrame pad = aligned(transit, padAnchor, receive);
        if (carry > 0) gauze(pad, press);

        AnimPoint action = AnimPoint.mix(caseHandle(f), opener(f, t.unlock(), t.open()), ramp(p, .055, .115));
        if (hardCase() || p > .24) action = AnimPoint.mix(action, lid(f, t.open()).point(heldSide * .34, .08, caseDepth() * .5), ramp(p, .24, .28));
        AnimPoint padGrip = pad.point(heldSide * .39 * (1 - press), .11, .13 + .15 * press);
        action = AnimPoint.mix(action, padGrip, ramp(p, .296, .39));
        // Release the dressing after the single hold; it stays on that same arm frame.
        action = AnimPoint.mix(action, parked(heldSide), t.recover());
        ArmRig.draw(this, edgeArm(heldSide, action, -16 + 21 * t.unlock() - 13 * press));
        canvas.medicalKitPose(t.stage().ordinal(), t.open(), carry, receive, press, pad.origin(), padAnchor.origin());
    }

    private void wrap(double p) {
        double prep = ramp(p, .06, .23), wrap = ramp(p, .22, .77);
        double recover = ramp(p, .86, 1), seal = ramp(p, .75, .85);
        ArmRig.Arm arm = showForearm(prep, recover, 0);
        AnimFrame a = arm.frame();
        double turns = spec.is("simple_bandage") ? 1.30 : 1.82;
        double end = wrap * turns * 2 * Math.PI;
        double width = spec.is("simple_bandage") ? .50 : .59;
        int cloth = spec.is("simple_bandage") ? 0xECE8DD : 0xCCA06D;
        int sections = (int) Math.ceil(end / (Math.PI / 10));
        for (int i = 0; i < sections; i++) {
            double start = i * Math.PI / 10, stop = Math.min(end, (i + 1) * Math.PI / 10);
            AnimPoint v = wrapPoint(a, start), w = wrapPoint(a, stop);
            ribbon(v, w, a.j(), width, i % 4 == 0 ? shade(cloth, .92) : cloth);
        }
        AnimPoint edge = wrapPoint(a, end);
        AnimPoint mid = a.point(0, 1.43 + end * .072, 0);
        AnimPoint outward = edge.subtract(mid).normalized();
        AnimPoint rollOrigin = AnimPoint.mix(mirror(1.50, -3.0 - 4.3 * (1 - ramp(p, 0, .13)), -6.15),
                edge.add(outward.scale(.60)).add(a.j().scale(.21)), prep);
        rollOrigin = AnimPoint.mix(rollOrigin, parked(heldSide), recover);
        AnimFrame f = at(rollOrigin).rotate(0, 16 * heldSide, heldSide * (9 + 14 * Math.sin(end)))
                .rotate(-Math.toDegrees(end), 0, 0);
        roll(f, wrap);
        if (prep > .10 && seal < .98) {
            AnimPoint from = rollOrigin.subtract(outward.scale(.20));
            AnimPoint bridge = AnimPoint.mix(edge, from, .57).add(outward.scale(.06));
            ribbon(edge, bridge, a.j(), width * (1 - .16 * seal), cloth);
            ribbon(bridge, from, a.j(), width * (1 - .16 * seal), shade(cloth, .91));
        }
        if (seal > 0) box(a, 0, 1.62, surface() + .115, width * .72, .17, .044, shade(cloth, .84));
        AnimPoint grip = AnimPoint.mix(f.point(heldSide * .34, -.17, .12), edge, seal * (1 - recover));
        ArmRig.draw(this, edgeArm(heldSide, grip, -14 + 17 * Math.sin(end) * (1 - seal)));
    }

    private AnimPoint wrapPoint(AnimFrame a, double rad) {
        double x = heldSide * Math.sin(rad + .63), z = Math.cos(rad + .63);
        double r = 1 / Math.max(Math.abs(x) / (ArmRig.palmWidth(hand) + .13), Math.abs(z) / (surface() + .025));
        return a.point(x * r, 1.43 + rad * .072, z * r);
    }

    private void applyPatch(double p) {
        double peel = ramp(p, .12, .37), place = ramp(p, .36, .62), out = ramp(p, .87, 1);
        double press = UseTimeline.envelope(p, .59, .68, .77, .87);
        ArmRig.Arm receiver = forearm(ramp(p, .29, .57), out, 0);
        AnimFrame start = at(mirror(.85, -2.77 - 4.5 * (1 - ramp(p, 0, .14)), -6.23)).rotate(28, -heldSide * 13, -heldSide * 14);
        AnimFrame applied = receiver.frame().translate(0, 2.15, surface() + .052).rotate(0, 0, heldSide * 73);
        AnimFrame f = aligned(start, applied, place);
        patch(f);
        AnimPoint paperGrip = f.point(-heldSide * .93, -.08 - .49 * peel, -.17 + .53 * peel);
        double off = ramp(p, .28, .51);
        if (off < .99) backing(f.translate(-heldSide * .28 * peel, -.29 * peel, .13 * peel), heldSide, peel);
        ArmRig.draw(this, ArmRig.aim(AnimPoint.mix(workingElbow(-heldSide), receiver.elbow(), off),
                AnimPoint.mix(edgeArm(-heldSide, paperGrip, 16).palm(), receiver.palm(), off), -heldSide, 16));
        AnimPoint pressPoint = f.point(heldSide * (.63 - .60 * press), .02, .10 + .11 * (1 - press));
        ArmRig.draw(this, edgeArm(heldSide, AnimPoint.mix(pressPoint, parked(heldSide), out), -18 + 15 * press));
    }

    private void fitSplint(double p) {
        double lift = ramp(p, 0, .18), locate = ramp(p, .18, .43), out = ramp(p, .88, 1);
        double near = ramp(p, .44, .60), far = ramp(p, .64, .79);
        ArmRig.Arm arm = showForearm(lift, out, 0);
        AnimFrame start = at(mirror(1.25, -2.73 - 4.3 * (1 - lift), -6.24)).rotate(20, heldSide * -19, heldSide * -26);
        AnimFrame attached = arm.frame().translate(0, 2.39, surface() + .085);
        AnimFrame f = aligned(start, attached, locate);
        splint(f, (near + far) * .5, 2 * ArmRig.palmWidth(hand));
        AnimPoint pull = f.point(heldSide * (.52 + .26 * (near - far)), -.64 + 1.28 * ramp(p, .58, .67), .36);
        ArmRig.draw(this, edgeArm(heldSide, AnimPoint.mix(pull, parked(heldSide), out), -18 + 17 * (near - far)));
    }

    private void inject(double p) {
        double lift = ramp(p, 0, .14), uncapped = ramp(p, .12, .37), aim = ramp(p, .35, .58);
        double pressed = ramp(p, .57, .81), withdraw = ramp(p, .80, .94), out = ramp(p, .88, 1);
        double off = ramp(p, .30, .53);
        ArmRig.Arm receiver = forearm(off, out, 0);
        AnimFrame axes = AnimFrame.IDENTITY.rotate(60 + 19 * aim, -heldSide * 13, -heldSide * (27 + 17 * aim));
        AnimPoint surfacePoint = receiver.frame().point(.05 * heldSide, 2.20, surface() + .014);
        AnimPoint tip = AnimPoint.mix(mirror(.70, -3.71 - 4.1 * (1 - lift), -6.13), surfacePoint, aim * (1 - withdraw));
        tip = AnimPoint.mix(tip, parked(heldSide), out);
        AnimFrame tool = at(tip.subtract(axes.j().scale(NEEDLE_TIP)), axes);
        syringe(tool, 1 - pressed);
        AnimFrame cap = tool.translate(-heldSide * .30 * uncapped, -.68 * uncapped, .21 * uncapped);
        AnimPoint capGrip = cap.point(-heldSide * .05, -1.17, .13);
        double stow = ramp(p, .28, .46);
        if (stow < .99) syringeCap(at(AnimPoint.mix(cap.origin(), parked(-heldSide), stow), cap));
        AnimPoint opposite = AnimPoint.mix(parked(-heldSide), capGrip, ramp(p, .04, .15));
        opposite = AnimPoint.mix(opposite, receiver.palm(), off);
        ArmRig.Arm handoff = ArmRig.aim(AnimPoint.mix(workingElbow(-heldSide), receiver.elbow(), off),
                opposite, -heldSide, 10 + (receiverRoll() - 10) * off);
        ArmRig.draw(this, handoff);
        ArmRig.draw(this, edgeArm(heldSide, tool.point(heldSide * .29, .60 + .25 * (1 - pressed), .10), -16 + 13 * pressed));
    }

    private void transfuse(double p) {
        double lift = ramp(p, 0, .17), join = ramp(p, .20, .43), out = ramp(p, .88, 1);
        double remaining = 1 - ramp(p, .43, .83);
        ArmRig.Arm arm = showForearm(ramp(p, .15, .41), out, 0);
        AnimFrame f = at(mirror(1.47, -2.28 - 4.6 * (1 - lift + out), -7.20)).rotate(3, -heldSide * 16, heldSide * (6 + 4 * Math.sin(p * 9)));
        bag(f, remaining);
        AnimPoint port = bagPort(f, heldSide), contact = arm.frame().point(0, 1.91, surface() + .045);
        AnimPoint end = AnimPoint.mix(f.point(heldSide * -.40, -1.42, .29), contact, join * (1 - ramp(p, .83, .95)));
        AnimPoint a = AnimPoint.mix(port, end, .30).add(new AnimPoint(0, -.43, 0));
        AnimPoint b = AnimPoint.mix(port, end, .72).add(new AnimPoint(0, -.29, .11));
        link(port, a, .058, 0xA66467);
        link(a, b, .058, 0xA66467);
        link(b, end, .058, 0x995B5E);
        AnimPoint clamp = AnimPoint.mix(a, b, .48);
        box(at(clamp).rotate(0, 0, -heldSide * 20), 0, 0, 0, .19, .13, .14, IVORY);
        oval(at(end), 0, 0, 0, .24, .08, .11, STEEL);
        ArmRig.draw(this, edgeArm(heldSide, f.point(heldSide * .37, .88, .04), -23 + join * 12));
    }

    private void applyFern(double p) {
        double raise = ramp(p, 0, .17), place = ramp(p, .26, .53), out = ramp(p, .86, 1);
        double pass = ramp(p, .53, .78);
        ArmRig.Arm arm = showForearm(raise, out, .016 * Math.sin(p * 13));
        AnimFrame approach = at(mirror(1.29, -2.89 - (1 - raise) * 4.3, -6.14)).rotate(22, heldSide * -15, heldSide * -33);
        AnimFrame skin = arm.frame().translate(.38 * (1 - 2 * pass), 2.03, surface() + .12).rotate(0, 0, heldSide * -67);
        AnimFrame f = aligned(approach, skin, place);
        fern(f, pass);
        ArmRig.draw(this, edgeArm(heldSide, AnimPoint.mix(f.point(.10 * heldSide, -.32, .13), parked(heldSide), out), -11 - 15 * pass));
    }

    private ArmRig.Arm showForearm(double lift, double lower, double shift) {
        ArmRig.Arm arm = forearm(lift, lower, shift);
        ArmRig.draw(this, arm);
        return arm;
    }

    private ArmRig.Arm forearm(double lift, double lower, double shift) {
        double expose = lift * (1 - lower);
        AnimPoint wrist = AnimPoint.mix(parked(-heldSide), mirror(.99, -2.80 + shift, -5.97), expose);
        AnimPoint elbow = AnimPoint.mix(workingElbow(-heldSide), mirror(-4.55, -4.36, -6.83), expose);
        return ArmRig.aim(elbow, wrist, -heldSide, receiverRoll());
    }

    private double receiverRoll() { return 12; }
    private double surface() { return hand.scale() * 2.25; } // Includes the optional sleeve layer.
    private AnimPoint mirror(double x, double y, double z) { return new AnimPoint(heldSide * x, y, z); }
    private static AnimPoint parked(int side) { return new AnimPoint(side * 3.64, -8.97, -5.74); }
    private static AnimPoint workingElbow(int side) { return new AnimPoint(side * 4.40, -7.67, -5.30); }
    private ArmRig.Arm edgeArm(int side, AnimPoint contact, double roll) {
        AnimPoint elbow = workingElbow(side);
        AnimPoint wrist = contact;
        for (int i = 0; i < 3; i++) {
            AnimFrame f = ArmRig.aim(elbow, wrist, side, roll).frame();
            wrist = contact.add(f.i().scale(side * ArmRig.palmWidth(hand) * .79)).add(f.j().scale(.15));
        }
        return ArmRig.aim(elbow, wrist, side, roll);
    }

    private void ribbon(AnimPoint a, AnimPoint b, AnimPoint axis, double width, int color) {
        AnimPoint delta = b.subtract(a);
        double len = Math.sqrt(delta.dot(delta));
        if (len < .001) return;
        AnimPoint k = delta.scale(1 / len), j = k.cross(axis).normalized();
        if (j.dot(j) < .5) return;
        box(new AnimFrame(AnimPoint.mix(a, b, .5), j.cross(k), j, k), 0, 0, 0, width, .038, len + .016, color);
    }

    private static AnimFrame at(AnimPoint origin) { return new AnimFrame(origin, X, Y, Z); }
    private static AnimFrame at(AnimPoint origin, AnimFrame axes) { return new AnimFrame(origin, axes.i(), axes.j(), axes.k()); }
    private static AnimFrame aligned(AnimFrame from, AnimFrame to, double t) {
        AnimPoint j = AnimPoint.mix(from.j(), to.j(), t).normalized();
        AnimPoint x = AnimPoint.mix(from.i(), to.i(), t);
        AnimPoint i = x.subtract(j.scale(x.dot(j))).normalized();
        return new AnimFrame(AnimPoint.mix(from.origin(), to.origin(), t), i, j, i.cross(j));
    }
}
