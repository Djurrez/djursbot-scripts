package community.magetrainingarena;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;

import djurs.api.Actions;
import djurs.api.Bank;
import djurs.api.BankLocation;
import djurs.api.Chat;
import djurs.api.Collision;
import djurs.api.Dialogue;
import djurs.api.Equipment;
import djurs.api.GeVisit;
import djurs.api.GroundItems;
import djurs.api.Health;
import djurs.api.I18n;
import djurs.api.Interact;
import djurs.api.Inventory;
import djurs.api.Log;
import djurs.api.Logout;
import djurs.api.Magic;
import djurs.api.Menu;
import djurs.api.Npcs;
import djurs.api.Players;
import djurs.api.Prices;
import djurs.api.Runes;
import djurs.api.Skills;
import djurs.api.Spell;
import djurs.api.Tab;
import djurs.api.Tabs;
import djurs.api.Vars;
import djurs.api.Walking;
import djurs.api.Widgets;
import djurs.api.XpTracker;
import djurs.api.model.GameObject;
import djurs.api.model.GroundItem;
import djurs.api.model.Item;
import djurs.api.model.Npc;
import djurs.api.model.Skill;
import djurs.api.model.Widget;
import djurs.coords.WorldPoint;
import djurs.plugin.BreakService;
import djurs.plugin.Plugins;
import djurs.script.Option;
import djurs.script.Overlay;
import djurs.script.Pause;
import djurs.script.Script;
import djurs.script.ScriptManifest;
import djurs.script.Tempo;
import djurs.script.Wait;
import djurs.walker.Walker;

import community.magetrainingarena.Goal.ShopItem;

/**
 * Mage Training Arena: earns pizazz points in all four rooms and spends them in the shop.
 *
 * Reads the points in the lobby -> checks the bank for what you already own -> takes runes and a staff (Grand Exchange
 * if needed) -> plays the rooms one by one up to the price of the goal -> buys it from the Rewards Guardian.
 * The points live in the game, so it can be stopped and started at any time.
 */
@ScriptManifest(
        name = "Mage Training Arena",
        version = "0.1.0",
        author = "b3scared",
        description = "Magic 33+: earns pizazz points in all four rooms for a rune pouch, Bones to Peaches, infinity, wands or your own point goal, and buys the reward."
)
public class MageTrainingArena extends Script {

    // ------------------------------------------------------------------
    // Options
    // ------------------------------------------------------------------
    @Option(label = "Save for", section = "Goal",
            description = "What you want from the shop. For a wand the lower wands you don't have yet are included.")
    Goal goal = Goal.RUNE_POUCH;

    @Option(label = "Buy the reward", section = "Goal",
            description = "Off = only earn the points and stop, so you can buy it yourself.")
    boolean buyReward = true;

    @Option(label = "Telekinetic", unit = "points", min = 0, max = 8000, section = "Own points", enabledBy = "goal=CUSTOM",
            description = "Play until you have this many points. 0 = skip this room.")
    int customTele = 0;

    @Option(label = "Alchemist", unit = "points", min = 0, max = 16000, section = "Own points", enabledBy = "goal=CUSTOM",
            description = "Play until you have this many points. 0 = skip this room.")
    int customAlch = 0;

    @Option(label = "Enchantment", unit = "points", min = 0, max = 32000, section = "Own points", enabledBy = "goal=CUSTOM",
            description = "Play until you have this many points. 0 = skip this room.")
    int customEnch = 0;

    @Option(label = "Graveyard", unit = "points", min = 0, max = 8000, section = "Own points", enabledBy = "goal=CUSTOM",
            description = "Play until you have this many points. 0 = skip this room.")
    int customGrave = 0;

    @Option(label = "Use staffs", section = "Runes",
            description = "Wields a staff of air, fire, earth or water (or a battle/mystic staff) per room, so you don't need those runes.")
    boolean useStaffs = true;

    @Option(label = "Buy missing staffs", section = "Runes", enabledBy = "useStaffs=true",
            description = "Buys the basic elemental staffs you don't have on the Grand Exchange.")
    boolean buyStaffs = true;

    @Option(label = "Buy runes", section = "Runes",
            description = "Buys all runes that are still needed on the Grand Exchange.")
    boolean buyRunes = true;

    @Option(label = "Keep coins in bank", section = "Runes", unit = "gp", min = 0, max = 2_000_000_000,
            description = "Cost limit: nothing is bought when the estimated price would leave fewer coins than this.")
    int coinReserve = 100_000;

    @Option(label = "Eat below", unit = "% hp", min = 40, max = 80, section = "Graveyard",
            description = "Eats bananas or peaches below this percentage in the Creature Graveyard, and goes on until 15% above it.")
    int eatBelow = 60;

    // ------------------------------------------------------------------
    // Places and ids
    // ------------------------------------------------------------------
    private static final WorldPoint PORTALS = new WorldPoint(3363, 3318, 0);
    private static final WorldPoint ENTRANCE = new WorldPoint(3363, 3304, 0);
    private static final WorldPoint UPSTAIRS = BankLocation.MAGE_TRAINING_ARENA.tile();
    private static final int SEARCH_RANGE = 45;

    private static final int COINS_ID = 995;
    private static final int EXIT_DOOR = 23677;
    private static final int[] POUCHES = {12791, 24416, 27281, 27509};

    private static final int GUARDIAN_MOVING = 6778;
    private static final int GUARDIAN_SOLVED = 6779;

    private static final int CUPBOARD_0 = 23678; // 23678..23689: six cupboards, closed and open
    private static final int COLLECTOR = 10734;
    private static final int ALCH_FIRST = 6893;  // boots, kiteshield, helm, emerald, longsword = 6893..6897
    private static final String[] ALCH_NAMES = {"boots", "kite", "helm", "emerald", "longsword"};
    private static final int EMPTY = 5;
    private static final String COINS = "Coins";

    private static final int HOLE = 23698;
    private static final int ORB = 6902;
    private static final int DRAGONSTONE = 6903;
    private static final int[] SHAPE_ITEMS = {6899, 6898, 6901, 6900};        // cube, cylinder, pentamid, icosahedron
    private static final int[] SHAPE_PILES = {23694, 23695, 23697, 23696};
    private static final int[] SHAPE_BONUS_CHILD = {10, 12, 14, 16};
    private static final WorldPoint[] SHAPE_CORNERS = {
            new WorldPoint(3347, 9655, 0), new WorldPoint(3378, 9655, 0),
            new WorldPoint(3379, 9624, 0), new WorldPoint(3346, 9624, 0)};

    private static final int[] BONE_PILES = {10725, 10726, 10727, 10728};
    private static final WorldPoint AT_BONES = new WorldPoint(3353, 9637, 1);
    private static final int CHUTE = 10735;
    private static final int BONE_FIRST = 6904; // 6904..6907 = 1..4 fruit per bone
    private static final int BANANA = 1963;
    private static final int PEACH = 6883;
    private static final int VARBIT_PEACHES = 1505;

    private static final int SHOP = 197;
    private static final int SHOP_ITEMS = 11;
    private static final int SHOP_CONFIRM = 9;

    /** Leaving a room because something failed, without a single point in between. */
    private static final int MAX_ROOM_RESETS = 4;
    private static final int MAX_EMERGENCIES = 5;
    private static final int MAX_DIALOGUE_CLICKS = 40;

    // ------------------------------------------------------------------
    // State
    // ------------------------------------------------------------------
    private final XpTracker xp = new XpTracker();
    private final Map<Room, Integer> points = new EnumMap<>(Room.class);
    private final Map<String, Integer> fails = new HashMap<>();
    /** What still has to be bought; null = not looked in the bank yet. */
    private List<ShopItem> plan;
    private Room packed;
    private boolean needIntro;
    private boolean wantOut;
    private int roomResets;
    /** Why the script wants to stop; in the Graveyard (falling bones) only after leaving the room. */
    private String stopWhy;
    private int emergencies;
    private GeVisit visit;
    private int geTrips;
    private volatile boolean optionsChanged;

    /** Staffs that could not be wielded (level too low). */
    private final Set<Integer> unusable = new HashSet<>();
    private boolean staffTrip;
    /** The weapon from before the start: 0 = not looked yet, -1 = none. */
    private int ownWeapon;
    private int restoreTries;

    /** Where we came into this room; the exit is right there. */
    private WorldPoint entry;
    /** Where the statue came to rest after the last cast, so we don't have to wait for it again. */
    private WorldPoint restedAt;
    private String lastMaze = "";
    private WorldPoint finish;
    private int mazes;

    private int alchBest = -1;
    private long alchChangedAt;
    private boolean alchTimed;
    private int alchOffset = -1;
    private long alchedAt;

    private boolean enchanting;
    private boolean eating;

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------
    @Override
    public void onStart() {
        xp.reset();
        Log.info(I18n.tr("Started: Magic %d, goal: %s.", magic(), goal));
    }

    @Override
    public void onStop() {
        // Standing still in the Graveyard is deadly: never stay behind there, whoever stops the script.
        try {
            if (Players.position() != null && currentRoom() == Room.GRAVEYARD) {
                if (Logout.logout()) {
                    Log.warn(I18n.tr("Stopped in the Graveyard: logged out, because the falling bones keep hurting you."));
                } else {
                    Log.warn(I18n.tr("Stopped in the Graveyard and logging out failed: walk out of the room yourself!"));
                }
            }
        } catch (RuntimeException e) {
            Log.warn(I18n.tr("Logging out at the stop failed: %s", e));
        }
        if (visit != null) {
            visit.stop("script stopped");
        }
        Log.info(I18n.tr("Stopped: points %s, %d Magic xp gained.", points, xp.gained(Skill.MAGIC)));
    }

    @Override
    public void onOptionsChanged() {
        optionsChanged = true; // handled in loop(), on the script's own thread
    }

    /** Logging out loses the maze in Telekinetic, and bones keep falling in the Graveyard: leave those rooms first. */
    @Override
    public boolean canBreak() {
        Room r = currentRoom();
        return visit == null && r != Room.GRAVEYARD && (r != Room.TELEKINETIC || microBreak());
    }

    /** A short break without logging out is fine inside the maze. */
    private static boolean microBreak() {
        return Plugins.get(BreakService.class)
                .map(b -> b.pendingKind() == BreakService.Phase.MICRO_BREAK).orElse(false);
    }

    @Override
    public Overlay overlay() {
        Overlay o = new Overlay("Mage Training Arena").row(I18n.tr("Status"), status()).row(I18n.tr("Goal"), goal);
        for (Room r : Room.PLAY_ORDER) {
            Integer p = points.get(r);
            o.row(r.label, (p == null ? "?" : p) + " / " + target(r));
        }
        return o.row(I18n.tr("Mazes"), mazes).skills(xp);
    }

    private static int magic() {
        return Skills.realLevel(Skill.MAGIC);
    }

    // ------------------------------------------------------------------
    // Main loop
    // ------------------------------------------------------------------
    @Override
    public int loop() {
        if (Players.position() == null) {
            return 600;
        }
        if (optionsChanged) {
            optionsChanged = false;
            plan = null;
            packed = null;
            geTrips = 0;
            staffTrip = false;
        }
        if (goal == Goal.CUSTOM && Arrays.stream(Room.values()).allMatch(r -> target(r) == 0)) {
            return halt(I18n.tr("Fill in how many points you want under Own points."));
        }
        for (Room r : Room.values()) {
            if (target(r) > 0 && magic() < spell(r).level()) {
                return halt(I18n.tr("Magic %d is needed for %s, you have %d.", spell(r).level(), r.label, magic()));
            }
        }
        if (visit != null) {
            return geStep();
        }
        if (Magic.spellbook() != Magic.Spellbook.STANDARD) {
            return miss(I18n.tr("The standard spellbook is needed"), 5);
        }
        xp.update();
        readPoints();
        Room here = currentRoom();
        if (Dialogue.isOpen()) {
            return dialogue();
        }
        if (here != null) {
            return inRoom(here);
        }
        if (stopWhy != null) {
            return halt(stopWhy);
        }
        wantOut = false;
        WorldPoint me = Players.position();
        if (Walker.inInstance() || me.y() > 9500 && me.x() > 3320 && me.x() < 3400) {
            setStatus(I18n.tr("Waiting for the room"));
            return miss(I18n.tr("In the arena, but no room recognised"), 30);
        }
        if (Pause.isRequested()) {
            setStatus(I18n.tr("Break coming up"));
            return Wait.random(600, 1000);
        }
        if (needIntro) {
            return intro();
        }
        if (points.size() < Room.values().length) {
            setStatus(I18n.tr("Walking to the arena to read the points"));
            if (me.distanceTo(PORTALS) <= 4 && me.plane() == 0) {
                return miss(I18n.tr("The points in the lobby are not readable"), 10);
            }
            return walk(PORTALS, 2);
        }
        if (plan == null) {
            return makePlan();
        }
        Room next = nextRoom();
        if (next == null) {
            if (goal != Goal.CUSTOM && buyReward && !plan.isEmpty()) {
                return buy(plan.get(0));
            }
            if (ownWeapon > 0 && !Equipment.isWearing(ownWeapon) && restoreTries < 3) {
                return restoreWeapon();
            }
            return halt(goal != Goal.CUSTOM && !buyReward
                    ? I18n.tr("Done: enough points for %s.", goal) : I18n.tr("Done: %s.", goal));
        }
        if (packed != next || Runes.castsLeft(spell(next)) < 1 || !Inventory.onlyContains(i -> Runes.isRune(i.id()))) {
            return pack(next);
        }
        return enter(next);
    }

    private Room nextRoom() {
        for (Room r : Room.PLAY_ORDER) {
            if (missing(r) > 0) {
                return r;
            }
        }
        return null;
    }

    private int missing(Room r) {
        return target(r) - points.getOrDefault(r, 0);
    }

    /** The total we want to have in this room. */
    private int target(Room r) {
        if (goal == Goal.CUSTOM) {
            return switch (r) {
                case TELEKINETIC -> customTele;
                case ALCHEMIST -> customAlch;
                case ENCHANTMENT -> customEnch;
                case GRAVEYARD -> customGrave;
            };
        }
        List<ShopItem> items = plan;
        return (items == null ? goal.items : items).stream().mapToInt(i -> i.cost(r)).sum();
    }

    private static Room currentRoom() {
        for (Room r : Room.values()) {
            if (Widgets.isOpen(r.group)) {
                return r;
            }
        }
        return null;
    }

    private void readPoints() {
        Room here = currentRoom();
        for (Room r : Room.values()) {
            int p = here == r ? number(r.group, Room.ROOM_POINTS_CHILD)
                    : here == null ? number(Room.LOBBY_GROUP, r.lobbyChild) : -1;
            if (p < 0) {
                continue;
            }
            if (here == Room.ALCHEMIST && r == here) {
                p += Inventory.quantity(COINS) / 100; // not deposited yet
            }
            Integer old = points.put(r, p);
            if (old == null || old != p) {
                Log.info(I18n.tr("%s: %d / %d points", r.label, p, target(r)));
                markProgress();
                if (old != null && p > old) {
                    roomResets = 0;
                }
            }
        }
    }

    private static int number(int group, int child) {
        Widget w = Widgets.get(group, child);
        String digits = w == null ? "" : w.plainText().replaceAll("[^0-9]", "");
        return digits.isEmpty() || digits.length() > 7 ? -1 : Integer.parseInt(digits);
    }

    private static Spell spell(Room r) {
        return switch (r) {
            case TELEKINETIC -> Spell.TELEKINETIC_GRAB;
            case ALCHEMIST -> magic() >= Spell.HIGH_LEVEL_ALCHEMY.level() ? Spell.HIGH_LEVEL_ALCHEMY : Spell.LOW_LEVEL_ALCHEMY;
            case ENCHANTMENT -> enchantSpells()[enchantTier() - 1];
            case GRAVEYARD -> peaches() ? Spell.BONES_TO_PEACHES : Spell.BONES_TO_BANANAS;
        };
    }

    private static Spell[] enchantSpells() {
        return new Spell[]{Spell.LVL_1_ENCHANT, Spell.LVL_2_ENCHANT, Spell.LVL_3_ENCHANT,
                Spell.LVL_4_ENCHANT, Spell.LVL_5_ENCHANT, Spell.LVL_6_ENCHANT};
    }

    /** Points per shape = tier of the spell. */
    private static int enchantTier() {
        Spell[] s = enchantSpells();
        int tier = 1;
        for (int i = 0; i < s.length; i++) {
            if (magic() >= s[i].level()) {
                tier = i + 1;
            }
        }
        return tier;
    }

    private static boolean peaches() {
        return Vars.varbit(VARBIT_PEACHES).orElse(0) > 0 && magic() >= Spell.BONES_TO_PEACHES.level();
    }

    /** Generous estimate of the casts for the points that are still missing. */
    private int casts(Room r) {
        int m = Math.max(0, missing(r));
        if (m == 0) {
            return 0;
        }
        return switch (r) {
            case TELEKINETIC -> (int) Math.ceil(m / 3.6 * 8.5) + 20; // 3.6 points and ~8.3 casts per maze
            case ALCHEMIST -> m * 100 / 30 + 40;                     // 30 coins per alch
            case ENCHANTMENT -> m / (enchantTier() + 1) + 25;
            case GRAVEYARD -> (int) Math.ceil(m / (peaches() ? 2.5 : 1.2)) + 15;
        };
    }

    // ------------------------------------------------------------------
    // Bank and Grand Exchange
    // ------------------------------------------------------------------

    /** Null when the bank is open, otherwise how long to wait. */
    private Integer openBank() {
        if (Bank.isOpen()) {
            return null;
        }
        if (Players.position().plane() != UPSTAIRS.plane() || Players.position().distanceTo(UPSTAIRS) > 8) {
            return walk(UPSTAIRS, 3);
        }
        if (!Bank.open() || !Wait.sleepUntil(Bank::isOpen, 5_000)) {
            return miss(I18n.tr("The bank did not open"), 6);
        }
        Wait.sleep(500, 900);
        return null;
    }

    private static boolean owns(ShopItem i) {
        if (i == ShopItem.BONES_TO_PEACHES) {
            return Vars.varbit(VARBIT_PEACHES).orElse(0) > 0;
        }
        int[] ids = i == ShopItem.RUNE_POUCH ? POUCHES : new int[]{i.id};
        return Inventory.contains(ids) || Equipment.isWearing(ids) || Bank.contains(ids);
    }

    /** Looks in the bank which parts of the goal you already have. */
    private int makePlan() {
        if (goal == Goal.CUSTOM) {
            plan = List.of();
            return Wait.reactionMs();
        }
        setStatus(I18n.tr("Bank: checking what you already have"));
        Integer wait = openBank();
        if (wait != null) {
            return wait;
        }
        List<ShopItem> todo = new ArrayList<>(goal.items);
        if (goal.items.get(0).isWand()) {
            // The highest wand you own makes all lower ones unnecessary.
            for (int i = goal.items.size() - 1; i >= 0; i--) {
                if (owns(goal.items.get(i))) {
                    todo = new ArrayList<>(goal.items.subList(i + 1, goal.items.size()));
                    break;
                }
            }
        } else {
            todo.removeIf(MageTrainingArena::owns);
        }
        if (todo.isEmpty()) {
            return halt(I18n.tr("You already have: %s.", goal));
        }
        plan = todo;
        Log.info(I18n.tr("Still to buy: %s.", plan));
        return Wait.reactionMs();
    }

    private int pack(Room room) {
        setStatus(I18n.tr("Taking runes for %s", room.label));
        packed = null;
        Integer wait = openBank();
        if (wait != null) {
            return wait;
        }
        Map<Runes.Rune, Integer> want = Runes.cost(spell(room));
        Bank.depositAllKeeping(i -> want.keySet().stream().anyMatch(r -> r.id() == i.id()));
        Wait.sleep(500, 900);

        if (ownWeapon == 0) {
            Item w = Equipment.slot(Equipment.Slot.WEAPON);
            ownWeapon = w == null ? -1 : w.id();
        }
        if (startShopping()) {
            return Wait.reactionMs();
        }

        int staff = useStaffs ? staffId(room) : -1;
        if (staff > 0 && !Equipment.isWearing(staff)) {
            if (!Bank.withdrawAndEquip(staff) || !Wait.sleepUntil(() -> Equipment.isWearing(staff), 2_500)) {
                count("staff");
                if (failCount("staff") >= 3) {
                    Log.warn(I18n.tr("The staff can't be wielded: going on without it."));
                    unusable.add(staff);
                    fails.remove("staff");
                }
                return Tempo.ms(Tempo.Kind.RETRY);
            }
            fails.remove("staff");
            // Puts the previous weapon in the bank.
            Bank.depositAllKeeping(i -> want.keySet().stream().anyMatch(r -> r.id() == i.id()));
            Wait.sleep(400, 700);
        }
        Set<Runes.Rune> free = Runes.fromEquipment();
        for (Map.Entry<Runes.Rune, Integer> e : want.entrySet()) {
            int id = e.getKey().id();
            int take = Math.min(e.getValue() * casts(room) - Inventory.quantity(id), Bank.quantity(id));
            if (take > 0 && !free.contains(e.getKey())) {
                Bank.withdrawXAndWait(id, take);
            }
        }
        if (Runes.castsLeft(spell(room)) < 1) {
            return miss(I18n.tr("No runes for %s: %s", spell(room).displayName(), Runes.missing(spell(room))), 4);
        }
        Bank.closeWithEscape();
        Wait.sleepUntil(() -> !Bank.isOpen(), 2_000);
        packed = room;
        ok();
        return Wait.reactionMs();
    }

    /** Starts a Grand Exchange visit when runes or staffs are missing and the cost limit allows it. The bank must be open. */
    private boolean startShopping() {
        boolean shopStaffs = useStaffs && buyStaffs && !staffTrip;
        boolean shopRunes = buyRunes && geTrips < 2;
        Set<Runes.Rune> staffs = EnumSet.noneOf(Runes.Rune.class);
        Set<Runes.Rune> worn = wornWithoutStaff();
        Map<Runes.Rune, Integer> total = new EnumMap<>(Runes.Rune.class);
        for (Room r : Room.values()) {
            int casts = casts(r);
            if (casts == 0) {
                continue;
            }
            Runes.Rune covered = useStaffs ? staffRune(r) : null;
            if (covered == null && shopStaffs) {
                covered = elements(r).stream().filter(e -> !worn.contains(e)).findFirst().orElse(null);
                if (covered != null) {
                    staffs.add(covered);
                }
            }
            Runes.Rune skip = covered;
            Runes.cost(spell(r)).forEach((rune, n) -> {
                if (rune != skip && !worn.contains(rune)) {
                    total.merge(rune, n * casts, Integer::sum);
                }
            });
        }
        Map<Runes.Rune, Integer> buy = new EnumMap<>(Runes.Rune.class);
        if (shopRunes) {
            total.forEach((rune, n) -> {
                int have = Bank.quantity(rune.id()) + Inventory.quantity(rune.id());
                if (have < n * 0.85) {
                    buy.put(rune, n - have);
                }
            });
        }
        if (buy.isEmpty() && staffs.isEmpty()) {
            return false;
        }
        long cost = 0;
        for (Runes.Rune e : staffs) {
            cost += estimate(Runes.stavesFor(e)[0], 1);
        }
        for (Map.Entry<Runes.Rune, Integer> e : buy.entrySet()) {
            cost += estimate(e.getKey().id(), e.getValue());
        }
        // One visit for the staffs and at most two for runes, whatever the outcome.
        staffTrip = true;
        if (!buy.isEmpty()) {
            geTrips++;
        }
        if (cost > Bank.quantity(COINS_ID) - (long) coinReserve) {
            Log.warn(I18n.tr("Runes and staffs cost about %d coins; that leaves fewer than %d in the bank. Nothing bought.",
                    cost, coinReserve));
            return false;
        }
        Log.info(I18n.tr("Buying on the GE for about %d coins: runes %s, staffs %s.", cost, buy, staffs));
        Bank.closeWithEscape();
        visit = new GeVisit().logPrefix("[MTA] ").ownerKey("mage-training-arena").buyRaises(2).retries(2).status(this::setStatus);
        for (Runes.Rune e : staffs) {
            visit.buy(Runes.stavesFor(e)[0], "Staff of " + e.name().toLowerCase(Locale.ROOT), 1);
        }
        buy.forEach((rune, n) -> visit.buy(rune.id(), runeName(rune), n));
        return true;
    }

    /** Guide price with a margin. */
    private static long estimate(int id, int quantity) {
        return (long) (Math.max(1, Prices.ge(id)) * 1.25 * quantity);
    }

    /** Elements of the spell that have a staff, most expensive first. */
    private static List<Runes.Rune> elements(Room r) {
        Map<Runes.Rune, Integer> cost = Runes.cost(spell(r));
        List<Runes.Rune> l = new ArrayList<>(cost.keySet());
        l.removeIf(e -> Runes.stavesFor(e).length == 0);
        // At equal cost earth in the Graveyard and water elsewhere, so both stocks go down equally.
        l.sort(Comparator.comparingInt((Runes.Rune e) -> -cost.get(e))
                .thenComparingInt(e -> e == (r == Room.GRAVEYARD ? Runes.Rune.EARTH : Runes.Rune.WATER) ? 0 : 1));
        return l;
    }

    /** A staff we have for this room, or -1. The bank must be open. */
    private int staffId(Room r) {
        for (Runes.Rune e : elements(r)) {
            for (int id : Runes.stavesFor(e)) {
                if (!unusable.contains(id) && (Equipment.isWearing(id) || Inventory.contains(id) || Bank.contains(id))) {
                    return id;
                }
            }
        }
        return -1;
    }

    /** The element that staff gives, or null. */
    private Runes.Rune staffRune(Room r) {
        int id = staffId(r);
        return id < 0 ? null : elements(r).stream()
                .filter(e -> Arrays.stream(Runes.stavesFor(e)).anyMatch(s -> s == id)).findFirst().orElse(null);
    }

    /** Runes from a tome for example; the staff itself changes per room and doesn't count. */
    private Set<Runes.Rune> wornWithoutStaff() {
        Set<Runes.Rune> s = EnumSet.noneOf(Runes.Rune.class);
        s.addAll(Runes.fromEquipment());
        if (useStaffs) {
            s.removeIf(e -> Equipment.isWearing(Runes.stavesFor(e)));
        }
        return s;
    }

    private int restoreWeapon() {
        setStatus(I18n.tr("Taking your own weapon back"));
        Integer wait = openBank();
        if (wait != null) {
            return wait;
        }
        restoreTries++;
        if (!Bank.withdrawAndEquip(ownWeapon) && restoreTries >= 3) {
            Log.warn(I18n.tr("Could not wield your own weapon again; it is in the bank."));
        }
        return Tempo.ms(Tempo.Kind.UI_STEP);
    }

    private static String runeName(Runes.Rune r) {
        String n = r.name();
        return n.charAt(0) + n.substring(1).toLowerCase(Locale.ROOT) + " rune";
    }

    private int geStep() {
        if (!visit.done()) {
            visit.step();
            return Wait.reactionMs();
        }
        String why = visit.failure();
        if (why != null && !why.isBlank()) {
            Log.warn(I18n.tr("Buying on the GE failed: %s", why));
        }
        if (!visit.skipped().isEmpty()) {
            Log.warn(I18n.tr("Not bought: %s", visit.skipped().values()));
        }
        visit = null;
        return Wait.reactionMs();
    }

    // ------------------------------------------------------------------
    // Lobby and shop
    // ------------------------------------------------------------------
    private int enter(Room room) {
        WorldPoint me = Players.position();
        if (me.plane() != 0 || me.distanceTo(PORTALS) > 6) {
            setStatus(I18n.tr("Walking to the portals"));
            return walk(PORTALS, 2);
        }
        if (room != Room.ENCHANTMENT && !mainBook(spell(room))) {
            return miss("spellbook", I18n.tr("%s is not visible: set the spellbook back to the main menu",
                    spell(room).displayName()), 4);
        }
        setStatus(I18n.tr("Entering: %s", room.label));
        GameObject door = nearest(room.door);
        long at = System.currentTimeMillis();
        if (door != null && door.interact("Enter")) {
            Wait.sleepUntil(() -> currentRoom() != null || Dialogue.isOpen() || mentionsGuardian(at), 8_000);
            if (currentRoom() == room) {
                entry = Players.position();
                restedAt = null;
                lastMaze = "";
                alchBest = alchOffset = -1;
                alchTimed = false;
                ok();
                Wait.sleep(900, 1_400);
                return Wait.reactionMs();
            }
            if (mentionsGuardian(at)) {
                needIntro = true;
                return Wait.reactionMs();
            }
        }
        return miss(I18n.tr("Could not enter %s", room.label), 6);
    }

    /** After enchanting the spellbook stays in the Jewellery Enchantments submenu; the client doesn't go back itself. */
    private boolean mainBook(Spell spell) {
        if (!Tabs.open(Tab.MAGIC)) {
            return false;
        }
        if (Wait.sleepUntil(() -> spellVisible(spell), 1_000)) {
            return true;
        }
        setStatus(I18n.tr("Spellbook back to the main menu"));
        for (Widget w : Widgets.group(Magic.GROUP)) {
            String action = w.isVisible() ? backAction(w) : null;
            if (action != null && Interact.leftClick(w, action, null)
                    && Wait.sleepUntil(() -> spellVisible(spell), 2_000)) {
                return true;
            }
        }
        return false;
    }

    private static boolean spellVisible(Spell spell) {
        Widget w = Magic.widget(spell);
        return w != null && w.isVisible();
    }

    /** The action of a back button, or null when this isn't one. */
    private static String backAction(Widget w) {
        String first = null;
        for (String a : w.actions()) {
            if (a == null || a.isBlank()) {
                continue;
            }
            if (isBack(a)) {
                return a;
            }
            first = first == null ? a : first;
        }
        return first != null && (isBack(w.plainName()) || isBack(w.plainText())) ? first : null;
    }

    private static boolean isBack(String s) {
        String l = s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
        return l.equals("back") || l.equals("return") || l.equals("close") || l.startsWith("back to") || l.startsWith("return to");
    }

    private static boolean mentionsGuardian(long since) {
        String text = Dialogue.isOpen() ? Dialogue.text() : null;
        return text != null && text.contains("Entrance Guardian")
                || Chat.findGameMessage(since, t -> t.contains("Entrance Guardian")) != null;
    }

    /** First visit: the Entrance Guardian has to let you in. */
    private int intro() {
        setStatus(I18n.tr("Talking to the Entrance Guardian"));
        Npc g = Npcs.query().where(n -> n.id() == 5978 || "Entrance Guardian".equals(n.name())).nearest(15);
        if (g == null || Players.position().plane() != 0) {
            return walk(ENTRANCE, 3);
        }
        if (!g.interact("Talk-to") || !Wait.sleepUntil(Dialogue::isOpen, 6_000)) {
            return miss(I18n.tr("The Entrance Guardian doesn't talk"), 6);
        }
        long quiet = System.currentTimeMillis();
        for (int i = 0; i < MAX_DIALOGUE_CLICKS && System.currentTimeMillis() - quiet < 2_500; i++) {
            if (Dialogue.isOpen()) {
                quiet = System.currentTimeMillis();
                dialogue();
            }
            Wait.sleep(500, 800);
        }
        needIntro = false;
        return Wait.reactionMs();
    }

    private int dialogue() {
        count("dialogue");
        if (failCount("dialogue") > 2 * MAX_DIALOGUE_CLICKS) {
            return halt(I18n.tr("A dialogue does not close."));
        }
        if (Dialogue.hasOptions()) {
            List<String> options = Dialogue.options();
            String pick = null;
            for (String key : new String[]{"new to this place", "bye", "yes"}) {
                for (String o : options) {
                    if (pick == null && o.toLowerCase(Locale.ROOT).contains(key)) {
                        pick = o;
                    }
                }
            }
            if (pick == null && !options.isEmpty()) {
                pick = options.get(options.size() - 1);
            }
            Tempo.pause(Tempo.Kind.DIALOG_OPTION_READ);
            if (pick != null) {
                Dialogue.selectOption(pick);
            }
        } else if (Dialogue.canContinue()) {
            String text = Dialogue.text();
            if (text != null && text.contains("talk to the Entrance Guardian")) {
                needIntro = true;
            }
            Dialogue.continueDialog();
        }
        return Tempo.ms(Tempo.Kind.DIALOG_NEXT);
    }

    private static int carried(ShopItem i) {
        return i == ShopItem.RUNE_POUCH ? Inventory.count(POUCHES) : Inventory.count(i.id);
    }

    private int bought(ShopItem item) {
        Log.info(I18n.tr("Bought: %s", item.label));
        plan.remove(item);
        ok();
        markProgress();
        Wait.sleep(700, 1_100);
        return Wait.reactionMs();
    }

    private int buy(ShopItem item) {
        setStatus(I18n.tr("Buying: %s", item.label));
        if (Players.position().plane() != UPSTAIRS.plane() || Players.position().distanceTo(UPSTAIRS) > 10) {
            return walk(UPSTAIRS, 3);
        }
        ShopItem old = item.tradeIn();
        if (old != null && !Inventory.contains(old.id)) {
            if (Equipment.isWearing(old.id)) {
                Equipment.unequip(old.label);
                return Wait.sleepUntil(() -> Inventory.contains(old.id), 3_000) ? Tempo.ms(Tempo.Kind.UI_STEP)
                        : miss("wand", I18n.tr("Could not take off %s", old.label), 6);
            }
            Integer wait = openBank();
            if (wait != null) {
                return wait;
            }
            if (Inventory.isFull()) {
                return depositAll();
            }
            Bank.withdrawXAndWait(old.id, 1);
            return Inventory.contains(old.id) ? Tempo.ms(Tempo.Kind.UI_STEP)
                    : miss(I18n.tr("%s to hand in was not found", old.label), 5);
        }
        if (Inventory.isFull()) {
            Integer wait = openBank();
            return wait != null ? wait : depositAll();
        }
        if (Bank.isOpen()) {
            Bank.closeWithEscape();
            return Wait.sleepUntil(() -> !Bank.isOpen(), 2_000) ? Tempo.ms(Tempo.Kind.UI_STEP)
                    : miss(I18n.tr("The bank does not close"), 6);
        }
        if (!Widgets.isOpen(SHOP)) {
            Npc g = Npcs.query().where(n -> n.id() == 5984 || "Rewards Guardian".equals(n.name())).nearest(20);
            if (g == null || !g.interact("Trade-with") || !Wait.sleepUntil(() -> Widgets.isOpen(SHOP), 8_000)) {
                return miss(I18n.tr("The shop of the Rewards Guardian does not open"), 6);
            }
            Wait.sleep(700, 1_100);
        }
        List<Widget> items = Widgets.children(SHOP, SHOP_ITEMS);
        Widget w = items.stream().filter(i -> i.itemId() == item.id).findFirst().orElseGet(() -> items.stream()
                .filter(i -> i.plainName().equalsIgnoreCase(item.label)).findFirst().orElse(null));
        if (w == null) {
            return miss(I18n.tr("%s was not found in the shop", item.label), 4);
        }
        String action = w.actions().stream().filter(a -> a != null && !a.isBlank() && !a.equals("Examine"))
                .findFirst().orElse(null);
        int had = carried(item);
        int teleBefore = points.getOrDefault(Room.TELEKINETIC, 0);
        // Never confirm without a successful selection: something else could be bought.
        if (action == null || !w.interact(action)) {
            return miss(I18n.tr("Could not select %s", item.label), 5);
        }
        Wait.sleep(700, 1_100);
        BooleanSupplier got = () -> carried(item) > had || item == ShopItem.BONES_TO_PEACHES && owns(item);
        Widget confirm = Widgets.get(SHOP, SHOP_CONFIRM);
        if (!got.getAsBoolean() && confirm != null) {
            confirm.interact(confirm.actions().stream().filter(s -> s != null && !s.isBlank()).findFirst().orElse("Buy"));
        }
        if (Wait.sleepUntil(got, 4_000)) {
            return bought(item);
        }
        // Item not seen but paid for? Then don't save up and buy again.
        readPoints();
        if (points.getOrDefault(Room.TELEKINETIC, 0) <= teleBefore - item.cost(Room.TELEKINETIC)) {
            return bought(item);
        }
        return miss(I18n.tr("%s was not received", item.label), 4);
    }

    private int depositAll() {
        Bank.depositInventoryAndWait();
        return Inventory.isFull() ? miss(I18n.tr("Could not empty the inventory"), 5) : Tempo.ms(Tempo.Kind.UI_STEP);
    }

    // ------------------------------------------------------------------
    // Rooms
    // ------------------------------------------------------------------
    private int inRoom(Room room) {
        if (missing(room) <= 0 && points.containsKey(room)) {
            wantOut = true;
        }
        if (!wantOut && Runes.castsLeft(spell(room)) < 1 && !(room == Room.GRAVEYARD && fruit() > 0)) {
            Log.info(I18n.tr("Out of runes in %s.", room.label));
            packed = null;
            wantOut = true;
        }
        if (wantOut) {
            return leave(room);
        }
        return switch (room) {
            case TELEKINETIC -> telekinetic();
            case ALCHEMIST -> alchemist();
            case ENCHANTMENT -> enchantment();
            case GRAVEYARD -> graveyard();
        };
    }

    /** Leaves the room to start over; stops when that keeps happening without earning points. */
    private int giveUp(String why) {
        roomResets++;
        Log.warn(why + " (" + roomResets + "/" + MAX_ROOM_RESETS + ")");
        if (roomResets >= MAX_ROOM_RESETS) {
            return halt(why);
        }
        fails.clear();
        wantOut = true;
        return Tempo.ms(Tempo.Kind.RETRY);
    }

    private int leave(Room room) {
        setStatus(I18n.tr("Leaving: %s", room.label));
        // First hand in what we still carry; if that fails, leave anyway.
        if (room == Room.ENCHANTMENT && Inventory.contains(ORB) && failCount("orbs") < 3) {
            return depositOrbs();
        }
        if (room == Room.ALCHEMIST && Inventory.contains(COINS) && failCount("coins") < 3) {
            return depositCoins();
        }
        if (room == Room.GRAVEYARD) {
            int hp = Health.percent();
            if (hp < eatBelow && fruit() > 0 && failCount("eat") < 3) {
                return eat(hp);
            }
            if (hp < eatBelow && bones() > 0 && Runes.castsLeft(spell(room)) > 0 && failCount("rescue") < 3) {
                count("rescue");
                return bonesToFruit(spell(room));
            }
            if (hp < 25 && failCount("general") >= 2) {
                return emergency(I18n.tr("%d%% hp left and the exit does not work", hp));
            }
            if (fruit() > 0 && failCount("fruit") < 3) {
                return depositFruit();
            }
        }
        GameObject door = nearest(EXIT_DOOR);
        if (door == null) {
            WorldPoint exit = exitOf(room);
            if (exit != null && exit.distanceTo(Players.position()) > 4) {
                Walking.walkToAndWait(exit, 3, 12_000);
            }
            return miss(I18n.tr("Exit not found"), 10);
        }
        if (click(door, "Enter") && Wait.sleepUntil(() -> currentRoom() == null, 10_000)) {
            wantOut = false;
            ok();
            Wait.sleep(1_500, 2_200); // the lobby has to show the new points first
            return Wait.reactionMs();
        }
        return miss(I18n.tr("The exit does not work"), 10);
    }

    private WorldPoint exitOf(Room room) {
        if (entry != null) {
            return entry;
        }
        return switch (room) {
            case ALCHEMIST -> new WorldPoint(3364, 9623, 2);
            case ENCHANTMENT -> new WorldPoint(3363, 9640, 0);
            case GRAVEYARD -> new WorldPoint(3363, 9640, 1);
            case TELEKINETIC -> null; // an instance: no fixed tile
        };
    }

    // ------------------------------------------------------------------
    // Telekinetic Theatre
    // ------------------------------------------------------------------
    private static Npc guardian() {
        return Npcs.query().where(n -> "Maze Guardian".equals(n.name()) || n.id() >= 6777 && n.id() <= GUARDIAN_SOLVED).nearest();
    }

    private static boolean solved(Npc g) {
        return g.id() == GUARDIAN_SOLVED || g.hasOption("New-maze");
    }

    /** Waits until the statue stands still and returns the tile, or null when it is gone. */
    private static WorldPoint settled(int timeout) {
        long end = System.currentTimeMillis() + timeout;
        WorldPoint last = null;
        boolean slid = false;
        long since = 0;
        while (System.currentTimeMillis() < end) {
            Npc g = guardian();
            if (g == null) {
                return null;
            }
            boolean moving = g.id() == GUARDIAN_MOVING || g.isMoving();
            slid |= g.id() == GUARDIAN_MOVING;
            if (moving || !g.position().equals(last)) {
                last = g.position();
                since = System.currentTimeMillis();
            } else if (System.currentTimeMillis() - since >= (slid ? 150 : 700)) {
                return last;
            }
            Wait.sleep(50);
        }
        return last;
    }

    private int telekinetic() {
        Npc g = guardian();
        if (g == null) {
            return findMaze();
        }
        if (solved(g)) {
            return nextMaze(g);
        }
        boolean still = g.id() != GUARDIAN_MOVING && !g.isMoving() && g.position().equals(restedAt);
        WorldPoint at = still ? restedAt : settled(10_000);
        if (at == null) {
            return 600;
        }
        g = guardian();
        if (g == null || solved(g)) {
            return 300;
        }
        Collision.Map map = Collision.map(at.plane());
        Maze.Bounds bounds = null;
        if (map != null) {
            Set<WorldPoint> area = playerArea(map);
            bounds = Maze.around(at, map::canMove, (x, y) -> area.contains(new WorldPoint(x, y, at.plane())));
        }
        if (bounds == null) {
            Walking.walkToAndWait(at, 6, 8_000);
            return miss(I18n.tr("Maze not recognised"), 10);
        }
        String shape = Maze.shape(bounds, map::canMove);
        String maze = bounds + shape;
        if (!maze.equals(lastMaze)) {
            lastMaze = maze;
            Maze.Known known = Maze.recognise(shape);
            finish = known == null ? null
                    : new WorldPoint(bounds.minX() + known.finishX(), bounds.minY() + known.finishY(), at.plane());
            Log.debug("[mta] maze " + (known == null ? "unknown: " + shape : "nr " + Maze.KNOWN.indexOf(known))
                    + ", statue " + at + ", finish " + finish);
        }
        List<Maze.Side> moves = finish == null ? null : Maze.solve(at, finish, map::canMove);
        if (moves == null) {
            return giveUp(I18n.tr("This maze is not known: taking another one"));
        }
        if (moves.isEmpty()) {
            setStatus(I18n.tr("Maze solved"));
            if (!Wait.sleepUntil(() -> guardian() == null || solved(guardian()), 5_000)) {
                return giveUp(I18n.tr("The maze is not finished where expected: taking another one"));
            }
            return Wait.random(50, 150);
        }
        Maze.Bounds around = bounds;
        Maze.Side side = moves.get(0);
        if (!bounds.onSide(Players.position(), side) && Players.isMoving()) {
            // Already on the way since the last cast.
            Wait.sleepUntil(() -> around.onSide(Players.position(), side) || !Players.isMoving(), 8_000);
        }
        WorldPoint me = Players.position();
        if (!bounds.onSide(me, side) || me.distanceTo(at) > 14) {
            setStatus(I18n.tr("Walking around the maze (%d moves left)", moves.size()));
            WorldPoint stand = stand(bounds, side, moves.size() > 1 ? moves.get(1) : null, at.plane());
            if (stand == null || !Walking.walkToAndWait(stand, 0, 12_000) && !bounds.onSide(Players.position(), side)) {
                return failCount("side") >= 5 ? giveUp(I18n.tr("Could not reach the side of the maze"))
                        : miss("side", I18n.tr("Could not reach the side of the maze"), 10);
            }
            return Wait.random(150, 350);
        }
        setStatus(I18n.tr("Telekinetic Grab (%d moves left)", moves.size()));
        if (!grab(g)) {
            return miss("grab", I18n.tr("Could not cast on the statue"), 10);
        }
        boolean moved = Wait.sleepUntil(() -> {
            Npc n = guardian();
            return n == null || n.id() == GUARDIAN_MOVING || !n.position().equals(at) || solved(n);
        }, 6_000);
        if (!moved) {
            return failCount("grab") >= 5 ? giveUp(I18n.tr("The statue did not move"))
                    : miss("grab", I18n.tr("The statue did not move"), 10);
        }
        // Walk to the next side while the statue is still sliding.
        if (moves.size() > 1 && !bounds.onSide(Players.position(), moves.get(1))) {
            WorldPoint next = stand(bounds, moves.get(1), moves.size() > 2 ? moves.get(2) : null, at.plane());
            if (next != null) {
                Walking.walkToward(next);
            }
        }
        restedAt = settled(10_000);
        ok();
        markProgress();
        return Wait.random(150, 400);
    }

    /** Magic.castOn refuses this spell on an npc (it is listed as a ground item spell), so select and click. */
    private static boolean grab(Npc g) {
        if (!Magic.select(Spell.TELEKINETIC_GRAB)) {
            return false;
        }
        Tempo.pause(Tempo.Kind.UI_QUICK);
        if (Actions.clickNpc(g, Actions.ACTOR_POINTS, "Cast", g.name(), 30.0)) {
            return true;
        }
        Menu.cancelSelection();
        return false;
    }

    /** A reachable tile on this side; at equal distance the one closest to the side that comes next. */
    private static WorldPoint stand(Maze.Bounds bounds, Maze.Side side, Maze.Side after, int plane) {
        WorldPoint me = Players.position();
        for (int out = 0; out <= 3; out++) {
            List<WorldPoint> line = bounds.line(side, out, plane);
            line.sort(Comparator.comparingInt(p -> p.distanceTo(me)
                    + (after == null ? 0 : bounds.line(after, 0, plane).stream().mapToInt(p::distanceTo).min().orElse(0))));
            for (WorldPoint p : line) {
                if (Collision.isWalkable(p) && Collision.isReachable(p)) {
                    return p;
                }
            }
        }
        return null;
    }

    /** Statue not in view (npcs only appear within ~15 tiles): look the maze up on the collision map and walk there. */
    private int findMaze() {
        setStatus(I18n.tr("Looking for the maze"));
        if (Wait.sleepUntil(() -> guardian() != null, 2_500)) {
            return Wait.random(50, 150);
        }
        WorldPoint me = Players.position();
        Collision.Map map = Collision.map(me.plane());
        Maze.Bounds b = map == null ? null : Maze.find(map::canMove, me.x(), me.y(), 50);
        WorldPoint to = b == null ? null : Arrays.stream(Maze.Side.values()).map(s -> stand(b, s, null, me.plane()))
                .filter(Objects::nonNull).min(Comparator.comparingInt(p -> p.distanceTo(me))).orElse(null);
        if (to != null) {
            Walking.walkToAndWait(to, 2, 20_000);
            if (Wait.sleepUntil(() -> guardian() != null, 2_000)) {
                ok();
                return Wait.random(50, 150);
            }
        }
        return miss(I18n.tr("The Maze Guardian was not found"), 8);
    }

    /** All tiles the player can get to. */
    private static Set<WorldPoint> playerArea(Collision.Map map) {
        WorldPoint me = Players.position();
        Set<WorldPoint> seen = new HashSet<>();
        ArrayDeque<WorldPoint> queue = new ArrayDeque<>();
        seen.add(me);
        queue.add(me);
        while (!queue.isEmpty() && seen.size() < 4_000) {
            WorldPoint p = queue.poll();
            for (Maze.Side s : Maze.Side.values()) {
                WorldPoint n = new WorldPoint(p.x() + s.dx, p.y() + s.dy, p.plane());
                if (map.canMove(p.x(), p.y(), s.dx, s.dy) && seen.add(n)) {
                    queue.add(n);
                }
            }
        }
        return seen;
    }

    private int nextMaze(Npc g) {
        lastMaze = "";
        if (Pause.isRequested() && !microBreak()) {
            wantOut = true;
            return Wait.reactionMs();
        }
        setStatus(I18n.tr("Next maze"));
        WorldPoint before = g.position();
        restedAt = null;
        BooleanSupplier elsewhere = () -> Players.position().distanceTo(before) > 25;
        if (g.distance() > 8) {
            Walking.walkToAndWait(before, 6, 8_000);
        }
        if (g.interact("New-maze")) {
            Wait.sleepUntil(() -> {
                Npc n = guardian();
                return Dialogue.isOpen() || elsewhere.getAsBoolean() || n != null && !solved(n) && !n.position().equals(before);
            }, 8_000);
            Npc n = guardian();
            if (elsewhere.getAsBoolean() || n != null && !solved(n)) {
                mazes++;
                entry = Players.position();
                ok();
                Wait.sleep(600, 1_000);
                return Wait.reactionMs();
            }
            if (Dialogue.isOpen()) {
                return Wait.reactionMs();
            }
        }
        return failCount("next") >= 4 ? giveUp(I18n.tr("Could not start a new maze"))
                : miss("next", I18n.tr("Could not start a new maze"), 10);
    }

    // ------------------------------------------------------------------
    // Alchemists' Playground
    // ------------------------------------------------------------------

    /** The item that is worth 30 coins now: 0..4, or -1. */
    private static int bestAlch() {
        for (int i = 0; i < 5; i++) {
            if (number(Room.ALCHEMIST.group, 12 + i) == 30) {
                Widget w = Widgets.get(Room.ALCHEMIST.group, 7 + i);
                String t = w == null ? "" : w.plainText().toLowerCase(Locale.ROOT);
                for (int k = 0; k < ALCH_NAMES.length; k++) {
                    if (t.contains(ALCH_NAMES[k])) {
                        return k;
                    }
                }
            }
        }
        return -1;
    }

    private static boolean isAlchItem(Item i) {
        return i.id() >= ALCH_FIRST && i.id() < ALCH_FIRST + 5;
    }

    private int alchemist() {
        int best = bestAlch();
        if (best < 0) {
            return miss(I18n.tr("The table with values is not readable"), 20);
        }
        long now = System.currentTimeMillis();
        if (best != alchBest) {
            alchTimed = alchBest >= 0; // the first reading is somewhere in the middle of a round
            alchBest = best;
            alchChangedAt = now;
            alchOffset = -1; // the cupboards move along
        }
        int id = ALCH_FIRST + best;
        int have = Inventory.count(id);
        // The values change every 60 s; one alch takes ~3 s.
        long left = alchTimed ? 60_000 - (now - alchChangedAt) % 60_000 : 45_000;
        int useful = (int) Math.min(15, left / 3_200);

        String[] junk = Inventory.items().stream().filter(i -> isAlchItem(i) && i.id() != id)
                .map(Item::name).distinct().toArray(String[]::new);
        if (junk.length > 0) {
            setStatus(I18n.tr("Dropping worthless items"));
            Inventory.dropAll(junk);
            return Wait.sleepUntil(() -> Inventory.items().stream().noneMatch(i -> isAlchItem(i) && i.id() != id), 2_000)
                    ? Wait.reactionMs() : miss("drop", I18n.tr("Could not drop the worthless items"), 8);
        }
        if (have > 0 && (have >= useful || Inventory.emptySlots() < 2 || alchOffset < 0)) {
            return alch(id);
        }
        if (useful < 2) {
            setStatus(I18n.tr("Waiting for new values"));
            return Wait.random(500, 900);
        }
        return searchCupboard(best);
    }

    private int searchCupboard(int best) {
        int cup = alchOffset < 0 ? -1 : Math.floorMod(best - alchOffset, 6);
        GameObject board = djurs.api.Objects.query().where(o -> cupIndex(o) >= 0 && (cup < 0 || cupIndex(o) == cup)).nearest(SEARCH_RANGE);
        if (board == null) {
            if (entry != null) {
                Walking.walkToAndWait(entry, 3, 10_000);
            }
            return miss(I18n.tr("Cupboard not found"), 10);
        }
        int index = cupIndex(board);
        setStatus(I18n.tr("Searching a cupboard"));
        String action = board.hasOption("Take-5") ? "Take-5" : "Search";
        Map<Integer, Integer> counts = alchCounts();
        long at = System.currentTimeMillis();
        if (!click(board, action)) {
            return miss(I18n.tr("Could not search the cupboard"), 10);
        }
        Wait.sleepUntil(() -> !alchCounts().equals(counts) || cupboardEmpty(at), 7_000);
        int found = -1;
        if (cupboardEmpty(at)) {
            found = EMPTY;
        } else {
            for (Map.Entry<Integer, Integer> e : alchCounts().entrySet()) {
                if (e.getValue() > counts.getOrDefault(e.getKey(), 0)) {
                    found = e.getKey() - ALCH_FIRST;
                }
            }
        }
        if (found < 0) {
            return miss(I18n.tr("Could not search the cupboard"), 10);
        }
        // One cupboard tells where all other items are.
        alchOffset = Math.floorMod(found - index, 6);
        ok();
        return Wait.random(200, 500);
    }

    private int alch(int id) {
        setStatus(I18n.tr("Alching (%d)", Inventory.count(id)));
        Item item = Inventory.get(id);
        int coins = Inventory.quantity(COINS);
        long wait = alchedAt + 2_800 - System.currentTimeMillis();
        if (wait > 0) {
            Wait.sleep((int) Math.min(wait, 3_000));
        }
        if (item != null && Magic.castOn(spell(Room.ALCHEMIST), item)
                && Wait.sleepUntil(() -> Inventory.quantity(COINS) > coins || Dialogue.isOpen(), 4_000)) {
            ok();
            alchedAt = System.currentTimeMillis();
            return Wait.random(150, 400);
        }
        return miss(I18n.tr("%s did not work", spell(Room.ALCHEMIST).displayName()), 10);
    }

    private static Map<Integer, Integer> alchCounts() {
        Map<Integer, Integer> m = new HashMap<>();
        for (Item i : Inventory.items()) {
            if (isAlchItem(i)) {
                m.merge(i.id(), 1, Integer::sum);
            }
        }
        return m;
    }

    private static boolean cupboardEmpty(long since) {
        return Chat.findGameMessage(since, t -> t.contains("cupboard is empty")) != null;
    }

    private static int cupIndex(GameObject o) {
        int d = o.id() - CUPBOARD_0;
        return d >= 0 && d < 12 ? d / 2 : -1;
    }

    private int depositCoins() {
        setStatus(I18n.tr("Depositing coins"));
        GameObject c = nearest(COLLECTOR);
        int coins = Inventory.quantity(COINS);
        if (c != null) {
            String action = c.hasOption("Deposit") || c.options().isEmpty() ? "Deposit" : c.options().stream()
                    .filter(o -> o != null && !o.isBlank()).findFirst().orElse("Deposit");
            if (click(c, action) && Wait.sleepUntil(() -> Inventory.quantity(COINS) < coins || Dialogue.isOpen(), 7_000)) {
                if (Dialogue.isOpen()) {
                    count("coins");
                } else {
                    ok();
                }
                return Wait.reactionMs();
            }
        }
        // Not a problem: coins are deposited automatically when you leave.
        return miss("coins", I18n.tr("Could not deposit the coins"), 6);
    }

    // ------------------------------------------------------------------
    // Enchanting Chamber
    // ------------------------------------------------------------------
    private int enchantment() {
        if (Inventory.isFull() && Inventory.contains(ORB) && enchantable() == null) {
            return depositOrbs();
        }
        GroundItem stone = GroundItems.query().withId(DRAGONSTONE).nearest();
        if (stone != null && stone.distance() <= 8 && Inventory.emptySlots() > 0 && failCount("stone") < 3) {
            setStatus(I18n.tr("Taking a dragonstone"));
            int n = Inventory.count(DRAGONSTONE);
            if (stone.take() && Wait.sleepUntil(() -> Inventory.count(DRAGONSTONE) > n, 6_000)) {
                ok();
            } else {
                count("stone");
            }
            return Wait.random(150, 400);
        }
        int bonus = -1;
        for (int i = 0; i < SHAPE_BONUS_CHILD.length; i++) {
            if (Widgets.isVisible(Room.ENCHANTMENT.group, SHAPE_BONUS_CHILD[i])) {
                bonus = i;
            }
        }
        Item ready = enchantable();
        // A handful at a time: the bonus shape changes every 24 s.
        int batch = Math.min(6, Inventory.emptySlots() + countEnchantable());
        if (ready != null && (countEnchantable() >= batch || Inventory.isFull() || enchanting)) {
            enchanting = true;
            return enchant(ready);
        }
        enchanting = false;
        int want = bonus;
        GameObject pile = djurs.api.Objects.query().where(o -> want < 0
                ? Arrays.stream(SHAPE_PILES).anyMatch(p -> p == o.id()) : o.id() == SHAPE_PILES[want]).nearest(SEARCH_RANGE);
        if (pile == null) {
            setStatus(I18n.tr("Looking for shapes"));
            Walking.walkToAndWait(SHAPE_CORNERS[Wait.random(0, 3)], 4, 15_000);
            return miss("pile", I18n.tr("No pile of shapes found"), 12);
        }
        setStatus(I18n.tr("Taking shapes"));
        int free = Inventory.emptySlots();
        if (click(pile, "Take-from") && Wait.sleepUntil(() -> Inventory.emptySlots() < free, 8_000)) {
            ok();
            return Wait.random(150, 400);
        }
        return miss(I18n.tr("Could not take a shape"), 10);
    }

    private static boolean isEnchantable(Item i) {
        return i.id() == DRAGONSTONE || Arrays.stream(SHAPE_ITEMS).anyMatch(s -> s == i.id());
    }

    private static int countEnchantable() {
        return Inventory.count(MageTrainingArena::isEnchantable);
    }

    private static Item enchantable() {
        Item stone = Inventory.get(DRAGONSTONE);
        return stone != null ? stone : Inventory.get(MageTrainingArena::isEnchantable);
    }

    private int enchant(Item item) {
        setStatus(I18n.tr("Enchanting (%d)", countEnchantable()));
        int before = countEnchantable();
        if (!Magic.castOn(spell(Room.ENCHANTMENT), item)
                || !Wait.sleepUntil(() -> countEnchantable() < before || Dialogue.isOpen(), 5_000)) {
            return miss(I18n.tr("%s did not work", spell(Room.ENCHANTMENT).displayName()), 10);
        }
        ok();
        // The game goes on by itself with the same shape: wait for it.
        for (int i = 0; i < 28 && Inventory.contains(item.id()); i++) {
            int n = countEnchantable();
            if (!Wait.sleepUntil(() -> countEnchantable() < n, 4_500)) {
                break;
            }
        }
        return Wait.random(200, 500);
    }

    private int depositOrbs() {
        setStatus(I18n.tr("Depositing orbs"));
        GameObject o = nearest(HOLE);
        int n = Inventory.count(ORB);
        if (o != null && click(o, "Deposit") && Wait.sleepUntil(() -> Inventory.count(ORB) < n, 10_000)) {
            ok();
            return Wait.reactionMs();
        }
        return miss("orbs", I18n.tr("Could not deposit the orbs"), 8);
    }

    // ------------------------------------------------------------------
    // Creature Graveyard
    // ------------------------------------------------------------------
    private static int fruit() {
        return Inventory.count(BANANA) + Inventory.count(PEACH);
    }

    private static boolean isBone(Item i) {
        return i.id() >= BONE_FIRST && i.id() < BONE_FIRST + 4;
    }

    private static int bones() {
        return Inventory.count(MageTrainingArena::isBone);
    }

    /** How much fruit the bones in the inventory will give. */
    private static int boneFruit() {
        return Inventory.items().stream().filter(MageTrainingArena::isBone).mapToInt(i -> i.id() - BONE_FIRST + 1).sum();
    }

    private int eat(int hp) {
        setStatus(I18n.tr("Eating (%d%% hp)", hp));
        int n = fruit();
        Item f = Inventory.get(PEACH, BANANA);
        if (f != null && Inventory.interact(f, "Eat") && Wait.sleepUntil(() -> fruit() < n, 2_500)) {
            fails.remove("eat");
            return Wait.random(1_300, 1_600);
        }
        return miss("eat", I18n.tr("Eating did not work"), 5);
    }

    private int graveyard() {
        Spell spell = spell(Room.GRAVEYARD);
        int hp = Health.percent();
        eating = hp < eatBelow || eating && hp < eatBelow + 15;
        if (eating && fruit() > 0) {
            return eat(hp);
        }
        if (hp < eatBelow) {
            if (bones() > 0) {
                return bonesToFruit(spell);
            }
            if (hp < 30) {
                return giveUp(I18n.tr("%d%% hp and nothing to eat: leaving the room", hp));
            }
        }
        if (fruit() > 0) {
            return depositFruit();
        }
        if (Pause.isRequested() && !microBreak()) { // a short break is skipped here
            wantOut = true;
            return 100;
        }
        if (bones() > 0 && (Inventory.emptySlots() == 0 || boneFruit() >= Inventory.emptySlots() + bones())) {
            return bonesToFruit(spell);
        }
        GameObject pile = djurs.api.Objects.query().withId(BONE_PILES).nearest(SEARCH_RANGE);
        if (pile == null) {
            Walking.walkToAndWait(AT_BONES, 4, 15_000);
            return miss(I18n.tr("No pile of bones found"), 10);
        }
        setStatus(I18n.tr("Taking bones (%d fruit)", boneFruit()));
        int n = bones();
        if (click(pile, "Grab") && Wait.sleepUntil(() -> bones() > n, 7_000)) {
            ok();
            return Wait.random(80, 250);
        }
        return miss(I18n.tr("Could not take bones"), 10);
    }

    private int bonesToFruit(Spell spell) {
        setStatus(spell.displayName());
        int n = bones();
        if (Magic.cast(spell) && Wait.sleepUntil(() -> bones() < n, 4_000)) {
            ok();
            return Wait.random(300, 600);
        }
        if (!spellVisible(spell)) {
            mainBook(spell); // for example started in the room with the enchant menu still open
        }
        return miss(I18n.tr("%s did not work", spell.displayName()), 8);
    }

    private int depositFruit() {
        setStatus(I18n.tr("Depositing fruit"));
        int n = fruit();
        GameObject chute = nearest(CHUTE);
        if (chute != null && click(chute, "Deposit") && Wait.sleepUntil(() -> fruit() < n, 8_000)) {
            ok();
            return Wait.random(200, 500);
        }
        return miss("fruit", I18n.tr("Could not deposit the fruit"), 8);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------
    private static GameObject nearest(int id) {
        return djurs.api.Objects.query().withId(id).nearest(SEARCH_RANGE);
    }

    /** Clicks an object; walks closer first when it is far away, or when it is off-screen or covered. */
    private static boolean click(GameObject o, String action) {
        if (o.distance() > 9) {
            Walking.walkToAndWait(o.position(), 5, 15_000);
        }
        if (o.interact(action)) {
            return true;
        }
        if (o.distance() <= 2) {
            return false;
        }
        Walking.walkToAndWait(o.position(), 2, 10_000);
        return o.interact(action);
    }

    private int walk(WorldPoint to, int distance) {
        Walker.WalkResult r = Walker.walkTo(to, distance);
        if (r == Walker.WalkResult.ARRIVED) {
            fails.remove("walker");
            markProgress();
        } else if (r != Walker.WalkResult.INTERRUPTED && r != Walker.WalkResult.LOGGED_OUT) {
            return miss("walker", I18n.tr("Could not walk to %s", to), 6);
        }
        return Wait.reactionMs();
    }

    private void ok() {
        fails.clear();
    }

    private int failCount(String key) {
        return fails.getOrDefault(key, 0);
    }

    private void count(String key) {
        fails.merge(key, 1, Integer::sum);
    }

    private int miss(String why, int max) {
        return miss("general", why, max);
    }

    /** Counts a failed attempt; stops the script after {@code max} in a row. */
    private int miss(String key, String why, int max) {
        count(key);
        Log.warn(why + " (" + failCount(key) + "/" + max + ")");
        return failCount(key) >= max ? halt(why) : Tempo.ms(Tempo.Kind.RETRY);
    }

    /** Last resort in the Graveyard: log out, because standing still there is deadly. */
    private int emergency(String why) {
        emergencies++;
        stopWhy = why;
        wantOut = true;
        Log.warn(I18n.tr("%s: logging out", why));
        if (Logout.logout() || emergencies >= MAX_EMERGENCIES) {
            setStatus(why);
            stop();
            return -1;
        }
        fails.clear(); // logging out failed: try the exit again
        return 600;
    }

    private int halt(String why) {
        if (currentRoom() == Room.GRAVEYARD) {
            if (stopWhy != null) {
                return emergency(why);
            }
            Log.warn(I18n.tr("%s: leaving the Graveyard first, then stopping", why));
            stopWhy = why;
            wantOut = true;
            fails.clear();
            return 300;
        }
        setStatus(why);
        Log.info(why);
        stop();
        return -1;
    }
}
