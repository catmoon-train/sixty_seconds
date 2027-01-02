package net.exmo.sixty_seconds.client.useanim;

/** Absolute game seconds: extra time adds work cycles instead of slowing a fixed clip. */
public record UseTimeline(double total, double seconds) {
    public UseTimeline {
        total = Math.max(.05, total);
        seconds = Math.clamp(seconds, 0, total);
    }
    public double prepareEnd() { return Math.min(.65, total * .23); }
    public double workEnd() { return total - Math.min(.35, total * .18); }
    public double workLength() { return workEnd() - prepareEnd(); }
    public int cycles() { return Math.max(1, (int) Math.ceil(workLength() / .85)); }
    public double work() { return Math.clamp((seconds - prepareEnd()) / workLength(), 0, 1); }
    public double cycle() { return Math.min(cycles() - .000001, work() * cycles()) % 1; }
    public int completed() { return Math.min(cycles(), (int) (work() * cycles())); }
    public double pulse() {
        if (seconds <= prepareEnd() || seconds >= workEnd()) return 0;
        double t = cycle();
        return ActionRenderer.smooth(t / .43) - ActionRenderer.smooth((t - .62) / .38);
    }
    public double opening() { return ActionRenderer.ramp(seconds, prepareEnd() * .25, prepareEnd()); }
    public double lowering() {
        return 1 - ActionRenderer.ramp(seconds, 0, Math.min(.27, total * .12))
                + ActionRenderer.ramp(seconds, workEnd(), total);
    }
}
