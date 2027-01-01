package net.exmo.sixty_seconds.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** 船壳、甲板及护舷使用同一个闭合截面，船艏连续收窄并封口。 */
final class RescueBoatHull {
    private record Face(int material, Vector3f[] points, Vector3f normal) {}
    private final List<Face> shell = new ArrayList<>();
    private final List<Face> decals = new ArrayList<>();

    RescueBoatHull() {
        var stations = new ArrayList<float[]>();
        for (int i = 0; i <= 17; i++) {
            float t = i / 17.0F;
            stations.add(new float[]{-25 + i, .24F + 8.26F * (float)Math.sin(t * Math.PI / 2),
                    2.1F * (1 - t) * (1 - t)});
        }
        stations.add(new float[]{8, 8.5F, 0});
        stations.add(new float[]{18, 8.2F, .1F});
        stations.add(new float[]{23, 7.8F, .3F});
        Vector3f[] previous = null;
        int[] materials = {2, 10, 10, 3, 8, 8, 8, 9, 8, 8, 8, 3, 10, 10};
        for (float[] station : stations) {
            float z = station[0], w = station[1], bottom = station[2];
            float inner = Math.max(.08F, w - .48F);
            // 截面依次经过龙骨、折角、橡胶护舷、橙色舷缘、甲板，再沿另一舷返回。
            Vector3f[] ring = {
                    p(-w*.65F,bottom,z), p(w*.65F,bottom,z), p(w,2.2F,z),
                    p(w+.2F,3.3F,z), p(w+.2F,3.9F,z), p(w+.08F,5.2F,z),
                    p(inner,5.2F,z), p(inner,4.5F,z), p(-inner,4.5F,z),
                    p(-inner,5.2F,z), p(-w-.08F,5.2F,z), p(-w-.2F,3.9F,z),
                    p(-w-.2F,3.3F,z), p(-w,2.2F,z)};
            if (previous == null) cap(ring, true);
            else for (int i = 0; i < ring.length; i++) {
                int next = (i + 1) % ring.length;
                add(shell, materials[i], previous[next], previous[i], ring[i], ring[next]);
            }
            previous = ring;
        }
        cap(previous, false);
        for (int s : new int[]{-1, 1}) {
            Vector3f a=p(s*7.12F,6.1F,1), b=p(s*7.12F,6.1F,7);
            Vector3f c=p(s*7.12F,7.7F,7), d=p(s*7.12F,7.7F,1);
            if (s > 0) add(decals,15,a,b,c,d); else add(decals,15,b,a,d,c);
        }
    }

    private static Vector3f p(float x, float y, float z) { return new Vector3f(x,24-y,z); }
    private static float cross(Vector3f a, Vector3f b, Vector3f c) {
        return (b.x-a.x)*(c.y-a.y)-(b.y-a.y)*(c.x-a.x);
    }

    /** 凹形舷缘截面使用耳切三角化封口，保留低于舷缘的甲板，避免补面穿过甲板。 */
    private void cap(Vector3f[] ring, boolean front) {
        var indices = new ArrayList<Integer>();
        for (int i=0; i<ring.length; i++) indices.add(i);
        while (indices.size() > 3) {
            boolean cut = false;
            for (int i=0; i<indices.size(); i++) {
                int a=indices.get((i+indices.size()-1)%indices.size());
                int b=indices.get(i), c=indices.get((i+1)%indices.size());
                if (cross(ring[a],ring[b],ring[c]) >= -0.000001F) continue;
                boolean contains = false;
                for (int k : indices) {
                    if (k==a || k==b || k==c) continue;
                    if (cross(ring[a],ring[b],ring[k]) <= .000001F
                            && cross(ring[b],ring[c],ring[k]) <= .000001F
                            && cross(ring[c],ring[a],ring[k]) <= .000001F) {
                        contains = true;
                        break;
                    }
                }
                if (contains) continue;
                capTriangle(ring[a],ring[b],ring[c],front);
                indices.remove(i);
                cut = true;
                break;
            }
            if (!cut) throw new IllegalStateException("Cannot close rescue boat section");
        }
        capTriangle(ring[indices.get(0)],ring[indices.get(1)],ring[indices.get(2)],front);
    }

    private void capTriangle(Vector3f a, Vector3f b, Vector3f c, boolean front) {
        int material = (a.y+b.y+c.y)/3 < 20.1F ? 8 : 10;
        if (front) add(shell,material,a,b,c,c); else add(shell,material,c,b,a,a);
    }

    private static void add(List<Face> target, int material, Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
        Vector3f normal=new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a));
        if (normal.lengthSquared() < 1.0E-12F) throw new IllegalArgumentException("Degenerate boat face");
        target.add(new Face(material,new Vector3f[]{a,b,c,d},normal.normalize()));
    }

    /** 外壳必须连通且闭合；贴花是有意保留的开放平面，不参与检查。 */
    void validateClosedShell() {
        record Point(float x,float y,float z) {
            Point(Vector3f p) { this(p.x,p.y,p.z); }
        }
        record Edge(Point a,Point b) {}
        var edges = new HashMap<Edge,Integer>();
        var adjacent = new HashMap<Point,java.util.Set<Point>>();
        for (Face face : shell) for (int i=0; i<4; i++) {
            Point a=new Point(face.points[i]), b=new Point(face.points[(i+1)%4]);
            if (!a.equals(b)) {
                edges.merge(new Edge(a,b),1,Integer::sum);
                adjacent.computeIfAbsent(a,k->new java.util.HashSet<>()).add(b);
            }
        }
        for (var entry : edges.entrySet()) {
            Edge edge=entry.getKey();
            if (entry.getValue()!=1 || edges.getOrDefault(new Edge(edge.b,edge.a),0)!=1)
                throw new AssertionError("Open or non-manifold boat edge: "+edge);
        }
        var reached = new java.util.HashSet<Point>();
        var queue = new java.util.ArrayDeque<Point>();
        queue.add(adjacent.keySet().iterator().next());
        while (!queue.isEmpty()) {
            Point point=queue.remove();
            if (reached.add(point)) queue.addAll(adjacent.get(point));
        }
        if (reached.size()!=adjacent.size()) throw new AssertionError("Disconnected rescue boat shell");
    }

    void render(PoseStack stack, VertexConsumer out, int light, int overlay, int color) {
        for (Face face : shell) renderFace(stack,out,light,overlay,color,face);
        for (Face face : decals) renderFace(stack,out,light,overlay,color,face);
    }

    private static void renderFace(PoseStack stack, VertexConsumer out, int light,int overlay,int color,Face face) {
        var pose=stack.last();
        Vector3f[] q=face.points;
        float u=face.material%4*128+8, v=face.material/4*128+8;
        float width=Math.max(1,q[0].distance(q[1])), height=Math.max(1,q[0].distance(q[3]));
        if (face.material==15) { u-=1;v-=1;width=64;height=22; }
        for (int i=0;i<4;i++) {
            out.addVertex(pose.pose(),q[i].x/16,q[i].y/16,q[i].z/16).setColor(color)
                    .setUv((u+(i==1||i==2?width:0))/512,(v+(i>=2?height:0))/512)
                    .setUv1(overlay&65535,overlay>>>16).setUv2(light&65535,light>>>16)
                    .setNormal(pose,face.normal.x,face.normal.y,face.normal.z);
        }
    }
}
