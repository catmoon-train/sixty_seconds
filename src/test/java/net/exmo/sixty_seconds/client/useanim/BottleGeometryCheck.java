package net.exmo.sixty_seconds.client.useanim;

import java.util.ArrayList;
import java.util.List;

/** Exercises the real culled bottle mesh without bootstrapping Minecraft registries. */
public final class BottleGeometryCheck {
    private static final double EPSILON = 1e-7;

    private record Quad(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d) {
        AnimPoint normal() { return b.subtract(a).cross(d.subtract(a)); }

        double distanceAlongViewRay() {
            var normal = normal();
            if (normal.z() <= EPSILON) return Double.POSITIVE_INFINITY;
            double distance = -normal.dot(a) / normal.z();
            if (distance <= 0) return Double.POSITIVE_INFINITY;
            var intersection = new AnimPoint(0, 0, -distance);
            var corners = List.of(a, b, c, d);
            for (int i = 0; i < corners.size(); i++) {
                var first = corners.get(i);
                var next = corners.get((i + 1) % corners.size());
                if (next.subtract(first).cross(intersection.subtract(first)).dot(normal) < -EPSILON) {
                    return Double.POSITIVE_INFINITY;
                }
            }
            return distance;
        }
    }

    private static final class Capture implements UseAnimCanvas {
        final List<Quad> faces = new ArrayList<>();
        AnimFrame vessel;

        public void face(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d, int color) {
            faces.add(new Quad(a, b, c, d));
        }

        public void texturedFace(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d,
                                 int color, float u, float v, float w, float h) {}

        public void vesselPose(AnimFrame frame) { vessel = frame; }
    }

    public static void main(String[] args) {
        var hand = HandMesh.skin(false, false, false);
        int count = 0;
        for (var spec : ConsumableCatalog.all()) {
            boolean small = spec.kind() == ConsumableSpec.Kind.TONIC;
            if (!small && spec.kind() != ConsumableSpec.Kind.BOTTLE && spec.kind() != ConsumableSpec.Kind.THERMOS) continue;
            double floor = (small ? 1.02 : 1.47) - .16;
            double bottom = small ? -.70 : -1.15;
            double duration = spec.previewTicks() / 20.0;
            for (double pitch : new double[]{90, -90}) {
                for (double x : new double[]{-.10, 0, .10}) for (double z : new double[]{-.10, 0, .10}) {
                    var frame = AnimFrame.IDENTITY.translate(0, 0, -8).rotate(pitch, 0, 0).translate(-x, 0, -z);
                    var capture = new Capture();
                    new ConsumableAnimation(spec, capture, hand, duration).drawModel(frame, .5, 1);
                    double hit = capture.faces.stream().mapToDouble(Quad::distanceAlongViewRay).min().orElseThrow();
                    double expected = -frame.point(x, pitch > 0 ? floor : bottom, z).z();
                    require(Math.abs(hit - expected) < EPSILON, spec.itemId() + " pitch=" + pitch
                            + " ray=" + x + "," + z + " expected=" + expected + " hit=" + hit);
                }
            }
            var timeline = new UseTimeline(duration, 0);
            for (int side : new int[]{1, -1}) {
                var capture = new Capture();
                var animation = new ConsumableAnimation(spec, capture, hand, duration);
                animation.heldSide = side;
                animation.render(timeline.prepareEnd() + timeline.workLength() / timeline.cycles() * .5);
                var frame = capture.vessel;
                require(frame != null, spec.itemId() + " missing vessel pose");
                long floorFaces = capture.faces.stream().filter(face -> face.normal().dot(frame.j()) > EPSILON
                        && List.of(face.a(), face.b(), face.c(), face.d()).stream()
                        .allMatch(point -> Math.abs(point.subtract(frame.origin()).dot(frame.j()) - floor) < EPSILON)).count();
                require(floorFaces == 4, spec.itemId() + " side=" + side + " missing inner floor in sip pose");
            }
            count++;
        }
        require(count > 0, "no bottled items checked");
        System.out.println("BottleGeometryCheck passed: " + count + " items, mouth and underside rays, both sip poses");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
