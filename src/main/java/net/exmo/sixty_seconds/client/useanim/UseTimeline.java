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
    public double cycle() { return work() == 1 ? 1 : work() * cycles() % 1; }
    public int completed() { return Math.min(cycles(), (int) (work() * cycles())); }
    /** Independent ease-in, contact/hold and recovery windows inside each action. */
    public double window(double start, double contact, double release, double finish) {
        return envelope(cycle(), start, contact, release, finish);
    }
    public static double envelope(double phase, double start, double contact, double release, double finish) {
        return ActionRenderer.ramp(phase, start, contact) * (1 - ActionRenderer.ramp(phase, release, finish));
    }
    public double pulse() { return window(0, .43, .62, 1); }
    public double preparation() { return Math.min(1, seconds / prepareEnd()); }
    public double recovery() { return ActionRenderer.ramp(seconds, workEnd(), total); }
    /** Fraction consumed at the contact phase rather than at the end of the reset. */
    public double consumed(double contact, double release) {
        return (completed() + (work() < 1 ? ActionRenderer.ramp(cycle(), contact, release) : 0)) / cycles();
    }
    public double opening() { return ActionRenderer.ramp(seconds, prepareEnd() * .25, prepareEnd()); }
    public double lowering() {
        return 1 - ActionRenderer.ramp(seconds, 0, Math.min(.27, total * .12))
                + ActionRenderer.ramp(seconds, workEnd(), total);
    }
}
