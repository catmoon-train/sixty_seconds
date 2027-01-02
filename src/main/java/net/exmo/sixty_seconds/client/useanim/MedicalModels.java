package net.exmo.sixty_seconds.client.useanim;

/** Original first-person medical models, with local anchors shared by their moving parts. */
abstract class MedicalModels extends ConsumableGeometry {
    static final int IVORY = 0xECE8D9, STEEL = 0xB6C2CC, DARK = 0x36333A;
    static final double NEEDLE_TIP = -1.44;
    final ConsumableSpec spec;

    MedicalModels(ConsumableSpec spec, UseAnimCanvas canvas, HandMesh hand) {
        super(canvas, hand);
        this.spec = spec;
    }
    private void print(AnimFrame f, double w, double h) {
        ConsumableArtwork.of(spec).stamp(canvas, f, w, h, 0xF5F5F5);
    }

    final boolean hardCase() { return spec.is("medical_box"); }
    final double caseDepth() { return hardCase() ? 1.66 : 1.47; }
    final AnimFrame lid(AnimFrame f, double open) {
        double pivot = caseDepth() * .5 - .045;
        return f.translate(0, .35, -pivot).rotate((hardCase() ? -106 : -118) * open, 0, 0).translate(0, 0, pivot);
    }
    final AnimPoint caseHandle(AnimFrame f) { return f.point(0, -.18, caseDepth() * .5 + .21); }
    final AnimPoint opener(AnimFrame f, double unlock, double open) {
        if (hardCase()) return lid(f, open).point(0, .10 - .11 * (1 - unlock), caseDepth() * .5 + .055);
        return f.point(-1.04 + 2.08 * unlock, .30, caseDepth() * .5);
    }
    final AnimFrame swabSlot(AnimFrame f, int side) { return f.translate(-side * .67, .06, -.06).rotate(90, 0, 0); }
    final AnimFrame dressingSlot(AnimFrame f, int side) { return f.translate(side * .55, .045, 0).rotate(-90, 0, 0); }

    final void kit(AnimFrame f, double unlock, double open, boolean hasSwab, boolean hasDressing, int side) {
        boolean hard = hardCase();
        double w = hard ? 3.06 : 2.68, d = caseDepth(), rim = hard ? .13 : .19;
        int shell = hard ? 0xC3C6C7 : 0x87524E;
        int trim = hard ? 0x654646 : 0x533A3D;
        double footprint = hard ? .96 : .88;
        tapered(f, -.59, -.37, w * footprint, d * footprint, w, d, trim);
        oval(f, 0, -.36, 0, w, .20, d, shell);
        // Indented rim over a hollow tray. The case and lid share their hinge line.
        band(f, -.27, .33, w, d, w, d, shell);
        band(f, .33, .35, w, d, w - rim * 2, d - rim * 2, shade(trim, 1.16));
        band(f, .35, -.26, w - rim * 2, d - rim * 2, w - rim * 2, d - rim * 2, shade(trim, .8));
        box(f, 0, -.24, 0, .08, .14, d * .82, trim);
        box(f, -side * .68, -.165, 0, .58, .048, d * .76, shade(trim, 1.28));
        box(f, side * .56, -.168, 0, .88, .04, d * .76, shade(trim, 1.28));
        for (int i = -1; i <= 1; i++) box(f, side * .55 + i * .27, -.137, 0, .035, .028, d * .63, shade(trim, .77));
        if (hasSwab) swab(swabSlot(f, side), 0);
        if (hasDressing) gauze(dressingSlot(f, side), 0);

        AnimFrame cover = lid(f, open);
        tapered(cover, .00, .24, w, d, w * footprint, d * footprint, shell);
        oval(cover, 0, .253, 0, w * .60, .033, d * .62, hard ? 0xDBDDDF : 0xBA7772);
        print(cover.translate(0, .272, 0).rotate(-90, 0, 0), w * .60, d * .66);
        oval(cover, 0, -.018, 0, w * .81, .033, d * .73, shade(shell, .72));
        if (hard) {
            for (int s : new int[]{-1, 1}) {
                box(f, s * .89, .22, -d * .5, .42, .24, .12, trim);
                oval(f.rotate(0, 0, 90), .23, -s * .89, -d * .5 - .04, .13, .45, .13, STEEL);
                box(cover, s * .84, .12, 0, .10, .12, d * .86, shade(shell, .8));
                box(f, s * .40, -.18, d * .50 + .11, .13, .18, .24, trim);
            }
            box(f, 0, -.18, d * .5 + .235, .91, .16, .15, DARK);
            box(f, 0, .12, d * .5 + .015, .35, .29, .10, trim);
            box(cover.translate(0, .11, d * .5).rotate(62 * unlock, 0, 0),
                    0, -.105, .035, .24, .31, .092, STEEL);
        } else {
            for (int tooth = -6; tooth <= 6; tooth++) {
                box(f, tooth * .161, .31, d * .504, .087, .035, .045, shade(trim, 1.35));
                box(cover, tooth * .161, .024, d * .506, .080, .027, .030, trim);
                box(f, tooth * .163, -.35, d * .506, .074, .022, .018, shade(shell, 1.32));
            }
            box(f, 0, -.18, d * .5 + .165, .86, .064, .14, trim);
            AnimFrame zipper = f.translate(-1.04 + 2.08 * unlock, .30, d * .52);
            box(zipper, 0, 0, 0, .18, .072, .17, STEEL);
            boxFrame(zipper.translate(.105, -.04, .077), .218, .118, .032, .046, trim);
        }
        cross(f.translate(0, -.085, d * .508), .35, hard ? 0xAC443E : IVORY);
    }

    final void swab(AnimFrame f, double used) {
        oval(f, 0, -.14, 0, .055, .65, .056, shade(IVORY, .85));
        tapered(f, .15, .41, .12, .10, .18, .14, used > .80 ? 0xC6C0AC : IVORY);
        for (int i = 0; i < 3; i++) box(f, .02, .22 + i * .057, .065, .088, .018, .013, shade(IVORY, .84));
    }

    // Pad lies in local X/Y with the visible textile on +Z.
    final void gauze(AnimFrame f, double compression) {
        double depth = .17 - .066 * compression;
        AnimFrame q = f.rotate(90, 0, 0);
        tapered(q, -depth * .5, depth * .5, .91, .61, .97, .68, IVORY);
        for (int i = -3; i <= 3; i++) {
            box(f, i * .109, 0, depth * .53, .020, .54, .015, 0xD5D0BC);
            box(f, 0, i * .073, depth * .56, .78, .016, .012, 0xF5F1E5);
        }
        for (int s : new int[]{-1, 1}) box(f, s * .41, 0, depth * .51, .065, .48, .020, 0xBFBAAB);
    }

    final void roll(AnimFrame f, double used) {
        boolean simple = spec.is("simple_bandage");
        int textile = simple ? 0xF1EEE7 : 0xD0A16B, core = simple ? 0x938C83 : 0x876441;
        double w = .99 - .36 * used, len = simple ? .76 : .89;
        AnimFrame q = f.rotate(0, 0, 90);
        band(q, -len / 2, len / 2, w, w, w, w, textile);
        band(q, len / 2, -len / 2, .30, .30, .30, .30, core);
        for (int s : new int[]{-1, 1}) {
            double y = len * .5 * s;
            double inner = .30;
            for (int i = 1; i <= 3; i++) {
                double outer = .30 + (w - .30) * (i / 3.0);
                double step = (i == 3 ? 0 : .021) * s;
                if (s > 0) band(q, y, y + step, outer, outer, inner, inner, shade(textile, .73 + i * .09));
                else band(q, y + step, y, inner, inner, outer, outer, shade(textile, .73 + i * .09));
                inner = outer;
            }
        }
        for (int i = -2; i <= 2; i++) box(f, i * len * .166, -.11, w * .50, .039, .124, .022, shade(textile, .83));
        print(f.translate(0, .09, w * .502), len * .72, w * .42);
    }

    final void patch(AnimFrame f) {
        tapered(f.rotate(90, 0, 0), -.042, .042, 1.55, .47, 1.68, .55, 0xD0A574);
        box(f, 0, 0, .058, .62, .41, .052, IVORY);
        for (int side : new int[]{-1, 1}) for (int col = 0; col < 3; col++) for (int row = -1; row <= 1; row++)
            box(f, side * (.39 + .128 * col), row * .11, .045, .033, .027, .015, 0x9E7858);
        print(f.translate(0, .01, .087).rotate(0, 0, -19), .59, .31);
    }

    final void backing(AnimFrame f, int side, double peel) {
        AnimFrame fold = f.translate(-side * .43, 0, -.068).rotate(0, side * 115 * peel, 0);
        box(fold, -side * .20, 0, 0, .63, .49, .031, 0xD6D1C9);
        box(fold, -side * .48, 0, .024, .17, .50, .023, 0xF4EEE5);
        if (peel < .97) box(f, side * .35, 0, -.053, .78, .50, .019, IVORY);
    }

    /** Local Y follows the length of the receiving forearm. */
    final void splint(AnimFrame f, double fasten, double width) {
        for (int s : new int[]{-1, 1}) {
            AnimFrame rail = f.translate(s * width * .38, 0, .01).rotate(0, s * 12, 0);
            oval(rail, 0, 0, 0, .44, 2.18, .17, 0x536070);
            box(rail, 0, 0, .088, .36, 1.91, .035, 0xACBBC5);
            print(rail.translate(0, 0, .108), .29, 1.70);
            for (int i = -1; i <= 1; i++) box(rail, 0, i * .56, .115, .12, .23, .019, 0x545F73);
        }
        for (int i = -1; i <= 1; i += 2) {
            double x = (1 - fasten) * .28 * i;
            box(f, x, i * .64, .149, width + .33, .23, .078, 0x526A89);
            boxFrame(f.translate(x + .22, i * .64, .20).rotate(90, 0, 0), .27, .287, .045, .06, STEEL);
        }
    }

    final AnimPoint bagPort(AnimFrame f, int side) { return f.point(side * .29, -.99, 0); }
    final void bag(AnimFrame f, double amount) {
        int seam = 0x353238, plastic = 0x8D8D8A;
        tapered(f, -.86, -.65, .89, .31, 1.26, .38, seam);
        tapered(f, -.65, .78, 1.26, .38, 1.36, .38, seam);
        box(f, 0, -.035, .189, .98, 1.30, .022, plastic);
        if (amount > .008) {
            double h = amount * 1.22;
            box(f, 0, -.64 + h * .5, .207, .89, h, .023, 0xA72F38);
            box(f, 0, -.64 + h, .220, .88, .027, .016, 0xD64850);
        }
        boxFrame(f.translate(0, .923, 0).rotate(90, 0, 0), .69, .36, .105, .16, seam);
        for (int s : new int[]{-1, 1}) oval(f, s * .29, -.887, 0, .16, .206, .15, s == heldSide ? STEEL : 0x863F47);
        box(f, -.13, .38, .231, .53, .39, .037, IVORY);
        print(f.translate(-.13, .38, .251), .48, .34);
        for (int i = 0; i < 5; i++) box(f, .39, -.44 + i * .208, .226, i % 2 == 0 ? .145 : .081, .023, .017, IVORY);
    }

    final void syringe(AnimFrame f, double amount) {
        boolean adrenaline = spec.is("adrenaline");
        double w = adrenaline ? .43 : .48;
        int housing = adrenaline ? 0x666981 : 0x585B61;
        oval(f, 0, .0, 0, w, 1.36, w * .88, housing);
        oval(f, 0, -.69, 0, w * .91, .16, w * .89, STEEL);
        box(f, 0, .015, w * .447, w * .65, 1.09, .038, shade(spec.body(), .84));
        if (amount > .01) box(f, -.012, -.46 + .46 * amount, w * .50, w * .40, .90 * amount, .026, spec.food());
        for (int i = 0; i < 6; i++) box(f, .083, -.43 + i * .167, w * .528,
                i % 2 == 0 ? .135 : .085, .021, .016, DARK);
        box(f, 0, .69, 0, .79, .10, .27, housing);
        print(f.translate(0, .49, w * .534), w * .58, .22);
        box(f, 0, .74 + .44 * amount, 0, .113, .091 + .91 * amount, .115, STEEL);
        oval(f, 0, .79 + .88 * amount, 0, .47, .12, .37, spec.accent());
        oval(f, 0, -.82, 0, .22, .16, .20, spec.accent());
        tapered(f, NEEDLE_TIP, -.88, .020, .021, .038, .029, STEEL);
    }

    final void syringeCap(AnimFrame f) {
        tapered(f, -1.51, -.86, .15, .14, .22, .20, shade(spec.accent(), .79));
        oval(f, 0, -.91, 0, .25, .085, .22, spec.accent());
    }

    final void fern(AnimFrame f, double spread) {
        for (int sprig = -1; sprig <= 1; sprig++) {
            AnimFrame stem = f.rotate(sprig * 16, sprig * 26, sprig * (19 + 10 * spread));
            link(stem.point(0, -.40, 0), stem.point(0, .90, .14), .055, 0x50724B);
            for (int i = 0; i < 4; i++) for (int s : new int[]{-1, 1}) {
                AnimFrame leaf = stem.translate(s * (.12 - i * .015), -.13 + i * .238, .021 * i).rotate(8, 0, -s * 52);
                tapered(leaf, -.071, .31 - i * .036, .17 - i * .023, .095, .061, .043, i % 2 == 0 ? 0x799D5A : 0x537D49);
                box(leaf, 0, .07, .047, .026, .18, .015, 0xADC38B);
                if (i < 2) print(leaf.translate(0, .08, .049), .08, .17);
            }
        }
        oval(f, 0, -.31, 0, .44, .17, .31, 0xB1A079);
    }

    final void cross(AnimFrame f, double w, int color) {
        box(f, 0, 0, 0, w, w * .30, .037, color);
        box(f, 0, 0, .003, w * .30, w, .037, color);
    }

    final void link(AnimPoint from, AnimPoint to, double width, int color) {
        AnimPoint delta = to.subtract(from);
        double length = Math.sqrt(delta.dot(delta));
        if (length < .0001) return;
        AnimPoint k = delta.scale(1 / length);
        AnimPoint i = (Math.abs(k.y()) > .9 ? X : Y).cross(k).normalized();
        box(new AnimFrame(AnimPoint.mix(from, to, .5), i, k.cross(i), k), 0, 0, 0, width, width, length + .009, color);
    }
}
