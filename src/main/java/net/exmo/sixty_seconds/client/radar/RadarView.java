package net.exmo.sixty_seconds.client.radar;

/** Pure, cursor-anchored navigation. Coordinates remain independent of GUI size. */
public final class RadarView {
    public double x,z,range=1024;
    public double screenX(double worldX,double cx,double radius) {return cx+(worldX-x)*radius/range;}
    public double screenZ(double worldZ,double cy,double radius) {return cy+(worldZ-z)*radius/range;}
    public double worldX(double sx,double cx,double radius) {return x+(sx-cx)*range/radius;}
    public double worldZ(double sy,double cy,double radius) {return z+(sy-cy)*range/radius;}
    public void zoom(double scroll,double sx,double sy,double cx,double cy,double radius,double maximum) {
        double wx=worldX(sx,cx,radius),wz=worldZ(sy,cy,radius);
        range=Math.clamp(range*Math.pow(.82,Math.clamp(scroll,-8,8)),32,Math.max(32,maximum));
        x=wx-(sx-cx)*range/radius;z=wz-(sy-cy)*range/radius;
    }
    public static double bearing(double dx,double dz) {return (Math.toDegrees(Math.atan2(dx,-dz))+360)%360;}
    public static double sweep(double seconds) {return (seconds%6)*Math.PI/3;}
    public static double echo(double angle,double sweep) {
        double age=(sweep-angle)%(Math.PI*2);if(age<0) age+=Math.PI*2;
        return .28+.72*Math.exp(-age*1.5);
    }
    public static boolean inside(double sx,double sy,double cx,double cy,double radius) {
        double dx=sx-cx,dy=sy-cy;return dx*dx+dy*dy<=radius*radius;
    }
}

