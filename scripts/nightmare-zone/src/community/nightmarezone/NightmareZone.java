package community.nightmarezone;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;

import djurs.api.AccountStore;
import djurs.api.AttackStyle;
import djurs.api.Bank;
import djurs.api.BankLocation;
import djurs.api.BankPin;
import djurs.api.Collision;
import djurs.api.Combat;
import djurs.api.Deaths;
import djurs.api.Dialogue;
import djurs.api.Equipment;
import djurs.api.Game;
import djurs.api.Health;
import djurs.api.I18n;
import djurs.api.Interact;
import djurs.api.Inventory;
import djurs.api.Keyboard;
import djurs.api.Log;
import djurs.api.Mouse;
import djurs.api.Npcs;
import djurs.api.Objects;
import djurs.api.Players;
import djurs.api.Potions;
import djurs.api.Prayer;
import djurs.api.PvmCombat;
import djurs.api.Skills;
import djurs.api.Vars;
import djurs.api.Walking;
import djurs.api.Widgets;
import djurs.api.model.GameObject;
import djurs.api.model.Item;
import djurs.api.model.Npc;
import djurs.api.model.Skill;
import djurs.api.model.Widget;
import djurs.coords.WorldPoint;
import djurs.script.Option;
import djurs.script.Overlay;
import djurs.script.Script;
import djurs.script.ScriptManifest;
import djurs.script.Tempo;
import djurs.script.Wait;
import djurs.walker.Walker;

import community.nightmarezone.Plan.Mode;

/**
 * Nightmare Zone for reward points (customisable hard rumble), with whatever gear and attack style the player chose.
 *
 * START: melee bosses only, with Protect from Melee, until there are points for the first load of potions.
 * ABSORPTION: overloads, absorptions and 1 HP, with the bosses that give the most points.
 * Points are only spent on overloads and absorptions; the player buys the imbues.
 */
@ScriptManifest(
        name = "Nightmare Zone",
        version = "0.1.0",
        author = "b3scared",
        description = "Earns Nightmare Zone points for imbues with your own gear: Protect from Melee first, then overloads and absorptions at 1 HP.",
        stuckMinutes = 12, onDeath = ScriptManifest.DeathPolicy.SCRIPT)
public class NightmareZone extends Script {

    public enum Phase { AUTO, START, ABSORPTION }

    // ------------------------------------------------------------------ options

    @Option(tab = "Goal", section = "Goal", label = "Stop at points", unit = "points", min = 10_000, max = 5_000_000,
            description = "Stop once you have this many reward points, for example 650,000 for an archers ring.")
    int goal = 650_000;

    @Option(tab = "Goal", section = "Goal", label = "Maximum dreams", min = 1, max = 50,
            description = "Cost limit: each dream takes 26,000 coins from Dominic's coffer. Counts from the start of the script.")
    int maxDreams = 8;

    @Option(tab = "Combat", section = "Method", label = "Phase",
            description = "AUTO: Protect from Melee first, and absorptions as soon as there are enough points.")
    Phase phase = Phase.AUTO;

    @Option(tab = "Combat", section = "Method", label = "Accept the bosses right away",
            description = "Off = the first time in each phase the script waits until you have set the bosses and accepted. On = your last choice is always used.")
    boolean autoAccept = false;

    @Option(tab = "Combat", section = "Method", label = "Take power-ups",
            description = "Zapper and Recurrent damage. Never Ultimate force: those kills give no points.")
    boolean powerUps = true;

    @Option(tab = "Combat", section = "Start phase", label = "Use an offensive prayer",
            description = "The best one for your weapon. More damage, but about twice as many prayer potions.")
    boolean offensivePrayer = true;

    @Option(tab = "Combat", section = "Start phase", label = "Eat below", unit = "%", min = 20, max = 80,
            description = "Eat when your hitpoints drop below this.")
    int eatBelow = 45;

    @Option(tab = "Combat", section = "Absorption phase", label = "Refill absorption below", unit = "points", min = 60, max = 700,
            description = "The script then drinks up to about 900.")
    int absorbBelow = 250;

    @Option(tab = "Supplies", section = "Start phase", label = "Prayer potions", unit = "potions", min = 2, max = 22,
            description = "Super restore(4), otherwise Prayer potion(4).")
    int restores = 14;

    @Option(tab = "Supplies", section = "Start phase", label = "Boost potions", unit = "potions", min = 0, max = 6,
            description = "Only in the start phase: Super combat potion(4), Ranging potion(4) or Magic potion(4), depending on your weapon.")
    int boostPotions = 3;

    @Option(tab = "Supplies", section = "Start phase", label = "Food", description = "Name as in the bank.")
    String foodName = "Shark";

    @Option(tab = "Supplies", section = "Start phase", label = "Amount of food", unit = "pcs", min = 0, max = 15,
            description = "For damage that gets past the prayer.")
    int food = 6;

    @Option(tab = "Supplies", section = "Absorption phase", label = "Overloads", unit = "potions", min = 0, max = 8,
            description = "One potion lasts 20 minutes and costs 6,000 points.")
    int overloads = 6;

    @Option(tab = "Supplies", section = "Absorption phase", label = "Absorptions", unit = "potions", min = 2, max = 18,
            description = "One potion costs 4,000 points.")
    int absorptions = 14;

    // ------------------------------------------------------------------ ids

    private static final int V_DREAM = 3946;
    private static final int V_COFFER = 3948;
    private static final int V_CURRENT = 3949;
    private static final int V_OVERLOAD_STORED = 3953;
    private static final int V_ABSORB_STORED = 3954;
    private static final int V_OVERLOAD_LEFT = 3955;
    private static final int V_ABSORB = 3956;
    private static final int VARP_POINTS = 1060;
    private static final int DOMINIC = 1120;
    private static final int[] LOBBY_VIAL = {26291, 26269, 26268};
    private static final int CHEST = 26273;
    private static final int BARREL_OVERLOAD = 26279;
    private static final int BARREL_ABSORB = 26280;
    private static final int ARENA_VIAL = 26276;
    /** Zapper and Recurrent damage. */
    private static final int[] POWER_UPS = {26256, 26265};
    private static final int MENU = 129;
    private static final int MENU_ACCEPT = 6;
    private static final int CHATBOX = 162;
    private static final int SHOP = 206;
    private static final int SHOP_BENEFITS = 6;
    private static final int ROCK_CAKE = 7510;
    private static final String ORB = "Locator orb";
    private static final int ICE_GLOVES = 1580;
    /** Thousands of coins; the coffer counts in thousands too. */
    private static final int DREAM_FEE = 26;
    private static final WorldPoint LOBBY = new WorldPoint(2609, 3114, 0);
    private static final String STORE_MENU = "bossmenu";

    private static final int MAX_TRIES = 6;
    private static final long MENU_WAIT_MS = 10 * 60_000L;
    private static final long NO_POINTS_MS = 5 * 60_000L;
    private static final long LEAVE_MS = 3 * 60_000L;

    // ------------------------------------------------------------------ state

    private boolean wasInside;
    private boolean prepared;
    private Mode preparedFor;
    private int tries;
    private int ordered;
    private int dreams;
    private long menuSince;

    private boolean leaving;
    private String leaveReason = "";
    private long leavingSince;
    /** Set when something is wrong: leave the dream first, then stop. */
    private String stopReason;
    private long insideSince;
    private int entryPoints;
    private int lastPoints;
    private long lastPointsAt;
    private long lastReport;

    private long lastOverload;
    private boolean overloadVarSeen;
    private boolean filling;
    private long lastDose;
    private long nextHarm;
    private long nextFlick;
    private long lastSip;
    private long lastBite;
    private long lastPrayer;
    private long lastAttack;
    private long lastPowerUp;
    private boolean offensivePrayerWorks = true;

    private int targetIndex = -1;
    private int targetHp = -1;
    private long targetChanged;
    private final Map<Integer, Long> ignored = new HashMap<>();

    private WorldPoint center;
    private int centerTried;
    private int centerMissed;
    private long lastCenter;

    private final Map<String, String> attemptState = new HashMap<>();
    private final Map<String, Integer> attemptCount = new HashMap<>();

    /**
     * Counts attempts at the same action while nothing changes. True once there were more than {@code max} of them:
     * the caller then has to do something else instead of clicking on.
     */
    private boolean stuck(String action, Object state, int max) {
        String now = String.valueOf(state);
        if (!now.equals(attemptState.put(action, now))) {
            attemptCount.put(action, 0);
        }
        return attemptCount.merge(action, 1, Integer::sum) > max;
    }

    private void worked(String action) {
        attemptState.remove(action);
        attemptCount.remove(action);
    }

    // ------------------------------------------------------------------ life cycle

    @Override
    public void onStart() {
        info("Goal %s points, now %s, coffer %dk", Overlay.thousands(goal), Overlay.thousands(points()), varbit(V_COFFER));
    }

    @Override
    public boolean canBreak() {
        return !inDream() && !Widgets.isOpen(MENU) && !Bank.isOpen() && super.canBreak();
    }

    @Override
    public int maxDeaths() {
        return 10;
    }

    @Override
    public void onDeath(Deaths.Death death, int count) {
        info("Died (%d): safe in a dream, going on from the lobby", count);
    }

    @Override
    public Overlay overlay() {
        int now = inDream() ? varbit(V_CURRENT) : 0;
        String rate = now > 0 && insideSince > 0
                ? " (" + Overlay.perHour(now - entryPoints, System.currentTimeMillis() - insideSince) + "/h)" : "";
        return new Overlay("Nightmare Zone")
                .row(I18n.tr("Status"), status())
                .row(I18n.tr("Points"), Overlay.thousands(points() + now) + " / " + Overlay.thousands(goal))
                .row(I18n.tr("This dream"), Overlay.thousands(now) + rate)
                .row(I18n.tr("Dreams"), ordered + " / " + maxDreams)
                .row(I18n.tr("Absorption"), Math.max(0, varbit(V_ABSORB)));
    }

    @Override
    public int loop() {
        if (!Game.isLoggedIn() || Players.position() == null) {
            return 600;
        }
        if (inDream()) {
            if (!wasInside) {
                enter();
            }
            return dream();
        }
        if (wasInside) {
            // The position is wrong for a moment while the area loads.
            if (!sleepUntil(this::nearLobby, 5000)) {
                return 300;
            }
            exit();
        }
        return lobby();
    }

    private static int points() {
        return Vars.varp(VARP_POINTS).orElse(0);
    }

    private static int varbit(int id) {
        return Vars.varbit(id).orElse(0);
    }

    private boolean nearLobby() {
        WorldPoint me = Players.position();
        return me != null && me.distanceTo2D(LOBBY) < 25 && !Walker.inInstance();
    }

    private boolean inDream() {
        WorldPoint me = Players.position();
        return me != null && !nearLobby() && Walker.inInstance()
                && (wasInside || varbit(V_CURRENT) > 0 || Objects.query().withId(ARENA_VIAL).exists());
    }

    private void enter() {
        wasInside = true;
        dreams++;
        leaving = false;
        filling = true;
        insideSince = lastReport = lastPointsAt = System.currentTimeMillis();
        entryPoints = lastPoints = varbit(V_CURRENT);
        lastOverload = 0;
        nextHarm = 0;
        nextFlick = System.currentTimeMillis() + 45_000;
        targetIndex = -1;
        center = null;
        centerTried = 0;
        centerMissed = 0;
        ignored.clear();
        attemptState.clear();
        attemptCount.clear();
        tries = 0;
        menuSince = 0;
        if (preparedFor == null) {
            // Started in the middle of a dream: the supplies show which phase this is.
            preparedFor = nzDoses("absorption") > 0 || varbit(V_ABSORB) > 0 ? Mode.ABSORPTION : Mode.START;
        } else {
            AccountStore.put(STORE_MENU, preparedFor.name());
        }
        info("Dream %d started, phase %s, %d overload and %d absorption doses", dreams, preparedFor,
                nzDoses("overload"), nzDoses("absorption"));
        markProgress();
    }

    private void exit() {
        wasInside = false;
        info("Dream over after %d min (%s), %s points in total",
                (int) ((System.currentTimeMillis() - insideSince) / 60_000),
                leaving ? leaveReason : I18n.tr("ended by itself"), Overlay.thousands(points()));
        leaving = false;
        if (preparedFor == Mode.START) {
            prepared = false;
        }
        tries = 0;
        markProgress();
    }

    // ------------------------------------------------------------------ lobby

    private Mode wantedMode() {
        if (phase != Phase.AUTO) {
            return phase == Phase.START ? Mode.START : Mode.ABSORPTION;
        }
        return loadCost() <= points() ? Mode.ABSORPTION : Mode.START;
    }

    private int buyOverloads() {
        return Plan.toBuy(overloads, nzDoses("overload"), varbit(V_OVERLOAD_STORED));
    }

    private int buyAbsorptions() {
        return Plan.toBuy(absorptions, nzDoses("absorption"), varbit(V_ABSORB_STORED));
    }

    private int loadCost() {
        return Plan.cost(buyOverloads(), buyAbsorptions());
    }

    private int lobby() {
        if (stopReason != null) {
            return end(stopReason);
        }
        if (points() >= goal) {
            return end(I18n.tr("goal reached: %s points. Imbue your items at the rewards chest", Overlay.thousands(points())));
        }
        if (Widgets.isOpen(MENU)) {
            return bossMenu();
        }
        if (Walker.inInstance()) {
            return 300; // the dream is still loading
        }
        if (Prayer.isAnyActive()) {
            if (stuck("prayers off", Prayer.active(), MAX_TRIES)) {
                return end(I18n.tr("the prayers could not be turned off"));
            }
            Prayer.deactivateAll();
            return 600;
        }
        Mode mode = wantedMode();
        if (prepared && preparedFor != mode) {
            prepared = false;
        }
        if (!prepared) {
            return prepare(mode);
        }
        WorldPoint me = Players.position();
        if (me.distanceTo(LOBBY) > 12 || !me.equals(LOBBY) && Npcs.query().withId(DOMINIC).nearest() == null) {
            setStatus(I18n.tr("Walking to the Nightmare Zone"));
            return Walker.walkTo(LOBBY, 4, Walker.config(), 600_000) == Walker.WalkResult.ARRIVED ? 600
                    : retry(I18n.tr("walk to the Nightmare Zone"), 1200);
        }
        if (varbit(V_DREAM) <= 0) {
            // Before any points are spent on potions.
            if (ordered >= maxDreams) {
                return end(I18n.tr("maximum number of dreams reached (%d)", maxDreams));
            }
            if (varbit(V_COFFER) < DREAM_FEE) {
                return end(I18n.tr("not enough coins in Dominic's coffer (%dk): a dream costs 26,000, put them in yourself",
                        varbit(V_COFFER)));
            }
        }
        if (mode == Mode.ABSORPTION) {
            int buyO = buyOverloads();
            int buyA = buyAbsorptions();
            if (buyO + buyA > 0) {
                return buy(buyO, buyA);
            }
            if (nzDoses("overload") < overloads * 4) {
                return take(BARREL_OVERLOAD, "overload", overloads * 4 - nzDoses("overload"));
            }
            if (nzDoses("absorption") < absorptions * 4) {
                return take(BARREL_ABSORB, "absorption", absorptions * 4 - nzDoses("absorption"));
            }
        }
        return varbit(V_DREAM) <= 0 ? orderDream() : drinkVial();
    }

    /** Every failed step counts; after six in a row without success the script stops with a clear reason. */
    private int retry(String what, int ms) {
        if (++tries >= MAX_TRIES) {
            return end(I18n.tr("failed %d times: %s", MAX_TRIES, what));
        }
        info("Again (%d/%d): %s", tries, MAX_TRIES, what);
        return ms;
    }

    private int done(int ms) {
        tries = 0;
        markProgress();
        Wait.react();
        return ms;
    }

    private int orderDream() {
        setStatus(I18n.tr("Choosing a dream with Dominic"));
        Tempo.maybeLapse();
        if (!Dialogue.isOpen()) {
            Npc dominic = Npcs.query().withId(DOMINIC).nearest();
            if (dominic == null || !dominic.interact("Dream") || !sleepUntil(Dialogue::isOpen, 6000)) {
                return retry(I18n.tr("talk to Dominic"), 1200);
            }
        }
        for (int step = 0; step < 12 && varbit(V_DREAM) <= 0; step++) {
            if (!sleepUntil(() -> Dialogue.isOpen() || varbit(V_DREAM) > 0, 2500)) {
                break;
            }
            if (Dialogue.hasOptions()) {
                List<String> options = Dialogue.options();
                int pick = Plan.dreamOption(options);
                if (pick < 0) {
                    return end(I18n.tr("unknown choice with Dominic: %s. Choose Rumble, Customisable - hard once yourself",
                            options));
                }
                Dialogue.selectOption(options.get(pick));
                sleepUntil(() -> !options.equals(Dialogue.options()), 3000);
            } else if (Dialogue.canContinue()) {
                Dialogue.continueDialog();
            }
            sleep(500, 900);
        }
        if (sleepUntil(() -> varbit(V_DREAM) > 0, 3000)) {
            ordered++;
            info("Dream ready (%d of at most %d)", ordered, maxDreams);
            return done(600);
        }
        return retry(I18n.tr("choose a dream"), 1200);
    }

    private int drinkVial() {
        if (Dialogue.isOpen() && Dialogue.canContinue() && !stuck("dialogue", "", MAX_TRIES)) {
            Dialogue.continueDialog();
            return 600;
        }
        setStatus(I18n.tr("Starting the dream"));
        // Reset on entering a dream: also bounds a menu that opens but never gets us in.
        if (stuck("vial", "", 10)) {
            return end(I18n.tr("the dream does not start"));
        }
        GameObject vial = Objects.query().withId(LOBBY_VIAL).withOption("Drink").nearest();
        if (vial == null || !vial.interact("Drink")) {
            return retry(I18n.tr("drink from the vial"), 1200);
        }
        if (!sleepUntil(() -> Widgets.isOpen(MENU) || !nearLobby(), 9000)) {
            return retry(I18n.tr("open the boss menu"), 1200);
        }
        return 600;
    }

    /** The game remembers the boss choice, so the player only sets it when the phase changes. */
    private int bossMenu() {
        if (preparedFor == null) {
            preparedFor = wantedMode();
        }
        if (!autoAccept && !preparedFor.name().equals(AccountStore.get(STORE_MENU, ""))) {
            if (menuSince == 0) {
                menuSince = System.currentTimeMillis();
                Log.warn(I18n.tr("Set the bosses and accept the menu yourself. Only these on: %s", Plan.bosses(preparedFor)));
            }
            if (System.currentTimeMillis() - menuSince > MENU_WAIT_MS) {
                return end(I18n.tr("the bosses were not set within 10 minutes"));
            }
            setStatus(I18n.tr("Your turn: set these bosses and accept: %s", Plan.bosses(preparedFor)));
            markProgress();
            return 1000;
        }
        setStatus(I18n.tr("Accepting the bosses"));
        Widget accept = Widgets.get(MENU, MENU_ACCEPT);
        if (accept == null || !accept.isVisible()) {
            return retry(I18n.tr("find the button in the boss menu"), 1200);
        }
        // This button shows no action in the client, so a plain click on it is the only way.
        String action = firstAction(accept);
        boolean clicked = !action.isEmpty() ? accept.interact(action)
                : Mouse.click(accept.center().x, accept.center().y, Mouse.Button.LEFT);
        if (!clicked || !sleepUntil(() -> !Widgets.isOpen(MENU) || !nearLobby(), 5000)) {
            return retry(I18n.tr("accept the boss menu"), 1200);
        }
        return 1200;
    }

    // ------------------------------------------------------------------ reward potions

    /** The potions of the Nightmare Zone have a space in their name: "Overload (4)". */
    private static boolean isNz(Item i, String name) {
        return i.name() != null && i.name().toLowerCase(Locale.ROOT).startsWith(name + " (");
    }

    private static int nzDoses(String name) {
        int sum = 0;
        for (Item i : Inventory.items()) {
            if (isNz(i, name)) {
                sum += Plan.doses(i.name());
            }
        }
        return sum;
    }

    private static String firstAction(Widget w) {
        return w.actions().stream().filter(a -> a != null && !a.isBlank()).findFirst().orElse("");
    }

    private int buy(int buyO, int buyA) {
        int cost = Plan.cost(buyO, buyA);
        if (cost > points()) {
            return end(I18n.tr("not enough points for the potions (%s): set Phase to AUTO or START", Overlay.thousands(cost)));
        }
        setStatus(I18n.tr("Buying potions (%s points)", Overlay.thousands(cost)));
        if (!Widgets.isOpen(SHOP)) {
            GameObject chest = Objects.query().withId(CHEST).nearest();
            if (chest == null || !chest.interact("Search")) {
                return retry(I18n.tr("open the rewards chest"), 1200);
            }
            sleepUntil(() -> Widgets.isOpen(SHOP) || BankPin.isOpen(), 9000);
            if (BankPin.isOpen()) {
                BankPin.enter();
            }
            if (!sleepUntil(() -> Widgets.isOpen(SHOP), 5000)) {
                return retry(I18n.tr("open the rewards chest"), 1200);
            }
        }
        if (!Widgets.isVisible(SHOP, SHOP_BENEFITS)) {
            Widget tab = Widgets.withText(SHOP, "Benefits");
            if (tab == null || !Interact.leftClickAt(tab.center(), firstAction(tab), "", 6)
                    || !sleepUntil(() -> Widgets.isVisible(SHOP, SHOP_BENEFITS), 3000)) {
                return retry(I18n.tr("open the Benefits tab"), 1200);
            }
        }
        boolean ok = (buyO == 0 || buyDoses("overload", V_OVERLOAD_STORED, buyO))
                && (buyA == 0 || buyDoses("absorption", V_ABSORB_STORED, buyA));
        Keyboard.press(Keyboard.ESCAPE);
        sleepUntil(() -> !Widgets.isOpen(SHOP), 3000);
        return ok ? done(600) : retry(I18n.tr("buy potions"), 1200);
    }

    /** Only buys from an entry with the right name, so points never go to something else. */
    private boolean buyDoses(String name, int stored, int doses) {
        Widget item = null;
        for (Widget w : Widgets.children(SHOP, SHOP_BENEFITS)) {
            if (w.plainName() != null && w.plainName().toLowerCase(Locale.ROOT).contains(name) && w.hasAction("Buy-X")) {
                item = w;
                break;
            }
        }
        int before = varbit(stored);
        int amount = Math.min(doses, Plan.BARREL_MAX - before);
        if (item == null || !item.interact("Buy-X") || !Interact.enterAmount(amount, 5000)) {
            return false;
        }
        boolean bought = sleepUntil(() -> varbit(stored) >= before + amount, 5000);
        info("Bought %d of %d doses of %s, %s points left", varbit(stored) - before, amount, name, Overlay.thousands(points()));
        return bought;
    }

    /** The barrel asks "How many doses of ... will you withdraw?", which Interact.enterAmount does not recognise. */
    private static boolean dosesPrompt(String name) {
        return Widgets.find(CHATBOX, w -> {
            String text = w.isVisible() && w.plainText() != null ? w.plainText().toLowerCase(Locale.ROOT) : "";
            return text.contains("how many doses") && text.contains(name);
        }) != null;
    }

    private int take(int barrel, String name, int doses) {
        setStatus(I18n.tr("Taking %s from the barrel", name));
        if (Inventory.emptySlots() < (doses + 3) / 4) {
            return end(I18n.tr("no room in the inventory for %s", name));
        }
        int before = nzDoses(name);
        if (!dosesPrompt(name)) {
            GameObject o = Objects.query().withId(barrel).nearest();
            if (o == null || !o.interact("Take") || !sleepUntil(() -> dosesPrompt(name), 8000)) {
                return retry(I18n.tr("take %s from the barrel", name), 1200);
            }
        }
        sleep(350, 700);
        Keyboard.typeAndEnter(String.valueOf(doses));
        return sleepUntil(() -> nzDoses(name) >= before + doses, 5000) ? done(600)
                : retry(I18n.tr("take %s from the barrel", name), 1200);
    }

    // ------------------------------------------------------------------ bank

    private int prepare(Mode mode) {
        if (mode == Mode.START && !Prayer.isAvailable(Prayer.PROTECT_FROM_MELEE)) {
            return end(I18n.tr("the start phase needs Protect from Melee (Prayer 43)"));
        }
        if (Equipment.slot(Equipment.Slot.WEAPON) == null) {
            return end(I18n.tr("no weapon worn: put on the gear you want to use first"));
        }
        WorldPoint me = Players.position();
        if (!Bank.isOpen()) {
            BankLocation loc = BankLocation.nearestByPath(me, true);
            if (loc == null) {
                loc = BankLocation.YANILLE;
            }
            if (me.distanceTo(loc.tile()) > 8) {
                setStatus(I18n.tr("Walking to the bank"));
                return Walker.walkTo(loc.tile(), 4, Walker.config(), 600_000) == Walker.WalkResult.ARRIVED ? 600
                        : retry(I18n.tr("walk to the bank"), 1200);
            }
            setStatus(I18n.tr("Opening the bank"));
            Bank.open();
            return sleepUntil(Bank::isOpen, 5000) ? 300 : retry(I18n.tr("open the bank"), 1200);
        }
        setStatus(I18n.tr("Taking supplies"));
        Bank.depositAllKeeping(i -> isNz(i, "overload") || isNz(i, "absorption"));
        if (mode == Mode.START) {
            int left = restores;
            left -= withdraw("Super restore(4)", left);
            left -= withdraw("Prayer potion(4)", left);
            if (left == restores) {
                return end(I18n.tr("no Super restore(4) or Prayer potion(4) in the bank for the start phase"));
            }
            withdraw(boostPotion().base() + "(4)", boostPotions);
            withdraw(foodName, food);
        } else {
            boolean harm = withdraw(ORB, 1) > 0 || Bank.contains(ROCK_CAKE) && Bank.withdrawXAndWait(ROCK_CAKE, 1);
            if (!harm) {
                Log.warn(I18n.tr("No Locator orb or Dwarven rock cake in the bank: without 1 HP the absorptions run out much faster"));
            }
            if (withdraw("Prayer potion(4)", 1) == 0) {
                withdraw("Super restore(4)", 1);
            }
            if (!Equipment.isWearing(ICE_GLOVES)) {
                Log.warn(I18n.tr("You are not wearing ice gloves: you need them if you fight Fareed with ranged or melee"));
            }
        }
        Bank.close();
        sleepUntil(() -> !Bank.isOpen(), 2500);
        prepared = true;
        preparedFor = mode;
        info("Ready for phase %s with %s", mode, style());
        return done(600);
    }

    private static int withdraw(String name, int amount) {
        int n = Math.min(Math.min(amount, Bank.quantity(name)), Inventory.emptySlots());
        return n > 0 && Bank.withdrawXAndWait(name, n) ? n : 0;
    }

    // ------------------------------------------------------------------ in the dream

    private int dream() {
        long now = System.currentTimeMillis();
        int current = varbit(V_CURRENT);
        if (current != lastPoints) {
            lastPoints = current;
            lastPointsAt = now;
            markProgress();
        }
        report(now, current);
        if (!leaving) {
            if (now - lastPointsAt > NO_POINTS_MS) {
                fail(I18n.tr("no points for 5 minutes (out of ammunition or runes, or broken gear?)"));
            }
            String why = stopReason != null ? stopReason : leaveWhy(current);
            if (why != null) {
                leaving = true;
                leaveReason = why;
                leavingSince = now;
                info("Leaving the dream: %s", why);
            }
        } else if (now - leavingSince > LEAVE_MS) {
            return end(I18n.tr("could not leave the dream (%s)", leaveReason));
        }
        if (preparedFor == Mode.START) {
            if (startPhase(now)) {
                return 150;
            }
        } else if (!leaving && absorbPhase(now)) {
            return 150;
        }
        if (leaving) {
            return leave();
        }
        if (!Combat.isAutoRetaliateOn() && !stuck("auto retaliate", "", 4)) {
            Combat.setAutoRetaliate(true);
            return 600;
        }
        if (powerUps && powerUp(now)) {
            return 600;
        }
        if (toCenter(now)) {
            return 300;
        }
        attack(now);
        return 250;
    }

    /** Something does not work: leave the dream and stop, instead of trying forever. */
    private void fail(String why) {
        if (stopReason == null) {
            stopReason = why;
        }
    }

    private void report(long now, int current) {
        if (now - lastReport < 300_000) {
            return;
        }
        lastReport = now;
        info("%s points this dream, %s per hour, %d overload and %d absorption doses left", Overlay.thousands(current),
                Overlay.perHour(current - entryPoints, now - insideSince), nzDoses("overload"), nzDoses("absorption"));
    }

    private String leaveWhy(int current) {
        if (points() + current >= goal) {
            return I18n.tr("goal reached");
        }
        if (current >= Plan.DREAM_LIMIT) {
            return I18n.tr("close to the maximum per dream");
        }
        if (preparedFor == Mode.START) {
            if (phase == Phase.AUTO && points() + current >= loadCost() + 10_000) {
                return I18n.tr("enough points for overloads and absorptions");
            }
            if (restoreDoses() == 0 && Prayer.points() < 5) {
                return I18n.tr("out of prayer");
            }
        } else if (nzDoses("absorption") == 0 && varbit(V_ABSORB) < 60) {
            return I18n.tr("out of absorptions");
        }
        return null;
    }

    /** In the middle all bosses and power-ups are in reach. In a fight only go back when far off: walking costs shots. */
    private boolean toCenter(long now) {
        WorldPoint me = Players.position();
        if (me == null || centerMissed >= 5 || now - lastCenter < 2500) {
            return false;
        }
        if (center == null) {
            if (centerTried >= 5) {
                return false;
            }
            centerTried++;
            lastCenter = now;
            Collision.Map map = Collision.map(me.plane());
            int[] c = map == null ? null : Plan.center(me.x(), me.y(), (x, y, dx, dy) -> map.canMove(x, y, dx, dy));
            if (c == null) {
                return false;
            }
            center = new WorldPoint(c[0], c[1], me.plane());
        }
        Npc target = PvmCombat.target();
        boolean fighting = target != null && !target.isDead();
        if (me.distanceTo(center) <= (fighting ? 7 : 3) || fighting && now - lastCenter < 15_000) {
            return false;
        }
        lastCenter = now;
        setStatus(I18n.tr("Walking to the middle"));
        targetIndex = -1;
        boolean arrived = Walking.walkToward(center) != null && sleepUntil(() -> {
            WorldPoint p = Players.position();
            return p != null && p.distanceTo(center) <= 3;
        }, 6000);
        centerMissed = arrived ? 0 : centerMissed + 1;
        return true;
    }

    /** Protect from Melee, prayer potions, boost potion and food. */
    private boolean startPhase(long now) {
        if (now - lastPrayer > 1500 && Prayer.points() > 0) {
            if (Prayer.isActive(Prayer.PROTECT_FROM_MELEE)) {
                worked("protect");
            } else {
                if (stuck("protect", "", MAX_TRIES)) {
                    fail(I18n.tr("Protect from Melee could not be turned on"));
                    return false;
                }
                lastPrayer = now;
                Prayer.toggle(Prayer.PROTECT_FROM_MELEE, true);
                return true;
            }
            if (offensivePrayer && offensivePrayerWorks) {
                for (Prayer p : Prayer.bestOffensive(style())) {
                    if (Prayer.isActive(p)) {
                        worked("offensive prayer");
                    } else if (stuck("offensive prayer", "", MAX_TRIES)) {
                        offensivePrayerWorks = false;
                    } else {
                        lastPrayer = now;
                        Prayer.toggle(p, true);
                        return true;
                    }
                }
            }
        }
        if (Prayer.points() * 100 / Math.max(1, Skills.realLevel(Skill.PRAYER)) < 28 && restoreDoses() > 0
                && restorePrayer(now)) {
            return true;
        }
        if (Health.percent() < eatBelow && now - lastBite > 1900 && Inventory.contains(foodName)
                && !stuck("eat", Inventory.count(foodName), MAX_TRIES)) {
            lastBite = now;
            Inventory.interact(foodName, "Eat");
            targetIndex = -1;
            return true;
        }
        Potions.Potion boost = boostPotion();
        Skill skill = boostSkill();
        int doses = Potions.doses(boost);
        return doses > 0 && Skills.level(skill) < Skills.realLevel(skill) + (skill == Skill.MAGIC ? 2 : 4)
                && sip(now, "boost", doses, () -> Potions.drink(boost));
    }

    /** From the weapon the player wears; the script changes neither the gear nor the attack style. */
    private static AttackStyle style() {
        Item weapon = Equipment.slot(Equipment.Slot.WEAPON);
        AttackStyle style = weapon == null || weapon.name() == null ? null : AttackStyle.ofWeaponName(weapon.name());
        return style == null ? AttackStyle.MELEE : style;
    }

    private static Potions.Potion boostPotion() {
        return switch (style()) {
            case RANGED -> Potions.Potion.RANGING;
            case MAGIC -> Potions.Potion.MAGIC;
            default -> Potions.Potion.SUPER_COMBAT;
        };
    }

    private static Skill boostSkill() {
        return switch (style()) {
            case RANGED -> Skill.RANGED;
            case MAGIC -> Skill.MAGIC;
            default -> Skill.STRENGTH;
        };
    }

    private static int restoreDoses() {
        return Potions.doses(Potions.Potion.SUPER_RESTORE) + Potions.doses(Potions.Potion.PRAYER);
    }

    private boolean restorePrayer(long now) {
        return sip(now, "restore", restoreDoses(),
                () -> Potions.drink(Potions.Potion.SUPER_RESTORE, Potions.Potion.PRAYER));
    }

    private boolean sip(long now, String what, int doses, BooleanSupplier drink) {
        if (now - lastSip < 1900 || stuck(what, doses, MAX_TRIES)) {
            return false;
        }
        lastSip = now;
        return drink.getAsBoolean();
    }

    /** Overload, absorption, 1 HP and Rapid Heal. */
    private boolean absorbPhase(long now) {
        int hp = Skills.level(Skill.HITPOINTS);
        int absorb = varbit(V_ABSORB);
        if (absorb < absorbBelow) {
            filling = true;
        } else if (absorb >= 900) {
            filling = false;
        }
        if (filling && nzDoses("absorption") > 0) {
            if (now - lastDose < 700) {
                return true;
            }
            lastDose = now;
            if (stuck("absorption", nzDoses("absorption"), 10)) {
                fail(I18n.tr("drinking absorption does not work"));
                return false;
            }
            setStatus(I18n.tr("Drinking absorption (%d)", absorb));
            drinkNz("absorption");
            return true;
        }
        boolean active = overloadActive(now);
        if (!active && nzDoses("overload") > 0 && hp > 50) {
            if (stuck("overload", nzDoses("overload"), 8)) {
                fail(I18n.tr("drinking an overload does not work"));
                return false;
            }
            setStatus(I18n.tr("Drinking an overload"));
            if (drinkNz("overload")) {
                lastOverload = now;
            }
            return true;
        }
        // An overload deals its 50 damage in steps: lowering hitpoints before it is done would kill us.
        boolean settled = now - lastOverload > 12_000;
        boolean mayHarm = settled && (active || nzDoses("overload") == 0 || hp <= 50);
        if (mayHarm && hp > 1 && absorb > 50 && now > nextHarm) {
            Item orb = Inventory.get(ORB);
            Item cake = Inventory.get(ROCK_CAKE);
            if (orb != null || cake != null) {
                if (stuck("harm", hp, 8)) {
                    worked("harm");
                    nextHarm = now + 60_000;
                    return false;
                }
                nextHarm = now + 1300;
                setStatus(I18n.tr("Lowering hitpoints to 1 (%d)", hp));
                if (orb != null) {
                    Inventory.interact(orb, "Feel");
                } else {
                    Inventory.interact(cake, "Guzzle");
                }
                return true;
            }
        }
        // Turning Rapid Heal on and off resets the regeneration timer, so we stay at 1.
        if (now > nextFlick && hp <= 5 && Prayer.isAvailable(Prayer.RAPID_HEAL)) {
            if (Prayer.points() <= 0) {
                nextFlick = now + 20_000;
                return restoreDoses() > 0 && restorePrayer(now);
            }
            nextFlick = now + random(40_000, 52_000);
            Prayer.toggle(Prayer.RAPID_HEAL, true);
            sleep(200, 450);
            Prayer.toggle(Prayer.RAPID_HEAL, false);
            return true;
        }
        if (now - lastPrayer > 3000 && Prayer.isActive(Prayer.RAPID_HEAL) && !stuck("rapid heal", nextFlick, 4)) {
            lastPrayer = now;
            Prayer.toggle(Prayer.RAPID_HEAL, false);
            return true;
        }
        return false;
    }

    private boolean overloadActive(long now) {
        if (varbit(V_OVERLOAD_LEFT) > 0) {
            overloadVarSeen = true;
            return true;
        }
        // Without the game's own timer go by the clock: an overload lasts 5 minutes.
        return lastOverload > 0 && now - lastOverload < (overloadVarSeen ? 15_000 : 305_000);
    }

    private static boolean drinkNz(String name) {
        Item best = null;
        for (Item i : Inventory.items()) {
            if (isNz(i, name) && (best == null || Plan.doses(i.name()) < Plan.doses(best.name()))) {
                best = i;
            }
        }
        return best != null && Inventory.interact(best, "Drink");
    }

    private boolean powerUp(long now) {
        if (now - lastPowerUp < 4000) {
            return false;
        }
        GameObject o = Objects.query().withId(POWER_UPS).nearest();
        if (o == null || stuck("power-up", o.id() + " " + o.position(), 3)) {
            return false;
        }
        lastPowerUp = now;
        setStatus(I18n.tr("Taking a power-up"));
        targetIndex = -1;
        String option = o.options().stream().filter(a -> a != null && !a.isBlank()).findFirst().orElse("Activate");
        if (o.interact(option)) {
            sleepUntil(() -> !Objects.query().withId(o.id()).exists(), 6000);
            return true;
        }
        return Walking.walkToward(o.position()) != null;
    }

    private void attack(long now) {
        Npc target = PvmCombat.target();
        if (target != null && !target.isDead()) {
            setStatus(I18n.tr("Fighting %s", target.name()));
            worked("attack");
            if (target.index() != targetIndex || target.healthPercent() != targetHp) {
                targetIndex = target.index();
                targetHp = target.healthPercent();
                targetChanged = now;
                return;
            }
            if (now - targetChanged < 25_000) {
                return;
            }
            // Some bosses cannot be damaged for a while.
            info("No damage on %s, trying another one", target.name());
            ignored.put(target.index(), now + 45_000);
            targetIndex = -1;
        }
        if (now - lastAttack < 1500) {
            return;
        }
        ignored.values().removeIf(until -> until < now);
        Npc next = Npcs.query().withOption("Attack")
                .where(n -> !n.isDead() && !ignored.containsKey(n.index())).nearest();
        if (next == null) {
            setStatus(I18n.tr("Waiting for bosses"));
            return;
        }
        if (stuck("attack", next.index(), MAX_TRIES)) {
            ignored.put(next.index(), now + 45_000);
            worked("attack");
            return;
        }
        lastAttack = now;
        setStatus(I18n.tr("Attacking %s", next.name()));
        if (next.interact("Attack")) {
            targetChanged = now;
        } else {
            Walking.walkToward(next.position());
        }
    }

    /** Bounded by LEAVE_MS in dream(). */
    private int leave() {
        setStatus(I18n.tr("Leaving the dream: %s", leaveReason));
        if (Dialogue.isOpen()) {
            if (Dialogue.hasOptions()) {
                Dialogue.selectOption("Yes");
            } else if (Dialogue.canContinue()) {
                Dialogue.continueDialog();
            }
            sleepUntil(this::nearLobby, 3000);
            return 600;
        }
        GameObject vial = Objects.query().withId(ARENA_VIAL).nearest();
        if (vial == null) {
            return 600;
        }
        if (vial.interact("Drink")) {
            sleepUntil(() -> nearLobby() || Dialogue.isOpen(), 7000);
        } else {
            Walking.walkToward(vial.position());
            sleep(1200, 1800);
        }
        return 300;
    }

    // ------------------------------------------------------------------ helpers

    private int end(String why) {
        Log.warn(I18n.tr("Stopped: %s", why));
        setStatus(I18n.tr("Stopped: %s", why));
        stop();
        return -1;
    }

    private static void info(String text, Object... args) {
        Log.info(I18n.tr(text, args));
    }
}
