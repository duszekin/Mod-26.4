package eldermod;

import java.util.ArrayList;
import java.util.List;

/** "What do I do next" checklist, built from the wiki. */
final class Steps {
    record Step(int id, int prestige, String text) {}

    private final Settings settings;
    private final List<Step> all = new ArrayList<>();

    Steps(Settings settings) {
        this.settings = settings;
        for (String line : Guide.read("/steps.txt")) {
            String[] p = line.split("\\|");
            all.add(new Step(all.size(), Integer.parseInt(p[0]), p[1]));
        }
    }

    int prestige() {
        return Math.max(0, Math.min(40, settings.number("prestige", 0)));
    }

    /** Unticked steps that the player's prestige already allows. */
    List<Step> open() {
        return all.stream().filter(s -> s.prestige() <= prestige() && !settings.data.containsKey("step." + s.id())).toList();
    }

    void done(Step step) {
        settings.set("step." + step.id(), true);
    }

    void skipOlder() {
        all.stream().filter(s -> s.prestige() < prestige()).forEach(this::done);
    }

    void reset() {
        all.forEach(s -> settings.remove("step." + s.id()));
    }
}
