package net.exmo.sixty_seconds.client.useanim;

import java.nio.file.Files;
import java.nio.file.Path;
import java.io.BufferedWriter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.exmo.sixty_seconds.client.useanim.vanilla.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

/** Runs without a game world; exports the actual renderer faces, never an artist's approximation. */
public final class ConsumableAnimationCheck {
    private static int assertions;
    private record Face(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d, int color) {}
    private static final class Capture implements UseAnimCanvas {
        final List<Face> faces = new ArrayList<>();
        final List<AnimPoint> hands = new ArrayList<>();
        int itemFaces;
        long hash;
        record KitSample(int stage, double opening, double extraction, double placement, double compression,
                         AnimPoint dressing, AnimPoint arm) {}
        final List<KitSample> kitSamples = new ArrayList<>();
        AnimFrame vessel;
        boolean includeHands = true;
        public void medicalKitPose(int stage, double opening, double extraction, double placement,
                                   double compression, AnimPoint dressing, AnimPoint forearmAnchor) {
            kitSamples.add(new KitSample(stage, opening, extraction, placement, compression, dressing, forearmAnchor));
        }
        public void face(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d, int color) {
            for (var p : new AnimPoint[]{a,b,c,d}) {
                require(Double.isFinite(p.x() + p.y() + p.z()), "nonfinite vertex");
                require(Math.abs(p.x()) < 40 && Math.abs(p.y()) < 40 && Math.abs(p.z()) < 40, "unbounded vertex");
                hash = 31 * hash + Double.doubleToLongBits(p.x() + p.y() * .7 + p.z() * .3);
            }
            faces.add(new Face(a,b,c,d,color));
        }
        public void texturedFace(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d, int color, float u, float v, float w, float h) {
            // Neutral sleeve and skin stand-ins in the offline storyboard.
            if (includeHands) face(a,b,c,d,v > .7 ? 0x8D9D98 : 0xC7AA88);
        }
        public void itemTexturedFace(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d,
                                     int color, float u, float v, float w, float h) {
            require(Float.isFinite(u + v + w + h) && u >= 0 && v >= 0 && u + w <= 1.001F && v + h <= 1.001F,
                    "bounded item texture UV");
            itemFaces++;
            face(a, b, c, d, color);
        }
        public void handPosition(int side, AnimPoint palm, AnimPoint elbow) { hands.add(palm); }
        public void vesselPose(AnimFrame frame) { vessel = frame; }
    }

    public static void main(String[] args) throws Exception {
        Path out = Path.of(System.getProperty("consumable.output", "build/consumable-art"));
        Files.createDirectories(out);
        var kinds = EnumSet.noneOf(ConsumableSpec.Kind.class);
        var hand = HandMesh.skin(false, true, true);
        try (var mesh = Files.newBufferedWriter(out.resolve("mesh.tsv"))) {
            for (var spec : ConsumableCatalog.all()) {
                kinds.add(spec.kind());
                for (int ticks : new int[]{16,32,40,100,160,200,400}) {
                    double total = ticks / 20.0;
                    long previous = 0;
                    int changing = 0;
                    for (int frame = 0; frame <= 30; frame++) {
                        var canvas = new Capture();
                        var animation = new ConsumableAnimation(spec, canvas, hand, total);
                        animation.heldSide = frame % 2 == 0 ? 1 : -1;
                        animation.render(total * frame / 30);
                        require(!canvas.faces.isEmpty() && canvas.faces.size() < 3500, "geometry budget " + spec.itemId());
                        require(!canvas.hands.isEmpty(), "missing hands " + spec.itemId());
                        if (canvas.hash != previous) changing++;
                        previous = canvas.hash;
                    }
                    require(changing >= 28, "stuck animation " + spec.itemId());
                }
                for (boolean slim : new boolean[]{false, true}) for (int side : new int[]{-1, 1}) {
                    var canvas = new Capture();
                    var animation = new ConsumableAnimation(spec, canvas, HandMesh.skin(slim, false, false), spec.previewTicks() / 20.0);
                    animation.heldSide = side;
                    animation.render(spec.previewTicks() / 40.0);
                    require(!canvas.hands.isEmpty(), "missing mirrored/slim arm");
                    if (spec.kind().drink()) {
                        var peak = new Capture();
                        double total = spec.previewTicks() / 20.0;
                        var timing = new UseTimeline(total, 0);
                        var drinking = new ConsumableAnimation(spec, peak, HandMesh.skin(slim, false, false), total);
                        drinking.heldSide = side;
                        drinking.render(timing.prepareEnd() + timing.workLength() / timing.cycles() * .5);
                        require(peak.vessel != null && peak.vessel.j().z() > .65,
                                "rim must tip toward player " + spec.itemId() + " side=" + side);
                    }
                }
                var model = new Capture();
                var renderer = new ConsumableAnimation(spec, model, hand, spec.previewTicks() / 20.0);
                renderer.drawModel(new AnimFrame(new AnimPoint(0,0,-8), ActionRenderer.X, ActionRenderer.Y, ActionRenderer.Z)
                        .rotate(22, -28, 0), 1, 1);
                require(model.faces.size() >= 8, "missing solid model " + spec.itemId());
                require(model.itemFaces > 0, "item artwork missing from 3D model " + spec.itemId());
                write(mesh, spec, "model", model);
                var closed = new Capture();
                new ConsumableAnimation(spec, closed, hand, spec.previewTicks()/20.0).drawModel(
                        new AnimFrame(new AnimPoint(0,0,-8), ActionRenderer.X, ActionRenderer.Y, ActionRenderer.Z).rotate(22,-28,0),1,0);
                write(mesh,spec,"closed",closed);
                for (int frame = 0; frame < 8; frame++) {
                    var canvas = new Capture();
                    new ConsumableAnimation(spec, canvas, hand, spec.previewTicks() / 20.0)
                            .render(spec.previewTicks() / 20.0 * (frame + .5) / 8);
                    write(mesh, spec, "frame" + frame, canvas);
                }
            }
        }
        require(kinds.size() == ConsumableSpec.Kind.values().length, "uncovered model family");
        for (double total : new double[]{.8,1.6,2,3,5,8,10,20}) {
            var first = new UseTimeline(total, 0);
            var end = new UseTimeline(total, total);
            require(first.lowering() == 1 && end.lowering() == 1, "timeline boundary");
            require(end.work() == 1 && end.completed() == end.cycles(), "incomplete work");
            if (total >= 3) require(end.cycles() > new UseTimeline(total / 2, 0).cycles(), "long use must add actions");
        }
        verifyMedicalAnimation(hand);
        // Sample the SAME hand within one work interval, independently of mirror tests.
        for (var spec : ConsumableCatalog.all()) {
            double total = spec.previewTicks() / 20.0;
            var timeline = new UseTimeline(total,0);
            var first = new Capture(); var second = new Capture();
            new ConsumableAnimation(spec,first,hand,total).render(timeline.prepareEnd()+timeline.workLength()*.1);
            new ConsumableAnimation(spec,second,hand,total).render(timeline.prepareEnd()+timeline.workLength()*.47);
            require(first.hash != second.hash,"unchanging work " + spec.itemId());
        }
        exportDrinkDirections(out, hand);
        System.out.println("ConsumableAnimationCheck passed: " + ConsumableCatalog.all().size() + " items, "
                + kinds.size() + " model families, " + assertions + " assertions; mesh export: " + out.toAbsolutePath());
    }

    private static void verifyMedicalAnimation(HandMesh hand) {
        var kits = ConsumableCatalog.all().stream().filter(s -> s.kind() == ConsumableSpec.Kind.MEDKIT).toList();
        require(kits.size() == 2, "soft and hard medical kit variants");
        for (var spec : kits) for (double total : new double[]{4, 8, 10}) for (int side : new int[]{-1, 1}) {
            int lastStage = -1, transitions = 0;
            double lastExtract = -1, maximumStep = 0;
            for (int frame = 0; frame <= 60; frame++) {
                var canvas = new Capture();
                var animation = new ConsumableAnimation(spec, canvas, hand, total);
                animation.heldSide = side;
                animation.render(total * frame / 60.0);
                require(!canvas.kitSamples.isEmpty(), "medical kit motion sample " + spec.itemId());
                var pose = canvas.kitSamples.getLast();
                require(pose.stage() >= lastStage && pose.stage() <= MedicalAnimation.KitStage.STOW.ordinal(),
                        "kit stages never replay " + spec.itemId());
                if (pose.stage() != lastStage) transitions++;
                if (lastExtract >= 0) maximumStep = Math.max(maximumStep, Math.abs(pose.extraction() - lastExtract));
                lastExtract = pose.extraction();
                lastStage = pose.stage();
                require(pose.opening() >= -.001 && pose.opening() <= 1.001 && pose.extraction() >= -.001
                                && pose.extraction() <= 1.001 && pose.compression() >= -.001 && pose.compression() <= 1.001,
                        "bounded single-kit phases " + spec.itemId());
                if (pose.placement() > .999) require(distance(pose.dressing(), pose.arm()) < .38,
                        "dressing tracks receiver arm " + spec.itemId());
                require(!canvas.hands.isEmpty(), "kit must animate both working and receiving hand " + spec.itemId());
            }
            require(transitions == 6, "one pass through all six kit stages " + spec.itemId());
            require(maximumStep < .14, "kit extraction phase moves smoothly " + spec.itemId());
            for (int i = 0; i < 12; i++) {
                double p = MedicalAnimation.kitPhase(total, total * i / 11.0);
                require(p >= 0 && p <= 1 && (i == 0 || p >= MedicalAnimation.kitPhase(total, total * (i - 1) / 11.0)),
                        "kit phase monotonic " + spec.itemId());
            }
        }
        for (var item : ConsumableCatalog.all().stream()
                .filter(s -> s.kind().treatment() && s.kind() != ConsumableSpec.Kind.MEDKIT).toList())
            for (int side : new int[]{-1, 1}) for (boolean slim : new boolean[]{false, true}) {
                var canvas = new Capture();
                var animation = new ConsumableAnimation(item, canvas, HandMesh.skin(slim, true, false), item.previewTicks() / 20.0);
                animation.heldSide = side;
                animation.render(item.previewTicks() * .45 / 20.0);
                require(!canvas.faces.isEmpty() && !canvas.hands.isEmpty(), "medical action both hands/solid tool " + item.itemId());
            }
    }

    private static double distance(AnimPoint a, AnimPoint b) {
        AnimPoint d = a.subtract(b);
        return Math.sqrt(d.dot(d));
    }

    private static void exportDrinkDirections(Path out, HandMesh hand) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        var milk = VanillaFoodCatalog.all().stream().filter(s -> s.itemId().equals("minecraft:milk_bucket")).findFirst().orElseThrow();
        try (var mesh = Files.newBufferedWriter(out.resolve("drink-direction.tsv"))) {
            for (int side : new int[]{1,-1}) {
                for (var spec : ConsumableCatalog.all()) if (spec.kind().drink()) {
                    double total = spec.previewTicks()/20.0;
                    var timing = new UseTimeline(total,0);
                    for (boolean peak : new boolean[]{false,true}) {
                        var canvas = new Capture(); canvas.includeHands = false;
                        var animation = new ConsumableAnimation(spec,canvas,hand,total);
                        animation.heldSide = side;
                        animation.render(peak ? timing.prepareEnd()+timing.workLength()/timing.cycles()*.5 : timing.prepareEnd());
                        write(mesh,spec,(peak ? "sip" : "rest")+side,canvas);
                    }
                }
                var dummy = new ConsumableSpec(milk.itemId(),ConsumableSpec.Kind.CUP,0,0,0,milk.ticks());
                for (boolean peak : new boolean[]{false,true}) {
                    var canvas = new Capture(); canvas.includeHands = false;
                    var animation = new VanillaFoodAnimation(milk,canvas,hand);
                    animation.heldSide = side;
                    animation.render(peak ? milk.bites()[0]-.03 : milk.bites()[0]-.5);
                    write(mesh,dummy,(peak ? "sip" : "rest")+side,canvas);
                }
                for (var spec : VanillaBottleSpec.ALL) {
                    var bottle = new ConsumableSpec("minecraft:"+spec.modelName(),ConsumableSpec.Kind.BOTTLE,0,0,0,40);
                    for (boolean peak : new boolean[]{false,true}) {
                        var canvas = new Capture(); canvas.includeHands = false;
                        var animation = new VanillaBottleAnimation(spec,canvas,hand);
                        animation.heldSide = side;
                        animation.render(peak ? 1.2 : .4);
                        write(mesh,bottle,(peak ? "sip" : "rest")+side,canvas);
                    }
                }
            }
        }
    }

    private static void write(BufferedWriter out, ConsumableSpec spec, String state, Capture canvas) throws Exception {
        out.write("model\t" + spec.itemId() + "\t" + state + "\n");
        for (var face : canvas.faces) {
            out.write(Integer.toString(face.color()));
            for (var p : new AnimPoint[]{face.a(),face.b(),face.c(),face.d()})
                out.write("\t" + p.x() + "\t" + p.y() + "\t" + p.z());
            out.write("\n");
        }
    }
    private static void require(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
}
