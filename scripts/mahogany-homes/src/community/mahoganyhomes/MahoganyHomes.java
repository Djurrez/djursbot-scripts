package community.mahoganyhomes;

import java.util.List;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import djurs.api.Bank;
import djurs.api.BankCache;
import djurs.api.BankLocation;
import djurs.api.Chat;
import djurs.api.Dialogue;
import djurs.api.GeVisit;
import djurs.api.I18n;
import djurs.api.Inventory;
import djurs.api.Interfaces;
import djurs.api.Log;
import djurs.api.Npcs;
import djurs.api.Objects;
import djurs.api.Players;
import djurs.api.Quests;
import djurs.api.Skills;
import djurs.api.Vars;
import djurs.api.XpTracker;
import djurs.api.model.GameObject;
import djurs.api.model.Item;
import djurs.api.model.Npc;
import djurs.api.model.Skill;
import djurs.coords.WorldArea;
import djurs.coords.WorldPoint;
import djurs.script.Option;
import djurs.script.Overlay;
import djurs.script.ScriptManifest;
import djurs.script.StateMachineScript;
import djurs.script.Wait;
import djurs.walker.Walker;

/**
 * Mahogany Homes: buys everything on the Grand Exchange (planks, steel bars, a
 * hammer, a saw and teleport tablets) and then completes contracts.
 *
 * Route: Beginner (1-20) and then Novice (20-50). The client lives in one of the
 * four cities; after a contract the next one is taken from the nearest contract
 * giver in that same city, so a single trip covers each contract.
 */
@ScriptManifest(
        name = "Mahogany Homes",
        version = "0.1.1",
        author = "b3scared",
        description = "Mahogany Homes: buys all supplies on the GE (planks, steel bars, hammer, saw, teleports) and completes Beginner/Novice contracts."
)
public class MahoganyHomes extends StateMachineScript<MahoganyHomes.State> {

    enum State {
        START,
        GE,
        BANK,
        GIVER,
        SUPPLY,
        TRAVEL,
        REPAIR,
        COMPLETE
    }

    // ------------------------------------------------------------------
    // Opties
    // ------------------------------------------------------------------
    @Option(label = "Stop at level", section = "Route", unit = "lvl", min = 2, max = 120,
            description = "Stop once Construction reaches this level.")
    int stopLevel = 50;

    @Option(label = "Max contract tier", section = "Route", unit = "tier", min = 1, max = 2,
            description = "1 = Beginner only, 2 = Beginner + Novice. (Adept/Expert are never used.)")
    int maxTier = 2;

    @Option(label = "Planks target in bank", section = "Supplies", unit = "pcs", min = 20, max = 2000,
            description = "How many planks of the current tier the bank should hold after a GE trip.")
    int plankTarget = 100;

    @Option(label = "Bars target", section = "Supplies", unit = "pcs", min = 1, max = 500,
            description = "How many steel bars the bank should hold after a GE trip.")
    int barTarget = 20;

    @Option(label = "Tablets per city", section = "Supplies", unit = "pcs", min = 1, max = 100,
            description = "How many teleport tablets per city (Varrock, Falador, Ardougne, Kourend).")
    int tabletTarget = 8;

    @Option(label = "Keep coins in bank", section = "Supplies", unit = "gp", min = 0, max = 100_000_000,
            description = "Never spend below this many coins on the GE; acts as a cost limit.")
    int coinReserve = 50_000;

    @Option(label = "Max contracts", section = "Route", unit = "x", min = 0, max = 10000,
            description = "Stop after this many contracts; 0 = keep going until the stop level.")
    int maxContracts = 0;

    @Option(label = "Debug log", section = "Other",
            description = "Extra log lines (varbits, objects, dialogue).")
    boolean debug = false;

    // ------------------------------------------------------------------
    // Constanten
    // ------------------------------------------------------------------
    private static final int VARB_BASE = 10554;
    private static final int COINS = 995;
    private static final int PLANK = 960;
    private static final int OAK_PLANK = 8778;
    private static final int STEEL_BAR = 2353;
    private static final int HAMMER = 2347;
    private static final int SAW = 8794;

    private static final int VARROCK_TABLET = 8007;
    private static final int FALADOR_TABLET = 8009;
    private static final int ARDOUGNE_TABLET = 8011;
    private static final int KOUREND_TABLET = 28790;

    // The Ardougne teleport (tablet) needs the Plague City quest. Without that quest
    // we travel by skills necklace to the Fishing Guild (just above Ardougne).
    private static final int SKILLS_NECKLACE = 11968; // Skills necklace(6)
    /** Charged skills necklaces, from 6 down to 1 charge (skip noted variants). */
    private static final int[] NECKLACE_IDS = {11968, 11970, 11105, 11107, 11109, 11111};

    // Dialogue.text() can glue words together ("seeLarry"), so whitespace is optional.
    private static final Pattern GO_SEE = Pattern.compile("go\\s*see\\s*([A-Za-z]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern HAVE_CONTRACT = Pattern.compile("currently on an?\\s+(\\w+)\\s+Contract", Pattern.CASE_INSENSITIVE);

    // ------------------------------------------------------------------
    // Steden
    // ------------------------------------------------------------------
    enum City {
        FALADOR(FALADOR_TABLET, "Falador teleport", new WorldPoint(2966, 3378, 0),
                2920, 3070, 3270, 3410),
        VARROCK(VARROCK_TABLET, "Varrock teleport", new WorldPoint(3213, 3424, 0),
                3120, 3270, 3370, 3510),
        ARDOUGNE(ARDOUGNE_TABLET, "Ardougne teleport", new WorldPoint(2661, 3375, 0),
                2550, 2700, 3250, 3410),
        HOSIDIUS(KOUREND_TABLET, "Kourend castle teleport", new WorldPoint(1640, 3672, 0),
                1600, 1870, 3470, 3730);

        final int tabletId;
        final String tabletName;
        final WorldPoint arrival;
        final int minX;
        final int maxX;
        final int minY;
        final int maxY;

        City(int tabletId, String tabletName, WorldPoint arrival,
             int minX, int maxX, int minY, int maxY) {
            this.tabletId = tabletId;
            this.tabletName = tabletName;
            this.arrival = arrival;
            this.minX = minX;
            this.maxX = maxX;
            this.minY = minY;
            this.maxY = maxY;
        }

        boolean contains(WorldPoint p) {
            return p != null && p.getX() >= minX && p.getX() <= maxX
                    && p.getY() >= minY && p.getY() <= maxY;
        }

        Giver giver() {
            switch (this) {
                case FALADOR: return Giver.AMY;
                case VARROCK: return Giver.MARLO;
                case ARDOUGNE: return Giver.ELLIE;
                default: return Giver.ANGELO;
            }
        }
    }

    // ------------------------------------------------------------------
    // Contractgevers
    // ------------------------------------------------------------------
    enum Giver {
        AMY("Amy", new WorldPoint(2991, 3365, 0), City.FALADOR),
        MARLO("Marlo", new WorldPoint(3240, 3474, 0), City.VARROCK),
        ELLIE("Ellie", new WorldPoint(2638, 3293, 0), City.ARDOUGNE),
        ANGELO("Angelo", new WorldPoint(1780, 3626, 0), City.HOSIDIUS);

        final String npcName;
        final WorldPoint tile;
        final City city;

        Giver(String npcName, WorldPoint tile, City city) {
            this.npcName = npcName;
            this.tile = tile;
            this.city = city;
        }
    }

    // ------------------------------------------------------------------
    // Klanten/huizen
    // ------------------------------------------------------------------
    enum Home {
        // Oost-Ardougne
        JESS("Jess", City.ARDOUGNE, new WorldArea(2611, 3290, 14, 7, 0), new WorldPoint(2621, 3292, 0),
                new int[]{17026, 16685},
                new int[]{40171, 40172, 40173, 40174, 40175, 40176, 40177, 40299}, 15, 1),
        NOELLA("Noella", City.ARDOUGNE, new WorldArea(2652, 3317, 15, 8, 0), new WorldPoint(2659, 3322, 0),
                new int[]{17026, 16685, 15645, 15648},
                new int[]{40156, 40157, 40158, 40159, 40160, 40161, 40162, 40163}, 15, 0),
        ROSS("Ross", City.ARDOUGNE, new WorldArea(2609, 3313, 11, 9, 0), new WorldPoint(2613, 3316, 0),
                new int[]{16683, 16679},
                new int[]{40164, 40165, 40166, 40167, 40168, 40169, 40170, 0}, 12, 1),

        // Falador
        LARRY("Larry", City.FALADOR, new WorldArea(3033, 3360, 10, 9, 0), new WorldPoint(3038, 3364, 0),
                new int[]{24075, 24076},
                new int[]{40297, 40095, 40096, 40097, 40298, 40098, 40099, 0}, 12, 1),
        NORMAN("Norman", City.FALADOR, new WorldArea(3034, 3341, 8, 8, 0), new WorldPoint(3038, 3344, 0),
                new int[]{24082, 24085},
                new int[]{40296, 40089, 40090, 40091, 40092, 40093, 40094, 0}, 13, 1),
        TAU("Tau", City.FALADOR, new WorldArea(3043, 3340, 10, 11, 0), new WorldPoint(3047, 3345, 0),
                new int[]{},
                new int[]{40083, 40084, 40085, 40086, 40087, 40088, 40295, 0}, 13, 1),

        // Hosidius
        BARBARA("Barbara", City.HOSIDIUS, new WorldArea(1746, 3531, 10, 11, 0), new WorldPoint(1750, 3534, 0),
                new int[]{},
                new int[]{40011, 40293, 40012, 40294, 40013, 40014, 40015, 0}, 10, 1),
        LEELA("Leela", City.HOSIDIUS, new WorldArea(1781, 3589, 9, 8, 0), new WorldPoint(1785, 3592, 0),
                new int[]{11794, 11802},
                new int[]{40007, 40008, 40290, 40291, 40009, 40010, 40292, 0}, 13, 1),
        MARIAH("Mariah", City.HOSIDIUS, new WorldArea(1762, 3618, 10, 7, 0), new WorldPoint(1766, 3621, 0),
                new int[]{11794, 11802},
                new int[]{40002, 40287, 40003, 40288, 40004, 40005, 40006, 40289}, 14, 1),

        // Varrock
        BOB("Bob", City.VARROCK, new WorldArea(3234, 3482, 10, 10, 0), new WorldPoint(3238, 3486, 0),
                new int[]{11797, 11799},
                new int[]{39981, 39982, 39983, 39984, 39985, 39986, 39987, 39988}, 17, 0),
        JEFF("Jeff", City.VARROCK, new WorldArea(3235, 3445, 10, 12, 0), new WorldPoint(3239, 3450, 0),
                new int[]{11789, 11793},
                new int[]{39989, 39990, 39991, 39992, 39993, 39994, 39995, 39996}, 16, 0),
        SARAH("Sarah", City.VARROCK, new WorldArea(3232, 3381, 8, 7, 0), new WorldPoint(3235, 3384, 0),
                new int[]{},
                new int[]{39997, 39998, 39999, 40000, 40286, 40001, 0, 0}, 11, 1);

        final String clientName;
        final City city;
        final WorldArea area;
        final WorldPoint npcTile;
        final int[] ladders;
        final int[] hotspots;
        final int maxPlanks;
        final int maxBars;

        Home(String clientName, City city, WorldArea area, WorldPoint npcTile,
             int[] ladders, int[] hotspots, int maxPlanks, int maxBars) {
            this.clientName = clientName;
            this.city = city;
            this.area = area;
            this.npcTile = npcTile;
            this.ladders = ladders;
            this.hotspots = hotspots;
            this.maxPlanks = maxPlanks;
            this.maxBars = maxBars;
        }

        /** Jess en Norman staan op de bovenverdieping (bron: Home.java, npcUpstairs). */
        boolean upstairs() {
            return this == JESS || this == NORMAN;
        }

        static Home byClientName(String name) {
            for (Home h : values()) {
                if (h.clientName.equalsIgnoreCase(name)) {
                    return h;
                }
            }
            return null;
        }
    }

    // ------------------------------------------------------------------
    // Status
    // ------------------------------------------------------------------
    private GeVisit visit;
    private Home home;
    private int activeTier;
    private Giver giver = Giver.AMY;
    private int phase;
    private int attempts;
    private int stuck;
    private int dialogActions;
    private long lastDialogSelectAt;
    private long stateSince;
    private long requestStart;
    private boolean assigned;
    private boolean needAmy;
    private boolean talked;
    private boolean geStarted;
    private boolean bankChecked;
    private int contracts;
    private int repairs;
    private int geTrips;
    private long startTime;
    private int lastLevel = -1;
    private int[] lastVarbs = new int[8];
    private final XpTracker xp = new XpTracker();

    @Override
    protected State initialState() {
        return State.START;
    }

    @Override
    protected void defineTransitions(Transitions<State> t) {
        // Everything goes through forceState(); the machine mainly drives the state log.
    }

    @Override
    public void onStart() {
        startTime = System.currentTimeMillis();
        for (int i = 0; i < 8; i++) {
            Vars.watchVarbit(VARB_BASE + i);
        }
        xp.reset();
        Log.info(I18n.tr("Mahogany Homes started: stop at level %d, max tier %d.", stopLevel, maxTier));
    }

    @Override
    public Overlay overlay() {
        State cur = currentState();
        String st = status();
        return new Overlay("Mahogany Homes")
                .row("State", cur == null ? "-" : cur)
                .row("Contracts", contracts)
                .row("Repairs", repairs)
                .row("Tier", activeTier <= 0 ? "-" : tierName(activeTier))
                .row("Construction", level() + " / " + stopLevel)
                .skills(xp)
                .footer(st == null ? "" : st);
    }

    @Override
    public boolean canBreak() {
        // A break in the middle of a bank or dialogue would lose the interaction.
        return !Bank.isOpen() && !Dialogue.isOpen();
    }

    @Override
    protected int onState(State s) {
        if (stateSince == 0) {
            stateSince = System.currentTimeMillis();
        }
        xp.update();

        // Stop conditions.
        int level = level();
        if (level > 0) {
            if (lastLevel != level) {
                Log.info(I18n.tr("Construction level %d.", level));
                lastLevel = level;
            }
            if (level >= stopLevel) {
                stop(I18n.tr("Reached stop level %d (level %d).", stopLevel, level));
                return -1;
            }
        }
        if (maxContracts > 0 && contracts >= maxContracts && s != State.START) {
            stop(I18n.tr("Completed the maximum of %d contracts.", maxContracts));
            return -1;
        }

        switch (s) {
            case START:    return stapStart();
            case GE:       return stapGe();
            case BANK:     return stapBank();
            case GIVER:    return stapGiver();
            case SUPPLY:   return stapSupply();
            case TRAVEL:   return stapTravel();
            case REPAIR:   return stapRepair();
            case COMPLETE: return stapComplete();
            default:       return 600;
        }
    }

    private int stapStart() {
        int lvl = level();
        if (lvl <= 0) {
            setStatus(I18n.tr("waiting for skill data"));
            return 1000;
        }
        activeTier = lvl >= 20 ? 2 : 1;
        activeTier = Math.min(activeTier, Math.max(1, maxTier));
        giver = Giver.AMY;
        home = null;
        Log.info(I18n.tr("Start: Construction %d, tier %s.", lvl, tierName(activeTier)));
        // First check what the bank already holds; only visit the GE when something is
        // actually missing (planks/tools). This avoids an unnecessary GE trip on every start.
        go(State.BANK, "load loadout from bank (GE only if needed)");
        return 400;
    }

    // ==================================================================
    // GE
    // ==================================================================
    private int stapGe() {
        if (!geStarted) {
            geStarted = true;
            visit = null;
            phase = 0;
            attempts = 0;
        }
        int lvl = level();
        if (lvl > 0) {
            activeTier = Math.min(lvl >= 20 ? 2 : 1, Math.max(1, maxTier));
        }

        switch (phase) {
            case 0: { // walk to the GE (teleport to Varrock when we can)
                WorldPoint pos = Players.position();
                if (pos == null) return 800;
                WorldPoint ge = BankLocation.GRAND_EXCHANGE.standTile();
                if (pos.distanceTo2D(ge) <= 6) {
                    phase = 1;
                    return 400;
                }
                if (pos.distanceTo2D(ge) > 35) {
                    if (tryTeleport(City.VARROCK)) {
                        return 1200;
                    }
                }
                Walker.WalkState ws = Walker.step(ge, 4);
                if (ws == Walker.WalkState.STUCK || ws == Walker.WalkState.UNREACHABLE) {
                    if (++stuck > 12) {
                        stop(I18n.tr("Walking to the Grand Exchange is stuck."));
                        return -1;
                    }
                } else {
                    stuck = 0;
                }
                setStatus(I18n.tr("walking to the GE"));
                return 500;
            }
            case 1: { // learn the bank contents (otherwise we cannot plan)
                if (BankCache.known()) {
                    phase = 2;
                    return 200;
                }
                if (!Bank.isOpen()) {
                    if (Bank.isOpenBlocked()) {
                        stop(I18n.tr("The bank at the GE won't open (temporarily blocked)."));
                        return -1;
                    }
                    if (!Bank.open()) return 800;
                    return 600;
                }
                Bank.leave();
                phase = 2;
                return 400;
            }
            case 2: { // build the offers
                int plankId = plankId(activeTier);
                int coins = (int) Math.min(Integer.MAX_VALUE, BankCache.quantity(COINS) + Inventory.quantity(COINS));
                long reserve = Math.max(0, coinReserve);
                long budget = Math.max(0, coins - reserve);

                int wantPlanks = Math.max(0, Math.max(plankTarget, carryPlanks() + 10)
                        - have(plankId));
                int wantBars = Math.max(0, barTarget - have(STEEL_BAR));
                int wantHammer = have(HAMMER) > 0 ? 0 : 1;
                int wantSaw = have(SAW) > 0 ? 0 : 1;

                int pricePlank = Math.max(1, price(plankId));
                int priceBar = Math.max(1, price(STEEL_BAR));

                // Keep enough for the tools/teleports; planks are the big item.
                long others = (long) wantBars * priceBar + 2000L * (wantHammer + wantSaw)
                        + (plagueCityDone() ? 4L * tabletTarget * 1200L : 3L * 12_000L);
                if (budget > others) {
                    wantPlanks = (int) Math.min(wantPlanks, (budget - others) / pricePlank);
                } else {
                    wantPlanks = Math.min(wantPlanks, 20);
                }

                GeVisit v = new GeVisit()
                        .logPrefix("[MH] ")
                        .ownerKey("mahogany-homes")
                        .maxShare(2);
                int total = 0;
                if (wantHammer > 0) { v.buy(HAMMER, "Hammer", wantHammer); total++; }
                if (wantSaw > 0) { v.buy(SAW, "Saw", wantSaw); total++; }
                if (wantBars > 0) { v.buy(STEEL_BAR, "Steel bar", wantBars); total++; }
                if (wantPlanks > 0) { v.buy(plankId, plankName(activeTier), wantPlanks); total++; }
                total += buyTablet(v, VARROCK_TABLET, "Varrock teleport");
                total += buyTablet(v, FALADOR_TABLET, "Falador teleport");
                if (plagueCityDone()) {
                    total += buyTablet(v, ARDOUGNE_TABLET, "Ardougne teleport");
                } else {
                    total += buyNecklaces(v);
                }
                total += buyTablet(v, KOUREND_TABLET, "Kourend castle teleport");
                if (debug) {
                    Log.info(I18n.tr("GE: planks %d (%s), bars %d, coins %d.",
                            wantPlanks, plankName(activeTier), wantBars, coins));
                }
                if (total <= 0) {
                    Log.info(I18n.tr("GE: nothing needed, going to the bank."));
                    go(State.BANK, "stock already sufficient");
                    return 400;
                }
                visit = v;
                phase = 3;
                return 400;
            }
            case 3: {
                if (visit == null) {
                    phase = 2;
                    return 300;
                }
                visit.step();
                if (!visit.done()) {
                    setStatus(I18n.tr("GE: buying (%s)", visit.phase()));
                    return 500;
                }
                if (visit.failure() != null) {
                    Log.warn(I18n.tr("GE: %s", visit.failure()));
                }
                if (!visit.skipped().isEmpty()) {
                    Log.warn(I18n.tr("GE: not bought: %s", visit.skipped()));
                }
                Log.info(I18n.tr("GE done: %d offers.", visit.ordersPlaced()));
                visit = null;
                go(State.BANK, "shopping done");
                return 500;
            }
            default:
                return 500;
        }
    }

    private int buyTablet(GeVisit v, int id, String name) {
        int want = Math.max(0, tabletTarget - have(id));
        if (want > 0) {
            v.buy(id, name, want);
            return 1;
        }
        return 0;
    }

    /** Without Plague City: buy charged skills necklaces for the trip to Ardougne. */
    private int buyNecklaces(GeVisit v) {
        int want = Math.max(0, 3 - countChargedNecklaces());
        if (want > 0) {
            v.buy(SKILLS_NECKLACE, "Skills necklace(6)", want);
            return 1;
        }
        return 0;
    }

    // ==================================================================
    // BANK: fetch the loadout
    // ==================================================================
    private int stapBank() {
        if (home == null) syncTier();
        switch (phase) {
            case 0: { // walk to a bank
                if (Bank.isOpen()) {
                    phase = 1;
                    return 200;
                }
                WorldPoint pos = Players.position();
                if (pos == null) return 800;
                BankLocation loc = BankLocation.nearest(pos);
                if (loc == null) {
                    stop(I18n.tr("No bank found from %s.", pos));
                    return -1;
                }
                WorldPoint tile = loc.standTile();
                if (pos.distanceTo2D(tile) <= 6) {
                    phase = 1;
                    return 200;
                }
                // Hop to Varrock when the bank is far away and we have a tablet.
                if (!BankCache.known() && pos.distanceTo2D(tile) > 60 && tryTeleport(City.VARROCK)) {
                    return 1200;
                }
                Walker.WalkState ws = Walker.step(tile, 4);
                if (ws == Walker.WalkState.STUCK || ws == Walker.WalkState.UNREACHABLE) {
                    if (++stuck > 12) {
                        stop(I18n.tr("Walking to the bank is stuck."));
                        return -1;
                    }
                } else {
                    stuck = 0;
                }
                setStatus(I18n.tr("walking to the bank"));
                return 500;
            }
            case 1: { // open it
                if (Bank.isOpen()) {
                    phase = 2;
                    return 200;
                }
                if (Bank.isOpenBlocked()) {
                    stop(I18n.tr("The bank won't open."));
                    return -1;
                }
                Bank.open();
                setStatus(I18n.tr("opening the bank"));
                return 800;
            }
            case 2: { // empty the inventory and rebuild the loadout
                if (!Bank.isOpen()) {
                    phase = 0;
                    return 400;
                }
                if (!Inventory.isEmpty()) {
                    Bank.depositInventoryAndWait();
                    return 600;
                }
                Bank.setWithdrawNoted(false);
                int plankId = plankId(activeTier);
                int needPlanks = home == null ? carryPlanks() : Math.min(20, Math.max(carryPlanks(), home.maxPlanks + 2));
                int needBars = home == null ? 2 : Math.max(1, home.maxBars);
                int bankPlanks = Bank.quantity(plankId);
                if (bankPlanks + Inventory.quantity(plankId) < needPlanks) {
                    if (++geTrips > 3) {
                        stop(I18n.tr("Not enough %s in the bank and the GE can't supply enough (coins too low?).",
                                plankName(activeTier)));
                        return -1;
                    }
                    Log.info(I18n.tr("Bank: too few %s (%d in bank, %d needed); going to the GE.",
                            plankName(activeTier), bankPlanks, needPlanks));
                    Bank.leave();
                    go(State.GE, "planks almost gone");
                    return 600;
                }
                if (!withdraw(plankId, Math.min(needPlanks, bankPlanks))) {
                    if (++attempts > 5) {
                        stop(I18n.tr("Withdrawing planks failed."));
                        return -1;
                    }
                    return 700;
                }
                withdraw(STEEL_BAR, Math.min(needBars, Bank.quantity(STEEL_BAR)));
                withdraw(HAMMER, 1);
                withdraw(SAW, 1);
                // Teleports: 2 for the city we are heading to, 1 spare for each other city.
                // Without Plague City the Ardougne tablet is unusable -> skills necklace.
                City target = home != null ? home.city : giver.city;
                if (plagueCityDone()) {
                    for (City c : City.values()) {
                        withdraw(c.tabletId, c == target ? 2 : 1);
                    }
                } else {
                    for (City c : City.values()) {
                        if (c == City.ARDOUGNE) continue;
                        withdraw(c.tabletId, c == target ? 2 : 1);
                    }
                    withdrawChargedNecklace(target == City.ARDOUGNE ? 2 : 1);
                }
                attempts = 0;
                Bank.leave();
                boolean haveTools = Inventory.contains(HAMMER) && Inventory.contains(SAW);
                if (!haveTools) {
                    if (++geTrips > 3) {
                        stop(I18n.tr("Tools are missing and the GE can't supply them (coins too low?)."));
                        return -1;
                    }
                    Log.warn(I18n.tr("Hammer/saw missing; going to the GE."));
                    go(State.GE, "tools missing");
                    return 600;
                }
                boolean haveTablet = home == null || hasTeleportFor(home.city);
                if (!haveTablet) {
                    // A missing teleport tablet is fine: we just walk. Don't go to the GE
                    // only for a tablet (that used to happen on every start).
                    Log.info(I18n.tr("No teleport to %s; walking.", home == null ? giver.city : home.city));
                }
                Log.info(I18n.tr("Loadout: %d %s, %d bars, hammer=%s, saw=%s.",
                        Inventory.quantity(plankId), plankName(activeTier), Inventory.quantity(STEEL_BAR),
                        Inventory.contains(HAMMER), Inventory.contains(SAW)));
                geTrips = 0;
                phase = 0;
                go(State.SUPPLY, "loadout updated");
                return 500;
            }
            default:
                return 500;
        }
    }

    private boolean withdraw(int id, int n) {
        if (n <= 0) return true;
        int before = Inventory.quantity(id);
        if (before >= n) return true;
        return Bank.withdrawXAndWait(id, n - before);
    }

    // ==================================================================
    // SUPPLY: enough for the next contract?
    // ==================================================================
    private int stapSupply() {
        if (home == null) syncTier();
        int plankId = plankId(activeTier);
        int havePlanks = Inventory.quantity(plankId);
        int needPlanks = home == null ? carryPlanks() : Math.min(20, Math.max(carryPlanks(), home.maxPlanks + 2));
        boolean haveTools = Inventory.contains(HAMMER) && Inventory.contains(SAW);
        City targetCity = home != null ? home.city : giver.city;
        // A missing teleport is no reason for a bank/GE trip: the walker simply walks.
        // Only planks and tools are really required.
        boolean haveTablet = home == null || hasTeleportFor(targetCity);
        if (havePlanks >= needPlanks && haveTools) {
            if (!haveTablet) {
                Log.info(I18n.tr("No teleport to %s; walking.", targetCity));
            }
            if (home == null) {
                go(State.GIVER, "stock ok, get contract");
            } else {
                go(State.TRAVEL, "stock ok, go to house");
            }
            return 300;
        }
        go(State.BANK, "top up loadout");
        return 400;
    }

    // ==================================================================
    // GIVER: contract halen
    // ==================================================================
    private int stapGiver() {
        switch (phase) {
            case 0: { // walk to the giver
                WorldPoint pos = Players.position();
                if (pos == null) return 800;
                if (pos.distanceTo2D(giver.tile) > 3) {
                    if (!giver.city.contains(pos) && pos.distanceTo2D(giver.tile) > 25) {
                        if (tryTeleport(giver.city)) {
                            return 1200;
                        }
                    }
                    Walker.WalkState ws = Walker.step(giver.tile, 2);
                    if (ws == Walker.WalkState.STUCK || ws == Walker.WalkState.UNREACHABLE) {
                        if (++stuck > 14) {
                            if (giver != Giver.AMY) {
                                Log.warn(I18n.tr("Could not reach %s; going to Amy.", giver.npcName));
                                giver = Giver.AMY;
                                stuck = 0;
                                return 600;
                            }
                            stop(I18n.tr("Could not reach a contract giver."));
                            return -1;
                        }
                    } else {
                        stuck = 0;
                    }
                    setStatus(I18n.tr("heading to %s", giver.npcName));
                    return 500;
                }
                phase = 1;
                return 300;
            }
            case 1: { // find the NPC and talk to it
                Npc npc = findGiver();
                if (npc == null) {
                    if (++attempts > 12) {
                        if (giver != Giver.AMY) {
                            Log.warn(I18n.tr("%s not found; going to Amy.", giver.npcName));
                            giver = Giver.AMY;
                            attempts = 0;
                            phase = 0;
                            return 600;
                        }
                        stop(I18n.tr("Contract giver not found near %s.", giver.tile));
                        return -1;
                    }
                    Walker.step(giver.tile, 1);
                    return 700;
                }
                assigned = false;
                talked = false;
                dialogActions = 0;
                lastDialogSelectAt = 0;
                requestStart = System.currentTimeMillis();
                int lvlTier = level() >= 70 ? 4 : level() >= 50 ? 3 : level() >= 20 ? 2 : 1;
                String opt;
                if (lvlTier > activeTier && npc.hasOption("Last-tier contract")) {
                    // Above the chosen maximum: keep doing the same (cheaper) tier.
                    opt = "Last-tier contract";
                } else {
                    opt = npc.hasOption("Contract") ? "Contract" : "Talk-to";
                }
                Log.info(I18n.tr("Getting a contract from %s (%s).", giver.npcName, opt));
                npc.interact(opt);
                Wait.sleepUntil(Dialogue::isOpen, 4000);
                phase = 2;
                return 600;
            }
            case 2: { // run the dialogue until the contract is known
                readDialog(true);
                if (Dialogue.isOpen()) {
                    driveDialog();
                    if (++dialogActions > 60) {
                        stop(I18n.tr("The contract dialogue never gives an assignment."));
                        return -1;
                    }
                    return 400;
                }
                // dialogue closed: is there an assignment?
                if (home != null) {
                    Log.info(I18n.tr("Contract: %s in %s (%s).",
                            home.clientName, home.city, tierName(activeTier)));
                    phase = 0;
                    attempts = 0;
                    go(State.SUPPLY, "contract received");
                    return 500;
                }
                if (needAmy && giver != Giver.AMY) {
                    Log.info(I18n.tr("Not registered yet; going to Amy in Falador first."));
                    giver = Giver.AMY;
                    needAmy = false;
                    phase = 0;
                    return 600;
                }
                if (++attempts > 6) {
                    stop(I18n.tr("No contract received from %s.", giver.npcName));
                    return -1;
                }
                phase = 1;
                return 600;
            }
            default:
                return 500;
        }
    }

    private Npc findGiver() {
        Npc n = Npcs.query().withName(giver.npcName).within(15).nearestTo(giver.tile);
        if (n == null) {
            n = Npcs.query().withName(giver.npcName).nearest();
        }
        return n;
    }

    /**
     * Reads the dialogue/chat and extracts the client name (and possibly the tier).
     * Returns true when something new was found.
     */
    private boolean readDialog(boolean checkChat) {
        boolean found = false;
        String text = Dialogue.isOpen() ? Dialogue.text() : "";
        if (text == null) text = "";
        if (debug && checkChat && !text.isEmpty()) {
            Log.info(I18n.tr("Dialogue text: %s", text.replace('\n', ' ')));
            if (Dialogue.hasOptions()) Log.info(I18n.tr("Dialogue options: %s", Dialogue.options()));
            for (djurs.api.model.InterfaceInfo ii : Interfaces.open()) {
                String jt = ii.joinedText();
                if (jt != null && !jt.isBlank()) {
                    Log.info(I18n.tr("Interface %s: %s", ii.group(), jt.replace('\n', ' ')));
                }
            }
        }
        if (text.toLowerCase().contains("amy") && giver != Giver.AMY) {
            needAmy = true;
        }
        Home h = parseHome(text);
        if (h != null) {
            home = h;
            assigned = true;
            found = true;
            resetRepairTracking();
        }
        // Note: the tier-choice menu lists ALL tiers ("Beginner/Novice/Adept/
        // Expert Contract"). parseTier() would pick the first ("beginner") and
        // reset our tier. So only take tiers from real contract text, not from a
        // menu with multiple tiers.
        if (!multipleTiers(text)) {
            int t = parseTier(text);
            if (t > 0) {
                activeTier = t;
            }
        }
        if (checkChat) {
            List<Chat.Entry> msgs = Chat.gameMessagesSince(requestStart);
            for (Chat.Entry e : msgs) {
                String m = e.text();
                if (m == null) continue;
                Home ch = parseHome(m);
                if (ch != null) {
                    home = ch;
                    assigned = true;
                    found = true;
                    resetRepairTracking();
                }
                int ct = parseTier(m);
                if (ct > 0 && !multipleTiers(m)) activeTier = ct;
            }
        }
        if (found && debug) {
            Log.info(I18n.tr("Dialogue found: home=%s, tier=%d.",
                    home == null ? "-" : home.clientName, activeTier));
        }
        return found;
    }

    private Home parseHome(String text) {
        if (text == null || text.isEmpty()) return null;
        Matcher m = GO_SEE.matcher(text);
        while (m.find()) {
            Home h = Home.byClientName(m.group(1));
            if (h != null) return h;
        }
        // Fallback: zoek de klantnaam los (Dialogue.text() plakt soms woorden aan elkaar).
        String lower = text.toLowerCase();
        for (Home h : Home.values()) {
            String name = h.clientName.toLowerCase();
            int at = lower.indexOf(name);
            if (at < 0) continue;
            int end = at + name.length();
            boolean leftOk = at == 0 || !Character.isLetter(lower.charAt(at - 1));
            boolean rightOk = end >= lower.length() || !Character.isLetter(lower.charAt(end));
            // Accepteer ook "seeLarry" (letterlinks is de 'e' van see) als het "see"+naam is.
            boolean gluedSee = at >= 3 && lower.startsWith("see", at - 3);
            if ((leftOk || gluedSee) && rightOk) {
                return h;
            }
        }
        return null;
    }

    private int parseTier(String text) {
        if (text == null) return 0;
        String t = text.toLowerCase();
        if (t.contains("beginner")) return 1;
        if (t.contains("novice")) return 2;
        if (t.contains("adept")) return 3;
        if (t.contains("expert")) return 4;
        return 0;
    }

    /** True when the text contains more than one tier word (the tier-choice menu). */
    private boolean multipleTiers(String text) {
        if (text == null) return false;
        String t = text.toLowerCase();
        int n = 0;
        if (t.contains("beginner")) n++;
        if (t.contains("novice")) n++;
        if (t.contains("adept")) n++;
        if (t.contains("expert")) n++;
        return n > 1;
    }

    private void driveDialog() {
        if (!Dialogue.isOpen()) return;
        if (Dialogue.hasOptions()) {
            List<String> opts = Dialogue.options();
            if (opts == null || opts.isEmpty()) return;
            // Wait a moment after a choice: the dialogue menu refreshes the list
            // ("Please wait...") and otherwise the next tick clicks another (higher) tier.
            if (System.currentTimeMillis() - lastDialogSelectAt < 1500) {
                return;
            }
            String tierWord = tierName(activeTier);
            String pick = null;

            // Contract-tier menu: pick only our own tier. Never a more expensive/higher
            // tier (Adept/Expert) when Beginner/Novice is intended.
            boolean tierMenu = false;
            for (String o : opts) {
                String n = o == null ? "" : o.toLowerCase();
                if (n.contains("beginner contract") || n.contains("novice contract")
                        || n.contains("adept contract") || n.contains("expert contract")) {
                    tierMenu = true;
                    break;
                }
            }
            if (tierMenu) {
                String want = tierWord.toLowerCase();
                for (String o : opts) {
                    String n = o == null ? "" : o.toLowerCase();
                    if (n.startsWith(want) && n.contains("contract")) {
                        pick = o;
                        break;
                    }
                }
                if (pick == null) {
                    // Our tier is not selectable (yet): wait, don't click higher.
                    return;
                }
            } else {
                // 1) A contract of our tier.
                for (String o : opts) {
                    String n = o.toLowerCase();
                    if (n.contains(tierWord) && n.contains("contract")) { pick = o; break; }
                }
                // 2) Positive/register.
                if (pick == null) {
                    String[] prefer = {"contract", "yes", "please", "join", "sign", "i'd", "i would",
                            "okay", "ok", "sure", "help", "here to help", "accept"};
                    outer:
                    for (String o : opts) {
                        String n = o.toLowerCase();
                        if (n.contains("no ") || n.equals("no") || n.contains("goodbye")
                                || n.contains("rewards") || n.contains("not ")) {
                            continue;
                        }
                        for (String p : prefer) {
                            if (n.contains(p)) { pick = o; break outer; }
                        }
                    }
                }
                // 3) First non-declining option.
                if (pick == null) {
                    for (String o : opts) {
                        String n = o.toLowerCase();
                        if (!n.contains("no") && !n.contains("goodbye") && !n.contains("rewards")) {
                            pick = o;
                            break;
                        }
                    }
                }
                if (pick == null) pick = opts.get(0);
            }
            if (pick != null) {
                if (debug) Log.info(I18n.tr("Dialogue choice: %s", pick));
                if (Dialogue.selectOption(pick)) {
                    lastDialogSelectAt = System.currentTimeMillis();
                }
            }
            return;
        }
        if (Dialogue.canContinue()) {
            Dialogue.continueDialog();
        }
    }

    // ==================================================================
    // TRAVEL: to the house
    // ==================================================================
    private int stapTravel() {
        if (home == null) {
            go(State.GIVER, "no house known");
            return 400;
        }
        WorldPoint pos = Players.position();
        if (pos == null) return 800;
        if (pos.distanceTo2D(home.npcTile) > 4) {
            if (!home.city.contains(pos) && pos.distanceTo2D(home.npcTile) > 25) {
                if (tryTeleport(home.city)) {
                    return 1200;
                }
            }
            Walker.WalkState ws = Walker.step(home.npcTile, 3);
            if (ws == Walker.WalkState.STUCK || ws == Walker.WalkState.UNREACHABLE) {
                if (++stuck > 18) {
                    stop(I18n.tr("Walking to %s is stuck.", home.clientName));
                    return -1;
                }
            } else {
                stuck = 0;
            }
            setStatus(I18n.tr("heading to %s (%s)", home.clientName, home.city));
            return 500;
        }
        stuck = 0;
        attempts = 0;
        phase = 0;
        repairMiss = 0;
        go(State.REPAIR, "at the house");
        return 300;
    }

    // ==================================================================
    // REPAIR: do the hotspots
    // ==================================================================
    private int repairMiss;
    private long repairProgressAt;
    private int repairStaleReads;
    private long lastReachWalkAt;
    private int reachFailures;

    private int stapRepair() {
        if (home == null) {
            go(State.GIVER, "no house");
            return 400;
        }
        int[] varbs = readVarbs();
        int[] attention = attention(varbs);
        if (attention.length == 0) {
            boolean unknown = false;
            for (int v : varbs) if (v < 0) unknown = true;
            if (unknown && ++repairMiss <= 40) {
                // Varbits not in yet (just arrived): wait a bit.
                setStatus(I18n.tr("waiting for house data"));
                return 500;
            }
            lastVarbs = varbs;
            go(State.COMPLETE, "all hotspots done");
            return 300;
        }
        long now = System.currentTimeMillis();
        if (repairProgressAt <= 0) repairProgressAt = now;
        if (!sameVarbs(varbs, lastVarbs)) {
            repairProgressAt = now;
            repairStaleReads = 0;
        }
        if (debug && !sameVarbs(varbs, lastVarbs)) {
            Log.info(I18n.tr("Varbits %s: %s", home.clientName, java.util.Arrays.toString(varbs)));
        }
        lastVarbs = varbs;
        WorldPoint pos = Players.position();
        int plane = pos == null ? 0 : pos.getPlane();

        // Try a hotspot on the current floor first.
        boolean anyOnPlane = false;
        boolean waitingOnVarb = false;
        for (int idx : attention) {
            int objId = home.hotspots[idx];
            if (objId <= 0) continue;
            GameObject obj = Objects.query().withId(objId)
                    .where(o -> o.position().getPlane() == plane)
                    .nearest();
            if (obj == null) continue;
            anyOnPlane = true;
            String act = actionFor(obj, varbs[idx]);
            if (act == null) {
                // Varbit says e.g. 'Build' but the furniture is already built (or just
                // the other way around). Wait for the varbit to update; don't pick a
                // different action (Remove on our own work ruins the contract). Other
                // hotspots are still tried.
                waitingOnVarb = true;
                if (debug) {
                    Log.info(I18n.tr("Waiting for varbit update on hotspot %d (varb %d, options=%s).",
                            idx + 1, varbs[idx], obj.options()));
                }
                continue;
            }
            if (debug) {
                Log.info(I18n.tr("Hotspot %d (varb %d): %s at %s options=%s",
                        idx + 1, varbs[idx], act, obj.position(), obj.options()));
            }
            if (obj.interact(act)) {
                reachFailures = 0;
                int before = varbs[idx];
                boolean done;
                if ("Remove".equals(act)) {
                    // Remove must move the varbit to the 'Build' state (4).
                    done = Wait.sleepUntil(() -> {
                        int v = varb(idx);
                        return v >= 0 && v != before;
                    }, 8000);
                } else {
                    // Build/Repair: wait until the hotspot is really done (2 or 5-8)
                    // instead of merely 'different'. That way we never click again
                    // while the varbit still shows the old value.
                    done = Wait.sleepUntil(() -> {
                        int v = varb(idx);
                        return v == 2 || (v >= 5 && v <= 8);
                    }, 12000);
                }
                if (done) {
                    repairs++;
                    repairMiss = 0;
                    repairProgressAt = System.currentTimeMillis();
                    repairStaleReads = 0;
                } else {
                    repairMiss++;
                    if (debug) {
                        Log.info(I18n.tr("Hotspot %d not done yet (varb %d), retrying next round.",
                                idx + 1, varb(idx)));
                    }
                }
                return Wait.reactionMs();
            }
            // The click never went out ("I can't reach that!"): walk towards the
            // client's tile inside the house first. A closed door or a wall between
            // us and the hotspot makes the reach check give up; the walker opens
            // doors and paths around. If that does not help, approach the hotspot.
            repairMiss++;
            reachFailures++;
            if (debug) {
                Log.info(I18n.tr("Hotspot %d is unreachable; walking closer.", idx + 1));
            }
            if (reachFailures > 15) {
                stop(I18n.tr("Hotspot %d at %s stays unreachable.", idx + 1, home.clientName));
                return -1;
            }
            long walkNow = System.currentTimeMillis();
            if (walkNow - lastReachWalkAt >= 1200) {
                lastReachWalkAt = walkNow;
                if (reachFailures % 2 == 1) {
                    Walker.step(home.npcTile, 1);
                } else {
                    Walker.step(obj.position(), 1);
                }
            }
            return 700;
        }

        if (waitingOnVarb) {
            // Varbit lags behind the game; do nothing and read again.
            repairStaleReads++;
            setStatus(I18n.tr("waiting for varbit"));
            return 500;
        }

        if (!anyOnPlane) {
            // This floor is done: find the stairs/ladder.
            int climbed = climb(plane);
            if (climbed > 0) return climbed;
        }

        // Maybe we are still too far from the house or the object is briefly gone.
        if (System.currentTimeMillis() - repairProgressAt > 60000) {
            stop(I18n.tr("Hotspots at %s are not progressing (varbits %s).",
                    home.clientName, java.util.Arrays.toString(varbs)));
            return -1;
        }
        if (pos != null && pos.distanceTo2D(home.npcTile) > 6) {
            Walker.step(home.npcTile, 3);
        } else {
            GameObject near = Objects.query().withId(home.hotspots)
                    .where(o -> o.position().getPlane() == plane).nearest();
            if (near != null) Walker.step(near.position(), 2);
        }
        setStatus(I18n.tr("looking for hotspots at %s", home.clientName));
        return 900;
    }

    private int climb(int plane) {
        GameObject ladder = null;
        if (home.ladders.length > 0) {
            ladder = Objects.query().withId(home.ladders)
                    .where(o -> o.position().getPlane() == plane).nearest();
        }
        if (ladder == null) {
            ladder = Objects.query().withNameContains("Staircase")
                    .where(o -> o.position().getPlane() == plane).nearest();
        }
        if (ladder == null) {
            ladder = Objects.query().withNameContains("Ladder")
                    .where(o -> o.position().getPlane() == plane).nearest();
        }
        if (ladder == null) {
            return 0;
        }
        String dir = plane <= 0 ? "up" : "down";
        String act = null;
        for (String o : ladder.options()) {
            String n = o.toLowerCase();
            if (n.contains("climb") && n.contains(dir)) { act = o; break; }
        }
        if (act == null) {
            for (String o : ladder.options()) {
                if (o.toLowerCase().contains("climb")) { act = o; break; }
            }
        }
        if (act == null) {
            return 0;
        }
        Log.info(I18n.tr("Stairs: %s via %s at %s.", act, ladder.name(), ladder.position()));
        if (ladder.interact(act)) {
            Wait.sleepUntil(() -> {
                WorldPoint p = Players.position();
                return p != null && p.getPlane() != plane;
            }, 6000);
            return 600;
        }
        return 0;
    }

    private String actionFor(GameObject obj, int varb) {
        // Only the action that matches the varbit state. Never fall back to another
        // option: built/repaired furniture often still shows "Remove". If the varbit
        // has not updated right after an action, that fallback would ruin our own work
        // again (endless remove/build).
        String want = varb == 1 ? "Repair" : varb == 3 ? "Remove" : varb == 4 ? "Build" : null;
        if (want == null) return null;
        return obj.hasOption(want) ? want : null;
    }

    private int[] attention(int[] varbs) {
        int n = 0;
        boolean allUnknown = true;
        for (int v : varbs) {
            if (v >= 0) allUnknown = false;
            if (v == 1 || v == 3 || v == 4) n++;
        }
        if (n == 0) {
            // The varbits are leading: 0/2/5-8 means done. We used to look at object
            // options here, but finished furniture often still has "Remove", so a
            // completed house suddenly looked unfinished -> the script destroyed its
            // own work. Only fall back to the objects when all varbits are unknown.
            if (!allUnknown) {
                return new int[0];
            }
            int[] out = new int[8];
            int k = 0;
            for (int i = 0; i < 8; i++) {
                if (home.hotspots[i] <= 0) continue;
                GameObject obj = Objects.query().withId(home.hotspots[i]).nearest();
                if (obj != null && (obj.hasOption("Repair") || obj.hasOption("Remove") || obj.hasOption("Build"))) {
                    out[k++] = i;
                }
            }
            int[] res = new int[k];
            System.arraycopy(out, 0, res, 0, k);
            return res;
        }
        int[] res = new int[n];
        int k = 0;
        for (int i = 0; i < 8; i++) {
            if (varbs[i] == 1 || varbs[i] == 3 || varbs[i] == 4) res[k++] = i;
        }
        return res;
    }

    private int[] readVarbs() {
        int[] v = new int[8];
        for (int i = 0; i < 8; i++) {
            OptionalInt o = Vars.varbit(VARB_BASE + i);
            v[i] = o.isPresent() ? o.getAsInt() : -1;
        }
        return v;
    }

    private int varb(int idx) {
        return Vars.varbit(VARB_BASE + idx).orElse(-1);
    }

    private boolean sameVarbs(int[] a, int[] b) {
        for (int i = 0; i < 8; i++) {
            if (a[i] != b[i]) return false;
        }
        return true;
    }

    /** New contract: forget repair progress and the old varbit snapshot. */
    private void resetRepairTracking() {
        repairProgressAt = 0;
        repairStaleReads = 0;
        repairMiss = 0;
        reachFailures = 0;
        lastReachWalkAt = 0;
        java.util.Arrays.fill(lastVarbs, 99);
    }

    // ==================================================================
    // COMPLETE: talk to the client
    // ==================================================================
    private int stapComplete() {
        if (home == null) {
            go(State.GIVER, "no house");
            return 400;
        }
        int[] varbs = readVarbs();
        int[] attention = attention(varbs);
        if (attention.length > 0) {
            // Not done yet: back to the hotspots.
            go(State.REPAIR, "still hotspots left");
            return 400;
        }
        // Make sure we are on the right floor before talking to the client.
        WorldPoint here = Players.position();
        int curPlane = here == null ? 0 : here.getPlane();
        int wantPlane = home.upstairs() ? 1 : 0;
        if (curPlane != wantPlane) {
            int climbed = climb(curPlane);
            if (climbed > 0) return climbed;
        }
        if (Dialogue.isOpen()) {
            driveDialog();
            if (++dialogActions > 40) {
                stop(I18n.tr("The completion dialogue with %s is stuck.", home.clientName));
                return -1;
            }
            return 400;
        }
        if (talked) {
            // Dialogue is done: check whether it is really finished.
            int[] now = readVarbs();
            if (attention(now).length == 0) {
                contracts++;
                City city = home.city;
                Log.info(I18n.tr("Contract %d done at %s in %s (%d repairs total).",
                        contracts, home.clientName, city, repairs));
                home = null;
                giver = city.giver();
                talked = false;
                phase = 0;
                attempts = 0;
                if (maxContracts > 0 && contracts >= maxContracts) {
                    stop(I18n.tr("Completed the maximum of %d contracts.", maxContracts));
                    return -1;
                }
                go(State.SUPPLY, "next contract");
                return 500;
            }
            talked = false;
            go(State.REPAIR, "not done yet");
            return 500;
        }
        Npc npc = Npcs.query().withName(home.clientName).within(14).nearestTo(home.npcTile);
        if (npc == null) {
            int climbed = climb(Players.position() == null ? 0 : Players.position().getPlane());
            if (climbed > 0) return climbed;
            if (++attempts > 15) {
                stop(I18n.tr("%s not found to complete the contract.", home.clientName));
                return -1;
            }
            Walker.step(home.npcTile, 2);
            setStatus(I18n.tr("looking for %s", home.clientName));
            return 800;
        }
        Log.info(I18n.tr("Completing at %s.", home.clientName));
        npc.interact("Talk-to");
        if (!Wait.sleepUntil(Dialogue::isOpen, 5000)) {
            if (++attempts > 10) {
                stop(I18n.tr("Dialogue with %s won't start.", home.clientName));
                return -1;
            }
            return 700;
        }
        talked = true;
        dialogActions = 0;
        return 600;
    }

    // ==================================================================
    // Helpers
    // ==================================================================
    private int level() {
        int lvl = Skills.realLevel(Skill.CONSTRUCTION);
        if (lvl <= 0) {
            // Right after login the snapshot may still be empty.
            if (Skills.xpOrUnknown(Skill.CONSTRUCTION) < 0) return 0;
        }
        return lvl;
    }

    /** Between contracts: the plank type follows the Construction level (Beginner <20, Novice 20+). */
    private void syncTier() {
        int l = level();
        if (l <= 0) return;
        int t = l >= 70 ? 4 : l >= 50 ? 3 : l >= 20 ? 2 : 1;
        activeTier = Math.min(t, Math.max(1, maxTier));
    }

    private int plankId(int tier) {
        return tier <= 1 ? PLANK : OAK_PLANK;
    }

    private String plankName(int tier) {
        return tier <= 1 ? "Plank" : "Oak plank";
    }

    private String tierName(int tier) {
        switch (tier) {
            case 1: return "beginner";
            case 2: return "novice";
            case 3: return "adept";
            case 4: return "expert";
            default: return "novice";
        }
    }

    private int carryPlanks() {
        return 18;
    }

    private int have(int id) {
        return (int) Math.min(Integer.MAX_VALUE, BankCache.quantity(id) + Inventory.quantity(id));
    }

    private int price(int id) {
        int p = djurs.api.Prices.ge(id);
        if (p > 0) return p;
        return Math.max(1, djurs.api.GrandExchange.guidePrice(id, djurs.api.Items.name(id)));
    }

    private Boolean plagueDone;

    /** The Ardougne teleport (spell/tablet) needs Plague City; without the quest we travel by necklace. */
    private boolean plagueCityDone() {
        if (plagueDone == null) {
            try {
                plagueDone = Quests.isFinished(Quests.Quest.PLAGUE_CITY);
            } catch (Throwable t) {
                plagueDone = Boolean.FALSE;
            }
        }
        return plagueDone;
    }

    private boolean hasTeleportFor(City city) {
        if (city == City.ARDOUGNE && !plagueCityDone()) {
            return chargedNecklace() != null;
        }
        return Inventory.contains(city.tabletId);
    }

    private Item chargedNecklace() {
        for (Item it : Inventory.items()) {
            if (it == null) continue;
            String n = it.name();
            if (n != null && n.startsWith("Skills necklace(")) {
                return it;
            }
        }
        return null;
    }

    private int countInventoryNecklaces() {
        int n = 0;
        for (Item it : Inventory.items()) {
            if (it == null) continue;
            String name = it.name();
            if (name != null && name.startsWith("Skills necklace(")) {
                n += Math.max(1, it.quantity());
            }
        }
        return n;
    }

    private int countChargedNecklaces() {
        int n = countInventoryNecklaces();
        for (int id : NECKLACE_IDS) {
            n += BankCache.quantity(id);
        }
        return n;
    }

    private boolean withdrawChargedNecklace(int n) {
        if (countInventoryNecklaces() >= n) return true;
        for (int id : NECKLACE_IDS) {
            int inBank = Bank.quantity(id);
            if (inBank > 0 && Bank.withdrawXAndWait(id, Math.min(n, inBank))) {
                return true;
            }
        }
        return countInventoryNecklaces() >= n;
    }

    private boolean tryTeleport(City city) {
        if (city == City.ARDOUGNE && !plagueCityDone()) {
            return tryNecklaceTeleport();
        }
        if (!Inventory.contains(city.tabletId)) {
            return false;
        }
        int before = Inventory.quantity(city.tabletId);
        Log.info(I18n.tr("Teleport: %s.", city.tabletName));
        Inventory.interact(city.tabletName, "Break");
        boolean broke = Wait.sleepUntil(() -> Inventory.quantity(city.tabletId) < before
                || city.contains(Players.position()), 6000);
        if (!broke) {
            return false;
        }
        boolean arrived = Wait.sleepUntil(() -> city.contains(Players.position()), 8000);
        if (!arrived) {
            Log.warn(I18n.tr("Teleport to %s did not arrive (tablet used); continuing on foot.", city));
        }
        return arrived;
    }

    /** Without Plague City: rub the skills necklace and pick the Fishing Guild (in the Ardougne area). */
    private boolean tryNecklaceTeleport() {
        Item necklace = chargedNecklace();
        if (necklace == null) {
            return false;
        }
        Log.info(I18n.tr("Teleport: skills necklace -> Fishing Guild (Ardougne)."));
        if (!Inventory.interact(necklace, "Rub")) {
            return false;
        }
        if (!Wait.sleepUntil(Dialogue::hasOptions, 4000)) {
            Log.warn(I18n.tr("Skills necklace: no destination menu."));
            return false;
        }
        String pick = null;
        for (String o : Dialogue.options()) {
            if (o != null && o.toLowerCase().contains("fishing")) {
                pick = o;
                break;
            }
        }
        if (pick == null) {
            Log.warn(I18n.tr("Skills necklace: Fishing Guild not in the menu %s.", Dialogue.options()));
            if (Dialogue.canContinue()) Dialogue.continueDialog();
            return false;
        }
        Dialogue.selectOption(pick);
        boolean arrived = Wait.sleepUntil(() -> City.ARDOUGNE.contains(Players.position()), 10000);
        if (!arrived) {
            Log.warn(I18n.tr("Skills necklace teleport did not arrive; continuing on foot."));
        }
        return arrived;
    }

    private void go(State next, String reason) {
        stateSince = System.currentTimeMillis();
        phase = 0;
        attempts = 0;
        stuck = 0;
        reachFailures = 0;
        lastReachWalkAt = 0;
        if (debug) {
            Log.info(I18n.tr("State -> %s: %s", next, reason));
        }
        forceState(next, reason);
    }

    private void stop(String reason) {
        Log.info(I18n.tr("[Mahogany Homes stopped] %s", reason));
        setStatus(I18n.tr("stopped: %s", reason));
    }
}
