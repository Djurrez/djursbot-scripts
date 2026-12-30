package community.valetotems;

import djurs.api.Bank;
import djurs.api.BankCache;
import djurs.api.BankLocation;
import djurs.api.Chat;
import djurs.api.Combat;
import djurs.api.Dialogue;
import djurs.api.Energy;
import djurs.api.GrandExchange;
import djurs.api.Interfaces;
import djurs.api.Inventory;
import djurs.api.Log;
import djurs.api.Minimap;
import djurs.api.Npcs;
import djurs.api.Objects;
import djurs.api.Players;
import djurs.api.Production;
import djurs.api.Quests;
import djurs.api.Skills;
import djurs.api.Vars;
import djurs.api.Walking;
import djurs.api.XpTracker;
import djurs.api.model.GameObject;
import djurs.api.model.GeOffer;
import djurs.api.model.Item;
import djurs.api.model.Npc;
import djurs.api.model.Player;
import djurs.api.model.Skill;
import djurs.coords.WorldPoint;
import djurs.script.Option;
import djurs.script.Overlay;
import djurs.script.Script;
import djurs.script.ScriptManifest;
import djurs.script.Wait;
import djurs.walker.Path;
import djurs.walker.PlayerState;
import djurs.walker.TransportType;
import djurs.walker.Walker;
import djurs.walker.WalkerConfig;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Vale Totems: travels to Auburnvale, does the miniquest if needed, then builds, carves and decorates the eight totems
 * clockwise, fletching the decorations on the way. Every step is derived from the game state, so it can start anywhere.
 */
@ScriptManifest(name = "Vale Totems", version = "0.13.1", author = "Jaco",
        description = "Builds, carves and decorates the Vale Totems")
public class ValeTotems extends Script {

    private static final int KNIFE = 946;
    private static final int VARROCK_TELEPORT = 8007;
    private static final int COINS = 995;
    private static final int[] RINGS_OF_WEALTH = {11988, 11986, 11984, 11982, 11980};   // 1 to 5 charges, lowest first
    private static final int OFFER_DONE = 5;
    private static final int MAX_OFFER_MS = 300_000;
    private static final int MAX_OFFERINGS = 14_000;        // claim before building from here
    private static final int[] TRAIL_HALVES = {57115, 57116};
    private static final int TRAIL_BONUS = 17608;           // build/carve actions left with 15% extra xp
    private static final int[] SITE_BUFFS = {17347, 17348, 17351, 17352, 17353, 17605, 17606, 17607};   // site 1 to 8
    private static final int ENT_TO_SITE = 14636;           // ent walking to site 1; the next IDs are sites 2 to 8
    private static final int TRAIL_GAP = 8;
    private static final int MAX_DETOUR = 5;                // extra tiles a trail may cost, under 2 s of running
    private static final int TRAIL_CLOSE = 9;               // too short a walk to fletch on
    private static final int TRAIL_MEMORY_MS = 90_000;
    private static final int SITES_PER_TRIP = 4;
    private static final int LOGS_PER_SITE = 5;
    private static final int EXTRA_BOWS = 4;                // made on the same stretch, for a shorter one later
    private static final int SPARE_LOGS = 2;                // for a bow that is made just before an interruption
    private static final int LOGS_PER_TRIP = 20;            // four sites, five logs each
    private static final String QUEST = "Vale Totems";
    private static final int[] RANULPH = {14576, 14577, 14578};
    private static final int[] ISADORA = {14579, 14580};
    private static final WorldPoint RANULPH_TILE = new WorldPoint(1366, 3368, 0);
    private static final int BROKEN_CHAT = 17228;
    private static final int CARVE_CHAT = 17229;
    private static final int DECORATE_CHAT = 17230;
    private static final int STRANGE_FRUIT = 464;           // restores 30% run energy
    private static final int FRUIT_PER_TRIP = 3;
    private static final int REACH = 6;
    private static final int WALK_TIMEOUT_MS = 600_000;
    private static final int DIALOGUE_GAP_MS = 3000;
    private static final int MAX_CUTSCENE_MS = 180_000;
    private static final int MAX_FAILURES = 8;
    private static final int MAX_SITE_FAILURES = 4;

    @Option(label = "Upgrade logs automatically",
            description = "Uses the best logs your Fletching level allows and the bank has; off = always the logs below")
    boolean autoUpgrade = true;

    @Option(label = "Logs", description = "Wood for the totems and their decorations when automatic upgrading is off")
    Wood wood = Wood.YEW;

    @Option(label = "Use ent trails",
            description = "Turns aside for ent trails near the route: 15% more xp and double offerings from that ent")
    boolean useTrails = true;

    @Option(label = "Restock logs from the Grand Exchange",
            description = "On: buys more logs when the bank runs out; off: uses only the bank and stops when it is empty")
    boolean restockFromExchange = true;

    @Option(label = "Logs per purchase", min = 25, max = 5000,
            description = "How many logs to buy each time the bank runs out")
    int buyLogs = 600;

    @Option(label = "Most to spend per purchase", unit = "gp", min = 1000, max = 5000000,
            description = "Never offers more than this in total; stops if the logs cost more")
    int buyMax = 750_000;

    @Option(label = "Restore run energy below", unit = "%", min = 0, max = 90,
            description = "Eats strange fruit or drinks energy potions below this run energy; 0 = never")
    int energyBelow = 40;

    @Option(label = "Stop at level", unit = "level", min = 0, max = 99,
            description = "Stops once this Fletching level is reached; 0 = never")
    int stopAt = 0;

    @Option(label = "Stop after totems", min = 0, max = 100000, description = "0 = no limit")
    int maxTotems = 0;

    private final XpTracker xp = new XpTracker().only(Skill.FLETCHING);
    private final Map<Site, Integer> siteFailures = new EnumMap<>(Site.class);
    private final Map<WorldPoint, Long> usedTrails = new HashMap<>();
    private int routeIndex;
    private boolean routeKnown;
    private int failures;       // failed actions in a row, reset by Fletching xp or an arrival
    private int lastXp;
    private long cutsceneSince;
    private long lastDialogue;
    private volatile int totems;
    private volatile int trails;
    private volatile String target = "-";
    private boolean buying;             // on a trip to the Grand Exchange
    private boolean bought;             // logs collected, change still to bank
    private boolean upgrading;          // buying better logs while the bank still has usable ones
    private boolean upgradeFailed;      // carry on with the logs in the bank
    private Site stockedFor;            // site the last bank visit was for
    private boolean funded;             // carries all the coins this purchase can get
    private long offerSince;
    private volatile Wood active;       // wood of the current trip

    @Override
    public void onStart() {
        siteFailures.clear();
        routeKnown = false;
        failures = 0;
        lastXp = 0;
        buying = false;
        bought = false;
        funded = false;
        upgrading = false;
        upgradeFailed = false;
        stockedFor = null;
        offerSince = 0;
        active = null;
        lastDialogue = 0;
        cutsceneSince = 0;
        totems = 0;
        trails = 0;
        usedTrails.clear();
        xp.reset();
    }

    @Override
    public int loop() {
        Player me = Players.local();
        int fletching = Skills.realLevel(Skill.FLETCHING);
        if (me == null || fletching <= 0) {
            return 1000;                                    // not loaded yet
        }
        if (stopAt > 0 && fletching >= stopAt) {
            return finish("reached Fletching level " + fletching);
        }
        if (active == null) {
            active = firstWood(fletching);
        }
        if (fletching < active.level) {
            return finish(active + " needs Fletching " + active.level);
        }
        int xpNow = Skills.xp(Skill.FLETCHING);
        if (xpNow > lastXp) {
            lastXp = xpNow;
            failures = 0;
        }
        if (failures >= MAX_FAILURES) {
            return finish(MAX_FAILURES + " failed actions in a row, last: " + status());
        }
        if (maxTotems > 0 && totems >= maxTotems) {
            return finish("finished " + totems + " totems");
        }
        if (inCutscene(me.position())) {
            return cutscene();
        }
        cutsceneSince = 0;
        // Never fight back: a skiller must not gain combat experience.
        if (Combat.isAutoRetaliateOn()) {
            setStatus("Turning auto retaliate off");
            return result(Combat.setAutoRetaliate(false) && sleepUntil(() -> !Combat.isAutoRetaliateOn(), 3000));
        }
        if (Dialogue.isOpen() && !Production.isOpen()) {
            int wait = dialogue();
            if (wait > 0) {
                return wait;
            }
        }
        if (buying) {
            return buyTrip(me, fletching);
        }
        if (!inValley(me.position())) {
            return travel(me);
        }
        Quests.State quest = Quests.state(Quests.byName(QUEST));
        if (quest == Quests.State.UNKNOWN) {
            setStatus("Waiting for quest data");
            return 1000;
        }
        return quest == Quests.State.FINISHED ? totemRound(me, fletching) : miniquest(me, fletching);
    }

    // ------------------------------------------------------------------ travel

    private static boolean inValley(WorldPoint p) {
        return p.x() >= 1330 && p.x() <= 1500 && p.y() >= 3250 && p.y() <= 3400;
    }

    /** Cutscenes play on a temporary copy of the map, with coordinates far outside the normal world. */
    private static boolean inCutscene(WorldPoint p) {
        return p.x() >= 6400 || Walker.inInstance();
    }

    private int cutscene() {
        if (cutsceneSince == 0) {
            cutsceneSince = System.currentTimeMillis();
        }
        if (System.currentTimeMillis() - cutsceneSince > MAX_CUTSCENE_MS) {
            return finish("a cutscene did not end");
        }
        int wait = Dialogue.isOpen() ? dialogue() : 0;
        if (wait > 0) {
            return wait;
        }
        setStatus("Waiting for a cutscene");
        return 600;
    }

    private int travel(Player me) {
        // A Varrock tablet lands on a guarded road to the boat; the alternatives pass the dark wizards south of the city.
        boolean mainland = me.position().x() > 2000;
        boolean varrockEast = me.position().distanceTo2D(new WorldPoint(3245, 3420, 0)) < 60;
        if (mainland && !varrockEast && !Inventory.contains(VARROCK_TELEPORT)
                && BankCache.known() && BankCache.contains(VARROCK_TELEPORT)) {
            setStatus("Fetching a teleport");
            return withdraw(me, VARROCK_TELEPORT, 1);
        }
        if (Bank.isOpen()) {
            return result(Bank.close());
        }
        setStatus("Travelling to Auburnvale");
        return walk(BankLocation.AUBURNVALE.tile(), 3);
    }

    /** Default settings plus the Mountain Guide; no shopping, and no Chronicle because it lands near dark wizards. */
    private static WalkerConfig walkerConfig() {
        return Walker.config().enable(TransportType.NPC).withSupplyTrips(false).withTravelStock(false)
                .withTransportFilter(t -> t.displayInfo() == null || !t.displayInfo().contains("Chronicle"));
    }

    private int walk(WorldPoint tile, int distance) {
        restoreEnergy();
        Energy.ensureRun(20);
        Walker.WalkResult r = Walker.walkTo(tile, distance, walkerConfig(), WALK_TIMEOUT_MS);
        if (r == Walker.WalkResult.ARRIVED) {
            markProgress();
            failures = 0;
            return Wait.reactionMs();
        }
        Log.warn("Walk to " + tile + " ended with " + r);
        return result(false);
    }

    // ------------------------------------------------------------------ banking

    private int openNearestBank(Player me) {
        BankLocation bank = BankLocation.nearestByPath(me.position(), true);
        if (bank == null) {
            return result(false);
        }
        if (me.position().distanceTo(bank.tile()) > REACH) {
            return walk(bank.tile(), 3);
        }
        return result(Bank.open() && sleepUntil(() -> Bank.count() > 0, 3000));
    }

    private int withdraw(Player me, int itemId, int needed) {
        if (!Bank.isOpen() || Bank.count() == 0) {
            return openNearestBank(me);
        }
        if (Bank.quantity(itemId) + Inventory.quantity(itemId) < needed) {
            return finish("not enough of item " + itemId + " in the bank");
        }
        return result(Bank.setWithdrawNoted(false) && Bank.withdrawDeficit(itemId, needed));
    }

    /** Items for one trip; keeps decorations that are already made. */
    private int restock(Player me, Site.State site, int fletching) {
        setStatus("Restocking");
        if (!Bank.isOpen() || Bank.count() == 0) {
            return openNearestBank(me);
        }
        Wood next = nextWood(site, fletching);
        // Better logs are worth a trip as soon as the level allows them, but a started totem only takes its own wood.
        Wood best = buyWood(fletching);
        boolean upgrade = next != null && autoUpgrade && restockFromExchange && !upgradeFailed && !site.built()
                && best.level > next.level && stock(best) < LOGS_PER_TRIP;
        if (next == null || upgrade) {
            if (!restockFromExchange) {
                return finish("no usable logs left in the bank");
            }
            Log.info((upgrade ? "Upgrading to " + best : "Out of") + " logs: buying " + buyLogs + " at the Grand Exchange");
            upgrading = upgrade;
            buying = true;
            bought = false;
            funded = false;
            offerSince = 0;
            return Wait.reactionMs();
        }
        if (next != active) {
            Log.info("Logs for this trip: " + next);
            active = next;
        }
        if (!Inventory.onlyContains(this::belongs)) {
            return result(Bank.depositAllExcept(this::belongs, 3000));
        }
        if (!Inventory.contains(KNIFE)) {
            return withdraw(me, KNIFE, 1);
        }
        // Logs go last: with them the trip counts as ready.
        if (Energy.percent() < energyBelow + 20 && energyBelow > 0 && !hasEnergyItem()) {
            if (Bank.quantity(STRANGE_FRUIT) > 0) {
                return withdraw(me, STRANGE_FRUIT, Math.min(FRUIT_PER_TRIP, Bank.quantity(STRANGE_FRUIT)));
            }
            Item potion = Bank.items().stream().filter(ValeTotems::isPotion).filter(i -> i.quantity() > 0)
                    .max(Comparator.comparingInt(Energy::doses)).orElse(null);
            if (potion != null) {
                return withdraw(me, potion.id(), 1);
            }
        }
        // Enough to reach the next bank on the route (after sites 4 and 8), so a trip never ends halfway.
        int sites = sitesLeftInTrip();
        int wanted = Math.max(LOGS_PER_TRIP, sites * LOGS_PER_SITE - decorations() + SPARE_LOGS);
        int offeringSlot = Inventory.contains(ValeTotems::isOffering) ? 0 : 1;
        int room = Inventory.emptySlots() + Inventory.count(active.logId) - offeringSlot;
        int logs = Math.min(stock(active), Math.min(wanted, room));
        if (Inventory.count(active.logId) < logs) {
            // With the offerings stack already there, no slot has to stay free: "All" is one click, the same every time.
            if (offeringSlot == 0 && Bank.quantity(active.logId) > room) {
                int before = Inventory.count(active.logId);
                return result(Bank.setWithdrawNoted(false) && (Bank.quantityType() == 4 || Bank.setDefaultQuantity("All"))
                        && Bank.withdrawAll(active.label + " logs")
                        && sleepUntil(() -> Inventory.count(active.logId) > before, 3000));
            }
            return withdraw(me, active.logId, logs);
        }
        stockedFor = Site.values()[routeIndex];
        return result(Bank.close());
    }

    /** The wood to start with: logs already carried, otherwise the setting or the best in the last seen bank. */
    private Wood firstWood(int fletching) {
        Wood[] all = Wood.values();
        for (int i = all.length - 1; i >= 0; i--) {
            if (fletching >= all[i].level && Inventory.contains(all[i].logId) && (autoUpgrade || all[i] == wood)) {
                return all[i];
            }
        }
        for (int i = all.length - 1; autoUpgrade && i >= 0; i--) {
            if (fletching >= all[i].level && BankCache.quantity(all[i].logId) >= LOGS_PER_TRIP) {
                return all[i];
            }
        }
        return wood;
    }

    /** The wood for the next trip, with the bank open; null when nothing usable is left. */
    private Wood nextWood(Site.State s, int fletching) {
        Wood[] all = Wood.values();
        if (s.built() && !s.done() && s.base() <= all.length) {     // a started totem only takes its own wood
            Wood started = all[s.base() - 1];
            if (fletching >= started.level && stock(started) >= LOGS_PER_SITE) {
                return started;
            }
        }
        if (!autoUpgrade) {
            return stock(wood) >= LOGS_PER_SITE ? wood : null;
        }
        for (int minimum : new int[]{LOGS_PER_TRIP, LOGS_PER_SITE}) {
            for (int i = all.length - 1; i >= 0; i--) {
                if (fletching >= all[i].level && stock(all[i]) >= minimum) {
                    return all[i];
                }
            }
        }
        return null;
    }

    private static int stock(Wood w) {
        return Bank.quantity(w.logId) + Inventory.count(w.logId);
    }

    /** Sites from the current one up to the next bank on the route. */
    private int sitesLeftInTrip() {
        return SITES_PER_TRIP - routeIndex % SITES_PER_TRIP;
    }

    private boolean belongs(Item i) {
        return i.is(KNIFE, active.logId, STRANGE_FRUIT) || active.isDecoration(i.name())
                || isOffering(i) || isPotion(i);
    }

    private static boolean isOffering(Item i) {
        return i.name() != null && i.name().toLowerCase().contains("vale offerings");
    }

    /** Every potion that restores run energy; the API does not know the extreme ones. */
    private static boolean isPotion(Item i) {
        return Energy.isEnergyPotion(i) || i.name() != null && i.name().startsWith("Extreme energy");
    }

    private static boolean hasEnergyItem() {
        return Inventory.contains(i -> i.is(STRANGE_FRUIT) || isPotion(i));
    }

    /** Tops up run energy before a walk. Not having anything for it is fine: then it walks. */
    private void restoreEnergy() {
        for (int i = 0; i < 2 && Energy.percent() < energyBelow && !Bank.isOpen(); i++) {
            int before = Energy.percent();
            Item fruit = Inventory.get(STRANGE_FRUIT);
            Item potion = Inventory.get(ValeTotems::isPotion);
            boolean used = fruit != null ? Inventory.interact(fruit, "Eat")
                    : potion != null && Inventory.interact(potion, "Drink");
            if (!used || !sleepUntil(() -> Energy.percent() > before + 5, 3000)) {
                return;
            }
        }
    }

    private int decorations() {
        return Inventory.count(i -> active.isDecoration(i.name()));
    }

    private boolean canServe(Site.State s) {
        int spareLogs = Inventory.count(active.logId) - s.logsNeeded();
        return Inventory.contains(KNIFE) && spareLogs >= 0 && spareLogs + decorations() >= s.decorationsNeeded();
    }

    // ------------------------------------------------------------------ buying logs

    /**
     * Buys logs at the Grand Exchange: coins and a teleport from the nearest bank, one offer, everything to the bank.
     * Spending is limited by buyMax; an offer that is already there is used instead of placing a second one.
     */
    private int buyTrip(Player me, int fletching) {
        Wood w = buyWood(fletching);
        target = buyLogs + " " + w + " logs";
        boolean atExchange = me.position().distanceTo(BankLocation.GRAND_EXCHANGE.tile()) <= 20;
        if (bought) {
            setStatus("Banking the change");
            if (!Inventory.contains(COINS)) {
                buying = false;
                return Bank.isOpen() ? result(Bank.close()) : Wait.reactionMs();
            }
            if (GrandExchange.isOpen()) {
                return result(GrandExchange.close());
            }
            if (!Bank.isOpen() || Bank.count() == 0) {
                return openNearestBank(me);
            }
            return result(Bank.depositAllExcept(this::belongs, 3000));
        }
        GeOffer offer = logOffer(w);
        if (offer == null && !funded && Inventory.quantity(COINS) < buyMax) {
            setStatus("Fetching coins for logs");
            if (!Bank.isOpen() || Bank.count() == 0) {
                return openNearestBank(me);
            }
            if (!Inventory.onlyContains(i -> belongs(i) || isTravelItem(i))) {
                return result(Bank.depositAllExcept(i -> belongs(i) || isTravelItem(i), 3000));
            }
            // The teleport first: with the coins this step counts as ready.
            if (!atExchange && !Inventory.contains(VARROCK_TELEPORT) && !Inventory.contains(RINGS_OF_WEALTH)) {
                for (int ring : RINGS_OF_WEALTH) {
                    if (Bank.quantity(ring) > 0) {
                        return withdraw(me, ring, 1);
                    }
                }
                if (Bank.quantity(VARROCK_TELEPORT) > 0) {
                    return withdraw(me, VARROCK_TELEPORT, 1);
                }
            }
            // Less than the limit is fine: the logs usually cost far less, and the offer never exceeds what is carried.
            int coins = Math.min(buyMax, Bank.quantity(COINS) + Inventory.quantity(COINS));
            if (coins == 0) {
                return giveUpBuying("no coins to buy logs with");
            }
            if (Inventory.quantity(COINS) >= coins) {
                funded = true;
                return Wait.reactionMs();
            }
            return withdraw(me, COINS, coins);
        }
        if (!atExchange) {
            if (Bank.isOpen()) {
                return result(Bank.close());
            }
            setStatus("Going to the Grand Exchange");
            return walk(BankLocation.GRAND_EXCHANGE.tile(), 5);
        }
        if (offer != null) {
            return awaitOffer(offer);
        }
        setStatus("Buying logs");
        if (!GrandExchange.isOpen()) {
            return result(GrandExchange.open());
        }
        int budget = Math.min(buyMax, Inventory.quantity(COINS));
        GrandExchange.BuyResult r = GrandExchange.buyAtMarket(w.logId, w.label + " logs", buyLogs, 2, budget,
                GrandExchange.MARKET_MIN_VOLUME);
        Log.info("Offer for " + buyLogs + " " + w + " logs: " + r);
        return switch (r) {
            case PLACED -> {
                offerSince = System.currentTimeMillis();
                markProgress();
                // The client shows the new offer a moment later; without this wait a second one could be placed.
                yield result(sleepUntil(() -> logOffer(w) != null, 8000));
            }
            case TOO_EXPENSIVE -> giveUpBuying(buyLogs + " " + w + " logs cost more than the budget of " + budget + " gp");
            case NOT_ALLOWED -> finish("Grand Exchange not allowed: " + GrandExchange.refusal());
            default -> result(false);
        };
    }

    /** A failed upgrade is no reason to stop: bank the coins and use the logs that are left. */
    private int giveUpBuying(String reason) {
        if (!upgrading) {
            return finish(reason);
        }
        Log.warn("No better logs, using the ones in the bank: " + reason);
        upgradeFailed = true;
        bought = true;
        return Wait.reactionMs();
    }

    private int awaitOffer(GeOffer offer) {
        if (offerSince == 0) {
            offerSince = System.currentTimeMillis();
        }
        if (offer.status() == OFFER_DONE) {
            setStatus("Collecting logs");
            if (!GrandExchange.isOpen()) {
                return result(GrandExchange.open());
            }
            if (!GrandExchange.collect(true)) {
                return result(false);
            }
            Log.info("Bought " + offer.filled() + " logs for " + offer.spent() + " gp");
            bought = true;
            markProgress();
            if (offer.filled() < LOGS_PER_TRIP) {           // the coins are collected by now
                return giveUpBuying("only " + offer.filled() + " logs sold at " + offer.price() + " gp");
            }
            return Wait.reactionMs();
        }
        if (System.currentTimeMillis() - offerSince > MAX_OFFER_MS) {
            setStatus("Cancelling a slow offer");
            if (!GrandExchange.isOpen()) {
                return result(GrandExchange.open());
            }
            return result(GrandExchange.abort(offer.slot()) && sleepUntil(() -> GrandExchange.offerStates().stream()
                    .anyMatch(o -> o.slot() == offer.slot() && o.status() == OFFER_DONE), 5000));
        }
        setStatus("Waiting for logs (" + offer.filled() + "/" + offer.total() + ")");
        markProgress();
        return Wait.random(2000, 4000);
    }

    /** Our buy offer for these logs, or null. */
    private static GeOffer logOffer(Wood w) {
        return GrandExchange.offerStates().stream()
                .filter(o -> !o.isEmpty() && !o.isSell() && o.itemId() == w.logId).findFirst().orElse(null);
    }

    private Wood buyWood(int fletching) {
        Wood best = wood;
        for (Wood w : Wood.values()) {
            if (autoUpgrade && fletching >= w.level) {
                best = w;
            }
        }
        return best;
    }

    private static boolean isTravelItem(Item i) {
        return i.is(COINS, VARROCK_TELEPORT) || i.is(RINGS_OF_WEALTH);
    }

    // ------------------------------------------------------------------ totems

    private int totemRound(Player me, int fletching) {
        Site[] route = Site.values();
        if (!routeKnown) {
            routeIndex = nearest(me.position());
            routeKnown = true;
        }
        Site site = null;
        Site.State state = null;
        for (int i = 0; i < route.length; i++) {
            Site s = route[(routeIndex + i) % route.length];
            Site.State st = s.read();
            if (st == null) {
                return 1000;                                // unknown, try again
            }
            boolean claim = st.offerings() > 0 && me.position().distanceTo(s.tile) <= 12;
            if (siteFailures.getOrDefault(s, 0) < MAX_SITE_FAILURES && (!st.done() || claim)) {
                routeIndex = (routeIndex + i) % route.length;
                site = s;
                state = st;
                break;
            }
        }
        if (site == null) {
            if (siteFailures.values().stream().anyMatch(n -> n >= MAX_SITE_FAILURES)) {
                return finish("no usable sites left: " + siteFailures);
            }
            setStatus("Waiting for a totem to fall");
            return Wait.random(3000, 6000);
        }
        target = "site " + site.number;
        // At the start of a half lap the bank is on the way: top up there, so leftover logs never run out between banks.
        boolean topUp = routeIndex % SITES_PER_TRIP == 0 && !state.built() && stockedFor != site
                && Inventory.count(active.logId) + decorations() < LOGS_PER_TRIP;
        if (routeIndex % SITES_PER_TRIP != 0) {
            stockedFor = null;
        }
        if (!state.done() && (topUp || !canServe(state))) {
            return restock(me, state, fletching);
        }
        if (Bank.isOpen()) {
            return result(Bank.close());
        }
        if (me.position().distanceTo(site.tile) > REACH) {
            if (!state.done() && decorations() < state.decorationsNeeded()) {
                return walkAndFletch(site, state.decorationsNeeded(), fletching);
            }
            return walkToSite(site);
        }
        boolean ok = serve(site, state, fletching);
        if (ok) {
            siteFailures.remove(site);
        } else {
            siteFailures.merge(site, 1, Integer::sum);
            Log.warn("No effect at site " + site.number + ": " + status() + ", " + state);
        }
        return result(ok);
    }

    /** The site with the shortest walk: across the valley a straight line can point to the wrong one. */
    private static int nearest(WorldPoint p) {
        Site[] route = Site.values();
        WalkerConfig cfg = walkerConfig();
        PlayerState state = PlayerState.capture(cfg);
        int best = 0;
        int bestSteps = Integer.MAX_VALUE;
        for (int i = 0; i < route.length; i++) {
            Path path = Walker.findPath(p, route[i].tile, 3, cfg, state);
            int length = path != null && path.found() ? path.tiles().size() : 10_000 + route[i].tile.distanceTo(p);
            if (length < bestSteps) {
                bestSteps = length;
                best = i;
            }
        }
        return best;
    }

    /** One step at a site; true if the game shows its effect. */
    private boolean serve(Site site, Site.State s, int fletching) {
        if (s.done() || s.offerings() >= MAX_OFFERINGS) {   // claims after decorating, or earlier if the pile is full
            return claim(site, s.offerings());
        }
        if (!s.built()) {
            return build(site);
        }
        if (s.carved() < 3) {
            return carve(site, s);
        }
        if (decorations() < s.decorationsNeeded()) {
            return fletch(s.decorationsNeeded(), fletching);
        }
        return decorate(site, s);
    }

    private boolean build(Site site) {
        setStatus("Building at site " + site.number);
        return interact(site.totemObject, "Build") && sleepUntil(() -> {
            Site.State n = site.read();
            return n != null && n.built();
        }, 8000);
    }

    private boolean carve(Site site, Site.State s) {
        List<Integer> left = s.toCarve();
        if (left.isEmpty()) {
            Log.warn("Site " + site.number + " has a wrong carving: " + s);
            return false;
        }
        // The menu often reopens by itself after building or carving.
        if (!sleepUntil(ValeTotems::carveMenuOpen, 1200)) {
            setStatus("Opening the carving menu");
            if (!interact(site.totemObject, "Carve") || !sleepUntil(ValeTotems::carveMenuOpen, 6000)) {
                return false;
            }
        }
        int animal = left.get(0);
        int before = s.carved();
        setStatus("Carving " + Site.ANIMALS[animal - 1]);
        return Production.make(animal, false) && sleepUntil(() -> {
            Site.State n = site.read();
            return n != null && n.carved() > before;
        }, 5000);
    }

    private static boolean carveMenuOpen() {
        if (!Production.isOpen()) {
            return false;
        }
        var info = Interfaces.get(Production.GROUP);
        return info != null && info.joinedText().toLowerCase().contains("animal");
    }

    /**
     * Walks to a site while making its decorations: one long click along the path, then fletch until the player stands
     * still, because every new walking click interrupts the fletching. What is still missing on arrival is made there.
     */
    private int walkAndFletch(Site site, int wanted, int fletching) {
        restoreEnergy();
        Energy.ensureRun(20);
        WalkerConfig cfg = walkerConfig();
        long end = System.currentTimeMillis() + 90_000;
        int stalls = 0;
        while (System.currentTimeMillis() < end && stalls < 3 && decorations() < wanted
                && Inventory.count(active.logId) > sitesLeftInTrip()) {
            WorldPoint here = Players.position();
            if (here == null || here.distanceTo(site.tile) <= REACH) {
                break;
            }
            Trail trail = findTrail(site);
            if (trail != null && here.distanceTo(trail.first()) <= TRAIL_CLOSE) {
                follow(trail);
                continue;
            }
            // A trail farther ahead is only the next stop: keep fletching on the way there.
            WorldPoint goal = trail != null ? trail.first() : site.tile;
            Path path = Walker.findPath(here, goal, trail != null ? 0 : 3, cfg, PlayerState.capture(cfg));
            if (path == null || !path.found()) {
                break;
            }
            List<WorldPoint> tiles = path.tiles();
            Path.Step shortcut = path.nextTransport(0);
            int last = shortcut == null ? tiles.size() - 1 : shortcut.index();
            if (shortcut != null && last < 6) {
                setStatus("Taking a shortcut to site " + site.number);
                if (Walker.walkTo(tiles.get(last + 1), 1, cfg, 60_000) != Walker.WalkResult.ARRIVED) {
                    break;
                }
                continue;
            }
            List<WorldPoint> farToNear = new ArrayList<>(tiles.subList(Math.min(3, last), last + 1));
            Collections.reverse(farToNear);
            if (farToNear.size() > 10) {
                farToNear.subList(0, Wait.random(0, 4)).clear();        // not the farthest possible tile every time
            }
            WorldPoint flag = Minimap.walkTowardAny(farToNear);
            if (flag == null) {
                stalls++;
                sleep(300, 600);
                continue;
            }
            setStatus("Fletching on the way to site " + site.number);
            startFletching(fletching);
            waitWhileWalking(site, flag, trail == null, wanted + Wait.random(1, EXTRA_BOWS));
            WorldPoint now = Players.position();
            stalls = now != null && now.distanceTo(here) >= 3 ? 0 : stalls + 1;
            if (decorations() >= wanted || Inventory.count(active.logId) <= sitesLeftInTrip()) {
                // The walker would keep using the old click; a new one stops the fletching here.
                List<WorldPoint> ahead = farToNear.stream().filter(t -> now != null && t.distanceTo(site.tile) + 2
                        < now.distanceTo(site.tile)).toList();
                if (!ahead.isEmpty()) {
                    Minimap.walkTowardAny(ahead);
                }
                break;
            }
        }
        WorldPoint here = Players.position();
        if (here != null && here.distanceTo(site.tile) > REACH) {
            return walkToSite(site);
        }
        markProgress();
        return Wait.reactionMs();
    }

    /** Until enough is made, the clicked tile is reached, a trail shows up or the player stands still. */
    private void waitWhileWalking(Site site, WorldPoint flag, boolean watchTrails, int wanted) {
        WorldPoint[] tile = {Players.position()};
        long[] since = {System.currentTimeMillis()};
        sleepUntil(() -> {
            WorldPoint p = Players.position();
            if (p != null && !p.equals(tile[0])) {
                tile[0] = p;
                since[0] = System.currentTimeMillis();
            }
            return decorations() >= wanted || Inventory.count(active.logId) <= sitesLeftInTrip()
                    || p != null && p.distanceTo(flag) <= 1 || watchTrails && findTrail(site) != null
                    || System.currentTimeMillis() - since[0] > 900;
        }, 15_000);
    }

    /** Knife on logs and the product in the menu; true if the menu accepted it. */
    private boolean startFletching(int fletching) {
        if (!Production.isOpen()) {
            Item knife = Inventory.get(KNIFE);
            Item log = Inventory.get(active.logId);
            if (knife == null || log == null || !Inventory.useOn(knife, log) || !sleepUntil(Production::isOpen, 4000)) {
                return false;
            }
        }
        if (!Production.make(active.product(fletching))) {
            Log.warn("Product not found in " + Production.products());
            return false;
        }
        return true;
    }

    /** Makes decorations until there are enough; the next action interrupts the rest, so spare logs stay logs. */
    private boolean fletch(int wanted, int fletching) {
        setStatus("Fletching decorations");
        int before = decorations();
        if (!startFletching(fletching)) {
            return false;
        }
        sleepUntil(() -> decorations() >= wanted, 4000 + 2500 * Math.max(1, wanted - before));
        return decorations() > before;
    }

    private boolean decorate(Site site, Site.State s) {
        setStatus("Decorating site " + site.number);
        int before = s.decorations();
        if (!interact(site.totemObject, "Decorate")) {
            return false;
        }
        sleepUntil(() -> {
            Site.State n = site.read();
            return n != null && n.done();
        }, 12_000);
        Site.State after = site.read();
        if (after != null && after.done()) {
            totems++;
            markProgress();
            Log.info("Finished site " + site.number + " (" + totems + " totems, xp " + Skills.xp(Skill.FLETCHING) + "): " + after);
        }
        return after != null && after.decorations() > before;
    }

    private boolean claim(Site site, int waiting) {
        setStatus("Claiming offerings");
        return interact(site.offeringsObject, "Claim") && sleepUntil(() -> {
            Site.State n = site.read();
            return n != null && n.offerings() < waiting;
        }, 8000);
    }

    private static boolean interact(int objectId, String option) {
        // After building or carving the new option appears a moment later than the varbit.
        sleepUntil(() -> {
            GameObject g = Objects.query().withId(objectId).nearest();
            return g != null && (!g.hasKnownOptions() || g.hasOption(option));
        }, 2500);
        GameObject o = Objects.query().withId(objectId).nearest();
        if (o == null) {
            Log.warn("Object " + objectId + " not in view for " + option);
            return false;
        }
        if (o.hasKnownOptions() && !o.hasOption(option)) {
            Log.warn("Object " + objectId + " has no " + option + ": " + o.options() + " variant " + o.variantId());
            return false;
        }
        return o.interact(option);
    }

    // ------------------------------------------------------------------ ent trails

    /** The two halves of an ent trail in the order to step on them, and what the detour costs in tiles. */
    private record Trail(WorldPoint first, WorldPoint second, int detour) {
    }

    /** Walks to a site, turning aside for ent trails on the way. */
    private int walkToSite(Site site) {
        for (int i = 0; i < 4; i++) {
            Trail trail = findTrail(site);
            if (trail != null) {
                follow(trail);
                continue;
            }
            setStatus("Going to site " + site.number);
            restoreEnergy();
            Energy.ensureRun(20);
            Walker.WalkResult r = Walker.walkTo(site.tile, 3, walkerConfig(), WALK_TIMEOUT_MS, () -> findTrail(site) != null);
            if (r == Walker.WalkResult.CANCELLED) {
                continue;
            }
            if (r != Walker.WalkResult.ARRIVED) {
                Log.warn("Walk to site " + site.number + " ended with " + r);
                return result(false);
            }
            break;
        }
        markProgress();
        failures = 0;
        return Wait.reactionMs();
    }

    /** The cheapest unused trail pair that is worth the detour, or null. */
    private Trail findTrail(Site site) {
        if (!useTrails) {
            return null;
        }
        long now = System.currentTimeMillis();
        usedTrails.values().removeIf(until -> until < now);
        List<WorldPoint> halves = Objects.query().withId(TRAIL_HALVES).list().stream().map(GameObject::position)
                .filter(p -> !usedTrails.containsKey(p)).toList();
        WorldPoint here = Players.position();
        if (halves.size() < 2 || here == null) {
            return null;
        }
        WalkerConfig cfg = walkerConfig();
        PlayerState state = PlayerState.capture(cfg);
        int direct = steps(here, site.tile, cfg, state);
        Trail best = null;
        for (WorldPoint a : halves) {
            for (WorldPoint b : halves) {
                if (a.equals(b) || a.distanceTo(b) > TRAIL_GAP) {
                    continue;
                }
                int straight = here.distanceTo(a) + a.distanceTo(b) + b.distanceTo(site.tile) - direct;
                if (straight > MAX_DETOUR) {
                    continue;                               // cannot be cheaper than this: saves path searches
                }
                int detour = steps(here, a, cfg, state) + steps(a, b, cfg, state) + steps(b, site.tile, cfg, state) - direct;
                if (detour <= MAX_DETOUR && (best == null || detour < best.detour())) {
                    best = new Trail(a, b, detour);
                }
            }
        }
        return best;
    }

    private static int steps(WorldPoint from, WorldPoint to, WalkerConfig cfg, PlayerState state) {
        Path path = Walker.findPath(from, to, 0, cfg, state);
        return path != null && path.found() ? path.tiles().size() - 1 : 10_000;
    }

    private void follow(Trail trail) {
        setStatus("Following an ent trail");
        int before = varbit(TRAIL_BONUS);
        long until = System.currentTimeMillis() + TRAIL_MEMORY_MS;
        usedTrails.put(trail.first(), until);               // used or failed: not again for a while
        usedTrails.put(trail.second(), until);
        String halves = halfAt(trail.first()) + "+" + halfAt(trail.second());
        List<GameObject> near = Objects.query().withId(TRAIL_HALVES).list().stream()
                .filter(o -> o.position().distanceTo(trail.second()) <= 2 * TRAIL_GAP).toList();
        String ents = ents(trail.first());
        String buffs = siteBuffs();
        long start = System.currentTimeMillis();
        boolean walked = stepOn(trail.first()) && stepOn(trail.second());
        boolean bonus = walked && sleepUntil(() -> trailActivated(before, start), 1200);
        // Trails of two ents can overlap, and only two flowers of the same trail count: try one other flower close by.
        WorldPoint third = null;
        if (walked && !bonus) {
            third = near.stream().map(GameObject::position)
                    .filter(p -> !usedTrails.containsKey(p) && p.distanceTo(trail.second()) <= MAX_DETOUR)
                    .min(Comparator.comparingInt(p -> p.distanceTo(trail.second()))).orElse(null);
            if (third != null) {
                usedTrails.put(third, until);
                bonus = stepOn(third) && sleepUntil(() -> trailActivated(before, start), 1200);
            }
        }
        if (bonus) {
            trails++;
        }
        markProgress();
        Log.info("Ent trail " + trail + " " + halves + ": walked=" + walked + " activated=" + bonus + " third=" + third
                + " bonus actions " + before + " -> " + varbit(TRAIL_BONUS) + " in "
                + (System.currentTimeMillis() - start) + " ms");
        Log.info("Trail data: activated=" + bonus + " site buffs " + buffs + " -> " + siteBuffs() + ", ents " + ents);
        if (!bonus) {
            Log.info("Trail flowers in view: " + near.stream().map(o -> o.id() + "@" + o.position()).toList());
        }
    }

    /** The counter only shows it when it was not full yet; the message ("You feel closer to the ent!") always does. */
    private static boolean trailActivated(int before, long since) {
        return before >= 0 && before < 4 && varbit(TRAIL_BONUS) >= 4
                || Chat.findGameMessage(since, m -> m.toLowerCase().contains("closer to the ent")) != null;
    }

    /** Which sites have a boosted ent on the way, site 1 first. */
    private static String siteBuffs() {
        StringBuilder text = new StringBuilder();
        for (int id : SITE_BUFFS) {
            int v = varbit(id);
            text.append(v < 0 ? "?" : v);
        }
        return text.toString();
    }

    /** Ents in view as "site they walk to @ distance from the trail". */
    private static String ents(WorldPoint trail) {
        return Npcs.all().stream().filter(n -> n.id() >= ENT_TO_SITE - 2 && n.id() < ENT_TO_SITE + 8)
                .map(n -> (n.id() < ENT_TO_SITE ? "id" + n.id() : "" + (n.id() - ENT_TO_SITE + 1))
                        + "@" + n.position().distanceTo(trail)).toList().toString();
    }

    private static int halfAt(WorldPoint tile) {
        GameObject o = Objects.query().withId(TRAIL_HALVES).at(tile).first();
        return o == null ? -1 : o.id();
    }

    /** Click the tile itself when it is in view, which saves the pause the walker takes on arrival. */
    private boolean stepOn(WorldPoint tile) {
        for (int i = 0; i < 2 && Walking.isClickable(tile); i++) {
            if (!Walking.walkTo(tile)) {
                continue;
            }
            // A click can land one tile off: then the player stops beside it, and waiting longer is useless.
            WorldPoint[] last = {Players.position()};
            long[] since = {System.currentTimeMillis()};
            sleepUntil(() -> {
                WorldPoint p = Players.position();
                if (p != null && !p.equals(last[0])) {
                    last[0] = p;
                    since[0] = System.currentTimeMillis();
                }
                return tile.equals(p) || System.currentTimeMillis() - since[0] > 1300;
            }, 4500);
            if (tile.equals(Players.position())) {
                return true;
            }
        }
        return Walker.walkTo(tile, 0, walkerConfig(), 15_000) == Walker.WalkResult.ARRIVED;
    }

    // ------------------------------------------------------------------ miniquest

    private int miniquest(Player me, int fletching) {
        int progress = Quests.progress(Quests.byName(QUEST));
        Site site = Site.S1;
        Site.State s = site.read();
        if (progress < 0 || s == null) {
            return 1000;
        }
        target = "miniquest " + progress;
        // Chats close for a moment between lines; clicking then would start them all over again.
        if (Dialogue.isOpen() || System.currentTimeMillis() - lastDialogue < DIALOGUE_GAP_MS) {
            return 300;
        }
        if (progress < 40 && !canServe(s)) {
            return restock(me, s, fletching);
        }
        if (Bank.isOpen()) {
            return result(Bank.close());
        }
        if (me.position().distanceTo(RANULPH_TILE) > 12) {
            setStatus("Going to Ranulph");
            return walk(RANULPH_TILE, 4);
        }
        if (progress < 30) {
            return talk(RANULPH);
        }
        if (progress == 30) {
            // The game explains each step in a chat first; these varbits say which chats are done.
            if (!s.built()) {
                return varbit(BROKEN_CHAT) == 1 ? result(build(site)) : talk(RANULPH);
            }
            if (s.carved() < 3) {
                return varbit(CARVE_CHAT) == 1 ? result(carve(site, s)) : talk(ISADORA);
            }
            if (s.decorations() < 4 && varbit(DECORATE_CHAT) == 1) {
                return result(decorations() < s.decorationsNeeded()
                        ? fletch(s.decorationsNeeded(), fletching) : decorate(site, s));
            }
            return talk(ISADORA);
        }
        if (progress == 50) {
            setStatus("Claiming the first offerings");
            return result(interact(site.offeringsObject, "Claim") && sleepUntil(Dialogue::isOpen, 8000));
        }
        return talk(ISADORA);
    }

    private int talk(int[] npcIds) {
        setStatus("Talking (miniquest)");
        Npc npc = Npcs.query().withId(npcIds).withOption("Talk-to").nearest();
        if (npc == null) {
            Log.warn("Nobody to talk to at " + target);
            result(false);
            return 3000;                                    // a cutscene can hide them for a moment
        }
        return result(npc.interact("Talk-to") && sleepUntil(Dialogue::isOpen, 8000));
    }

    /** Continues dialogue and answers only the miniquest question. Returns 0 when there is nothing to do. */
    private int dialogue() {
        lastDialogue = System.currentTimeMillis();
        if (Dialogue.canContinue()) {
            setStatus("Dialogue");
            return result(Dialogue.continueAsPlayer());
        }
        if (Dialogue.hasOptions()) {
            Log.info("Question '" + Dialogue.title() + "' " + Dialogue.options());
            if (Dialogue.title() != null && Dialogue.title().contains(QUEST)) {
                return result(Dialogue.chooseAsPlayer("Yes."));
            }
            return result(false);                           // unknown question: do not guess
        }
        return 0;
    }

    private static int varbit(int id) {
        return Vars.varbit(id).orElse(-1);
    }

    // ------------------------------------------------------------------ general

    private int result(boolean ok) {
        if (!ok) {
            failures++;
        }
        return Wait.reactionMs();
    }

    private int finish(String reason) {
        setStatus("Stopped: " + reason);
        Log.info("Vale Totems stopped: " + reason);
        return -1;
    }

    @Override
    public Overlay overlay() {
        return new Overlay("Vale Totems")
                .row("Status", status())
                .row("Target", target)
                .row("Logs", active)
                .row("Totems", totems)
                .row("Ent trails", trails)
                .row("Runtime", Overlay.duration(xp.elapsedMs()))
                .skills(xp);
    }
}
