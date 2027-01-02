package net.exmo.sixty_seconds.client.useanim;

/** Small watertight, faceted solids independent of the vanilla item meshes. */
abstract class ConsumableGeometry extends ActionRenderer {
    private static final double CUT = .41421356237;
    private static final double[] RING_X = {1, CUT, -CUT, -1, -1, -CUT, CUT, 1};
    private static final double[] RING_Z = {CUT, 1, 1, CUT, -CUT, -1, -1, -CUT};

    protected ConsumableGeometry(UseAnimCanvas canvas, HandMesh hand) {
        super(canvas, hand);
    }

    private AnimPoint[] ring(AnimFrame f, double y, double w, double d) {
        var points = new AnimPoint[8];
        for (int n = 0; n < points.length; n++) points[n] = f.point(RING_X[n] * w * .5, y, RING_Z[n] * d * .5);
        return points;
    }

    private void join(AnimPoint[] bottom, AnimPoint[] top, int color) {
        for (int n = 0; n < bottom.length; n++) {
            int next = (n + 1) & 7;
            face(bottom[n], top[n], top[next], bottom[next], color);
        }
    }

    private void cap(AnimPoint[] ring, AnimPoint centre, boolean top, int color) {
        for (int n = 0; n < ring.length; n += 2) {
            var a = ring[n];
            var b = ring[n + 1];
            var c = ring[(n + 2) & 7];
            if (top) face(c, b, a, centre, color);
            else face(a, b, c, centre, color);
        }
    }

    protected void oval(AnimFrame f, double x, double y, double z, double w, double h, double d, int color) {
        if (w <= 0 || h <= 0 || d <= 0) return;
        tapered(f.translate(x, y, z), -h / 2, h / 2, w, d, w, d, color);
    }

    protected void tapered(AnimFrame f, double low, double high, double w0, double d0, double w1, double d1, int color) {
        var bot = ring(f, low, w0, d0);
        var top = ring(f, high, w1, d1);
        join(bot, top, color);
        cap(bot, f.point(0, low, 0), false, shade(color, .83));
        cap(top, f.point(0, high, 0), true, color);
    }

    protected void band(AnimFrame f, double low, double high, double w0, double d0, double w1, double d1, int color) {
        join(ring(f, low, w0, d0), ring(f, high, w1, d1), color);
    }

    /** An open mouth with inward-facing walls and an opaque floor, not a through-hole. */
    protected void recessedMouth(AnimFrame f, double lipY, double floorY, double outer, double inner,
                                 int lipColor, int insideColor) {
        var opening = ring(f, lipY, inner, inner);
        var floor = ring(f, floorY, inner, inner);
        join(ring(f, lipY - .02, outer, outer), opening, lipColor);
        join(opening, floor, insideColor);
        cap(floor, f.point(0, floorY, 0), true, shade(insideColor, .84));
    }

    /** Closed foot, flared outer profile, rolled rim, inside wall and floor. */
    protected void vessel(AnimFrame f, double w, double h, double d, double taper, int color) {
        double hi = h / 2, lo = -hi;
        var foot = ring(f, lo - .045, w * taper * .92, d * taper * .92);
        var base = ring(f, lo + .12, w * taper, d * taper);
        var shoulder = ring(f, hi - .07, w, d);
        var lip = ring(f, hi + .035, w * 1.035, d * 1.035);
        var inner = ring(f, hi + .035, w - .18, d - .18);
        var floor = ring(f, lo + .13, w * taper - .19, d * taper - .19);
        cap(foot, f.point(0, lo - .045, 0), false, shade(color, .7));
        join(foot, base, shade(color, .86));
        join(base, shoulder, color);
        join(shoulder, lip, shade(color, 1.13));
        join(lip, inner, shade(color, 1.16));
        join(inner, floor, shade(color, .78));
        cap(floor, f.point(0, lo + .13, 0), true, shade(color, .64));
    }

    /** Clip a slightly sloping meniscus to the tapered vessel's inner profile. */
    protected void liquid(AnimFrame f, double level, double low, double high, double w, double d,
                          double taper, double slosh, int color) {
        var surface = new AnimPoint[8];
        for (int n = 0; n < surface.length; n++) {
            double y = Math.clamp(level + slosh * RING_Z[n], low + .012, high - .025);
            double scale = taper + (1 - taper) * (y - low) / (high - low);
            surface[n] = f.point(RING_X[n] * (w * scale - .18) * .5, y, RING_Z[n] * (d * scale - .18) * .5);
        }
        cap(surface, f.point(0, level, 0), true, color);
    }
}
