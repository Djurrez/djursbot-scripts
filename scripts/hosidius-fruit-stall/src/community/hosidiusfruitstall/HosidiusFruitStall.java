package community.hosidiusfruitstall;

import djurs.api.ClickGuard;
import djurs.api.Energy;
import djurs.api.Game;
import djurs.api.Health;
import djurs.api.Inventory;
import djurs.api.Items;
import djurs.api.Log;
import djurs.api.Mouse;
import djurs.api.Objects;
import djurs.api.Players;
import djurs.api.Settings;
import djurs.api.Skills;
import djurs.api.Tab;
import djurs.api.Tabs;
import djurs.api.model.GameObject;
import djurs.api.model.Item;
import djurs.api.model.Skill;
import djurs.coords.WorldPoint;
import djurs.script.Option;
import djurs.script.Overlay;
import djurs.script.Script;
import djurs.script.ScriptManifest;
import djurs.script.Wait;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Thieving at the fruit stalls in the house in Hosidius.
 *
 * Location: the house directly north of the magic trees, east of the Hosidius
 * market. There are two fruit stalls there without guard dogs. By default the
 * script stays at one stall and waits for the restock; with the option "Switch
 * between both stalls" it can alternate too.
 *
 * Stalls have no stun mechanic: a steal always succeeds. Success is therefore
 * detected from the inventory contents, not from xp or animation.
 *
 * Strange fruit is droppable by default; with the option "Keep strange fruit"
 * it is kept and eaten when run energy is low. The script steals until the
 * inventory is full, then all fruit is dropped at once.
 */
@ScriptManifest(
        name = "Hosidius Fruit Stall",
        version = "1.0.1",
        author = "ziplexx",
        description = "Thieving 25+: steals fruit from the two stalls in the Hosidius house, drops a full inventory at once, and can keep strange fruit for run energy."
)
public class HosidiusFruitStall extends Script {

    // Fruit Stall (Hosidius): full and empty.
    private static final int FULL_STALL_ID = 28823;
    private static final int EMPTY_STALL_ID = 27537;
    private static final int THIEVING_LEVEL = 25;

    // Exact tiles of the two Fruit Stalls in the house directly north of the
    // Hosidius magic trees (OSRS wiki). Only stalls on these tiles are used, so
    // the market stalls with guard dogs can never be chosen, also when starting
    // at the market.
    private static final WorldPoint HOUSE_STALL_EAST = new WorldPoint(1801, 3607, 0);
    private static final WorldPoint HOUSE_STALL_WEST = new WorldPoint(1795, 3607, 0);

    // A fruit stall restocks in ~2.4 s, but the client only sees the object as
    // full again later. This margin avoids clicking a stale snapshot (which
    // previously cost ~1.5 s of failed right-clicks).
    private static final long RESTOCK_SAFETY_MS = 2300L;

    // A steal always gives 28.5 xp. Used when the xp state lags behind or is
    // not available.
    private static final double XP_PER_STEAL = 28.5;

    // The client walks to the stall by itself when we click 'Steal-from' from
    // a few tiles away. That way we do not walk manually (which clashed with
    // the door posts, NPCs and dropped items).
    private static final long STEAL_TIMEOUT_MS = 7000L;

    // Give up when the stalls stay empty for this long (a restock takes about 2.4 s).
    private static final long EMPTY_STALL_STOP_MS = 120_000L;

    private static final String STRANGE_FRUIT = "Strange fruit";

    private static final String[] FRUIT_NAMES = {
            "Cooking apple",
            "Banana",
            "Jangerberries",
            "Lemon",
            "Redberries",
            "Pineapple",
            "Lime",
            "Strawberry",
            "Strange fruit",
            "Golovanova fruit top",
            "Papaya fruit"
    };

    @Option(label = "Target level", section = "General", description = "Stop at this Thieving level.", min = 1, max = 99)
    int targetLevel = 99;

    @Option(label = "Max steals", section = "General",
            description = "Safety limit: stop after this many steals.", min = 1, max = 1000000)
    int maxSteals = 500000;

    @Option(label = "Switch between both stalls", section = "General",
            description = "On = alternate between both stalls (theoretically more xp/h). Off = stay at one stall and only wait for the restock.")
    boolean useBothStalls = false;

    @Option(label = "Search radius", section = "General",
            description = "How many tiles around the player to look for a Fruit Stall.", min = 3, max = 30)
    int searchRadius = 10;

    @Option(label = "Drop at free slots <=", section = "General",
            description = "Drop everything at once as soon as there are this many free slots or fewer. 0 = only when the inventory is completely full.",
            min = 0, max = 20)
    int dropAtFreeSlots = 0;

    @Option(label = "Stop below HP %", section = "Safety",
            description = "Stop when hitpoints drop to or below this percentage. 0 = never.",
            min = 0, max = 99)
    int stopBelowHp = 30;

    @Option(label = "Stop when in combat", section = "Safety",
            description = "Stop when the player is interacting (in combat) with something.")
    boolean stopInCombat = true;

    @Option(label = "Keep strange fruit", section = "Strange fruit",
            description = "On = keep strange fruit and eat it for run energy. Off = just drop it (handy with one stall).")
    boolean keepStrangeFruit = false;

    @Option(label = "Eat strange fruit", section = "Strange fruit",
            description = "On = eat kept strange fruit when run energy is low. Only works together with 'Keep strange fruit'.")
    boolean eatStrangeFruit = true;

    @Option(label = "Eat below energy %", section = "Strange fruit",
            description = "Eat strange fruit when run energy drops below this percentage.", min = 0, max = 100)
    int eatBelowEnergy = 35;

    @Option(label = "Keep this fruit", section = "Loot",
            description = "Comma-separated names that are never dropped, e.g. Golovanova fruit top.")
    String keepItems = "";

    private enum Phase {
        CHECK,
        WAIT_STEAL,
        DROP,
        DONE
    }

    private Phase phase = Phase.CHECK;
    private boolean initialized;
    private long startedAt;
    private int startXp = -1;
    private int lastXp = -1;
    private int steals;
    private int failures;
    private int dropFailures;
    private int eatFailures;
    private int beforeXp;
    private long deadline;
    private long missingSince;
    private long emptySince;
    private long emptyWarnedAt;
    private long stealClickedAt;
    private boolean restockLogged;
    private String stopReason = "";
    private final List<String> keepNames = new ArrayList<>();

    private Inventory.Contents beforeContents;
    private String currentStallKey = "";
    private String lastStallKey = "";
    private final Map<String, Long> stallCooldownUntil = new HashMap<>();

    @Override
    public void onStart() {
        this.startedAt = System.currentTimeMillis();
        this.startXp = Skills.xpOrUnknown(Skill.THIEVING);
        this.lastXp = this.startXp;
        parseKeepList();
        Log.info("Hosidius Fruit Stall 1.0.1 start: level=%d, xp=%d, position=%s, radius=%d, bothStalls=%s, dropAt=%d, keepStrange=%s, mouseSpeed=%.1f, energy=%d%%, keep=%s",
                level(), this.startXp, Players.position(), this.searchRadius, this.useBothStalls,
                this.dropAtFreeSlots, this.keepStrangeFruit, Mouse.speed(), Energy.percent(), this.keepNames);
    }

    @Override
    public void onOptionsChanged() {
        parseKeepList();
    }

    @Override
    public int loop() {
        if (this.phase == Phase.DONE) {
            return -1;
        }
        if (!this.initialized) {
            return init();
        }

        updateXp();
        if (this.phase == Phase.DONE) {
            return -1;
        }

        setStatus(String.format(Locale.ROOT, "%s | %d steals | %d xp | %d free slots | %d%% energy",
                this.phase, this.steals, xpGained(), Inventory.emptySlots(), Energy.percent()));

        switch (this.phase) {
            case CHECK:
                return doCheck();
            case WAIT_STEAL:
                return doWaitSteal();
            case DROP:
                return doDrop();
            case DONE:
                return -1;
            default:
                return finish("Unknown phase: " + this.phase);
        }
    }

    private int init() {
        int xp = Skills.xpOrUnknown(Skill.THIEVING);
        if (xp < 0 || Skills.realLevel(Skill.THIEVING) <= 0) {
            return 500;
        }
        if (this.startXp < 0) {
            this.startXp = xp;
        }
        this.lastXp = xp;

        if (Skills.realLevel(Skill.THIEVING) < THIEVING_LEVEL) {
            return finish("Thieving level " + THIEVING_LEVEL + " required.");
        }
        if (Game.isAvailable() && !Game.isMembersWorld()) {
            Log.warn("This is not a members world; Hosidius is only available to members.");
        }

        List<GameObject> stalls = nearbyStalls();
        if (stalls.isEmpty()) {
            warnf("No Fruit Stall within %d tiles. Stand in the house directly north of the magic trees in Hosidius.",
                    this.searchRadius);
        } else {
            for (GameObject stall : stalls) {
                Log.info("Stall found: %s id=%d options=%s", stall.position(), stall.id(), stall.options());
            }
        }

        // Shift-drop makes dropping 20+ items at once a lot faster. If
        // enabling it fails, Inventory.dropAll falls back to the context menu.
        if (!Settings.isShiftDropEnabled()) {
            boolean enabled = Settings.enableShiftDrop();
            Log.info("Enable shift-drop: %s", enabled ? "ok" : "failed");
        }

        if (Energy.percent() > 5 && !Energy.isRunEnabled()) {
            Log.info("Enable run: %s (energy %d%%)", Energy.setRun(true), Energy.percent());
        }

        this.initialized = true;
        Log.info("Hosidius Fruit Stall running: level=%d, startXp=%d, easternmost stall=%s, bothStalls=%s",
                level(), this.startXp, stalls.isEmpty() ? "none" : stalls.get(0).position(), this.useBothStalls);
        return 300;
    }

    private void updateXp() {
        int xp = Skills.xpOrUnknown(Skill.THIEVING);
        if (xp >= 0) {
            this.lastXp = xp;
        }
    }

    private int doCheck() {
        if (this.stopBelowHp > 0 && Health.percent() > 0 && Health.percent() <= this.stopBelowHp) {
            return finish("Hitpoints are " + Health.percent() + "% (stop at or below " + this.stopBelowHp + "%).");
        }
        if (this.stopInCombat && Players.isInteracting()) {
            return finish("You are in combat. Stopping to stay safe.");
        }
        if (level() >= this.targetLevel) {
            return finish("Target level " + this.targetLevel + " reached.");
        }
        if (this.steals >= this.maxSteals) {
            return finish("Limit of " + this.maxSteals + " steals reached.");
        }

        if (manageEnergy()) {
            return 350;
        }

        if (Inventory.isFull() && !hasDroppableFruit()) {
            return finish("Inventory is full of items that must be kept. Free up some space.");
        }
        if (Inventory.emptySlots() <= this.dropAtFreeSlots && hasDroppableFruit()) {
            this.phase = Phase.DROP;
            return 100;
        }

        long now = System.currentTimeMillis();
        List<GameObject> stalls = nearbyStalls();
        if (stalls.isEmpty()) {
            if (this.missingSince == 0L) {
                this.missingSince = now;
            }
            if (now - this.missingSince > 8000L) {
                return finish("No Fruit Stall found within " + this.searchRadius
                        + " tiles. Stand in the house directly north of the magic trees in Hosidius.");
            }
            return 300;
        }
        this.missingSince = 0L;

        GameObject stall = findStealableStall(stalls);
        if (stall == null) {
            if (this.emptySince == 0L) {
                this.emptySince = now;
            }
            if (now - this.emptySince > 15000L && now - this.emptyWarnedAt > 30000L) {
                this.emptyWarnedAt = now;
                warnf("Stall stays empty. Check that you are standing at the right spot.");
            }
            if (now - this.emptySince > EMPTY_STALL_STOP_MS) {
                return finish("Fruit stalls stayed empty for 2 minutes. Check that you are at the right spot.");
            }
            // The inventory is only dropped when full; during the restock just
            // wait until the stall is full again.
            return 200;
        }
        this.emptySince = 0L;

        // Measurement: how soon after clicking does the client see the stall as full again?
        if (!this.restockLogged && this.stealClickedAt > 0
                && stallKey(stall).equals(this.lastStallKey)) {
            this.restockLogged = true;
            Log.debug(String.format(Locale.ROOT,
                    "Restock seen: stall full again %d ms after the click.", now - this.stealClickedAt));
        }

        // Do not walk manually: just click 'Steal-from'. The client walks to
        // the stall automatically and steals once in range. Walking to the
        // stall tile by hand failed on the door posts, NPCs and dropped items.
        this.beforeContents = Inventory.contents();
        this.beforeXp = xp();
        this.currentStallKey = stallKey(stall);
        if (!clickSteal(stall)) {
            this.failures++;
            // The snapshot was probably still "full" while the stall had just
            // been emptied. Treat it as empty and try the other stall.
            this.stallCooldownUntil.put(stallKey(stall), System.currentTimeMillis() + stallCooldownMs());
            Log.debug(String.format(Locale.ROOT,
                    "Click failed on %s (attempt %d/10); skipping the stall for now.", stall.position(), this.failures));
            if (this.failures >= 10) {
                return finish("Cannot reach the Fruit Stall. Stand closer and restart.");
            }
            return 250;
        }

        this.stealClickedAt = System.currentTimeMillis();
        this.restockLogged = false;
        // The restock timer runs from the click, not from the later detection.
        // This way we do not lose the ~0.5-1 s detection delay every round.
        this.stallCooldownUntil.put(this.currentStallKey, this.stealClickedAt + stallCooldownMs());
        this.deadline = System.currentTimeMillis() + STEAL_TIMEOUT_MS;
        this.phase = Phase.WAIT_STEAL;
        return 180;
    }

    private int doWaitSteal() {
        // A steal always succeeds; the inventory changes as soon as the fruit
        // arrives. This is more reliable than xp or an animation id.
        if (this.beforeContents != null && !Inventory.contents().sameAs(this.beforeContents)) {
            onStealSuccess();
            return 50;
        }

        if (System.currentTimeMillis() > this.deadline) {
            this.failures++;
            this.stallCooldownUntil.put(this.currentStallKey,
                    System.currentTimeMillis() + stallCooldownMs());
            Log.debug(String.format(Locale.ROOT,
                    "Steal timeout: xp %d -> %d, animation=%d, free slots=%d, last stall=%s",
                    this.beforeXp, xp(), Players.local() == null ? -1 : Players.local().animation(),
                    Inventory.emptySlots(), this.currentStallKey));
            if (this.failures >= 5) {
                return finish("Stealing does not work. Check that you are at the fruit stalls.");
            }
            this.phase = Phase.CHECK;
            return 250;
        }
        return 100;
    }

    private void onStealSuccess() {
        this.steals++;
        this.failures = 0;
        this.lastStallKey = this.currentStallKey;
        // The cooldown is already set at the moment of clicking (click + restock
        // margin). Do not extend it here, or we count the detection delay
        // twice.
        this.phase = Phase.CHECK;
        if (this.steals % 25 == 0) {
            Log.info("Progress: %d steals, %d xp, %d%% energy, %d free slots.",
                    this.steals, xpGained(), Energy.percent(), Inventory.emptySlots());
        }
    }

    private int doDrop() {
        List<Item> dropItems = new ArrayList<>();
        for (Item item : Inventory.items()) {
            if (item.quantity() > 0 && isDroppable(item)) {
                dropItems.add(item);
            }
        }

        if (dropItems.isEmpty()) {
            this.phase = Phase.CHECK;
            return 100;
        }

        Tabs.open(Tab.INVENTORY);
        int before = Inventory.emptySlots();
        long started = System.currentTimeMillis();

        // If the click budget is (temporarily) on 'drop', do not keep
        // hammering: wait out the block and try again afterwards.
        long blocked = dropBlockedMs();
        if (blocked > 0L) {
            Log.info("Drop waiting %.1f s for the click budget.", blocked / 1000.0);
            Wait.sleep((int) Math.min(blocked + 300L, 15000L));
            return 400;
        }

        // Big drop in the default (safe) order. No forced mouse speed or
        // efficient row order: that made the clicks so fast that the click
        // budget blocked them as "no effect".
        int dropped = Inventory.dropAll(item -> item.quantity() > 0 && isDroppable(item), null, null);
        int after = Inventory.emptySlots();
        Log.info("Dropped fruit: %d items in %d ms (free slots %d -> %d).",
                dropped, System.currentTimeMillis() - started, before, after);

        if (after > before) {
            this.dropFailures = 0;
            // Not everything gone yet (e.g. because of a click budget block):
            // calmly try again instead of counting it as a failure.
            if (hasDroppableFruit()) {
                return 800;
            }
        } else {
            this.dropFailures++;
            // One item as fallback per attempt; usually this is enough to get the
            // menu mode going again.
            Item item = firstDroppable();
            if (item != null) {
                Inventory.drop(item);
            }
            if (this.dropFailures >= 5) {
                return finish("Could not drop the fruit; the inventory stays full.");
            }
        }

        this.phase = Phase.CHECK;
        return 250;
    }

    private long dropBlockedMs() {
        long blocked = 0L;
        for (Item item : Inventory.items()) {
            if (item.quantity() > 0 && isDroppable(item)) {
                blocked = Math.max(blocked, ClickGuard.blockedMs("drop|" + norm(item.name())));
            }
        }
        return blocked;
    }

    /**
     * Turns run on and eats strange fruit when energy is low.
     *
     * @return true when something was eaten (the caller waits a moment then)
     */
    private boolean manageEnergy() {
        if (Energy.percent() > 5 && !Energy.isRunEnabled()) {
            Energy.setRun(true);
        }
        if (!this.keepStrangeFruit || !this.eatStrangeFruit || Energy.percent() > this.eatBelowEnergy) {
            return false;
        }
        Item fruit = Inventory.get(STRANGE_FRUIT);
        if (fruit == null) {
            return false;
        }
        int beforeEnergy = Energy.percent();
        int beforeQuantity = fruit.quantity();
        boolean clicked = Inventory.interact(fruit, "Eat");
        if (clicked) {
            Wait.sleep(500);
            Item after = Inventory.get(STRANGE_FRUIT);
            boolean eaten = Energy.percent() > beforeEnergy
                    || after == null || after.quantity() < beforeQuantity;
            if (eaten) {
                this.eatFailures = 0;
                Log.info("Ate Strange fruit for run energy (%d%% -> ~%d%%).",
                        beforeEnergy, Energy.percent());
                return true;
            }
        }
        this.eatFailures++;
        warnf("Could not eat Strange fruit (%d/5).", this.eatFailures);
        if (this.eatFailures >= 5) {
            finish("Could not eat Strange fruit 5 times while run energy is low.");
        }
        return false;
    }

    private List<GameObject> nearbyStalls() {
        Map<String, GameObject> byPosition = new LinkedHashMap<>();
        collectStalls(Objects.query().withName("Fruit Stall").within(Players.position(), this.searchRadius).list(), byPosition);
        collectStalls(Objects.query().withId(FULL_STALL_ID, EMPTY_STALL_ID).within(Players.position(), this.searchRadius).list(), byPosition);

        List<GameObject> stalls = new ArrayList<>(byPosition.values());
        stalls.sort((a, b) -> {
            int x = Integer.compare(b.position().x(), a.position().x());
            if (x != 0) {
                return x;
            }
            return Integer.compare(a.position().distanceTo(Players.position()),
                    b.position().distanceTo(Players.position()));
        });
        return stalls;
    }

    private void collectStalls(List<?> raw, Map<String, GameObject> out) {
        for (Object value : raw) {
            if (!(value instanceof GameObject)) {
                continue;
            }
            GameObject object = (GameObject) value;
            if (object.name() == null || !"Fruit Stall".equalsIgnoreCase(object.name())) {
                continue;
            }
            // Skip the decorative fruit stall (without Steal-from).
            if (object.id() != FULL_STALL_ID && object.id() != EMPTY_STALL_ID
                    && !hasStealOption(object)) {
                continue;
            }
            // Only the two fixed stalls in the house north of the magic trees;
            // the market stalls with guard dogs are never used.
            if (!isHouseStall(object)) {
                continue;
            }
            out.put(stallKey(object), object);
        }
    }

    private boolean isHouseStall(GameObject object) {
        WorldPoint p = object.position();
        if (p == null) {
            return false;
        }
        return sameTile(p, HOUSE_STALL_EAST) || sameTile(p, HOUSE_STALL_WEST);
    }

    private static boolean sameTile(WorldPoint a, WorldPoint b) {
        return a.x() == b.x() && a.y() == b.y() && a.plane() == b.plane();
    }

    private GameObject findStealableStall(List<GameObject> stalls) {
        if (stalls.isEmpty()) {
            return null;
        }

        // Only the two house stalls at their fixed tiles are in the list.
        long now = System.currentTimeMillis();
        List<GameObject> house = stalls;

        if (!this.useBothStalls) {
            // Stay at one stall: wait for the restock of the last used stall
            // instead of walking to the other one.
            if (!this.lastStallKey.isEmpty()) {
                for (GameObject stall : house) {
                    if (stallKey(stall).equals(this.lastStallKey)) {
                        return isFull(stall) && !isOnCooldown(stall, now) ? stall : null;
                    }
                }
            }
            GameObject nearest = null;
            int nearestDist = Integer.MAX_VALUE;
            for (GameObject stall : house) {
                if (!isFull(stall) || isOnCooldown(stall, now)) {
                    continue;
                }
                int distance = stall.distance();
                if (distance < nearestDist) {
                    nearestDist = distance;
                    nearest = stall;
                }
            }
            return nearest;
        }

        GameObject fallback = null;
        for (GameObject stall : house) {
            if (!isFull(stall) || isOnCooldown(stall, now)) {
                continue;
            }
            // Prefer to switch to the stall we did not just steal from.
            if (!stallKey(stall).equals(this.lastStallKey)) {
                return stall;
            }
            if (fallback == null) {
                fallback = stall;
            }
        }
        return fallback;
    }

    private long stallCooldownMs() {
        // Only a short safety margin; the real wait comes from the object
        // itself (we only click when the stall is full again).
        return RESTOCK_SAFETY_MS;
    }

    private boolean isOnCooldown(GameObject stall, long now) {
        Long until = this.stallCooldownUntil.get(stallKey(stall));
        return until != null && until > now;
    }

    private boolean isFull(GameObject stall) {
        if (stall.id() == EMPTY_STALL_ID) {
            return false;
        }
        // The options from the snapshot are more reliable than the id alone:
        // an empty stall can keep the same object id but lacks 'Steal-from'.
        if (stall.hasKnownOptions()) {
            return hasStealOption(stall);
        }
        return stall.id() == FULL_STALL_ID;
    }

    private boolean hasStealOption(GameObject stall) {
        for (String option : stall.options()) {
            if (option != null && option.toLowerCase(Locale.ROOT).contains("steal")) {
                return true;
            }
        }
        return false;
    }

    private boolean clickSteal(GameObject stall) {
        if (stall.interact("Steal-from")) {
            return true;
        }
        return stall.interact("Steal");
    }

    private String stallKey(GameObject stall) {
        return stall.position().x() + ":" + stall.position().y() + ":" + stall.position().plane();
    }

    private boolean isFruit(Item item) {
        String name = norm(item.name());
        for (String fruit : FRUIT_NAMES) {
            if (name.equals(norm(fruit))) {
                return true;
            }
        }
        return false;
    }

    private boolean isStrangeFruit(Item item) {
        return norm(item.name()).equals(norm(STRANGE_FRUIT));
    }

    private boolean isKept(Item item) {
        if (isStrangeFruit(item)) {
            return this.keepStrangeFruit;
        }
        String name = norm(item.name());
        for (String keep : this.keepNames) {
            if (name.equals(keep)) {
                return true;
            }
        }
        return false;
    }

    private boolean isDroppable(Item item) {
        // Noted fruit has the same name as normal fruit, so never drop it either.
        return isFruit(item) && !Items.isNoted(item.id()) && !isKept(item);
    }

    private boolean hasDroppableFruit() {
        for (Item item : Inventory.items()) {
            if (item.quantity() > 0 && isDroppable(item)) {
                return true;
            }
        }
        return false;
    }

    private Item firstDroppable() {
        for (Item item : Inventory.items()) {
            if (item.quantity() > 0 && isDroppable(item)) {
                return item;
            }
        }
        return null;
    }

    private void parseKeepList() {
        this.keepNames.clear();
        if (this.keepItems == null) {
            return;
        }
        for (String part : this.keepItems.split(",")) {
            String name = norm(part);
            if (!name.isEmpty()) {
                this.keepNames.add(name);
            }
        }
    }

    private String norm(String text) {
        return text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
    }

    private void warnf(String format, Object... args) {
        Log.warn(String.format(Locale.ROOT, format, args));
    }

    private int xp() {
        return Skills.xpOrUnknown(Skill.THIEVING);
    }

    private int level() {
        return Math.max(Skills.realLevel(Skill.THIEVING), estimatedLevel());
    }

    private int estimatedLevel() {
        int base = this.startXp < 0 ? 0 : this.startXp;
        int xp = base + (int) Math.floor(this.steals * XP_PER_STEAL);
        int level = 1;
        while (level < 99 && Skills.xpForLevel(level + 1) <= xp) {
            level++;
        }
        return level;
    }

    private int xpGained() {
        int real = this.lastXp < 0 || this.startXp < 0 ? 0 : Math.max(0, this.lastXp - this.startXp);
        // If the xp state lags behind, this is a good estimate.
        int estimated = (int) Math.floor(this.steals * XP_PER_STEAL);
        return Math.max(real, estimated);
    }

    private int xpPerHour() {
        long elapsed = Math.max(1000L, System.currentTimeMillis() - this.startedAt);
        return (int) ((long) xpGained() * 3600000L / elapsed);
    }

    private double stealsPerHour() {
        long elapsed = Math.max(1000L, System.currentTimeMillis() - this.startedAt);
        return (double) this.steals * 3600000.0 / elapsed;
    }

    private String stats() {
        return String.format(Locale.ROOT,
                "%d steals | %d xp | %d xp/h | %.0f steals/h | %.1f xp/steal",
                this.steals, xpGained(), xpPerHour(), stealsPerHour(),
                this.steals <= 0 ? 0.0 : (double) xpGained() / this.steals);
    }

    private int finish(String reason) {
        if (this.phase == Phase.DONE) {
            return -1;
        }
        this.stopReason = reason;
        this.phase = Phase.DONE;
        setStatus("Stopped: " + reason);
        warnf("Hosidius Fruit Stall stopped: %s | %s", reason, stats());
        return -1;
    }

    @Override
    public boolean canBreak() {
        // Do not start a break in the middle of a steal or a drop.
        return this.phase != Phase.WAIT_STEAL && this.phase != Phase.DROP;
    }

    @Override
    public void onStop() {
        if (this.initialized) {
            Log.info("Hosidius Fruit Stall finished: %s", stats());
        }
    }

    @Override
    public Overlay overlay() {
        Overlay overlay = new Overlay("Hosidius Fruit Stall");
        overlay.row("Phase", this.phase);
        overlay.row("Steals", this.steals + " / " + this.maxSteals);
        overlay.row("Level", level() + " / " + this.targetLevel);
        overlay.row("XP", xpGained() + " (" + xpPerHour() + "/h)");
        overlay.row("Energy", Energy.percent() + "%" + (Energy.isRunEnabled() ? " (run)" : ""));
        overlay.row("Free slots", Inventory.emptySlots());
        overlay.row("Status", this.stopReason.isEmpty() ? this.phase.name() : this.stopReason);
        return overlay;
    }
}
