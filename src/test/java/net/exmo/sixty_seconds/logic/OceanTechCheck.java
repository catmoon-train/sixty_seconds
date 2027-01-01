package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.logic.SixtySecondsTechTree.Mode;
import net.exmo.sixty_seconds.state.SixtySecondsState;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class OceanTechCheck {
    private static void require(boolean result, String reason) {
        if (!result) throw new AssertionError(reason);
    }

    public static void main(String[] args) {
        for (String id : List.of("sea_warm_wrap", "sea_canopy", "sea_anchor", "sea_grounding_kit")) {
            var recipe = new SixtySecondsRecipes.Recipe(id, SixtySecondsRecipes.Station.WORKBENCH,
                    "tools_1", false, List.of(), null, 1, null);
            for (Mode mode : Mode.values()) {
                require(recipe.availableIn(mode) == (mode != Mode.NORMAL), id + " / " + mode);
            }
        }
        var team = new SixtySecondsState.TeamData(0);
        Set<String> ocean = Set.of("coastal_processing", "marine_repair", "wreck_survey", "diving_hazmat", "marine_maintenance");
        team.unlockedTech.addAll(ocean);
        require(Mode.NORMAL.progress(team).isEmpty() && Mode.OCEAN.progress(team).size() == ocean.size()
                && Mode.PREVIEW.progress(team).isEmpty() && team.unlockedTech.equals(ocean), "restored progress");
        for (var n : SixtySecondsTechTree.NODES) {
            require(n.oceanOnly() == ocean.contains(n.id()), n.id());
            require(!Mode.PREVIEW.eligible(n, Set.of()), "preview grant");
            if (n.parentId() != null) require(Mode.PREVIEW.includes(n.parentId()), n.parentId());
            for (String extra : SixtySecondsTechTree.EXTRA_REQUIREMENTS.getOrDefault(n.id(), java.util.List.of()))
                require(Mode.PREVIEW.includes(extra), extra);
        }
        for (String id : ocean) {
            var node = SixtySecondsTechTree.byId(id);
            var inputs = new HashSet<>(SixtySecondsTechTree.EXTRA_REQUIREMENTS.getOrDefault(id, java.util.List.of()));
            inputs.add(node.parentId());
            require(!Mode.NORMAL.eligible(node, inputs) && Mode.OCEAN.eligible(node, inputs), id);
            for (String input : Set.copyOf(inputs)) {
                inputs.remove(input);
                require(!Mode.OCEAN.eligible(node, inputs), id + " missing " + input);
                inputs.add(input);
            }
        }
        for (Mode mode : new Mode[]{Mode.NORMAL, Mode.OCEAN}) {
            var done = new HashSet<String>();
            for (int pass = 0; pass < 40; pass++) for (var n : mode.nodes()) if (mode.eligible(n, done)) done.add(n.id());
            require(done.size() == mode.nodes().size(), "blocked " + mode.nodes().stream().filter(n -> !done.contains(n.id())).toList());
            System.out.println(mode + " nodes=" + done.size());
            for (String id : new String[]{"omni_tonic", "aircraft_1", "sacrifice_1"}) {
                var gate = mode.gate(id, done);
                int delta = id.equals("aircraft_1") ? 1 : id.equals("sacrifice_1") ? ocean.size() : 0;
                require(Mode.NORMAL.gate(id, done).total() + delta == Mode.OCEAN.gate(id, done).total(), "denominator");
                var sample = new HashSet<String>();
                for (String tech : done) {
                    if (mode.gate(id, sample).met()) break;
                    sample.add(tech);
                }
                require(mode.gate(id, sample).have() == gate.required(), "threshold");
                require(mode.gate(id, sample).met(), id);
                System.out.println(id + " " + gate);
            }
        }
    }
}
