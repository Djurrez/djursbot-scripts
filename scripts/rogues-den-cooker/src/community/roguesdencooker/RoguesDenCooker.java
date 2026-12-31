package community.roguesdencooker;

import djurs.api.Bank;
import djurs.api.Camera;
import djurs.api.Dialogue;
import djurs.api.Energy;
import djurs.api.Equipment;
import djurs.api.Game;
import djurs.api.Interfaces;
import djurs.api.Interact;
import djurs.api.Inventory;
import djurs.api.Items;
import djurs.api.Keyboard;
import djurs.api.Log;
import djurs.api.Npcs;
import djurs.api.Objects;
import djurs.api.Players;
import djurs.api.Production;
import djurs.api.Skills;
import djurs.api.Tab;
import djurs.api.Tabs;
import djurs.api.Walking;
import djurs.api.Widgets;
import djurs.api.model.GameObject;
import djurs.api.model.InterfaceInfo;
import djurs.api.model.Item;
import djurs.api.model.Npc;
import djurs.api.model.Skill;
import djurs.api.model.Widget;
import djurs.coords.WorldPoint;
import djurs.script.Option;
import djurs.script.Overlay;
import djurs.script.Script;
import djurs.script.ScriptManifest;
import djurs.script.Wait;
import djurs.walker.TransportType;
import djurs.walker.Walker;
import djurs.walker.WalkerConfig;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Cooks raw fish/meat at the everlasting fire next to Emerald Benedict in the
 * Rogues' Den (under The Toad and Chicken in Burthorpe).
 *
 * Why this spot:
 *  - Emerald Benedict is a banker at (3042, 4972) in the Rogues' Den lobby.
 *  - The permanent fire with a "Cook" option is at (3043, 4973), directly
 *    next to him. Both are on the map area used by the den (plane 1 in the
 *    official cache; the script finds them by name/position, not by a fixed
 *    plane).
 *  - A games necklace teleports to Burthorpe at roughly (2899, 3553). The
 *    trapdoor into the den is at (2905, 3537), object id 7257.
 *
 * The script is deliberately name-based. Private servers often use different
 * object/NPC ids or slightly different coordinates. Turn on "Diagnose only"
 * to dump the nearby NPCs, objects and their options, then adjust the options.
 */
@ScriptManifest(
        name = "Rogues' Den Cooker",
        version = "1.0.0",
        author = "ziplexx",
        description = "Cooks raw fish or meat on the everlasting fire next to Emerald Benedict in the Rogues' Den, with games necklace travel and banking."
)
public class RoguesDenCooker extends Script {

    // --- Official OSRS data (fallbacks; the script primarily searches by name) ---
    private static final WorldPoint TRAPDOOR_TILE = new WorldPoint(2905, 3537, 0);
    private static final WorldPoint BURTHORPE_TELEPORT = new WorldPoint(2899, 3553, 0);
    private static final WorldPoint DEN_FALLBACK = new WorldPoint(3042, 4972, 1);

    private static final int TRAPDOOR_ID = 7257;
    private static final int FIRE_WITH_COOK_ID = 43475;
    private static final int FIRE_ID = 26185;

    private static final String EMERALD_BENEDICT = "Emerald Benedict";
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    // Give up after this many failed bank visits or cooking attempts without progress.
    private static final int MAX_BANK_FAILURES = 5;
    private static final int MAX_COOK_STALLS = 3;

    // --- Options -----------------------------------------------------------

    @Option(label = "Raw food", section = "Cooking",
            description = "Exact raw item name (e.g. Raw lobster) or 'auto'. 'Lobster' is looked up as 'Raw lobster'; cooked food is never chosen.")
    String foodName = "auto";

    @Option(label = "Banker", section = "Cooking",
            description = "Name of the banker. In the Rogues' Den that is Emerald Benedict.")
    String bankerName = "Emerald Benedict";

    @Option(label = "Target level", section = "Cooking",
            description = "Stop once this Cooking level is reached (after the current inventory).",
            min = 1, max = 99)
    int targetLevel = 99;

    @Option(label = "Max to cook", section = "Cooking",
            description = "Stop after this many cooking attempts. 0 = unlimited.",
            min = 0, max = 1000000)
    int maxFood = 0;

    @Option(label = "Per bank trip", section = "Cooking",
            description = "Amount of raw food per bank trip. 0 = as many as fit in the inventory.",
            min = 0, max = 28)
    int foodPerTrip = 0;

    @Option(label = "Use games necklace", section = "Travel",
            description = "Teleport to Burthorpe with a games necklace when you are not in the Rogues' Den yet.")
    boolean useGamesNecklace = true;

    @Option(label = "Walker teleports", section = "Travel",
            description = "Let the walker use teleport spells or items too when there is no games necklace.")
    boolean useWalkerTeleports = true;

    @Option(label = "Stop when bank is empty", section = "Banking",
            description = "Stop when there is no cookable raw food left in the bank.")
    boolean stopWhenBankEmpty = true;

    @Option(label = "Diagnose only", section = "Diagnostics",
            description = "Logs nearby NPCs, objects, inventory and interfaces for 4 seconds; does not cook.")
    boolean diagnose = false;

    // --- State -------------------------------------------------------------

    private boolean initialized;
    private boolean done;
    private long startedAt;
    private int startXp = -1;
    private int lastXp = -1;
    private int cooked;
    private int burnt;
    private int bankTrips;
    private int rawId = -1;
    private String rawName = "";
    private String cookedName = "";
    private int lastRawCount;
    private boolean cooking;
    private long lastCookProgressAt;
    private int cookFailures;
    private int cookStalls;
    private int bankFailures;
    private int withdrawFailures;
    private int travelFailures;
    private int spotFailures;
    private boolean enteredDen;
    private long lastTravelAttemptAt;
    private long lastDiagAt;
    private String stopReason = "";

    private static final class Food {
        final String raw;
        final int level;
        final boolean special;

        Food(String raw, int level, boolean special) {
            this.raw = raw;
            this.level = level;
            this.special = special;
        }
    }

    /**
     * Known cookable raw items. Levels are only used to pick a sensible
     * automatic food; the actual cooking is done by the client. Karambwan is
     * marked special because it has its own one-at-a-time cooking behaviour.
     */
    private static final Food[] FOODS = {
            new Food("Raw shrimps", 1, false),
            new Food("Raw sardine", 1, false),
            new Food("Raw anchovies", 1, false),
            new Food("Raw herring", 5, false),
            new Food("Raw mackerel", 10, false),
            new Food("Raw trout", 15, false),
            new Food("Raw cod", 18, false),
            new Food("Raw pike", 20, false),
            new Food("Raw salmon", 25, false),
            new Food("Raw tuna", 30, false),
            new Food("Raw karambwan", 30, true),
            new Food("Raw lobster", 40, false),
            new Food("Raw bass", 43, false),
            new Food("Raw swordfish", 45, false),
            new Food("Raw monkfish", 62, false),
            new Food("Raw shark", 80, false),
            new Food("Raw sea turtle", 82, false),
            new Food("Raw anglerfish", 84, false),
            new Food("Raw dark crab", 90, false),
            new Food("Raw manta ray", 91, false),
            new Food("Raw chicken", 1, false),
            new Food("Raw beef", 1, false),
            new Food("Raw rat meat", 1, false),
            new Food("Raw bear meat", 1, false),
            new Food("Raw rabbit", 1, false),
            new Food("Raw bird meat", 1, false),
            new Food("Raw beast meat", 1, false)
    };

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    @Override
    public void onStart() {
        this.startedAt = System.currentTimeMillis();
        this.startXp = Skills.xpOrUnknown(Skill.COOKING);
        this.lastXp = this.startXp;
        Log.info("Rogues' Den Cooker 1.0.0 start: cooking=%d, xp=%d, position=%s, food=%s",
                Skills.realLevel(Skill.COOKING), this.startXp, Players.position(), this.foodName);
        Log.info("Expected: Emerald Benedict ~%s, fire ~%s, trapdoor ~%s",
                DEN_FALLBACK, new WorldPoint(3043, 4973, 1), TRAPDOOR_TILE);
    }

    @Override
    public int loop() {
        if (this.done) {
            return -1;
        }
        if (!this.initialized) {
            return init();
        }
        if (Players.position() == null) {
            return 500;
        }
        if (this.diagnose) {
            return diagnoseTick();
        }

        updateXp();
        updateCounters();
        if (maybeFinish()) {
            return -1;
        }

        if (findBankerNear(40) == null && !inDenArea()) {
            return travelToDen();
        }
        if (!nearCookingSpot()) {
            if (!ensureCookingSpot()) {
                this.spotFailures++;
                if (this.spotFailures >= 10) {
                    return finish("Could not reach Emerald Benedict or the fire. Use 'Diagnose only'.");
                }
                return 900;
            }
            this.spotFailures = 0;
        }
        if (rawCount() <= 0) {
            return bankAndWithdraw();
        }
        return cookTick();
    }

    private int init() {
        int xp = Skills.xpOrUnknown(Skill.COOKING);
        if (xp < 0 || Skills.realLevel(Skill.COOKING) <= 0) {
            return 500;
        }
        if (this.startXp < 0) {
            this.startXp = xp;
        }
        this.lastXp = xp;

        if (Game.isAvailable() && !Game.isLoggedIn()) {
            return 500;
        }

        Tabs.open(Tab.INVENTORY);
        if (Energy.percent() > 10 && !Energy.isRunEnabled()) {
            Log.info("Enable run: %s (energy %d%%)", Energy.setRun(true), Energy.percent());
        }

        resolveFoodFromInventory();

        if (!this.diagnose && this.targetLevel > 0
                && Skills.realLevel(Skill.COOKING) >= this.targetLevel) {
            return finish("Target level " + this.targetLevel + " was already reached.");
        }

        this.initialized = true;
        Log.info("Running: food=%s -> %s, rawId=%d, inventory raw=%d, bank=%s",
                this.rawName, this.cookedName, this.rawId, rawCount(), Bank.isOpen());
        return 300;
    }

    private void updateXp() {
        int xp = Skills.xpOrUnknown(Skill.COOKING);
        if (xp >= 0) {
            this.lastXp = xp;
        }
    }

    private void updateCounters() {
        int raw = rawCount();
        if (this.lastRawCount > raw) {
            this.cooked += this.lastRawCount - raw;
            this.lastCookProgressAt = System.currentTimeMillis();
            this.cookStalls = 0;
        }
        this.lastRawCount = raw;
    }

    private boolean maybeFinish() {
        if (this.done) {
            return true;
        }
        if (this.maxFood > 0 && this.cooked >= this.maxFood
                && rawCount() <= 0 && !isCooking() && !this.cooking
                && !Production.isOpen() && !Dialogue.isOpen()) {
            finish("Maximum number of cooking attempts reached (" + this.maxFood + ").");
            return true;
        }
        if (this.targetLevel > 0 && Skills.realLevel(Skill.COOKING) >= this.targetLevel
                && rawCount() <= 0 && !isCooking() && !this.cooking
                && !Production.isOpen() && !Dialogue.isOpen()) {
            finish("Target level " + this.targetLevel + " reached.");
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Cooking
    // ------------------------------------------------------------------

    private int cookTick() {
        if (handleLevelUp()) {
            return 300;
        }
        if (Interact.isAmountPromptOpen()) {
            Keyboard.press(27);
            return 300;
        }
        if (Production.isOpen()) {
            return doProduction();
        }
        if (Dialogue.isOpen()) {
            handleDialogue();
            return 300;
        }

        // Cooking a full inventory takes about a minute. Do not re-click the
        // fire between individual fish: the inventory slots turn from raw to
        // cooked while the animation is running, and re-using a stale raw item
        // would click a cooked lobster instead.
        if (this.cooking) {
            if (rawCount() <= 0) {
                this.cooking = false;
                return 150;
            }
            long now = System.currentTimeMillis();
            if (isCooking() || now - this.lastCookProgressAt < 4000L) {
                Wait.sleep(250);
                return 100;
            }
            this.cooking = false;
            this.cookStalls++;
            if (this.cookStalls >= MAX_COOK_STALLS) {
                return finish("Cooking started but no progress was made " + MAX_COOK_STALLS
                        + " times. Use 'Diagnose only' and check the log.");
            }
        }

        if (Tabs.current() != Tab.INVENTORY) {
            Tabs.open(Tab.INVENTORY);
            Wait.sleep(150);
        }

        Item raw = findRawInInventory();
        if (raw == null) {
            return 150;
        }
        GameObject fire = findFireNear(14);
        if (fire == null) {
            if (!ensureCookingSpot()) {
                this.cookFailures++;
                if (this.cookFailures >= 5) {
                    return finish("No fire/range found near Emerald Benedict. Use 'Diagnose only'.");
                }
                return 900;
            }
            return 300;
        }
        if (isCooking()) {
            Wait.sleep(250);
            return 100;
        }

        int before = rawCount();
        setStatus("Cooking: " + this.rawName + " (" + before + " left)");

        boolean started = false;
        if (Inventory.useOn(raw, fire)) {
            started = Wait.sleepUntil(() -> Production.isOpen() || isCooking() || rawCount() < before, 2500);
        }
        if (!started && fire.hasOption("Cook")) {
            clickObject(fire, "Cook");
            started = Wait.sleepUntil(() -> Production.isOpen() || isCooking() || rawCount() < before, 2500);
        }
        if (!started) {
            this.cookFailures++;
            warnf("Cooking did not start (%d/5). Fire=%s id=%d options=%s raw=%s",
                    this.cookFailures, fire.name(), fire.id(), fire.options(), this.rawName);
            if (this.cookFailures >= 5) {
                return finish("Could not start cooking. Check the fire and the raw fish in the inventory.");
            }
            Wait.sleep(700);
            return 600;
        }

        this.cooking = true;
        this.lastCookProgressAt = System.currentTimeMillis();
        this.cookFailures = 0;
        return 200;
    }

    /**
     * Completes the "How many would you like to cook?" interface. The API's
     * Production.Run does the same thing; this is the explicit version so we
     * can fall back to the visible Make/Cook button on unusual caches.
     */
    private int doProduction() {
        if (!Production.isOpen()) {
            return 100;
        }
        if (this.cookedName == null || this.cookedName.isBlank()) {
            this.cookedName = inferCookedName(this.rawName);
        }

        int before = rawCount();
        selectAllQuantity();
        Wait.sleep(150);

        // Some caches start cooking as soon as the "All" quantity is clicked,
        // without a separate Make/Cook click. Do not treat that as a failure.
        if (!Production.isOpen()) {
            Wait.sleepUntil(() -> isCooking() || rawCount() < before, 1500);
            this.cooking = true;
            this.lastCookProgressAt = System.currentTimeMillis();
            this.cookFailures = 0;
            return 200;
        }

        boolean made = false;
        List<String> products = Production.products();
        String wanted = norm(this.cookedName);

        if (!products.isEmpty() && !wanted.isEmpty()) {
            for (String product : products) {
                String p = norm(product);
                if (p.contains(wanted) || wanted.contains(p)) {
                    if (Production.make(product)) {
                        made = true;
                        break;
                    }
                }
            }
        }
        if (!made) {
            for (String product : products) {
                if (Production.make(product)) {
                    made = true;
                    break;
                }
            }
        }
        if (!made && !wanted.isEmpty()) {
            made = Production.make(this.cookedName);
        }
        if (!made) {
            Widget widget = Widgets.find(Production.GROUP, w -> w.isVisible()
                    && w.bounds() != null
                    && (w.hasAction("Make") || w.hasAction("Cook")));
            if (widget != null) {
                String action = widget.hasAction("Make") ? "Make" : "Cook";
                made = widget.interact(action);
            }
        }
        if (!made) {
            // Space is the keyboard shortcut for the first/default product in
            // the production interface.
            made = Production.make(1, true);
        }

        if (!made) {
            this.cookFailures++;
            warnf("Cooking interface: could not start '%s' (%d/5). Products=%s",
                    this.cookedName, this.cookFailures, products);
            dumpProduction();
            if (this.cookFailures >= 5) {
                return finish("The cooking interface is not responding. Enable 'Diagnose only' and check the log.");
            }
            Keyboard.press(27);
            return 700;
        }

        this.cooking = true;
        this.lastCookProgressAt = System.currentTimeMillis();
        this.cookFailures = 0;
        Wait.sleepUntil(() -> !Production.isOpen() || isCooking(), 2500);
        return 250;
    }

    private void selectAllQuantity() {
        if (Production.selectQuantity("All")) {
            return;
        }
        Widget all = Widgets.find(Production.GROUP, w -> w.isVisible()
                && w.bounds() != null
                && (w.hasAction("All")
                || norm(w.plainName()).equals("all")
                || norm(w.plainText()).equals("all")));
        if (all == null) {
            all = Widgets.find(Production.GROUP, w -> w.isVisible()
                    && w.bounds() != null
                    && (norm(w.plainName()).contains("all") || norm(w.plainText()).contains("all")));
        }
        if (all == null) {
            return;
        }
        for (String action : all.actions()) {
            if (action != null && !action.isBlank() && all.interact(action)) {
                return;
            }
        }
    }

    private void dumpProduction() {
        for (Widget widget : Widgets.group(Production.GROUP)) {
            if (!widget.isVisible() || widget.bounds() == null) {
                continue;
            }
            Log.info("  production child=%d text='%s' name='%s' actions=%s",
                    widget.child(), widget.plainText(), widget.plainName(), widget.actions());
        }
    }

    private boolean isCooking() {
        return Players.isAnimating(1800);
    }

    private Item findRawInInventory() {
        if (this.rawId > 0) {
            Item item = Inventory.get(new int[]{this.rawId});
            if (item != null && item.quantity() > 0) {
                return item;
            }
        }

        if (!isAutoFood() && this.foodName != null && !this.foodName.isBlank()) {
            Item item = findInventoryRawByName(this.foodName);
            if (item != null) {
                setFood(item);
            }
            // Do not silently switch to a different raw food when the player
            // explicitly asked for one. If it is not in the inventory yet,
            // the banking step will withdraw it.
            return item;
        }

        Item best = null;
        int bestLevel = -1;
        for (Item item : Inventory.items()) {
            if (item.quantity() <= 0 || Items.isNoted(item.id())) {
                continue;
            }
            Food food = foodForName(item.name());
            if (food == null || food.special || food.level > cookingLevel()) {
                continue;
            }
            if (food.level > bestLevel
                    || (food.level == bestLevel && (best == null || item.quantity() > best.quantity()))) {
                best = item;
                bestLevel = food.level;
            }
        }
        if (best == null) {
            best = Inventory.get(i -> i.quantity() > 0
                    && !Items.isNoted(i.id())
                    && norm(i.name()).startsWith("raw ")
                    && !norm(i.name()).equals("raw fish"));
        }
        if (best != null) {
            setFood(best);
        }
        return best;
    }

    private void resolveFoodFromInventory() {
        if (this.rawId > 0) {
            return;
        }
        Item item = findRawInInventory();
        if (item != null) {
            setFood(item);
            Log.info("Food from inventory: %s (id %d) -> %s", item.name(), item.id(), this.cookedName);
        }
    }

    private boolean resolveFoodFromBank() {
        if (!Bank.isOpen()) {
            return this.rawId > 0;
        }
        if (isAutoFood()) {
            Item best = null;
            int bestLevel = -1;
            for (Item item : Bank.items()) {
                if (item.quantity() <= 0 || Items.isNoted(item.id())) {
                    continue;
                }
                Food food = foodForName(item.name());
                if (food == null || food.special || food.level > cookingLevel()) {
                    continue;
                }
                if (food.level > bestLevel
                        || (food.level == bestLevel && (best == null || item.quantity() > best.quantity()))) {
                    best = item;
                    bestLevel = food.level;
                }
            }
            if (best == null) {
                for (Item item : Bank.items()) {
                    if (item.quantity() <= 0 || Items.isNoted(item.id())) {
                        continue;
                    }
                    String n = norm(item.name());
                    if (!n.startsWith("raw ") || n.equals("raw fish") || n.contains("karambwan")) {
                        continue;
                    }
                    if (best == null || item.quantity() > best.quantity()) {
                        best = item;
                    }
                }
            }
            if (best != null) {
                setFood(best);
                return true;
            }
            return this.rawId > 0;
        }

        Item item = findBankRawByName(this.foodName);
        if (item == null) {
            warnf("No raw item found for '%s'. Use for example 'Raw lobster' or 'auto'.",
                    this.foodName);
            return false;
        }
        setFood(item);
        return true;
    }

    private void setFood(Item item) {
        if (item == null) {
            return;
        }
        boolean changed = this.rawId != item.id();
        this.rawId = item.id();
        this.rawName = item.name();
        this.cookedName = inferCookedName(item.name());
        this.lastRawCount = Inventory.quantity(new int[]{this.rawId});
        if (changed) {
            Log.info("Food chosen: %s (id %d) -> %s, level %d",
                    this.rawName, this.rawId, this.cookedName, cookingLevel());
        }
    }

    private int rawCount() {
        return this.rawId > 0 ? Inventory.quantity(new int[]{this.rawId}) : 0;
    }

    // ------------------------------------------------------------------
    // Banking
    // ------------------------------------------------------------------

    private int bankAndWithdraw() {
        this.cooking = false;
        setStatus("Banking at Emerald Benedict");
        if (!openBank()) {
            this.bankFailures++;
            warnf("Could not open the bank (%d/%d). Position=%s",
                    this.bankFailures, MAX_BANK_FAILURES, Players.position());
            if (this.bankFailures >= MAX_BANK_FAILURES) {
                return finish("Could not open the bank at the Rogues' Den. Use 'Diagnose only' and check the log.");
            }
            return 1500;
        }
        this.bankFailures = 0;

        countBurnt();
        Bank.depositAllKeeping(this::keepItem);
        Wait.sleep(250);

        if (this.maxFood > 0 && this.cooked >= this.maxFood) {
            closeBank();
            return finish("Maximum number of cooking attempts reached (" + this.maxFood + ").");
        }
        if (this.targetLevel > 0 && Skills.realLevel(Skill.COOKING) >= this.targetLevel) {
            closeBank();
            return finish("Target level " + this.targetLevel + " reached.");
        }

        Bank.setWithdrawNoted(false);
        if (!resolveFoodFromBank() || this.rawId <= 0) {
            closeBank();
            if (this.stopWhenBankEmpty) {
                return finish("No cookable raw food in the bank"
                        + (isAutoFood() ? " (auto)" : " ('" + this.foodName + "')") + ".");
            }
            warnf("No raw food in the bank; waiting 10 seconds.");
            Wait.sleep(10000);
            return 500;
        }

        int available = Bank.quantity(new int[]{this.rawId});
        if (available <= 0 && isAutoFood()) {
            this.rawId = -1;
            this.rawName = "";
            this.cookedName = "";
            resolveFoodFromBank();
            available = this.rawId > 0 ? Bank.quantity(new int[]{this.rawId}) : 0;
        }
        if (available <= 0) {
            closeBank();
            if (this.stopWhenBankEmpty) {
                return finish("Bank is empty: " + this.rawName + ".");
            }
            warnf("No '%s' left in the bank; waiting 10 seconds.", this.rawName);
            Wait.sleep(10000);
            return 500;
        }

        int free = Inventory.emptySlots();
        int amount = this.foodPerTrip > 0 ? Math.min(this.foodPerTrip, free) : free;
        amount = Math.min(amount, available);
        if (amount <= 0) {
            closeBank();
            return finish("No free inventory space to take raw food.");
        }

        boolean withdrawn = Bank.withdrawXAndWait(this.rawId, amount);
        if (!withdrawn) {
            // Some private servers only expose Withdraw-All/Withdraw-10.
            withdrawn = Bank.withdraw(this.rawId, "Withdraw-" + amount)
                    || Bank.withdraw(this.rawId, "Withdraw-All");
            Wait.sleepUntil(() -> rawCount() > 0, 2500);
        }
        if (!withdrawn || rawCount() <= 0) {
            closeBank();
            this.withdrawFailures++;
            warnf("Could not withdraw %d x '%s' from the bank (%d/%d).",
                    amount, this.rawName, this.withdrawFailures, MAX_BANK_FAILURES);
            if (this.withdrawFailures >= MAX_BANK_FAILURES) {
                return finish("Could not withdraw raw food from the bank. Check that the bank has some and the inventory has room.");
            }
            return 1200;
        }
        this.withdrawFailures = 0;

        closeBank();
        this.bankTrips++;
        this.lastRawCount = rawCount();
        Log.info("Bank trip %d: %d x %s (rawId %d), inventory=%d free.",
                this.bankTrips, rawCount(), this.rawName, this.rawId, Inventory.emptySlots());
        return 300;
    }

    private boolean openBank() {
        if (Bank.isOpen()) {
            return true;
        }

        // Emerald Benedict first. Bank.open() may pick a bank chest object
        // elsewhere in the lobby, which is not what we want here.
        Npc banker = findBankerNear(12);
        if (banker != null && banker.hasOption("Bank")) {
            if (clickNpc(banker, "Bank") && Wait.sleepUntil(Bank::isOpen, 3000)) {
                return true;
            }
        }

        if (Bank.open()) {
            return true;
        }

        banker = findBankerNear(20);
        if (banker != null && banker.hasOption("Bank") && clickNpc(banker, "Bank")) {
            return Wait.sleepUntil(Bank::isOpen, 3000);
        }
        return false;
    }

    private void closeBank() {
        if (!Bank.isOpen()) {
            return;
        }
        if (!Bank.close()) {
            Bank.closeWithEscape();
        }
    }

    private void countBurnt() {
        for (Item item : Inventory.items()) {
            if (item.quantity() > 0 && norm(item.name()).startsWith("burnt ")) {
                this.burnt += item.quantity();
            }
        }
    }

    private boolean keepItem(Item item) {
        if (item == null || item.quantity() <= 0) {
            return false;
        }
        String name = norm(item.name());
        if (name.contains("games necklace")) {
            return true;
        }
        if (name.equals("coins") || name.equals("platinum token")) {
            return true;
        }
        if (name.contains("rune pouch")) {
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Travel: games necklace -> Burthorpe -> trapdoor -> Rogues' Den
    // ------------------------------------------------------------------

    private int travelToDen() {
        if (findBankerNear(40) != null) {
            return 200;
        }
        long now = System.currentTimeMillis();
        if (now - this.lastTravelAttemptAt < 500L) {
            return 300;
        }
        this.lastTravelAttemptAt = now;
        setStatus("Travelling to the Rogues' Den");

        WorldPoint position = Players.position();
        if (position == null) {
            return 500;
        }
        if (this.enteredDen && inBurthorpeArea(position) && !inDenArea()) {
            // We are outside again (manual teleport/random event); allow the
            // normal Burthorpe route instead of insisting we are in the den.
            this.enteredDen = false;
        }

        // Already in the den (or a previous trapdoor click put us there):
        // never teleport back out just because the banker is temporarily not
        // loaded/visible.
        if (this.enteredDen || inDenArea()) {
            if (ensureCookingSpot()) {
                this.enteredDen = true;
                this.travelFailures = 0;
                return 300;
            }
            this.travelFailures++;
            if (this.travelFailures >= 5) {
                return finish("Could not reach Emerald Benedict or the fire in the Rogues' Den. Use 'Diagnose only'.");
            }
            return 1500;
        }

        if (!inBurthorpeArea(position)) {
            boolean teleported = this.useGamesNecklace && useGamesNecklace();
            if (!teleported) {
                if (!walkToTile(TRAPDOOR_TILE, 180_000)) {
                    this.travelFailures++;
                    warnf("Could not walk to Burthorpe (%d/5). Position=%s", this.travelFailures, Players.position());
                    if (this.travelFailures >= 5) {
                        return finish("Burthorpe is unreachable. No games necklace and the walker could not get there.");
                    }
                    return 2000;
                }
            }
        }

        if (inBurthorpeArea(Players.position())) {
            if (!enterTrapdoor()) {
                this.travelFailures++;
                warnf("Could not enter the Rogues' Den (%d/5). Position=%s", this.travelFailures, Players.position());
                if (this.travelFailures >= 5) {
                    return finish("Trapdoor to the Rogues' Den not found or not clicked. Use 'Diagnose only'.");
                }
                return 2000;
            }
        }

        if (findBankerNear(40) != null || inDenArea() || this.enteredDen) {
            if (ensureCookingSpot()) {
                this.enteredDen = true;
                this.travelFailures = 0;
                return 300;
            }
        }

        this.travelFailures++;
        if (this.travelFailures >= 5) {
            return finish("Emerald Benedict not found in the Rogues' Den. Use 'Diagnose only'.");
        }
        return 1500;
    }

    private boolean useGamesNecklace() {
        Item necklace = findNecklaceInInventory();
        if (necklace != null) {
            setStatus("Games necklace -> Burthorpe");
            if (!Inventory.interact(necklace, "Burthorpe")) {
                Inventory.interact(necklace, "Rub");
            }
            return waitForBurthorpeTeleport();
        }

        if (Equipment.get(i -> i.quantity() > 0 && norm(i.name()).contains("games necklace")) != null) {
            if (interactWornNecklace()) {
                return waitForBurthorpeTeleport();
            }
        }

        // Try to fetch a necklace from a nearby bank (if we are standing at one).
        if (openBank()) {
            Item bankNecklace = Bank.get(i -> i.quantity() > 0
                    && !Items.isNoted(i.id())
                    && norm(i.name()).contains("games necklace"));
            if (bankNecklace != null) {
                Bank.withdrawXAndWait(bankNecklace.id(), 1);
                necklace = Inventory.get(new int[]{bankNecklace.id()});
            }
            closeBank();
        }
        if (necklace == null) {
            warnf("No games necklace in the inventory, equipment or bank. The walker will try on foot.");
            return false;
        }

        setStatus("Games necklace -> Burthorpe");
        if (!Inventory.interact(necklace, "Burthorpe")) {
            Inventory.interact(necklace, "Rub");
        }
        return waitForBurthorpeTeleport();
    }

    private Item findNecklaceInInventory() {
        Item exact = Inventory.get(i -> i.quantity() > 0
                && !Items.isNoted(i.id())
                && norm(i.name()).contains("games necklace"));
        return exact;
    }

    private boolean interactWornNecklace() {
        Item worn = Equipment.get(i -> i.quantity() > 0 && norm(i.name()).contains("games necklace"));
        if (worn == null) {
            return false;
        }
        Tabs.open(Tab.EQUIPMENT);
        Wait.sleep(250);

        Widget widget = Widgets.find(Equipment.GROUP, w -> w.itemId() == worn.id()
                && w.actions().stream().anyMatch(a -> a != null && norm(a).contains("burthorpe")));
        if (widget != null) {
            for (String action : widget.actions()) {
                if (action != null && norm(action).contains("burthorpe") && widget.interact(action)) {
                    return true;
                }
            }
        }

        // If the worn item's teleport option is not exposed, take it off and
        // use the inventory item instead. This needs one free slot.
        if (Inventory.emptySlots() <= 0) {
            return false;
        }
        if (!Equipment.unequip(worn.id())) {
            return false;
        }
        Item necklace = Inventory.get(new int[]{worn.id()});
        if (necklace == null) {
            return false;
        }
        if (Inventory.interact(necklace, "Burthorpe")) {
            return true;
        }
        return Inventory.interact(necklace, "Rub");
    }

    private boolean waitForBurthorpeTeleport() {
        long deadline = System.currentTimeMillis() + 15_000L;
        while (System.currentTimeMillis() < deadline) {
            if (Dialogue.isOpen() && Dialogue.hasOptions()) {
                String choice = findOption("burthorpe");
                if (choice == null) {
                    choice = findOption("yes");
                }
                if (choice == null && !Dialogue.options().isEmpty()) {
                    choice = Dialogue.options().get(0);
                }
                if (choice != null) {
                    Dialogue.selectOption(choice);
                }
            } else if (Dialogue.isOpen() && Dialogue.canContinue()) {
                Dialogue.continueDialog();
            }
            if (inBurthorpeArea(Players.position())) {
                return true;
            }
            Wait.sleep(250);
        }
        boolean arrived = inBurthorpeArea(Players.position());
        if (!arrived) {
            warnf("Games necklace did not seem to teleport to Burthorpe. Position=%s", Players.position());
        }
        return arrived;
    }

    private boolean enterTrapdoor() {
        GameObject trapdoor = findTrapdoorNearby();
        if (trapdoor == null) {
            if (!walkToTile(TRAPDOOR_TILE, 120_000)) {
                warnf("Could not reach the trapdoor tile %s.", TRAPDOOR_TILE);
                return false;
            }
            trapdoor = findTrapdoorNearby();
        }
        if (trapdoor == null) {
            warnf("No trapdoor found near %s. Use 'Diagnose only'.", TRAPDOOR_TILE);
            return false;
        }

        WorldPoint position = Players.position();
        if (position != null && position.distanceTo(trapdoor.position()) > 4) {
            walkToTile(trapdoor.position(), 60_000);
        }

        boolean clicked = clickObject(trapdoor, "Enter");
        if (!clicked) {
            clicked = clickObject(trapdoor, "Climb-down");
        }
        if (!clicked) {
            clicked = clickObject(trapdoor, "Open");
        }
        if (!clicked) {
            warnf("Trapdoor found but Enter/Climb-down/Open did not work. Options=%s", trapdoor.options());
            return false;
        }

        WorldPoint before = Players.position();
        Wait.sleep(700);
        boolean arrived = false;
        long deadline = System.currentTimeMillis() + 12_000L;
        while (System.currentTimeMillis() < deadline) {
            if (Dialogue.isOpen()) {
                handleDialogue();
            }
            WorldPoint now = Players.position();
            if (findBankerNear(45) != null || inDenArea()) {
                arrived = true;
                break;
            }
            if (before != null && now != null && now.distanceTo(before) > 20) {
                arrived = true;
                break;
            }
            Wait.sleep(250);
        }
        if (arrived) {
            this.enteredDen = true;
            Wait.sleep(600);
            return true;
        }
        warnf("Clicked the trapdoor but not in the den yet. Position=%s", Players.position());
        return false;
    }

    private GameObject findTrapdoorNearby() {
        WorldPoint position = Players.position();
        if (position != null) {
            GameObject trapdoor = Objects.query().within(position, 25)
                    .where(o -> norm(o.name()).contains("trapdoor")
                            && (o.hasOption("Enter") || o.hasOption("Climb-down") || o.hasOption("Open")))
                    .nearest();
            if (trapdoor != null) {
                return trapdoor;
            }
            trapdoor = Objects.query().withId(TRAPDOOR_ID).within(position, 25).nearest();
            if (trapdoor != null) {
                return trapdoor;
            }
        }
        return Objects.query().within(TRAPDOOR_TILE, 12)
                .where(o -> norm(o.name()).contains("trapdoor"))
                .nearestTo(TRAPDOOR_TILE);
    }

    private boolean ensureCookingSpot() {
        if (nearCookingSpot()) {
            return true;
        }
        Npc banker = findBankerNear(40);
        GameObject fire = findFireNear(20);
        WorldPoint target = null;
        if (banker != null && banker.position() != null) {
            target = banker.position();
        } else if (fire != null && fire.position() != null) {
            target = fire.position();
        } else {
            WorldPoint position = Players.position();
            target = position == null
                    ? DEN_FALLBACK
                    : new WorldPoint(DEN_FALLBACK.x(), DEN_FALLBACK.y(), position.plane());
        }

        if (!walkToTile(target, 60_000)) {
            debugf("Could not walk to the cooking spot %s.", target);
        }
        Wait.sleep(500);
        return nearCookingSpot();
    }

    private boolean nearCookingSpot() {
        WorldPoint position = Players.position();
        if (position == null) {
            return false;
        }
        Npc banker = findBankerNear(10);
        GameObject fire = findFireNear(10);
        if (banker == null || banker.position() == null
                || fire == null || fire.position() == null) {
            return false;
        }
        return banker.position().distanceTo(position) <= 8
                && fire.position().distanceTo(position) <= 8;
    }

    private boolean inBurthorpeArea(WorldPoint point) {
        if (point == null) {
            return false;
        }
        return point.distanceTo(BURTHORPE_TELEPORT) <= 40
                || (point.x() >= 2870 && point.x() <= 2960 && point.y() >= 3500 && point.y() <= 3590);
    }

    private boolean inDenArea() {
        WorldPoint point = Players.position();
        if (point == null) {
            return false;
        }
        int dx = Math.abs(point.x() - DEN_FALLBACK.x());
        int dy = Math.abs(point.y() - DEN_FALLBACK.y());
        return dx <= 150 && dy <= 150;
    }

    // ------------------------------------------------------------------
    // Finding NPCs / objects
    // ------------------------------------------------------------------

    private Npc findBankerNear(int radius) {
        String wanted = norm(this.bankerName);
        if (wanted.isEmpty()) {
            wanted = norm(EMERALD_BENEDICT);
        }
        Npc npc = null;
        if (radius > 0) {
            String name = wanted;
            npc = Npcs.query().within(radius)
                    .where(n -> norm(n.name()).contains(name))
                    .nearest();
        } else {
            npc = Npcs.nearest(this.bankerName == null || this.bankerName.isBlank()
                    ? EMERALD_BENEDICT : this.bankerName);
        }
        if (npc == null && !wanted.equals(norm(EMERALD_BENEDICT))) {
            // The configured banker name can be wrong/custom; fall back to the
            // well-known Rogues' Den banker.
            npc = Npcs.nearest(EMERALD_BENEDICT);
        }
        if (npc == null) {
            npc = Npcs.nearest(EMERALD_BENEDICT);
        }
        if (npc == null && inDenArea()) {
            if (radius > 0) {
                npc = Npcs.query().within(radius).withOption("Bank").nearest();
            } else {
                npc = Npcs.query().withOption("Bank").nearest();
            }
        }
        if (npc != null && radius > 0) {
            WorldPoint position = Players.position();
            if (position != null && npc.position() != null
                    && npc.position().distanceTo(position) > radius) {
                return null;
            }
        }
        return npc;
    }

    private GameObject findFireNear(int radius) {
        WorldPoint center = Players.position();
        if (center == null) {
            return null;
        }
        Npc banker = findBankerNear(radius);
        if (banker != null && banker.position() != null) {
            center = banker.position();
        }
        GameObject fire = findFireNear(center, radius);
        if (fire != null) {
            return fire;
        }
        fire = findFireNear(center, Math.max(radius, 20));
        if (fire != null) {
            return fire;
        }
        // Last resort: known ids, anywhere loaded.
        fire = Objects.query().withId(FIRE_WITH_COOK_ID, FIRE_ID).within(center, 30).nearestTo(center);
        if (fire != null) {
            return fire;
        }
        return Objects.query().withName("Fire").within(center, 20).nearestTo(center);
    }

    private GameObject findFireNear(WorldPoint center, int radius) {
        if (center == null) {
            return null;
        }
        GameObject best = null;
        int bestScore = Integer.MIN_VALUE;
        for (GameObject object : Objects.query().within(center, radius).list()) {
            if (!isCookingObject(object)) {
                continue;
            }
            int score = 0;
            if (object.hasOption("Cook")) {
                score += 1000;
            }
            if (object.id() == FIRE_WITH_COOK_ID || object.id() == FIRE_ID) {
                score += 300;
            }
            if (object.position() != null) {
                score -= object.position().distanceTo2D(center);
            }
            if (score > bestScore) {
                best = object;
                bestScore = score;
            }
        }
        return best;
    }

    private boolean isCookingObject(GameObject object) {
        if (object == null || object.name() == null || object.position() == null) {
            return false;
        }
        String name = norm(object.name());
        if (name.equals("fire") || name.contains("fire")
                || name.contains("range") || name.contains("stove")
                || name.contains("cook") || name.contains("vent")) {
            return true;
        }
        for (String option : object.options()) {
            if (option != null && norm(option).equals("cook")) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Walking / interaction
    // ------------------------------------------------------------------

    private WalkerConfig walkerConfig() {
        WalkerConfig config = Walker.config()
                .withMembers(true)
                .withSupplyTrips(false)
                .withAvoidWilderness(true)
                .enable(
                        TransportType.BOAT,
                        TransportType.SHIP,
                        TransportType.CHARTER_SHIP,
                        TransportType.MINECART,
                        TransportType.SPIRIT_TREE,
                        TransportType.FAIRY_RING,
                        TransportType.GNOME_GLIDER,
                        TransportType.QUETZAL
                );
        if (this.useWalkerTeleports) {
            config = config.withTeleports(true);
        }
        return config;
    }

    private boolean walkToTile(WorldPoint tile, int timeoutMs) {
        WorldPoint position = Players.position();
        if (position != null && position.distanceTo(tile) <= 4) {
            return true;
        }
        Walker.WalkResult result = Walker.walkTo(tile, 3, walkerConfig(), timeoutMs);
        if (result == Walker.WalkResult.ARRIVED) {
            return true;
        }
        debugf("Walker to %s returned %s; walking the last part manually.", tile, result);

        long deadline = System.currentTimeMillis() + Math.min(timeoutMs, 30_000L);
        while (System.currentTimeMillis() < deadline) {
            WorldPoint now = Players.position();
            if (now != null && now.distanceTo(tile) <= 6) {
                return true;
            }
            if (!Walking.walkTo(tile)) {
                break;
            }
            Wait.sleep(600);
        }
        WorldPoint now = Players.position();
        return now != null && now.distanceTo(tile) <= 8;
    }

    private boolean clickObject(GameObject object, String option) {
        if (object == null || option == null || object.position() == null) {
            return false;
        }
        Camera.maybeFace(object.position());
        if (object.interact(option)) {
            return true;
        }
        Wait.sleep(200);
        Camera.rotateTowards(object.position(), 45);
        Wait.sleep(250);
        return object.interact(option);
    }

    private boolean clickNpc(Npc npc, String option) {
        if (npc == null || option == null || npc.position() == null) {
            return false;
        }
        Camera.maybeFace(npc.position());
        if (npc.interact(option)) {
            return true;
        }
        Wait.sleep(200);
        Camera.rotateTowards(npc.position(), 45);
        Wait.sleep(250);
        return npc.interact(option);
    }

    // ------------------------------------------------------------------
    // Dialogue / level-up / diagnostics
    // ------------------------------------------------------------------

    private boolean handleDialogue() {
        if (!Dialogue.isOpen()) {
            return false;
        }
        for (int i = 0; i < 6 && Dialogue.isOpen(); i++) {
            if (Dialogue.hasOptions()) {
                String choice = findOption("burthorpe");
                if (choice == null) {
                    choice = findOption("yes");
                }
                if (choice == null && !Dialogue.options().isEmpty()) {
                    choice = Dialogue.options().get(0);
                }
                if (choice != null) {
                    Dialogue.selectOption(choice);
                }
            } else if (Dialogue.canContinue()) {
                Dialogue.continueDialog();
            } else {
                break;
            }
            Wait.sleep(250);
        }
        return true;
    }

    private String findOption(String needle) {
        String wanted = norm(needle);
        for (String option : Dialogue.options()) {
            if (option != null && norm(option).contains(wanted)) {
                return option;
            }
        }
        return null;
    }

    private boolean handleLevelUp() {
        if (Dialogue.isOpen()) {
            handleDialogue();
            return true;
        }
        for (InterfaceInfo info : Interfaces.open()) {
            String text = norm(info.joinedText());
            if (text.contains("congratulations")
                    || text.contains("level up")
                    || text.contains("advanced a cooking level")
                    || text.contains("you've just advanced")) {
                Keyboard.press(32);
                Wait.sleep(400);
                if (Interfaces.isOpen(info.group())) {
                    Keyboard.press(27);
                }
                return true;
            }
        }
        return false;
    }

    private int diagnoseTick() {
        long now = System.currentTimeMillis();
        if (now - this.lastDiagAt < 4000L) {
            return 500;
        }
        this.lastDiagAt = now;
        WorldPoint position = Players.position();
        Log.info("DIAG position=%s (plane %s), cooking=%d, rawId=%d, raw=%s, cooked=%s, inventoryRaw=%d, bankOpen=%s, makeOpen=%s, dialogue=%s",
                position, position == null ? "?" : position.plane(), Skills.realLevel(Skill.COOKING),
                this.rawId, this.rawName, this.cookedName, rawCount(),
                Bank.isOpen(), Production.isOpen(), Dialogue.isOpen());
        Log.info("DIAG banker=%s, fire=%s", findBankerNear(30), findFireNear(20));
        if (position != null) {
            for (Npc npc : Npcs.query().within(position, 20).list()) {
                String name = norm(npc.name());
                if (name.contains("emerald") || name.contains("banker") || npc.hasOption("Bank")) {
                    Log.info("  NPC %s id=%d pos=%s options=%s",
                            npc.name(), npc.id(), npc.position(), npc.options());
                }
            }
            for (GameObject object : Objects.query().within(position, 20).list()) {
                String name = norm(object.name());
                if (name.contains("fire") || name.contains("range") || name.contains("stove")
                        || name.contains("trapdoor") || name.contains("bank")
                        || object.hasOption("Cook")) {
                    Log.info("  OBJ %s id=%d pos=%s options=%s",
                            object.name(), object.id(), object.position(), object.options());
                }
            }
        }
        for (Item item : Inventory.items()) {
            if (item.quantity() > 0) {
                Log.info("  INV %d x %s (id %d, noted=%s)",
                        item.quantity(), item.name(), item.id(), Items.isNoted(item.id()));
            }
        }
        Log.info("  Interfaces: bank=%s production=%s amountPrompt=%s",
                Bank.isOpen(), Production.isOpen(), Interact.isAmountPromptOpen());
        return 1200;
    }

    // ------------------------------------------------------------------
    // Helpers / stats / overlay
    // ------------------------------------------------------------------

    /**
     * "Lobster" is the cooked item; the player almost always means the raw
     * version. Always resolve an explicit food name to its raw counterpart so
     * a bank containing both "Raw lobster" and "Lobster" can never make the
     * script withdraw cooked food.
     */
    private static String rawCandidateName(String requested) {
        if (requested == null || requested.isBlank()) {
            return "";
        }
        String normalized = norm(requested);
        if (normalized.startsWith("raw ")) {
            return requested.trim();
        }
        if (normalized.equals("karambwan") || normalized.equals("cooked karambwan")) {
            return "Raw karambwan";
        }
        return "Raw " + requested.trim();
    }

    private static boolean isRawFoodName(String name) {
        String normalized = norm(name);
        return normalized.startsWith("raw ") || foodForName(name) != null;
    }

    private Item findInventoryRawByName(String requested) {
        String rawWanted = rawCandidateName(requested);
        String rawNorm = norm(rawWanted);
        String original = norm(requested);

        Item item = Inventory.get(i -> i.quantity() > 0
                && !Items.isNoted(i.id())
                && norm(i.name()).equals(rawNorm));
        if (item != null) {
            return item;
        }
        item = Inventory.get(i -> i.quantity() > 0
                && !Items.isNoted(i.id())
                && norm(i.name()).equals(original)
                && isRawFoodName(i.name()));
        if (item != null) {
            return item;
        }
        item = Inventory.get(i -> i.quantity() > 0
                && !Items.isNoted(i.id())
                && norm(i.name()).contains(rawNorm)
                && isRawFoodName(i.name()));
        if (item != null) {
            return item;
        }
        return Inventory.get(i -> i.quantity() > 0
                && !Items.isNoted(i.id())
                && norm(i.name()).contains(original)
                && isRawFoodName(i.name()));
    }

    private Item findBankRawByName(String requested) {
        String rawWanted = rawCandidateName(requested);
        String rawNorm = norm(rawWanted);
        String original = norm(requested);

        Item item = Bank.get(i -> i.quantity() > 0
                && !Items.isNoted(i.id())
                && norm(i.name()).equals(rawNorm));
        if (item != null) {
            return item;
        }
        item = Bank.get(i -> i.quantity() > 0
                && !Items.isNoted(i.id())
                && norm(i.name()).equals(original)
                && isRawFoodName(i.name()));
        if (item != null) {
            return item;
        }
        item = Bank.get(i -> i.quantity() > 0
                && !Items.isNoted(i.id())
                && norm(i.name()).contains(rawNorm)
                && isRawFoodName(i.name()));
        if (item != null) {
            return item;
        }
        return Bank.get(i -> i.quantity() > 0
                && !Items.isNoted(i.id())
                && norm(i.name()).contains(original)
                && isRawFoodName(i.name()));
    }

    private boolean isAutoFood() {
        return this.foodName == null || this.foodName.isBlank()
                || norm(this.foodName).equals("auto");
    }

    private int cookingLevel() {
        return Skills.realLevel(Skill.COOKING);
    }

    private static Food foodForName(String name) {
        String wanted = norm(name);
        for (Food food : FOODS) {
            if (norm(food.raw).equals(wanted)) {
                return food;
            }
        }
        return null;
    }

    private static String inferCookedName(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return "";
        }
        String name = norm(rawName);
        if (name.equals("raw karambwan")) {
            return "Cooked karambwan";
        }
        if (name.startsWith("raw ")) {
            return rawName.trim().substring(4).trim();
        }
        return rawName.trim();
    }

    private int xpGained() {
        return this.startXp < 0 || this.lastXp < 0
                ? 0 : Math.max(0, this.lastXp - this.startXp);
    }

    private int xpPerHour() {
        long elapsed = Math.max(1000L, System.currentTimeMillis() - this.startedAt);
        return (int) ((long) xpGained() * 3_600_000L / elapsed);
    }

    private String stats() {
        return String.format(Locale.ROOT,
                "%d cooked, %d burnt | %d bank trips | %d xp | %d xp/h",
                this.cooked, this.burnt, this.bankTrips, xpGained(), xpPerHour());
    }

    private int finish(String reason) {
        if (this.done) {
            return -1;
        }
        this.done = true;
        this.stopReason = reason;
        setStatus("Stopped: " + reason);
        warnf("Rogues' Den Cooker stopped: %s | %s", reason, stats());
        return -1;
    }

    @Override
    public boolean canBreak() {
        // Do not start a break while an interface needs an answer.
        return !Bank.isOpen() && !Production.isOpen() && !Dialogue.isOpen() && !Interact.isAmountPromptOpen();
    }

    @Override
    public void onStop() {
        if (this.initialized) {
            Log.info("Rogues' Den Cooker finished: %s", stats());
        }
    }

    @Override
    public Overlay overlay() {
        Overlay overlay = new Overlay("Rogues' Den Cooker");
        overlay.row("Status", this.done ? this.stopReason : (status() == null || status().isBlank() ? "busy" : status()));
        overlay.row("Food", this.rawName.isEmpty() ? "not chosen yet" : this.rawName + " -> " + this.cookedName);
        overlay.row("Cooked", this.cooked + " (" + this.burnt + " burnt)");
        overlay.row("Bank trips", this.bankTrips);
        overlay.row("Cooking", Skills.realLevel(Skill.COOKING) + " (" + xpGained() + " xp)");
        overlay.row("XP/h", xpPerHour());
        overlay.row("Location", Players.position());
        return overlay;
    }

    private void warnf(String format, Object... args) {
        Log.warn(args == null || args.length == 0 ? format : String.format(Locale.ROOT, format, args));
    }

    private void debugf(String format, Object... args) {
        Log.debug(args == null || args.length == 0 ? format : String.format(Locale.ROOT, format, args));
    }

    private static String norm(String text) {
        if (text == null) {
            return "";
        }
        return WHITESPACE.matcher(text.trim().toLowerCase(Locale.ROOT)
                .replace('_', ' ')).replaceAll(" ");
    }
}
