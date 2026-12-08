package community.examplewoodcutter;

import djurs.api.Inventory;
import djurs.api.Logout;
import djurs.api.Objects;
import djurs.api.Skills;
import djurs.api.model.GameObject;
import djurs.api.model.Skill;
import djurs.script.Option;
import djurs.script.Script;
import djurs.script.ScriptManifest;
import djurs.script.Wait;

/**
 * Example community script: chops the nearest tree of one type until the inventory is full or a level is reached.
 * Shows the two rules every script must follow: bound every repeatable action, and check the result of every action.
 */
@ScriptManifest(name = "Example woodcutter", version = "1.0.0", author = "DjuRSBot",
        description = "Chops one type of tree; stops when the inventory is full")
public class ExampleWoodcutter extends Script {
    @Option(label = "Tree", description = "Which tree to chop")
    String tree = "Oak tree";

    @Option(label = "Logs", description = "Name of the logs that tree gives")
    String logs = "Oak logs";

    @Option(label = "Stop at", unit = "level", min = 2, max = 99, description = "Stops once this level is reached")
    int stopAt = 60;

    private int misses; // clicks in a row without getting logs

    @Override
    public int loop() {
        if (Inventory.isFull()) {
            setStatus("inventory full");
            return -1;                                   // negative = stop the script
        }
        if (Skills.realLevel(Skill.WOODCUTTING) >= stopAt) {
            setStatus("goal reached");
            return -1;
        }
        if (misses >= 3) {                               // bounded: never keep clicking without a result
            Logout.logout("Example woodcutter: 3 clicks without logs", Long.MAX_VALUE);
            return -1;
        }
        GameObject t = Objects.query().withName(tree).withOption("Chop down").nearest();
        if (t == null) {
            setStatus("no tree");
            return 1200;
        }
        int before = Inventory.count(logs);
        boolean clicked = t.interact("Chop down");
        // Check the result: a wait that returned is not a wait that succeeded
        if (clicked && sleepUntil(() -> Inventory.count(logs) > before || Inventory.isFull(), 20_000)) {
            misses = 0;
        } else {
            misses++;
        }
        return Wait.reactionMs();                        // ms until the next round
    }
}
