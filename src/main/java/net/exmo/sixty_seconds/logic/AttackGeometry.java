package net.exmo.sixty_seconds.logic;

/** Shared hit geometry for the ground wave and the four titan line attacks. */
public final class AttackGeometry {
    private AttackGeometry() {}
    public static boolean inLine(double x, double y, double z, double dirX, double dirZ,
                                 double length, double halfWidth, double halfHeight) {
        double norm = dirX * dirX + dirZ * dirZ;
        if (!Double.isFinite(norm) || norm < .99 || norm > 1.01) return false;
        double along = x * dirX + z * dirZ;
        double across = x * dirZ - z * dirX;
        return along >= 0 && along <= length && Math.abs(across) <= halfWidth && Math.abs(y) <= halfHeight;
    }
}
