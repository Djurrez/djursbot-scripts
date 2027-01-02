package community.royaltitans;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import djurs.api.Actions;
import djurs.api.AttackStyle;
import djurs.api.Bank;
import djurs.api.BankLocation;
import djurs.api.Camera;
import djurs.api.Collision;
import djurs.api.Combat;
import djurs.api.Dialogue;
import djurs.api.Equipment;
import djurs.api.Fast;
import djurs.api.Food;
import djurs.api.Game;
import djurs.api.GeVisit;
import djurs.api.GroundItems;
import djurs.api.Health;
import djurs.api.I18n;
import djurs.api.Inventory;
import djurs.api.Log;
import djurs.api.Magic;
import djurs.api.Menu;
import djurs.api.Minimap;
import djurs.api.Mouse;
import djurs.api.Npcs;
import djurs.api.Objects;
import djurs.api.Players;
import djurs.api.Potions;
import djurs.api.Prices;
import djurs.api.Prayer;
import djurs.api.Perspective;
import djurs.api.PvmCombat;
import djurs.api.Reach;
import djurs.api.Runes;
import djurs.api.Skills;
import djurs.api.Vars;
import djurs.api.SpecWeapon;
import djurs.api.Spell;
import djurs.api.Tab;
import djurs.api.Tabs;
import djurs.api.WeaponStyles;
import djurs.api.Wilderness;
import djurs.api.model.GameObject;
import djurs.api.model.GraphicsObject;
import djurs.api.model.GroundItem;
import djurs.api.model.Item;
import djurs.api.model.Npc;
import djurs.api.model.Skill;
import djurs.coords.WorldPoint;
import djurs.script.Option;
import djurs.script.Overlay;
import djurs.script.Script;
import djurs.script.ScriptManifest;
import djurs.script.Wait;
import djurs.walker.Path;
import djurs.walker.Walker;
import djurs.walker.WalkerConfig;

/**
 * Royal Titans (Branda + Eldric), solo.
 *
 * Outside the arena: (optional) shopping at the GE -> prepare the inventory at the bank -> walk to the tunnel.
 *
 * In the arena, highest priority first:
 *  1. death / fleeing (no food or prayer left)
 *  2. eating and prayer (eats earlier after the first kill: the stomp then goes through prayer)
 *  3. Protect from Melee while a titan or elemental is alive
 *  4. Elemental Blast: to the safe tile (object 56003), ranged from there
 *  5. transition to phase 2: to the middle (standing on a landing spot means knockback and 15-30 damage)
 *  6. step off tiles where a wall appears, an elemental explodes or a titan stands
 *  7. kill elementals with a Wave/Surge of the other element (3x3: preferably where they stand together)
 *  8. clear walls with a spell (Blast or higher), "Douse"/"Melt" only without a spell
 *  9. attack a titan: Branda to phase 2 first (or keep both even), then finish both shortly after each other
 * 10. loot; they come back 30 ticks later
 */
@ScriptManifest(name = "Royal Titans", version = "0.1.0", author = "b3scared",
        description = "Kills the Royal Titans (Branda and Eldric) solo with your own gear: walls, elementals, the blast, looting and restocking.")
public class RoyalTitans extends Script {

    // ------------------------------------------------------------------
    // Options: gear
    // ------------------------------------------------------------------

    @Option(tab = "Gear", section = "Scan", label = "Scan gear at the start",
            description = "Put on your melee set (with ammunition), put your ranged and magic switches and special weapon in the inventory,"
                    + " turn this on and start the script. It fills in the lists below, saves them, turns this option off and stops."
                    + " Check the lists and start again.")
    boolean scanGear = false;

    @Option(tab = "Gear", section = "Switches", label = "Default gear for an empty list",
            description = "An empty list below is filled in with the mid game setup from the wiki."
                    + " Melee: Blood Moon + Dual macuahuitl. Ranged: Eclipse Moon + atlatl. Magic: Blue Moon + Twinflame staff."
                    + " Off = an empty list stays empty.")
    boolean defaultGear = false;

    @Option(tab = "Gear", section = "Switches", label = "Special weapon",
            description = "Brought along and used when there is enough special energy and the titan is in melee range."
                    + " Empty = none.")
    String specGear = "";

    @Option(tab = "Gear", section = "Switches", label = "Melee gear",
            description = "Item names separated by commas, weapon first. Titans are weak to crush (Zombie axe, Sarachnis cudgel)."
                    + " For example \"Zombie axe, Helm of neitiznot, Amulet of glory(6), Fighter torso, Dragon defender\".")
    String meleeGear = "";

    @Option(tab = "Gear", section = "Switches", label = "Ranged gear",
            description = "For when the titan is out of melee range and during the blast (ranged is 6x as accurate then). Weapon first."
                    + " For example \"Rune crossbow, Black d'hide body, Black d'hide chaps\". Empty = no ranged.")
    String rangedGear = "";

    @Option(tab = "Gear", section = "Switches", label = "Magic gear",
            description = "For elementals: +70 magic attack (or +39 with full void) always hits. Walls always work. Weapon first."
                    + " For example \"Staff of air, Mystic robe top, Mystic robe bottom\". Empty = no switch.")
    String magicGear = "";

    @Option(tab = "Gear", section = "Moon gear", label = "Repair Moon gear",
            description = "Reads the charges and goes to Bob in Lumbridge in time. Costs 500 gp per lost charge,"
                    + " so at most 1.5M per piece. Also for the Eclipse and Blue Moon switches. Coins come from the bank.")
    boolean repairMoon = false;

    @Option(tab = "Gear", section = "Moon gear", label = "Repair below", unit = "charges", min = 60, max = 2900, enabledBy = "repairMoon",
            description = "A whole piece has 3000 charges and loses 1 per 54 seconds of combat. 150 = more than 2 hours left.")
    int repairBelow = 150;

    // ------------------------------------------------------------------
    // Options: combat
    // ------------------------------------------------------------------

    @Option(tab = "Combat", section = "Target", label = "Order",
            description = "BRANDA_FIRST = only Branda until phase 2, then keep both even."
                    + " KEEP_EVEN = always the titan with the most HP.")
    TargetOrder targetOrder = TargetOrder.BRANDA_FIRST;

    @Option(tab = "Combat", section = "Target", label = "HP margin between titans", unit = "%", min = 0, max = 50,
            description = "Only switch target when the other titan has this much more HP.")
    int balanceMargin = 10;

    @Option(tab = "Combat", section = "Target", label = "Finish below", unit = "%", min = 3, max = 30,
            description = "A titan below this is only finished when the other one is that low too."
                    + " After the first kill the stomp of the other one goes through prayer.")
    int finishPercent = 10;

    @Option(tab = "Combat", section = "Elementals", label = "Elementals",
            description = "Always kill them, only in phase 1, or ignore them.")
    ElementalMode elementalMode = ElementalMode.ALWAYS_KILL;

    @Option(tab = "Combat", section = "Walls", label = "Clear walls",
            description = "Usually not needed: ranged shoots over the walls. Without ranged gear the script"
                    + " always clears them when a titan cannot be reached.")
    boolean clearWalls = false;

    @Option(tab = "Combat", section = "Walls", label = "Clear walls from", unit = "tiles", min = 1, max = 30, enabledBy = "clearWalls",
            description = "Clear walls as soon as there are at least this many wall tiles.")
    int wallThreshold = 8;

    @Option(tab = "Combat", section = "Phase 2", label = "Stay on the safe tile",
            description = "Phase 2: on the safe tile during every blast, and in between too, except for melee (see below). Otherwise ranged"
                    + " and waves. Only with ranged gear.")
    boolean stayOnTile = true;

    @Option(tab = "Combat", section = "Phase 2", label = "Melee between blasts", enabledBy = "stayOnTile",
            description = "After a blast: melee (and the special) until the next one is announced, then straight to the safe tile."
                    + " Risky: you sometimes miss the tile on the way back (25-50% HP). Not below 70% HP and not on the last titan.")
    boolean meleeInPhase2 = false;

    @Option(tab = "Combat", section = "Prayer", label = "Offensive prayer",
            description = "Turn on Piety, Eagle Eye, Deadeye and so on for the gear you wear.")
    boolean offensivePrayer = true;

    @Option(tab = "Combat", section = "Prayer", label = "Drink boosts",
            description = "Drink super combat / super attack + strength / ranging again when the boost wears off.")
    boolean drinkBoosts = true;

    @Option(tab = "Combat", section = "Controls", label = "Pause between switches", unit = "ms", min = 0, max = 500,
            description = "Average pause between two clicks on gear and prayers; every pause is different. 0 = as fast as possible."
                    + " During a blast the script skips the pauses.")
    int switchPause = 180;

    @Option(tab = "Combat", section = "Controls", label = "Switch tabs with F-keys",
            description = "In the arena, inventory, prayer, magic and combat open with the key set in the game"
                    + " (Settings > Controls > Keybinds). Every key is tested first; if it does not work, the mouse is used.")
    boolean useFkeys = true;

    // ------------------------------------------------------------------
    // Options: survival
    // ------------------------------------------------------------------

    @Option(tab = "Survival", section = "Food", label = "Eat below", unit = "%", min = 20, max = 90,
            description = "Eat when your HP drops below this.")
    int eatPercent = 55;

    @Option(tab = "Survival", section = "Food", label = "Eat below (last titan)", unit = "%", min = 20, max = 90,
            description = "After the first kill the stomp hits through prayer everywhere in the arena, for up to 10.")
    int eatPercentLast = 70;

    @Option(tab = "Survival", section = "Food", label = "Combo eating (karambwan)",
            description = "Below the combo limit: normal food and a karambwan in the same tick (for example shark + karambwan = 42 HP)."
                    + " Karambwans are kept for combos as long as there is other food.")
    boolean comboEat = true;

    @Option(tab = "Survival", section = "Food", label = "Combo eat below", unit = "%", min = 10, max = 80, enabledBy = "comboEat",
            description = "Below this HP percentage food + karambwan together; above it only normal food.")
    int comboPercent = 45;

    @Option(tab = "Survival", section = "Prayer", label = "Drink prayer below", unit = "points", min = 5, max = 70,
            description = "Prayer potion or super restore below this many prayer points.")
    int prayerPoints = 20;

    @Option(tab = "Survival", section = "Fleeing", label = "Flee below", unit = "%", min = 10, max = 60,
            description = "Without food and below this HP: leave the arena.")
    int fleePercent = 35;

    @Option(tab = "Survival", section = "Fleeing", label = "Emergency teleport",
            description = "Item name, for example \"Falador teleport\" or \"Ring of dueling\" (to Ferox). Empty = Quick-escape through the tunnel.")
    String escapeItem = "Falador teleport";

    @Option(tab = "Survival", section = "Supplies", label = "Minimum food per kill", min = 0, max = 28,
            description = "Restock (or stop) after looting when you have less food than this.")
    int minFood = 4;

    @Option(tab = "Survival", section = "Supplies", label = "Minimum prayer doses per kill", min = 0, max = 80,
            description = "Restock (or stop) after looting when you have fewer prayer/restore doses than this.")
    int minPrayerDoses = 4;

    // ------------------------------------------------------------------
    // Options: inventory per trip
    // ------------------------------------------------------------------

    @Option(tab = "Inventory", section = "Bank", label = "Restock at the bank",
            description = "Out of supplies: leave, go to the bank, prepare the inventory and come back. Off = stop.")
    boolean restockAtBank = true;

    @Option(tab = "Inventory", section = "Bank", label = "Bank at Ferox Enclave", enabledBy = "restockAtBank",
            description = "Ring of dueling to Ferox: a bank, and the pool restores HP, prayer and run energy."
                    + " Always leaves with a teleport (Giantsoul amulet, else Teleport to house with your house in Rimmington, else Falador teleport), never on foot through the Wilderness."
                    + " Without the ring or a teleport it uses the nearest bank.")
    boolean feroxBank = true;

    @Option(tab = "Inventory", section = "Per trip", label = "Food", description = "Name of the food, for example \"Shark\" or \"Cooked karambwan\".")
    String foodName = "Shark";

    @Option(tab = "Inventory", section = "Per trip", label = "Food per trip", unit = "pcs", min = 0, max = 28,
            description = "0 = fill the rest of the inventory.")
    int foodPerTrip = 0;

    @Option(tab = "Inventory", section = "Per trip", label = "Karambwans per trip", unit = "pcs", min = 0, max = 28,
            description = "Cooked karambwan for combo eating; comes before the normal food. 0 = none.")
    int karambwanPerTrip = 0;

    @Option(tab = "Inventory", section = "Per trip", label = "Prayer potions per trip", unit = "pcs", min = 0, max = 20)
    int prayerPerTrip = 5;

    @Option(tab = "Inventory", section = "Per trip", label = "Boost-potion", description = "Which melee boost to bring.")
    BoostType boostType = BoostType.SUPER_COMBAT;

    @Option(tab = "Inventory", section = "Per trip", label = "Boost-potions per trip", unit = "pcs", min = 0, max = 6,
            description = "With super attack + strength: this many of each.")
    int boostPerTrip = 1;

    @Option(tab = "Inventory", section = "Per trip", label = "Ranging potions per trip", unit = "pcs", min = 0, max = 6)
    int rangingPerTrip = 1;

    @Option(tab = "Inventory", section = "Per trip", label = "Teleports per trip", unit = "pcs", min = 0, max = 5,
            description = "Of the emergency teleport (tab Survival).")
    int teleportsPerTrip = 1;

    @Option(tab = "Inventory", section = "Per trip", label = "Ammunition",
            description = "Name, for example \"Ruby bolts (e)\". When you wear fewer than 500, the whole stack is taken from the bank"
                    + " and equipped. Empty = none.")
    String ammoName = "";

    @Option(tab = "Inventory", section = "Rune pouch", label = "Bring and fill the rune pouch",
            description = "Takes the (divine) rune pouch from the bank and fills it with runes for your Wave or Blast spells."
                    + " A rune that does not fit is carried loose.")
    boolean useRunePouch = true;

    @Option(tab = "Inventory", section = "Rune pouch", label = "Runes per trip", unit = "casts", min = 20, max = 1000,
            description = "For this many casts against each element: Wave, or Blast below level 65 (water) and 75 (fire). Refills when less than half is left.")
    int runeCasts = 200;

    // ------------------------------------------------------------------
    // Options: buying at the GE
    // ------------------------------------------------------------------

    @Option(tab = "Buying", section = "GE", label = "Buy once at the start",
            description = "Go to the GE at the start and fill up to the amounts below (what is in the bank,"
                    + " inventory or equipped counts). Only once.")
    boolean buyAtStart = false;

    @Option(tab = "Buying", section = "GE", label = "Restock at the GE in between",
            description = "When the bank has too little food or potions for the next trips, go to the GE after this trip"
                    + " and fill up all supplies to the amounts below. Never buys gear.")
    boolean refillSupplies = false;

    @Option(tab = "Buying", section = "GE", label = "Restock below", unit = "trips", min = 1, max = 10, enabledBy = "refillSupplies",
            description = "Restock when the bank has less than this many trips.")
    int refillTrips = 1;

    @Option(tab = "Buying", section = "Supplies", label = "Food", unit = "pcs", min = 0, max = 5000)
    int buyFood = 150;

    @Option(tab = "Buying", section = "Supplies", label = "Cooked karambwan", unit = "pcs", min = 0, max = 5000,
            description = "For combo eating.")
    int buyKarambwan = 0;

    @Option(tab = "Buying", section = "Supplies", label = "Prayer potion(4)", unit = "pcs", min = 0, max = 2000)
    int buyPrayer = 40;

    @Option(tab = "Buying", section = "Supplies", label = "Super restore(4)", unit = "pcs", min = 0, max = 2000,
            description = "Used when the prayer potions run out.")
    int buyRestore = 0;

    @Option(tab = "Buying", section = "Supplies", label = "Boost-potions", unit = "pcs", min = 0, max = 1000,
            description = "Of the type in the tab Inventory; with super attack + strength this many of each.")
    int buyBoost = 15;

    @Option(tab = "Buying", section = "Supplies", label = "Ranging potion(4)", unit = "pcs", min = 0, max = 1000)
    int buyRanging = 15;

    @Option(tab = "Buying", section = "Supplies", label = "Casts per element", unit = "casts", min = 0, max = 10000,
            description = "Runes for this many Wave or Blast casts of each element (elementals and walls).")
    int buyWaveCasts = 400;

    @Option(tab = "Buying", section = "Supplies", label = "Return and emergency teleports", unit = "pcs", min = 0, max = 500)
    int buyTeleports = 10;

    @Option(tab = "Buying", section = "Supplies", label = "Ammunition", unit = "pcs", min = 0, max = 20000,
            description = "Of the ammunition in the tab Inventory.")
    int buyAmmo = 300;

    @Option(tab = "Buying", section = "Gear", label = "Buy missing gear", enabledBy = "buyAtStart",
            description = "Buy gear from the lists that is not found anywhere (if the script knows the name)."
                    + " Fire cape, fighter torso, defender, barrows gloves and Ava's cannot be bought.")
    boolean buyMissingGear = false;

    @Option(tab = "Buying", section = "Gear", label = "Buy extra", enabledBy = "buyAtStart",
            description = "name:amount separated by commas, for example \"Death rune:500\".")
    String extraBuy = "";

    @Option(tab = "Buying", section = "GE", label = "Raise the offer", unit = "steps", min = 0, max = 10,
            description = "When an offer does not complete, raise it by 5% this many times.")
    int buyRaises = 5;

    @Option(tab = "Buying", section = "Limit", label = "Maximum spend", unit = "gp", min = 0, max = 100_000_000,
            description = "Cost limit for everything bought at the GE since the start of the script. Nothing is bought that goes over it.")
    int maxSpend = 2_000_000;

    // ------------------------------------------------------------------
    // Options: loot
    // ------------------------------------------------------------------

    @Option(tab = "Loot", section = "Loot", label = "Loot option",
            description = "Loot, Sacrifice (double pet chance) or Take pages (desiccated pages).")
    LootChoice lootChoice = LootChoice.LOOT;

    @Option(tab = "Loot", section = "Loot", label = "Which titan to loot",
            description = "Branda (chance of Mystic Vigour), Eldric (chance of Deadeye) or alternating.")
    LootTitan lootTitan = LootTitan.ALTERNATE;

    @Option(tab = "Loot", section = "Stop", label = "Stop after kills", unit = "kills", min = 0, max = 1000,
            description = "0 = continue as long as the supplies last.")
    int maxKills = 0;

    public enum LootChoice {
        LOOT("Loot"), SACRIFICE("Sacrifice"), PAGES("Take pages");
        final String option;
        LootChoice(String option) { this.option = option; }
    }

    public enum LootTitan { BRANDA, ELDRIC, ALTERNATE }

    public enum TargetOrder { BRANDA_FIRST, KEEP_EVEN }

    public enum ElementalMode { ALWAYS_KILL, PHASE_1_ONLY, IGNORE }

    public enum BoostType { SUPER_COMBAT, SUPER_ATTACK_AND_STRENGTH, NONE }

    private enum Stage { GE, BANK, REPAIR, FIGHT }

    // ------------------------------------------------------------------
    // State
    // ------------------------------------------------------------------

    private Stage stage = Stage.FIGHT;
    private GeVisit visit;
    /** Go to the GE after this trip. */
    private boolean refillDue;
    /** The current GE visit is a restock: supplies only, and too few coins is not fatal. */
    private boolean refilling;
    private boolean justRefilled;
    private long refillBlockedUntil;
    private int bankFailures;

    private boolean gearReady;
    private String autoMelee;
    private String autoRanged;
    private String autoMagic;
    private String autoAmmo;

    private final MoonGear moon = new MoonGear();
    private boolean repairPrepared;
    private int repairFailures;

    private int kills;
    private boolean lootedThisRound;
    private boolean lootedBrandaLast;
    private int targetIndex = -1;
    private String phase = "-";
    private long startedAt;
    private int enterFailures;
    private int walkFailures;
    private boolean inArenaLast;

    /** Tested key per tab; null = not tested yet. */
    private Map<Tab, Integer> tabKeys;

    // phase 2
    private boolean phase2;
    private int phase2Tick;
    /** Tick on which we entered, or the last tick without titans: the fight starts after that. */
    private int fightTick = -1_000;
    private static final int OPENING_TICKS = 25;
    private WorldPoint phase2Centre;
    private boolean centreDone;

    /** Tile -> tick until which it is dangerous (wall coming, exploding elemental). */
    private final Map<WorldPoint, Integer> danger = new HashMap<>();
    /** Wall NPC index -> number of attempts. */
    private final Map<Integer, Integer> wallTries = new HashMap<>();

    // Logging
    private final Map<Integer, Integer> lastAnim = new HashMap<>();
    private final Set<Integer> seenGraphics = new HashSet<>();
    private final Set<Integer> seenObjects = new HashSet<>();
    private final Set<Integer> seenNpcs = new HashSet<>();
    private WorldPoint lastSafespot;
    private int retaliateTries;

    @Override
    public void onStart() {
        startedAt = System.currentTimeMillis();
        Log.info("[titans] " + I18n.tr("started. Melee=[%s] Ranged=[%s] Magic=[%s] order=%s elementals=%s loot=%s/%s melee phase 2=%s",
                    meleeGear, rangedGear, magicGear, targetOrder, elementalMode,
                    lootChoice, lootTitan, meleeInPhase2 ? I18n.tr("on") : I18n.tr("off")));
        if (inArena()) {
            stage = Stage.FIGHT;
        } else if (buyAtStart) {
            stage = Stage.GE;
        } else if (suppliesProblem() != null || restockAtBank && (Bank.isOpen() || nearFerox(Players.position()))) {
            // in Ferox always pack first: from there we can only leave with a teleport from the bank
            stage = Stage.BANK;
        } else {
            stage = Stage.FIGHT;
        }
        Log.info("[titans] " + I18n.tr("starting at step %s", stage));
    }

    /** Fill the empty lists again after a change in the settings. */
    @Override
    public void onOptionsChanged() {
        gearReady = false;
        tabKeys = null;
        if (!useFkeys) {
            Fast.clearHotkeys();
        }
    }

    /**
     * Fills empty gear lists with the mid game setup from the wiki (Royal Titans/Strategies).
     * Called again when the bank is open: untradeable items (fire cape, barrows gloves, Ava's) only come along
     * if you have them, and a better version you own goes before buying.
     */
    private void applyDefaultGear() {
        if (!defaultGear) {
            return;
        }
        if (meleeGear.isBlank() || meleeGear.equals(autoMelee)) {
            List<String> g = new ArrayList<>();
            for (MoonGear.Piece p : MoonGear.Piece.BLOOD) {
                g.add(p.label);
            }
            g.add(MoonGear.MACUAHUITL);
            g.add(ownedOr(null, "Infernal cape", "Fire cape"));
            g.add(ownedOr("Amulet of fury", "Amulet of rancour", "Amulet of torture"));
            g.add(ownedOr("Combat bracelet(4)", "Barrows gloves"));
            g.add(ownedOr(Skills.realLevel(Skill.DEFENCE) >= 60 ? "Dragon boots" : "Rune boots", "Primordial boots"));
            g.add(ownedOr("Berserker ring", "Ultor ring", "Berserker ring (i)"));
            meleeGear = autoMelee = joinGear(g, autoMelee, "melee");
        }
        int ranged = Skills.realLevel(Skill.RANGED);
        if (rangedGear.isBlank() || rangedGear.equals(autoRanged)) {
            List<String> g = new ArrayList<>();
            String ammo = "";
            if (ranged >= 75) {
                g.addAll(List.of("Eclipse atlatl", MoonGear.Piece.ECLIPSE_HELM.label,
                        MoonGear.Piece.ECLIPSE_CHESTPLATE.label, MoonGear.Piece.ECLIPSE_TASSETS.label));
                ammo = "Atlatl dart";
            } else if (ranged >= 61) {
                Log.info("[titans] " + I18n.tr("Ranged %s/75: Rune crossbow instead of the Eclipse set", ranged));
                g.add("Rune crossbow");
                ammo = "Ruby bolts (e)";
            }
            if (!g.isEmpty()) {
                g.add(ownedOr(null, "Ava's assembler", "Ava's accumulator"));
                if (ammoName.isBlank() || ammoName.equals(autoAmmo)) {
                    ammoName = autoAmmo = ammo;
                }
            }
            rangedGear = autoRanged = joinGear(g, autoRanged, "ranged");
        }
        if (magicGear.isBlank() || magicGear.equals(autoMagic)) {
            int magic = Skills.realLevel(Skill.MAGIC);
            List<String> g = new ArrayList<>();
            g.add(magic >= 60 ? "Twinflame staff" : "Staff of air");
            if (magic >= 75) {
                g.add(MoonGear.Piece.BLUE_CHESTPLATE.label);
                g.add(MoonGear.Piece.BLUE_TASSETS.label);
            } else {
                g.add("Mystic robe top");
                g.add("Mystic robe bottom");
            }
            magicGear = autoMagic = joinGear(g, autoMagic, "magic");
        }
    }

    private static volatile String scanNote;
    private int scanWaits;

    /** The result of the last scan, shown at the option itself. */
    @Override
    public Map<String, String> optionNotes() {
        String note = scanNote;
        return note == null ? Map.of() : Map.of("scanGear", note);
    }

    private static List<GearScan.Piece> pieces(List<Item> items) {
        List<GearScan.Piece> out = new ArrayList<>();
        for (Item i : items) {
            djurs.api.model.ItemDefinition d = i == null ? null : djurs.api.Items.definition(i.id()).orElse(null);
            if (d == null || d.noted() || !d.isEquipable() || i.name() == null) {
                continue;
            }
            djurs.api.model.EquipmentBonuses b = d.bonuses();
            out.add(new GearScan.Piece(i.name(), d.equipmentSlot(), b.bestMeleeAttack() + b.meleeStrength(),
                    b.rangedAttack() + b.rangedStrength(), b.magicAttack() + b.magicDamage(), SpecWeapon.of(i) != null));
        }
        return out;
    }

    /** Reads the gear, fills in the options and stops, so the player can check the lists first. */
    private int scanGearStep() {
        setStatus(I18n.tr("Scanning gear"));
        List<Item> wornItems = Equipment.items();
        List<GearScan.Piece> worn = pieces(wornItems);
        // Right after login not all data is there yet; a half-read set must not overwrite the lists.
        if ((worn.isEmpty() || worn.size() < wornItems.size()) && scanWaits++ < 8) {
            return 600;
        }
        if (worn.size() < wornItems.size()) {
            return scanDone(I18n.tr("Scan failed: not all worn items could be read. Nothing was changed"));
        }
        GearScan.Result r = GearScan.scan(worn, pieces(Inventory.items()));
        if (r.problem() != null) {
            return scanDone(I18n.tr("Scan failed: %s. Nothing was changed", r.problem()));
        }
        Log.info("[titans] " + I18n.tr("scan, old lists: melee=[%s] ranged=[%s] magic=[%s] special=[%s] ammunition=[%s]",
                    meleeGear, rangedGear, magicGear, specGear, ammoName));
        meleeGear = String.join(", ", r.melee());
        rangedGear = String.join(", ", r.ranged());
        magicGear = String.join(", ", r.magic());
        specGear = r.spec();
        ammoName = r.ranged().isEmpty() ? "" : r.ammo();
        defaultGear = false; // otherwise an empty list would still be filled with the wiki set
        StringBuilder note = new StringBuilder(I18n.tr("Scan done. Melee: %s. Ranged: %s. Magic: %s. Special: %s. Ammunition: %s",
                    meleeGear, orNone(rangedGear), orNone(magicGear), orNone(specGear),
                    orNone(ammoName)));
        if (!r.ignored().isEmpty()) {
            note.append(I18n.tr(". Not used:") + " ").append(String.join(", ", r.ignored()));
        }
        if (r.ranged().isEmpty()) {
            note.append(I18n.tr(". NOTE: no ranged gear found"));
        }
        if (r.magic().isEmpty()) {
            note.append(I18n.tr(". NOTE: no magic gear found for the elementals"));
        }
        return scanDone(note.toString());
    }

    private static String orNone(String csv) {
        return csv.isBlank() ? I18n.tr("none") : csv;
    }

    private int scanDone(String note) {
        scanNote = note;
        scanGear = false;
        djurs.script.ScriptOptions.save(this, manifest().name());
        Log.info("[titans] " + note);
        setStatus(note);
        stop();
        return -1;
    }

    private static String joinGear(List<String> gear, String previous, String what) {
        String s = String.join(", ", gear.stream().filter(n -> n != null).toList());
        if (!s.equals(previous)) {
            Log.info("[titans] " + I18n.tr("default %s gear: %s", what, s));
        }
        return s;
    }

    /** The first of {@code better} you already have, else {@code buy} (null = skip the slot). */
    private static String ownedOr(String buy, String... better) {
        for (String n : better) {
            if (owned(n)) {
                return n;
            }
        }
        return buy;
    }

    /** Worn, in the inventory or (when the bank is open) in the bank. */
    private static boolean owned(String n) {
        return wearing(n) || Inventory.contains((Item i) -> sameGear(n, i.name()))
                || Bank.isOpen() && Bank.get((Item i) -> sameGear(n, i.name())) != null;
    }

    private List<String> allGear() {
        List<String> all = new ArrayList<>(names(meleeGear));
        all.addAll(names(rangedGear));
        all.addAll(names(magicGear));
        return all;
    }
    /** Null when the levels are high enough for the Blood Moon pieces in the list, else what is missing. */
    private String moonLevelProblem() {
        List<String> gear = names(meleeGear);
        boolean weapon = gear.stream().anyMatch(n -> n.equalsIgnoreCase(MoonGear.MACUAHUITL));
        boolean armour = gear.stream().anyMatch(n -> MoonGear.isCore(n) && !n.equalsIgnoreCase(MoonGear.MACUAHUITL));
        List<String> low = new ArrayList<>();
        if ((weapon || armour) && Skills.realLevel(Skill.STRENGTH) < 75) {
            low.add(I18n.tr("Strength %s/75", Skills.realLevel(Skill.STRENGTH)));
        }
        if (weapon && Skills.realLevel(Skill.ATTACK) < 70) {
            low.add(I18n.tr("Attack %s/70", Skills.realLevel(Skill.ATTACK)));
        }
        if (armour && Skills.realLevel(Skill.DEFENCE) < 50) {
            low.add(I18n.tr("Defence %s/50", Skills.realLevel(Skill.DEFENCE)));
        }
        return low.isEmpty() ? null : String.join(", ", low);
    }

    /** Same item, ignoring the number of charges behind the name: "Combat bracelet(2)" = "(4)". */
    private static boolean sameGear(String wanted, String have) {
        String charges = "\\s*\\(\\d+\\)$";
        return wanted.equalsIgnoreCase(have)
                || wanted.matches(".*\\(\\d+\\)") && wanted.replaceAll(charges, "").equalsIgnoreCase(have.replaceAll(charges, ""));
    }

    private static boolean wearing(String n) {
        return Equipment.get((Item i) -> sameGear(n, i.name())) != null;
    }

    @Override
    public void onStop() {
        Mouse.setUrgent(false);
        Fast.clearHotkeys();
        if (visit != null) {
            visit.stop("script stopped");
        }
        Log.info("[titans] " + I18n.tr("stopped after %s kills", kills));
    }

    @Override
    public Overlay overlay() {
        long mins = Math.max(1, (System.currentTimeMillis() - startedAt) / 60_000);
        List<LootTracker.Drop> lastLoot = loot.last();
        return new Overlay("Royal Titans")
                .row(I18n.tr("Status"),  status())
                .row(I18n.tr("Step"),  stage.name())
                .row(I18n.tr("Phase"), phase)
                .row(I18n.tr("Kills"), kills + " (" + (kills * 60 / mins) + "/h)")
                .row(I18n.tr("Loot"), I18n.tr("%s gp (%s/h)", Overlay.compact(loot.total()), Overlay.compact(loot.total() * 60 / mins)))
                .row(I18n.tr("Last loot"), lastLoot.isEmpty() ? "-" : LootTracker.text(lastLoot) + " (" + Overlay.compact(LootTracker.value(lastLoot)) + ")")
                .row(I18n.tr("Food / prayer"), Health.food().size() + " / " + prayerDoses())
                .row(I18n.tr("Blood Moon"),  moon.summary());
    }

    // ------------------------------------------------------------------
    // Main loop
    // ------------------------------------------------------------------

    /** Never break in the arena. On the way and at the bank it is fine. */
    @Override
    public boolean canBreak() {
        return stage != Stage.FIGHT && !inArena() && super.canBreak();
    }

    @Override
    public int loop() {
        if (Players.diedWithin(5_000)) {
            Log.warn("[titans] " + I18n.tr("died - script stops. Your gravestone is outside the entrance."));
            setStatus(I18n.tr("Died"));
            stop();
            return -1;
        }

        if (scanGear && !inArena()) {
            return Players.position() == null ? 600 : scanGearStep();
        }
        if (!gearReady) {
            if (Players.position() == null) {
                return 600;
            }
            applyDefaultGear();
            if (meleeGear.isBlank()) {
                return fatal(I18n.tr("No melee gear filled in. Use the option Scan gear at the start, or fill in the lists"));
            }
            warnSetup();
            gearReady = true;
        }

        boolean inArena = inArena();
        if (inArena != inArenaLast) {
            inArenaLast = inArena;
            if (inArena) {
                fightTick = Game.tick();
                arenaMid = null; // new instance
            }
            if (!inArena) {
                Mouse.setUrgent(false);
                Fast.clearHotkeys(); // outside the arena just use the mouse (Escape closes the bank there)
            }
            Log.info("[titans] " + I18n.tr("%s at %s", inArena ? I18n.tr("entered the arena") : I18n.tr("left the arena"),
                    Players.position()));
        }
        if (inArena) {
            // Only for this script: the normal speed is too slow to reach the safe tile in time. It expires after 5 s, so ask again.
            Mouse.setUrgent(true);
            if (useFkeys) {
                if (tabKeys == null) {
                    testTabKeys(); // only when the script was started in the arena
                }
                tabKeys.forEach(Fast::setHotkey);
            }
            // With auto retaliate the player walks to an elemental, off the safe tile.
            if (retaliateTries < 3 && Combat.isAutoRetaliateOn()) {
                retaliateTries++;
                boolean off = Combat.setAutoRetaliate(false);
                Log.info("[titans] " + I18n.tr("turning auto retaliate off: %s", off ? I18n.tr("done") : I18n.tr("failed")));
            }
            return arena();
        }
        WorldPoint here = Players.position();
        if (nearFerox(here) && !Wilderness.isFerox(here)) {
            Log.warn("[titans] " + I18n.tr("outside the walls of Ferox at %s: leaving with a teleport right away", here));
            return leaveFerox();
        }
        return switch (stage) {
            case GE -> geStep();
            case BANK -> bankStep();
            case REPAIR -> repairStep();
            case FIGHT -> outside();
        };
    }

    // ------------------------------------------------------------------
    // Grand Exchange
    // ------------------------------------------------------------------

    private record Order(int id, String name, int quantity) {}

    private int bankCoins;
    /** Highest possible cost of everything ordered since the start, with every raise of the offers. */
    private long spent;
    private long orderCost;

    /** Beforehand: does the whole list fit the budget? If not, buy nothing, so you do not end up with half a set. */
    private String budgetProblem(List<Order> orders) {
        Prices.awaitMarket(10_000);
        long total = 0;
        for (Order o : orders) {
            long each = Prices.market(o.id()).map(m -> m.instantBuy()).filter(v -> v > 0).orElse((long) Prices.price(o.id()));
            if (each <= 0) {
                return I18n.tr("No price known for %s, so the cost limit cannot be checked. Nothing bought", o.name());
            }
            total += each * o.quantity();
            Log.info("[titans] " + I18n.tr("shopping: %sx %s = ~%s gp", o.quantity(), o.name(), String.format(Locale.ROOT,
                    "%,d", each * o.quantity())));
        }
        long need = (long) Math.ceil(total * Math.pow(1.05, buyRaises + 1)); // as if every offer is raised to the limit
        long have = (long) bankCoins + Inventory.quantity(MoonGear.COINS);
        Log.info("[titans] " + I18n.tr("shopping total ~%s gp (at most %s with raised offers), available %s gp",
                Overlay.thousands(total), Overlay.thousands(need), Overlay.thousands(have)));
        if (spent + need > maxSpend) {
            return I18n.tr("Over the maximum spend: up to %s gp needed, %s of %s gp left. Nothing bought",
                    Overlay.thousands(need), Overlay.thousands(Math.max(0, maxSpend - spent)), Overlay.thousands(maxSpend));
        }
        orderCost = need;
        return need <= have ? null
                : I18n.tr("Not enough coins: up to %s gp needed, %s gp available. Nothing bought", Overlay.thousands(need), Overlay.thousands(have));
    }

    private int geStep() {
        if (visit == null) {
            if (nearFerox(Players.position())) {
                return leaveFerox();
            }
            String low = refilling ? null : moonLevelProblem();
            if (low != null) {
                return fatal(I18n.tr("Levels too low for the Blood Moon gear (%s), nothing bought. Fill in other melee gear", low));
            }
            WorldPoint me = Players.position();
            if (me == null) {
                return 600;
            }
            if (!Bank.isOpen()) {
                WorldPoint ge = BankLocation.GRAND_EXCHANGE.tile();
                if (me.distanceTo(ge) > 10) {
                    setStatus(I18n.tr("To the Grand Exchange"));
                    Walker.WalkResult r = Walker.walkTo(ge, 4, walkConfig(), 600_000);
                    if (r != Walker.WalkResult.ARRIVED && ++walkFailures >= 5) {
                        return fatal(I18n.tr("Cannot reach the GE (%s)", r));
                    }
                    return Wait.reactionMs();
                }
                walkFailures = 0;
                setStatus(I18n.tr("GE: opening the bank to count"));
                if (!Bank.open()) {
                    return ++bankFailures >= 5 ? fatal(I18n.tr("The bank at the GE does not open")) : 1200;
                }
                return Wait.reactionMs();
            }
            bankFailures = 0;
            applyDefaultGear();
            List<Order> orders = shoppingList();
            bankCoins = Bank.quantity(MoonGear.COINS);
            Bank.closeWithEscape();
            if (orders.isEmpty()) {
                Log.info("[titans] " + I18n.tr("GE: everything is in stock, nothing to buy"));
                geDone();
                return Wait.reactionMs();
            }
            String shortage = budgetProblem(orders);
            if (shortage != null && refilling) {
                Log.warn("[titans] " + I18n.tr("restock: %s. Continuing with what is left", shortage));
                refillBlockedUntil = System.currentTimeMillis() + REFILL_BLOCK_MS;
                geDone();
                return Wait.reactionMs();
            }
            if (shortage != null) {
                return fatal(shortage);
            }
            spent += orderCost;
            visit = new GeVisit()
                    .logPrefix("[titans] ")
                    .ownerKey("royal-titans")
                    .maxShare(1)
                    .buyRaises(buyRaises)
                    .retries(2)
                    .status(this::setStatus);
            for (Order o : orders) {
                Log.info("[titans] " + I18n.tr("GE: buying %sx %s", o.quantity(), o.name()));
                visit.buy(o.id(), o.name(), o.quantity());
            }
            return Wait.reactionMs();
        }
        if (!visit.done()) {
            visit.step();
            return Wait.reactionMs();
        }
        String fail = visit.failure();
        if (fail != null && !fail.isEmpty()) {
            Log.warn("[titans] " + I18n.tr("GE shopping did not fully work: %s %s. Continuing with what there is.",
                    fail, visit.skipped()));
        } else {
            Log.info("[titans] " + I18n.tr("GE shopping done"));
        }
        visit = null;
        geDone();
        return Wait.reactionMs();
    }

    private static final long REFILL_BLOCK_MS = 60 * 60_000;

    private void geDone() {
        stage = Stage.BANK;
        justRefilled = refilling;
        refilling = false;
        refillDue = false;
        feroxReady = true; // restore and bank at Ferox when we can (without a ring: the bank here)
    }

    private boolean mayRefill() {
        return refillSupplies && System.currentTimeMillis() >= refillBlockedUntil;
    }

    private int startRefill(String why) {
        Log.info("[titans] " + I18n.tr("restocking at the GE: %s", why));
        refilling = true;
        stage = Stage.GE;
        return Wait.reactionMs();
    }

    /** What the bank is short of after this trip, or null. The inventory is prepared and the bank is open. */
    private String lowStock() {
        List<String> low = new ArrayList<>();
        if (!isKarambwanName(foodName)) {
            checkStock(low, foodName, foodPerTrip > 0 ? foodPerTrip : Inventory.count(foodName), buyFood);
            checkStock(low, KARAMBWAN, karambwanPerTrip, buyKarambwan);
        } else {
            checkStock(low, foodName, Inventory.count(foodName), buyFood);
        }
        // Super restores make up for prayer potions.
        int restores = buyRestore > 0 ? Bank.quantity(Supplies.id(Supplies.SUPER_RESTORE)) : 0;
        if (buyPrayer > 0) {
            checkStock(low, Supplies.PRAYER_POTION, prayerPerTrip, buyPrayer, restores);
        } else {
            checkStock(low, Supplies.SUPER_RESTORE, prayerPerTrip, buyRestore);
        }
        switch (boostType) {
            case SUPER_COMBAT -> checkStock(low, Supplies.SUPER_COMBAT, boostPerTrip, buyBoost);
            case SUPER_ATTACK_AND_STRENGTH -> {
                checkStock(low, Supplies.SUPER_ATTACK, boostPerTrip, buyBoost);
                checkStock(low, Supplies.SUPER_STRENGTH, boostPerTrip, buyBoost);
            }
            default -> { }
        }
        if (feroxTrips()) {
            checkStock(low, RETURN_TELEPORT, 1, buyTeleports);
        }
        if (!rangedGear.isBlank()) {
            checkStock(low, Supplies.RANGING, rangingPerTrip, buyRanging);
        }
        for (Map.Entry<Runes.Rune, Integer> e : waveRunes(Math.min(runeCasts, buyWaveCasts / 2)).entrySet()) {
            int have = Bank.quantity(e.getKey().id()) + carriedRunes(e.getKey());
            if (have < e.getValue()) {
                low.add(runeName(e.getKey()) + " " + have + "/" + e.getValue());
            }
        }
        return low.isEmpty() ? null : String.join(", ", low);
    }

    private void checkStock(List<String> low, String name, int perTrip, int target) {
        checkStock(low, name, perTrip, target, 0);
    }

    private void checkStock(List<String> low, String name, int perTrip, int target, int extra) {
        int id = Supplies.id(name);
        if (id < 0 || perTrip <= 0 || target <= 0) {
            return; // not for sale, not in use or set to 0 on purpose
        }
        // Never ask for more than is left after a fresh purchase, or it would go to the GE every trip.
        int need = Math.min(refillTrips * perTrip, target - perTrip);
        int have = Bank.quantity(id) + extra;
        if (have < need) {
            low.add(name + " " + have + "/" + need);
        }
    }

    /** What to buy: up to the amounts set, minus what is there already (bank must be open). */
    private List<Order> shoppingList() {
        List<Order> list = new ArrayList<>();
        want(list, foodName, buyFood);
        if (!isKarambwanName(foodName)) {
            want(list, KARAMBWAN, buyKarambwan);
        }
        want(list, Supplies.PRAYER_POTION, buyPrayer);
        want(list, Supplies.SUPER_RESTORE, buyRestore);
        switch (boostType) {
            case SUPER_COMBAT -> want(list, Supplies.SUPER_COMBAT, buyBoost);
            case SUPER_ATTACK_AND_STRENGTH -> {
                want(list, Supplies.SUPER_ATTACK, buyBoost);
                want(list, Supplies.SUPER_STRENGTH, buyBoost);
            }
            default -> { }
        }
        if (!rangedGear.isBlank()) {
            want(list, Supplies.RANGING, buyRanging);
        }

        // runes for Water Wave + Fire Wave
        if (buyWaveCasts > 0) {
            Map<Runes.Rune, Integer> inPouch = Runes.pouch();
            for (Map.Entry<Runes.Rune, Integer> e : waveRunes(buyWaveCasts).entrySet()) {
                wantId(list, e.getKey().id(), runeName(e.getKey()), e.getValue() - inPouch.getOrDefault(e.getKey(), 0));
            }
        }
        if (feroxTrips() || isRing(escapeItem)) {
            int rings = Inventory.count(RINGS) + (Equipment.get(RINGS) == null ? 0 : 1);
            for (int id : RINGS) {
                rings += Bank.quantity(id);
            }
            if (rings < MIN_RINGS) {
                list.add(new Order(RING_8, "Ring of dueling(8)", MIN_RINGS - rings));
            }
        }
        if (!escapeItem.isBlank() && !isRing(escapeItem)) {
            want(list, escapeItem, buyTeleports);
        }
        if (feroxTrips() && !RETURN_TELEPORT.equalsIgnoreCase(escapeItem.trim())) {
            want(list, RETURN_TELEPORT, buyTeleports);
        }
        if (!ammoName.isBlank()) {
            want(list, ammoName, buyAmmo);
        }
        if (buyMissingGear && !refilling) {
            Set<String> done = new HashSet<>();
            for (String csv : new String[]{meleeGear, rangedGear, magicGear, specGear}) {
                for (String n : names(csv)) {
                    if (!done.add(n.toLowerCase(Locale.ROOT))) {
                        continue;
                    }
                    if (owned(n)) {
                        continue;
                    }
                    if (repairMoon && MoonGear.brokenOwned(n)) {
                        Log.info("[titans] " + I18n.tr("%s is there but broken: it gets repaired, not bought", n));
                        continue;
                    }
                    int id = Supplies.id(n);
                    if (id < 0) {
                        Log.warn("[titans] " + I18n.tr("gear '%s' is missing and I cannot buy it (unknown or untradeable name)", n));
                    } else {
                        list.add(new Order(id, Supplies.canonical(n), 1));
                    }
                }
            }
        }
        for (String part : (refilling ? "" : extraBuy).split(",")) {
            String p = part.trim();
            if (p.isEmpty()) {
                continue;
            }
            int colon = p.lastIndexOf(':');
            String name = colon < 0 ? p : p.substring(0, colon).trim();
            int qty = 1;
            if (colon >= 0) {
                try {
                    qty = Integer.parseInt(p.substring(colon + 1).trim());
                } catch (NumberFormatException e) {
                    Log.warn("[titans] " + I18n.tr("'Buy extra': cannot read the amount in '%s'", p));
                    continue;
                }
            }
            want(list, name, qty);
        }
        return list;
    }

    private void want(List<Order> list, String name, int target) {
        if (target <= 0 || name == null || name.isBlank()) {
            return;
        }
        int id = Supplies.id(name);
        if (id < 0) {
            Log.warn("[titans] " + I18n.tr("'%s' is not known for the GE; buy it yourself", name));
            return;
        }
        wantId(list, id, Supplies.canonical(name), target);
    }

    private void wantId(List<Order> list, int id, String name, int target) {
        int have = Bank.quantity(id) + Inventory.quantity(id) + worn(id);
        int buy = target - have;
        if (buy > 0) {
            list.add(new Order(id, name, buy));
        } else {
            Log.debug("[titans] GE: buying " + name + " already enough (" + have + "/" + target + ")");
        }
    }

    private static int worn(int id) {
        Item it = Equipment.get(id);
        return it == null ? 0 : Math.max(1, it.quantity());
    }

    private static String runeName(Runes.Rune r) {
        String n = r.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(n.charAt(0)) + n.substring(1) + " rune";
    }

    // ------------------------------------------------------------------
    // Bank: preparing the inventory
    // ------------------------------------------------------------------

    private static final int GIANTSOUL_AMULET = 30638;
    private static final int GIANTSOUL_UNCHARGED = 30637;
    /** With fewer Wave casts than this (pouch + inventory) take runes from the bank. */
    private static final int MIN_CASTS = 40;

    static final String[] POUCH_NAMES = {"Divine rune pouch", "Divine rune pouch (l)", "Rune pouch", "Rune pouch (l)"};
    private static final int[] DIVINE_POUCHES = {27281, 27509};
    private static final int[] POUCHES = {27281, 27509, 12791, 24416};
    /** What goes into the pouch first; a normal pouch only holds 3 kinds. */
    private static final List<Runes.Rune> POUCH_ORDER =
            List.of(Runes.Rune.AIR, Runes.Rune.BLOOD, Runes.Rune.DEATH, Runes.Rune.FIRE, Runes.Rune.WATER);
    private static final int POUCH_MAX = 16_000;
    private int pouchTries;

    /** Runes for this many casts against both elements: Wave or Blast by level, without what the staff provides. */
    private Map<Runes.Rune, Integer> waveRunes(int casts) {
        return CastRunes.needed(Skills.realLevel(Skill.MAGIC), magicStaff(), casts, Runes::cost);
    }

    /** Inventory and pouch together, without what a staff provides. */
    private static int carriedRunes(Runes.Rune r) {
        return Inventory.quantity(r.id()) + Runes.pouch().getOrDefault(r, 0);
    }

    /**
     * Takes the rune pouch and fills it. The bank is open.
     * True = something was filled and the bank is closed; the bank step then starts over. After 3 failed attempts the runes are carried loose.
     */
    private boolean fillPouch() {
        if (!Inventory.contains(POUCHES)) {
            for (int id : POUCHES) {
                if (Bank.contains(id)) {
                    Bank.withdrawXAndWait(id, 1);
                    break;
                }
            }
            if (!Inventory.contains(POUCHES)) {
                return false; // no pouch
            }
            Wait.sleep(300, 600); // the contents arrive with the pouch
        }
        if (pouchTries >= 3) {
            return false;
        }
        Map<Runes.Rune, Integer> before = Runes.pouch();
        Map<Runes.Rune, Integer> want = waveRunes(runeCasts);
        int free = (Inventory.contains(DIVINE_POUCHES) ? 4 : 3) - before.size();
        List<Runes.Rune> fill = new ArrayList<>();
        for (Runes.Rune r : POUCH_ORDER) {
            int target = Math.min(POUCH_MAX, want.getOrDefault(r, 0));
            int have = before.getOrDefault(r, 0);
            if (target <= 0 || have * 2 >= target || !Bank.contains(r.id())) {
                continue;
            }
            if (have == 0 && free-- <= 0) {
                Log.debug("[titans] " + runeName(r) + " does not fit in the rune pouch: carried loose");
                continue;
            }
            if (Bank.withdrawXAndWait(r.id(), Math.min(target - have, Bank.quantity(r.id())))) {
                fill.add(r);
            }
        }
        if (fill.isEmpty()) {
            return false;
        }
        setStatus(I18n.tr("Filling the rune pouch"));
        Bank.closeWithEscape();
        if (!Wait.sleepUntil(() -> !Bank.isOpen(), 2_000)) {
            pouchTries++;
            return true;
        }
        boolean ok = true;
        for (Runes.Rune r : fill) {
            Item rune = Inventory.get(r.id());
            Item pouch = Inventory.get(POUCHES);
            if (rune == null || pouch == null) {
                continue; // already in the pouch
            }
            int had = Runes.pouch().getOrDefault(r, 0);
            Inventory.useOn(rune, pouch);
            if (!Wait.sleepUntil(() -> Runes.pouch().getOrDefault(r, 0) > had, 2_400)) {
                ok = false;
                Log.warn("[titans] " + I18n.tr("%s does not go into the rune pouch", runeName(r)));
            }
            Wait.sleep(150, 350);
        }
        Log.info("[titans] " + I18n.tr("rune pouch: %s -> %s", before, Runes.pouch()));
        if (!ok && ++pouchTries >= 3) {
            Log.warn("[titans] " + I18n.tr("filling the rune pouch fails: the runes are carried loose"));
        }
        return true;
    }

    private int meleeSwapTries;
    private int bankClosedTries;

    /** Open and loaded; a closed bank returns 0 for everything. */
    private static boolean bankReadable() {
        return Bank.isOpen() && !Bank.items().isEmpty();
    }

    /** Routes without the teleports of our own gear, or the charges of for example a Combat bracelet would be used up. */
    private WalkerConfig walkConfig() {
        WalkerConfig c = Walker.config();
        List<String> gear = allGear().stream()
                .map(n -> n.replaceAll("\\(\\d+\\)$", "").trim().toLowerCase(Locale.ROOT)).filter(n -> !n.isEmpty()).toList();
        java.util.function.Predicate<djurs.walker.Transport> old = c.transportFilter();
        return c.withTransportFilter(t -> {
            String info = t.displayInfo() == null ? "" : t.displayInfo().toLowerCase(Locale.ROOT);
            return (old == null || old.test(t)) && (!t.isTeleport() || gear.stream().noneMatch(info::startsWith));
        });
    }

    private static boolean isPouch(Item i) {
        return i.name() != null && i.name().toLowerCase(Locale.ROOT).contains("rune pouch");
    }

    /** What we need again next trip and is still good: that does not go into the bank first. */
    private boolean keepAtBank(Item i) {
        String n = i.name();
        if (n == null) {
            return false;
        }
        if (isPouch(i) || i.id() == GIANTSOUL_AMULET || Arrays.stream(RINGS).anyMatch(r -> r == i.id())
                || Arrays.stream(RETURN_TELEPORTS).anyMatch(n::equalsIgnoreCase)
                || n.equalsIgnoreCase(escapeItem.trim()) || n.equalsIgnoreCase(ammoName.trim())) {
            return true;
        }
        // Melee gear that is not worn does go through the bank: the script equips it there.
        if (names(meleeGear).stream().anyMatch(g -> sameGear(g, n))) {
            return false;
        }
        for (String csv : new String[]{rangedGear, magicGear, specGear}) {
            if (names(csv).stream().anyMatch(n::equalsIgnoreCase)) {
                return true;
            }
        }
        // Notes have the same name but another id: those must go into the bank.
        int real = Supplies.id(n);
        if (real > 0 && Inventory.contains((Item o) -> n.equalsIgnoreCase(o.name()) && o.id() != real)) {
            return false;
        }
        if (n.equalsIgnoreCase(foodName.trim()) || karambwanPerTrip > 0 && n.equalsIgnoreCase(KARAMBWAN)) {
            return true;
        }
        if (waveRunes(1).keySet().stream().anyMatch(r -> r.id() == i.id())) {
            return true;
        }
        boolean boost = switch (boostType) {
            case SUPER_COMBAT -> n.equalsIgnoreCase(Supplies.SUPER_COMBAT);
            case SUPER_ATTACK_AND_STRENGTH -> n.equalsIgnoreCase(Supplies.SUPER_ATTACK) || n.equalsIgnoreCase(Supplies.SUPER_STRENGTH);
            default -> false;
        };
        return boost || n.equalsIgnoreCase(Supplies.PRAYER_POTION)
                || !rangedGear.isBlank() && n.equalsIgnoreCase(Supplies.RANGING);
    }

    /** Everything we do not keep goes into the bank (same kind = one click). */
    private void depositRest() {
        // depositAllExcept only deposits one of each kind, so first "Deposit-All" per kind with more than one,
        // and check that everything is gone.
        for (int round = 0; round < 3 && Bank.isOpen(); round++) {
            Set<String> several = new java.util.LinkedHashSet<>();
            for (Item i : Inventory.items()) {
                if (!keepAtBank(i) && i.name() != null && Inventory.count(i.id()) > 1) {
                    several.add(i.name());
                }
            }
            for (String n : several) {
                int had = Inventory.count(n);
                if (Bank.depositAll(n)) {
                    Wait.sleepUntil(() -> Inventory.count(n) < had, 2_000);
                }
            }
            if (!Inventory.contains((Item i) -> !keepAtBank(i))) {
                return;
            }
            depositSingles();
            if (Wait.sleepUntil(() -> !Inventory.contains((Item i) -> !keepAtBank(i)), 1_200)) {
                return;
            }
        }
        Log.warn("[titans] " + I18n.tr("not everything went into the bank: %s", Inventory.items().stream().filter(i -> !keepAtBank(i)).map(Item::name).toList()));
    }

    private void depositSingles() {
        Set<String> keep = new java.util.LinkedHashSet<>(Arrays.asList(POUCH_NAMES));
        for (Item i : Inventory.items()) {
            if (keepAtBank(i)) {
                keep.add(i.name());
            }
        }
        Bank.depositAllExcept(keep.toArray(new String[0]));
    }

    private int bankStep() {
        WorldPoint me = Players.position();
        if (me == null) {
            return 600;
        }
        if (!Bank.isOpen()) {
            if (moonDue(MOON_RECHECK_MS, true)) {
                return startRepair();
            }
            if (refillDue && mayRefill()) {
                return startRefill(I18n.tr("too few supplies for the next trip"));
            }
            if (!fetchTablet && feroxTrips() && feroxReady && !nearFerox(me) && Inventory.contains(RINGS)) {
                return teleportToFerox();
            }
            // After a fight we often still wear magic or ranged gear: put the melee set on first, so it does not go through the bank.
            if (meleeSwapTries < 2 && names(meleeGear).stream().anyMatch(n -> !Equipment.isWearing(n) && Inventory.contains(n))) {
                meleeSwapTries++;
                setStatus(I18n.tr("Putting on melee gear for the bank"));
                wear(meleeGear);
                Wait.sleep(300, 700);
            }
            return openNearestBank(me);
        }
        bankFailures = 0;
        applyDefaultGear();
        if (repairMoon && MoonGear.brokenInBank(allGear(), false)) {
            return startRepair();
        }
        setStatus(I18n.tr("Bank: preparing the inventory"));
        Prayer.deactivateAll();

        // Gear, full potions, food and teleports stay with us. Only loot, empty vials and partly used potions go into
        // the bank. With nothing to keep, one click on "Deposit inventory".
        int loose = Inventory.count(i -> !keepAtBank(i));
        if (loose > 0) {
            Log.info("[titans] " + I18n.tr("bank: %s of the %s items to deposit, keeping the rest",
                    loose, Inventory.count(i -> true)));
        }
        if (loose >= 4 && !Inventory.contains((Item i) -> keepAtBank(i) && !isPouch(i)) && (useRunePouch || !Inventory.contains(POUCHES))) {
            boolean all = Bank.depositInventoryAndWait();
            Log.info("[titans] " + I18n.tr("deposited everything at once: %s", all ? I18n.tr("done") : I18n.tr("failed, per item")));
        }
        depositRest();
        Wait.sleepUntil(() -> !Inventory.contains((Item i) -> !keepAtBank(i)), 3_000);
        if (useRunePouch && Inventory.emptySlots() < 2 && Inventory.contains(foodName)) {
            Bank.depositAll(foodName); // room for runes; the food comes back below
        }

        // Rune pouch first (the bank closes for a moment).
        if (useRunePouch && fillPouch()) {
            return Wait.reactionMs();
        }

        List<String> missing = new ArrayList<>();

        // 1. put on melee gear
        for (String n : names(meleeGear)) {
            if (wearing(n)) {
                continue;
            }
            Item b = Bank.get((Item i) -> sameGear(n, i.name()));
            if (b == null) {
                missing.add(n);
            } else {
                Bank.withdrawAndEquip(b.id());
                Wait.sleepUntil(() -> wearing(n), 2_000);
            }
            if (MoonGear.isCore(n) && !wearing(n)) {
                // A misclick in the bank is no reason to stop: close the bank, open it again and retry.
                if (++gearTries <= 4) {
                    Log.warn("[titans] " + I18n.tr("%s not worn yet (attempt %s/4): opening the bank again", n, gearTries));
                    if (Bank.isOpen()) {
                        Bank.closeWithEscape();
                    }
                    Wait.sleep(600, 1_200);
                    return Wait.reactionMs();
                }
                return fatal(b == null ? I18n.tr("%s is missing (not in the bank)", n) : I18n.tr("%s cannot be equipped", n));
            }
        }
        // deposit other gear that just came off
        depositRest();
        // 2. switches in the inventory
        for (String csv : new String[]{rangedGear, magicGear, specGear}) {
            for (String n : names(csv)) {
                if (Equipment.isWearing(n) || Inventory.contains(n)) {
                    continue;
                }
                if (Bank.contains(n)) {
                    Bank.withdrawXAndWait(n, 1);
                } else {
                    missing.add(n);
                }
            }
        }
        // 3. ammunition (all of it)
        if (!ammoName.isBlank() && wornAmmo() < ENOUGH_AMMO && Bank.contains(ammoName)) {
            Bank.withdrawAll(ammoName);
            Wait.sleepUntil(() -> Inventory.contains(ammoName), 2_000);
        }
        // 4. Giantsoul amulet (teleport to the entrance) and emergency teleport
        if (foodPerTrip > 0 && Inventory.count(foodName) >= foodPerTrip
                && (Inventory.contains(GIANTSOUL_AMULET) || Bank.contains(GIANTSOUL_AMULET))) {
            // The amulet takes a slot: put the food back when the inventory was full, it fills up the rest later.
            Bank.depositAll(foodName);
            Wait.sleepUntil(() -> !Inventory.contains(foodName), 2_000);
        }
        if (!Inventory.contains(GIANTSOUL_AMULET) && Bank.contains(GIANTSOUL_AMULET)) {
            Bank.withdrawXAndWait(GIANTSOUL_AMULET, 1);
        } else if (!Inventory.contains(GIANTSOUL_AMULET) && Bank.contains(GIANTSOUL_UNCHARGED)) {
            Log.warn("[titans] " + I18n.tr("the Giantsoul amulet is empty: charge it with big bones + law runes and the script teleports to the entrance with it"));
        }
        boolean atFerox = nearFerox(me);
        if (!escapeItem.isBlank() && !isRing(escapeItem)) {
            withdrawUpTo(escapeItem, teleportsPerTrip);
        }
        if (feroxTrips() || isRing(escapeItem)) {
            withdrawRing();
        }
        if (feroxTrips() || atFerox || fetchTablet) {
            withdrawReturnTeleport();
            fetchTablet = false;
        }
        // Next time only to Ferox if there is still a teleport back.
        feroxReady = feroxTrips() && Inventory.contains(RINGS)
                && (Inventory.contains(GIANTSOUL_AMULET) || Bank.contains(RETURN_TELEPORTS));
        if (feroxTrips() && !feroxReady) {
            Log.warn("[titans] " + I18n.tr("no Ring of dueling or %s left: nearest bank next time", RETURN_TELEPORT));
        }
        // 5. runes (when the rune pouch / staff does not provide them)
        for (Map.Entry<Runes.Rune, Integer> e : waveRunes(1).entrySet()) {
            int id = e.getKey().id();
            int carried = carriedRunes(e.getKey());
            int take = Math.min(runeCasts * e.getValue() - carried, Bank.quantity(id));
            if (carried < Math.min(MIN_CASTS, runeCasts) * e.getValue() && take > 0) {
                Bank.withdrawXAndWait(id, take);
            }
        }
        // 6. potions
        int prayerGot = withdrawUpTo(Supplies.PRAYER_POTION, prayerPerTrip);
        if (prayerGot < prayerPerTrip) {
            withdrawUpTo(Supplies.SUPER_RESTORE, prayerPerTrip - prayerGot);
        }
        switch (boostType) {
            case SUPER_COMBAT -> withdrawUpTo(Supplies.SUPER_COMBAT, boostPerTrip);
            case SUPER_ATTACK_AND_STRENGTH -> {
                withdrawUpTo(Supplies.SUPER_ATTACK, boostPerTrip);
                withdrawUpTo(Supplies.SUPER_STRENGTH, boostPerTrip);
            }
            default -> { }
        }
        if (!rangedGear.isBlank()) {
            withdrawUpTo(Supplies.RANGING, rangingPerTrip);
        }
        // 7. food: karambwans (combo) first, then the normal food
        if (karambwanPerTrip > 0 && !isKarambwanName(foodName)) {
            withdrawUpTo(KARAMBWAN, Math.min(karambwanPerTrip, Inventory.emptySlots() + Inventory.count(KARAMBWAN)));
        }
        int slots = Inventory.emptySlots();
        int food = foodPerTrip > 0 ? Math.min(foodPerTrip - Inventory.count(foodName), slots) : slots;
        if (food > 0 && Bank.contains(foodName)) {
            Bank.withdrawXAndWait(foodName, Math.min(food, Bank.quantity(foodName)));
        }

        // The bank can close while packing. Everything then looks empty, so do not count the supplies.
        if (!bankReadable()) {
            if (++bankClosedTries <= 4) {
                Log.warn("[titans] " + I18n.tr("bank closed while packing (attempt %s/4): opening again", bankClosedTries));
                Wait.sleep(600, 1_200);
                return Wait.reactionMs();
            }
            Log.warn("[titans] " + I18n.tr("the bank keeps closing: continuing with what we have, supplies not counted"));
        }
        String low = refillSupplies && bankReadable() ? lowStock() : null;
        refillDue = low != null && mayRefill();
        if (refillDue && justRefilled) {
            Log.warn("[titans] " + I18n.tr("still too little after restocking (%s): trying again in an hour", low));
            refillBlockedUntil = System.currentTimeMillis() + REFILL_BLOCK_MS;
            refillDue = false;
        } else if (refillDue) {
            Log.info("[titans] " + I18n.tr("almost out in the bank: %s - to the GE after this trip", low));
        }

        Bank.closeWithEscape();
        wearAmmo();
        wear(meleeGear);

        if (!missing.isEmpty()) {
            Log.warn("[titans] " + I18n.tr("not found in bank/gear: %s", missing));
        }
        // The configured minimum: when the bank has less than a whole kill needs, this is still allowed.
        String problem = shortage(Math.max(1, minFood), Math.max(1, minPrayerDoses));
        packedFood = Health.food().size();
        packedDoses = prayerDoses();
        if (problem == null && suppliesProblem() == null && (packedFood < minFood || packedDoses < KILL_DOSES)) {
            Log.warn("[titans] " + I18n.tr("tight for a whole kill: %s food, %s prayer doses", packedFood, packedDoses));
        }
        if (problem != null) {
            if (mayRefill() && !justRefilled) {
                return startRefill(I18n.tr("too little for this trip (%s)", problem));
            }
            return fatal(I18n.tr("Still short after the bank: %s", problem));
        }
        justRefilled = false;
        pouchTries = 0;
        gearTries = 0;
        meleeSwapTries = 0;
        bankClosedTries = 0;
        Log.info("[titans] " + I18n.tr("inventory ready: %s food, %s prayer doses", Health.food().size(), prayerDoses()));
        stage = Stage.FIGHT;
        poolDone = false;
        poolTries = 0;
        return Wait.reactionMs();
    }

    // ------------------------------------------------------------------
    // Ferox Enclave: ring of dueling, pool and teleport back
    // ------------------------------------------------------------------

    private static final int RING_8 = 2552;
    /** Ring of dueling(1) to (8): use up the almost empty one first. */
    private static final int[] RINGS = {2566, 2564, 2562, 2560, 2558, 2556, 2554, RING_8};
    private static final int MIN_RINGS = 2;
    /** The house must be in Rimmington (~140 tiles to the titans); "Outside" lands in front of the house. Falador (~280) is the fallback. */
    private static final String RETURN_TELEPORT = "Teleport to house";
    /** Closest to the titans first. */
    private static final String[] RETURN_TELEPORTS = {RETURN_TELEPORT, "Falador teleport"};

    /** Starts as true: after a restart on the way just go to Ferox. The bank step there checks for a teleport back. */
    private boolean feroxReady = true;
    private boolean teleportBankTried;
    private int gearTries;
    private int feroxFailures;
    private boolean poolDone;
    private int poolTries;

    private boolean feroxTrips() {
        return restockAtBank && feroxBank;
    }

    private static boolean isRing(String name) {
        return name != null && name.trim().toLowerCase(Locale.ROOT).startsWith("ring of dueling");
    }

    /** The bank, pool and landing spot of the ring (3151,3635) are all inside this. */
    private static boolean nearFerox(WorldPoint p) {
        return p != null && p.distanceTo(BankLocation.FEROX_ENCLAVE.tile()) <= 30;
    }

    private static void withdrawRing() {
        if (Inventory.contains(RINGS)) {
            return;
        }
        for (int id : RINGS) {
            if (Bank.contains(id)) {
                Bank.withdrawXAndWait(id, 1);
                return;
            }
        }
        Log.warn("[titans] " + I18n.tr("no Ring of dueling in the bank"));
    }

    /** An extra teleport, on top of the emergency teleport: this one is used for the trip to the titans. */
    private void withdrawReturnTeleport() {
        for (String tab : RETURN_TELEPORTS) {
            if (Bank.contains(tab)) {
                withdrawUpTo(tab, tab.equalsIgnoreCase(escapeItem.trim()) ? teleportsPerTrip + 1 : 2); // trip and fleeing
                return;
            }
        }
        if (Inventory.contains(RETURN_TELEPORTS)) {
            return; // the last ones are already with us
        }
        Log.warn("[titans] " + I18n.tr("no teleport back in the bank: %s", Arrays.toString(RETURN_TELEPORTS)));
    }

    /** Rub the ring and choose Ferox. Not through the walker on purpose: with a failed ring it could walk through the Wilderness. */
    private boolean rubToFerox() {
        // Under attack the menu sometimes does not appear after the first click: try again quickly.
        for (int i = 0; i < 3; i++) {
            if (rub(Inventory.get(RINGS), "ferox")) {
                return sleepUntil(() -> nearFerox(Players.position()), 6_000);
            }
        }
        return false;
    }

    private int amuletTries;

    /** Giantsoul amulet to the entrance: a choice window, or the destination directly on the item. */
    private boolean amuletToTitans() {
        Item amulet = Inventory.get(GIANTSOUL_AMULET);
        if (amulet == null) {
            return false;
        }
        if (rub(amulet, "branda")) {
            return true;
        }
        Log.info("[titans] " + I18n.tr("Giantsoul amulet: no choice window after Rub, trying the destination on the item"));
        return !Dialogue.isOpen() && Inventory.interact(amulet, "Branda and Eldric");
    }

    /** "Rub" and then the destination that contains {@code destination}. */
    private boolean rub(Item jewel, String destination) {
        if (jewel == null || !Inventory.interact(jewel, "Rub") || !sleepUntil(Dialogue::hasOptions, 1_500)) {
            return false;
        }
        List<String> opts = Dialogue.options();
        for (String o : opts) {
            if (o.toLowerCase(Locale.ROOT).contains(destination)) {
                return Dialogue.selectOption(o);
            }
        }
        Log.warn("[titans] " + I18n.tr("'%s' not found in the menu of %s: %s", destination, jewel.name(), opts));
        return false;
    }

    /** Does the route to the bank stay entirely inside the walls of Ferox? */
    private static boolean pathInsideFerox(WorldPoint to) {
        Path p = Walker.findPath(to);
        return p != null && p.found() && p.transports().isEmpty() && p.tiles().stream().allMatch(Wilderness::isFerox);
    }

    private int teleportToFerox() {
        setStatus(I18n.tr("Ring of dueling to Ferox Enclave"));
        if (rubToFerox()) {
            feroxFailures = 0;
            Log.info("[titans] " + I18n.tr("in Ferox Enclave at %s", Players.position()));
        } else if (++feroxFailures >= 3) {
            Log.warn("[titans] " + I18n.tr("ring to Ferox fails: nearest bank"));
            feroxFailures = 0;
            feroxReady = false;
        }
        return Wait.reactionMs();
    }

    /** Pool of Refreshment: HP, prayer, run energy and stats (no special attack according to the wiki). */
    private int drinkPool() {
        setStatus(I18n.tr("Ferox: drinking from the pool"));
        if (++poolTries > 4) {
            Log.warn("[titans] " + I18n.tr("the pool in Ferox fails, continuing without it"));
            poolDone = true;
            return Wait.reactionMs();
        }
        GameObject pool = Objects.query().within(30).where(o -> o.hasOption("Drink") && Wilderness.isFerox(o.position())
                && o.name() != null && o.name().toLowerCase(Locale.ROOT).contains("pool")).nearest();
        if (pool == null) {
            Log.warn("[titans] " + I18n.tr("no pool found near %s", Players.position()));
            return 1200;
        }
        boolean wasFull = restored();
        if (pool.interact("Drink")) {
            if (wasFull) {
                Wait.sleep(3_000, 4_000); // only run energy: nothing to wait for
                poolDone = true;
            } else {
                poolDone = sleepUntil(RoyalTitans::restored, 10_000);
            }
            if (poolDone) {
                Log.info("[titans] " + I18n.tr("pool %s at %s: prayer %s, HP %s%%", pool.id(), pool.position(),
                    Prayer.points(), Health.percent()));
            }
        }
        return Wait.reactionMs();
    }

    private static boolean restored() {
        return Prayer.points() >= Skills.realLevel(Skill.PRAYER) && Health.percent() >= 100;
    }

    /** Ferox is in the Wilderness: only leave with a teleport, never on foot. */
    private int leaveFerox() {
        setStatus(I18n.tr("Ferox: teleporting back"));
        // The Giantsoul amulet lands at the entrance itself; if that fails, a tablet.
        if (stage != Stage.REPAIR && feroxFailures < 2 && Inventory.contains(GIANTSOUL_AMULET)) {
            if (amuletToTitans() && sleepUntil(() -> !nearFerox(Players.position()), 6_000)) {
                Log.info("[titans] " + I18n.tr("Giantsoul amulet -> %s", Players.position()));
                feroxFailures = 0;
            } else {
                feroxFailures++;
            }
            return Wait.reactionMs();
        }
        List<String> tabs = new ArrayList<>(Arrays.asList(RETURN_TELEPORTS));
        if (stage == Stage.REPAIR) {
            tabs.add(0, "Lumbridge teleport");
        }
        for (String tab : tabs) {
            if (Inventory.contains(tab)) {
                // "Break" would land inside the house; "Outside" in front of it, in Rimmington.
                if (Inventory.interact(tab, RETURN_TELEPORT.equals(tab) ? "Outside" : "Break")
                        && sleepUntil(() -> !nearFerox(Players.position()), 6_000)) {
                    Log.info("[titans] " + tab + " -> " + Players.position());
                    feroxFailures = 0;
                } else if (++feroxFailures >= 5) {
                    return fatal(I18n.tr("The teleport out of Ferox fails (%s)", tab));
                }
                return Wait.reactionMs();
            }
        }
        return fatal(I18n.tr("No teleport to leave Ferox; I do not walk through the Wilderness"));
    }

    /** Walks to the nearest bank and opens it. */
    private int openNearestBank(WorldPoint me) {
        if (nearFerox(me) && me.distanceTo(BankLocation.FEROX_ENCLAVE.tile()) > 10
                && !pathInsideFerox(BankLocation.FEROX_ENCLAVE.tile())) {
            return ++walkFailures >= 5 ? fatal(I18n.tr("No route to the bank that stays inside Ferox")) : 1200;
        }
        BankLocation loc = nearFerox(me) ? BankLocation.FEROX_ENCLAVE : BankLocation.nearestByPath(me, true);
        if (loc == null) {
            loc = BankLocation.GRAND_EXCHANGE;
        }
        if (me.distanceTo(loc.tile()) > 10) {
            setStatus(I18n.tr("To the bank (%s)", loc.label()));
            Walker.WalkResult r = Walker.walkTo(loc.tile(), 4, walkConfig(), 600_000);
            if (r != Walker.WalkResult.ARRIVED && ++walkFailures >= 5) {
                return fatal(I18n.tr("Cannot reach the bank (%s)", r));
            }
            return Wait.reactionMs();
        }
        walkFailures = 0;
        setStatus(I18n.tr("Opening the bank"));
        if (!Bank.open()) {
            return ++bankFailures >= 5 ? fatal(I18n.tr("The bank does not open")) : 1200;
        }
        return Wait.reactionMs();
    }

    // ------------------------------------------------------------------
    // Repairing Moon gear: bank (coins) -> Bob in Lumbridge -> bank
    // ------------------------------------------------------------------

    /** A reading may be this old; 30 minutes of combat is at most 34 charges. */
    private static final long MOON_RECHECK_MS = 30 * 60_000;

    private boolean moonDue(long maxAgeMs, boolean mayUnequip) {
        if (!repairMoon) {
            return false;
        }
        moon.refresh(maxAgeMs, mayUnequip);
        return moon.due(repairBelow);
    }

    private int startRepair() {
        Log.info("[titans] " + I18n.tr("repairing the Moon gear, charges: %s", moon.summary()));
        repairPrepared = false;
        repairFailures = 0;
        stage = Stage.REPAIR;
        return Wait.reactionMs();
    }

    private int repairStep() {
        WorldPoint me = Players.position();
        if (me == null) {
            return 600;
        }
        Prayer.deactivateAll();
        if (!repairPrepared) {
            if (!Bank.isOpen()) {
                return openNearestBank(me);
            }
            bankFailures = 0;
            setStatus(I18n.tr("Repair: taking coins"));
            Bank.depositAllExcept(MoonGear.keepNames());
            Wait.sleep(600, 900);
            MoonGear.brokenInBank(allGear(), true);
            int need = moon.coinsNeeded();
            int have = Inventory.quantity(MoonGear.COINS);
            int take = Math.min(need - have, Bank.quantity(MoonGear.COINS));
            if (need - have > take && moon.allKnown()) {
                return fatal(I18n.tr("Not enough coins for the repair: %s gp needed, %s gp available", need,
                    have + Math.max(0, take)));
            }
            if (take > 0) {
                Bank.withdrawXAndWait(MoonGear.COINS, take);
                if (Inventory.quantity(MoonGear.COINS) < have + take) {
                    return ++repairFailures >= 5 ? fatal(I18n.tr("Withdrawing coins for the repair fails")) : 1200;
                }
            }
            if (Bank.contains("Lumbridge teleport")) {
                withdrawUpTo("Lumbridge teleport", 1);
            } else if (nearFerox(me)) {
                withdrawReturnTeleport();
            }
            Bank.closeWithEscape();
            repairFailures = 0;
            repairPrepared = true;
            return Wait.reactionMs();
        }

        List<MoonGear.Piece> todo = moon.toRepair();
        if (todo.isEmpty()) {
            MoonGear.wearAll();
            Log.info("[titans] " + I18n.tr("Moon gear is whole again: %s", moon.summary()));
            markProgress();
            stage = Stage.BANK;
            return Wait.reactionMs();
        }
        if (nearFerox(me)) {
            return leaveFerox();
        }
        Npc bob = Npcs.query().withId(MoonGear.BOB).within(12).nearest();
        if (bob == null || !Collision.isReachable(bob.position(), true)) {
            setStatus(I18n.tr("To Bob in Lumbridge"));
            Walker.WalkResult r = Walker.walkTo(MoonGear.BOB_TILE, 2, walkConfig(), 600_000);
            if (r != Walker.WalkResult.ARRIVED || bob == null) {
                if (++walkFailures >= 5) {
                    return fatal(I18n.tr("Cannot reach Bob in Lumbridge (%s)", r));
                }
                return Wait.reactionMs();
            }
        }
        walkFailures = 0;
        MoonGear.Piece piece = todo.get(0);
        setStatus(I18n.tr("Bob: repairing %s", piece.label));
        if (moon.repair(piece, bob)) {
            repairFailures = 0;
            markProgress();
        } else if (++repairFailures >= 4) {
            MoonGear.wearAll();
            return fatal(I18n.tr("The repair at Bob fails (%s)", piece.label));
        }
        return Wait.reactionMs();
    }

    /** Withdraws until {@code qty} are in the inventory; returns how many there are then. */
    private int withdrawUpTo(String name, int qty) {
        int have = Inventory.count(name);
        if (qty <= 0 || have >= qty || !bankReadable()) {
            return have;
        }
        int inBank = Bank.quantity(name);
        if (inBank <= 0) {
            Log.warn("[titans] " + I18n.tr("no %s in the bank", name));
            return have;
        }
        int take = Math.min(qty - have, inBank);
        Bank.withdrawXAndWait(name, take);
        return Inventory.count(name);
    }

    private int fatal(String why) {
        setStatus(why);
        Log.warn("[titans] " + I18n.tr("%s - script stops", why));
        stop();
        return -1;
    }

    // ------------------------------------------------------------------
    // Outside: to the tunnel and start a fight
    // ------------------------------------------------------------------

    /** Above the cave of the titans (Asgarnian Ice Dungeon); Rimmington is ~75 tiles away. */
    private static final WorldPoint CAVE_SURFACE = new WorldPoint(3009, 3150, 0);
    /** Falador itself is at ~230: walk from there instead of breaking another tablet. */
    private static final int FAR_FROM_CAVE = 260;
    /** Further than this: house teleport. Rimmington is at ~75. */
    private static final int FAR_FOR_HOUSE = 150;
    private boolean tabletBankTried;
    private boolean fetchTablet;
    private int farTeleports;

    private int outside() {
        if (inInstance()) {
            return 200; // just entered, the arena is not loaded yet
        }
        // At the tunnel the prayers are already on for the fight. Turning them off while the choice window is open
        // closes that window.
        if (!Dialogue.isOpen() && Objects.query().withId(Ids.ENTRANCE_TUNNEL).within(15).nearest() == null) {
            Prayer.deactivateAll();
        }

        if (Dialogue.hasOptions()) {
            List<String> opts = Dialogue.options();
            Log.info("[titans] " + I18n.tr("dialogue options: %s", opts));
            for (String o : opts) {
                if (o.toLowerCase(Locale.ROOT).contains("start a fight")) {
                    setStatus(I18n.tr("Starting the fight"));
                    Dialogue.selectOption(o);
                    sleepUntil(this::inArena, 6_000);
                    return Wait.reactionMs();
                }
            }
            // One-time warning ("Yes" / "Enter" and so on)
            for (String o : opts) {
                String l = o.toLowerCase(Locale.ROOT);
                if (l.startsWith("yes") || l.contains("enter")) {
                    Dialogue.selectOption(o);
                    return Wait.reactionMs();
                }
            }
        }
        if (Dialogue.canContinue()) {
            Dialogue.continueDialog();
            return Wait.reactionMs();
        }

        if (maxKills > 0 && kills >= maxKills) {
            return fatal(I18n.tr("Done: %s kills", kills));
        }
        if (moonDue(MOON_RECHECK_MS, true)) {
            return startRepair();
        }
        String missing = suppliesProblem();
        if (missing != null) {
            if (restockAtBank) {
                Log.info("[titans] " + I18n.tr("supplies too low (%s) - to the bank", missing));
                stage = Stage.BANK;
                return Wait.reactionMs();
            }
            return fatal(I18n.tr("Not enough supplies: %s", missing));
        }

        if (nearFerox(Players.position())) {
            boolean wayOut = Inventory.contains(GIANTSOUL_AMULET)
                    || Arrays.stream(RETURN_TELEPORTS).anyMatch(Inventory::contains);
            if (!wayOut && restockAtBank && !teleportBankTried) {
                teleportBankTried = true; // once; if there is none in the bank either, leaveFerox() stops with a message
                Log.info("[titans] " + I18n.tr("no teleport with me to leave Ferox - to the bank first"));
                stage = Stage.BANK;
                return Wait.reactionMs();
            }
            return poolDone ? leaveFerox() : drinkPool();
        }
        teleportBankTried = false;

        GameObject tunnel = Objects.query().withId(Ids.ENTRANCE_TUNNEL).within(15).nearest();
        if (tunnel == null) {
            WorldPoint from = Players.position();
            int away = from == null || from.y() >= 6_400 ? 0 : from.distanceTo(CAVE_SURFACE);
            // The Giantsoul amulet lands at the tunnel itself; after 3 failed attempts a tablet.
            if (away > FAR_FOR_HOUSE && amuletTries < 3 && Inventory.contains(GIANTSOUL_AMULET)) {
                amuletTries++;
                setStatus(I18n.tr("Far from the titans: Giantsoul amulet"));
                boolean ok = amuletToTitans()
                        && sleepUntil(() -> Players.position() != null && Players.position().distanceTo(from) > 50, 6_000);
                Log.info("[titans] " + I18n.tr("far from the titans (%s): Giantsoul amulet%s", from, ok ? " -> " + Players.position() : " " + I18n.tr("failed")));
                return Wait.reactionMs();
            }
            // Without a tablet the walker could take other teleport jewellery from the bank. Get a tablet ourselves first.
            if (away > FAR_FOR_HOUSE && !Inventory.contains(RETURN_TELEPORTS) && restockAtBank && !tabletBankTried) {
                tabletBankTried = true;
                fetchTablet = true;
                Log.info("[titans] " + I18n.tr("no %s with me: to the bank first", RETURN_TELEPORT));
                stage = Stage.BANK;
                return Wait.reactionMs();
            }
            if (away > FAR_FOR_HOUSE && farTeleports < 3) {
                for (String tab : RETURN_TELEPORTS) {
                    if (Inventory.contains(tab) && (RETURN_TELEPORT.equals(tab) || away > FAR_FROM_CAVE)) {
                        farTeleports++;
                        setStatus(I18n.tr("Far from the titans: %s", tab));
                        boolean ok = Inventory.interact(tab, RETURN_TELEPORT.equals(tab) ? "Outside" : "Break")
                                && sleepUntil(() -> Players.position() != null && Players.position().distanceTo(from) > 50, 6_000);
                        Log.info("[titans] " + I18n.tr("far from the titans (%s): %s%s", from, tab, ok ? " -> " + Players.position() : " " + I18n.tr("failed")));
                        WorldPoint landed = Players.position();
                        if (ok && RETURN_TELEPORT.equals(tab) && landed != null && landed.distanceTo(CAVE_SURFACE) > FAR_FOR_HOUSE) {
                            return fatal(I18n.tr("The house teleport lands at %s and not in Rimmington: is your house there?", landed));
                        }
                        return Wait.reactionMs();
                    }
                }
            }
            farTeleports = 0;
            amuletTries = 0;
            tabletBankTried = false;
            setStatus(I18n.tr("Walking to the Royal Titans"));
            // From Rimmington just walk: no other teleports.
            WalkerConfig route = away > FAR_FROM_CAVE ? walkConfig() : walkConfig().withTeleports(false);
            // Stop as soon as we are inside. If the player enters with their own clicks while the walker waits, it would
            // otherwise resume its route and teleport out of the arena.
            Walker.WalkResult r = Walker.walkTo(Ids.OUTSIDE_ENTRANCE, 2, route, 600_000,
                    () -> inInstance() || inArena() || nearFerox(Players.position()));
            if (nearFerox(Players.position())) {
                Log.info("[titans] " + I18n.tr("suddenly in Ferox (teleported yourself?): continuing there"));
                return 200;
            }
            if (inInstance() || inArena()) {
                Log.info("[titans] " + I18n.tr("already in the arena: not walking on"));
                return 200;
            }
            if (r != Walker.WalkResult.ARRIVED) {
                walkFailures++;
                Log.warn("[titans] " + I18n.tr("walking to the entrance: %s (%s)", r, Walker.lastInterruptReason()));
                if (walkFailures >= 5) {
                    return fatal(I18n.tr("Cannot reach the entrance (%s)", r));
                }
            } else {
                walkFailures = 0;
            }
            return Wait.reactionMs();
        }

        if (useFkeys && tabKeys == null) {
            setStatus(I18n.tr("Testing F-keys"));
            testTabKeys();
            return Wait.reactionMs();
        }

        // Drink before going in, so it costs no time in the arena.
        if (drinkBoosts) {
            setStatus(I18n.tr("Drinking before the fight"));
            int str = Skills.level(Skill.STRENGTH);
            int rng = Skills.level(Skill.RANGED);
            drinkBoosts();
            // Gear in between the two sips: the API refuses a second sip within 3 ticks.
            wear(rangedGear);
            for (int i = 0; i < 4 && rangedBoostMissing(); i++) {
                drinkBoosts();
                Wait.sleepUntil(() -> !rangedBoostMissing(), 1_500);
            }
            Log.info("[titans] " + I18n.tr("drank before the entrance: Strength %s -> %s, Ranged %s -> %s",
                    str, Skills.level(Skill.STRENGTH), rng, Skills.level(Skill.RANGED)));
        }
        setCamera();
        // Gear and prayers in advance too: inside it costs seconds of standing still, right where the first walls come.
        setStatus(I18n.tr("Preparing gear and prayers"));
        boolean rangedFirst = !rangedGear.isBlank();
        wear(rangedFirst ? rangedGear : meleeGear);
        longrange(false); // it can still be on longrange after the last kill
        setProtect(true);
        offense(rangedFirst ? AttackStyle.RANGED : AttackStyle.MELEE);
        setStatus(I18n.tr("Entering the tunnel"));
        if (!tunnel.interact("Enter")) {
            if (++enterFailures >= 5) {
                return fatal(I18n.tr("Clicking the tunnel fails"));
            }
            return 800;
        }
        enterFailures = 0;
        sleepUntil(() -> Dialogue.isOpen() || inArena(), 8_000);
        return Wait.reactionMs();
    }

    /**
     * Tests for every tab whether the key from the game settings really opens it. Only tested keys are used in the
     * arena, because with a fixed key {@link Tabs#open} no longer clicks with the mouse.
     */
    private void testTabKeys() {
        Map<Tab, Integer> ok = new EnumMap<>(Tab.class);
        List<Tab> tabs = new ArrayList<>(List.of(Tab.PRAYER, Tab.MAGIC, Tab.COMBAT, Tab.INVENTORY));
        // The tab that is open already goes last: by then it is closed and the key really tests something.
        Tab open = Tabs.current();
        if (tabs.remove(open)) {
            tabs.add(open);
        }
        for (Tab t : tabs) {
            int key = Fast.hotkey(t);
            if (key < 0) {
                Log.warn("[titans] " + I18n.tr("no key set for tab %s (Settings > Controls > Keybinds): using the mouse for it",
                    t));
            } else if (!Tabs.isOpen(t) && (Fast.openTab(t) || Fast.openTab(t))) {
                ok.put(t, key);
            } else {
                Log.warn("[titans] " + I18n.tr("key %s does not open tab %s: using the mouse for it", keyName(key), t));
            }
        }
        tabKeys = ok;
        StringBuilder sb = new StringBuilder();
        ok.forEach((t, k) -> sb.append(sb.isEmpty() ? "" : ", ").append(t).append('=').append(keyName(k)));
        Log.info("[titans] " + I18n.tr("F-keys: %s", sb.isEmpty() ? I18n.tr("none") : sb));
    }

    private static String keyName(int key) {
        return key == 27 ? "Esc" : "F" + (key - 111);
    }

    // ------------------------------------------------------------------
    // Arena
    // ------------------------------------------------------------------

    private int arena() {
        observe();

        if (shouldFlee()) {
            return flee();
        }

        List<Npc> titans = alive(Ids.TITANS);
        List<Npc> elementals = alive(Ids.ELEMENTALS);
        boolean lastTitan = titans.size() == 1 && !Npcs.query().withId(Ids.DEAD_TITANS).list().isEmpty();
        // Elemental Blast comes first: walk to the safe tile, and only then eat and drink.
        WorldPoint safe = titans.isEmpty() ? null : blastTile();
        if (safe != null) {
            phase2 = true;
            toBlastTile(safe);
            if (!safe.equals(Players.position()) && Health.percent() < fleePercent && Health.percent() > 0) {
                Log.warn("[titans] " + I18n.tr("HP %s%% and not on the safe tile - fleeing", Health.percent()));
                return flee();
            }
            // Tile uncertain: a full blast costs up to half of the HP.
            int hp = Health.percent();
            if (!tileConfirmed && Game.tick() - holdTick >= 2 && fireTick < holdTick && hp > 0 && hp < 75
                    && !eatFood(75, true) && Health.food().isEmpty()) {
                Log.warn("[titans] " + I18n.tr("safe tile uncertain, HP %s%% and no food - fleeing", hp));
                return flee();
            }
        }
        logDamage();
        if (!titans.isEmpty() && chargeWithoutTile()) {
            reportMissingTile();
            return flee();
        }
        // Wall on our tile: move first, then eat and drink (unless HP is really low)
        if (safe == null && !titans.isEmpty() && Health.percent() >= fleePercent
                && wallDanger(Players.position()) && dodge(titans)) {
            return Wait.random(60, 100);
        }
        // Blast coming and not on the tile yet: walk first
        // Safe tile not confirmed yet: do nothing that blocks looking for it. The real tile can be one step away
        // while the script is busy casting.
        if (safe != null && !tileConfirmed && fireTick < holdTick) {
            setProtect(true);
            eatFood(85, true);
            setStatus(I18n.tr("Blast: waiting for the safe tile to show"));
            return 30;
        }
        if (safe == null || safe.equals(Players.position()) && !Players.isMoving() || Health.percent() < 50) {
            sustain(lastTitan);
        }

        // Prayer
        boolean threat = !titans.isEmpty() || !elementals.isEmpty();
        setProtect(threat);

        if (titans.isEmpty()) {
            return betweenKills();
        }
        lootedThisRound = false;
        findMiddle(titans);
        updatePhase(titans, lastTitan);

        // 1. Elemental Blast: safe tile
        if (safe != null) {
            return blast(safe, titans);
        }
        lastSafespot = null;

        // 2. Transition to phase 2: away from the landing spots
        if (moveForPhase2()) {
            return Wait.random(60, 100);
        }

        // In phase 2 stay on the last safe tile between blasts too
        Item weapon = Equipment.slot(Equipment.Slot.WEAPON);
        if (weapon != null && names(meleeGear).stream().anyMatch(weapon.name()::equalsIgnoreCase)) {
            meleeWeapon = weapon.name();
        }
        boolean meleeNow = stationary() && safe == null && meleeWindow(titans);
        // With longrange (8 tiles) we reach the last titan from the tile; otherwise we walk to it between blasts.
        boolean lastOutOfRange = titans.size() == 1 && safe == null
                && !(stayTile != null && gap(titans.get(0), stayTile) <= rangeNow());
        if (stationary() && !meleeNow && !lastOutOfRange && stayTile != null && !stayTile.equals(Players.position())) {
            toBlastTile(stayTile);
            return 60;
        }

        // 3. Avoid dangerous tiles
        if (!stationary() && dodge(titans)) {
            return Wait.random(60, 100);
        }

        if (leaveLandingRows(titans)) {
            return Wait.random(60, 100);
        }
        keepTopView();

        // 4. Elementals
        boolean killElementals = switch (elementalMode) {
            case ALWAYS_KILL -> true;
            case PHASE_1_ONLY -> !phase2;
            case IGNORE -> false;
        };
        if (killElementals && !elementals.isEmpty() && killElemental(elementals)) {
            return Wait.random(80, 140);
        }

        if (stationary()) {
            if (meleeNow) {
                meleeBetweenBlasts(titans);
            } else {
                shootFromTile(titans);
            }
            return Wait.random(60, 110);
        }

        // 5. Choose a target
        Npc target = chooseTarget(titans);
        boolean meleeOk = canMelee(target);

        // 6. Walls (phase 1 only)
        List<Npc> walls = alive(Ids.WALLS);
        boolean blocked = !meleeOk && rangedGear.isBlank();
        if (!walls.isEmpty() && (clearWalls && walls.size() >= wallThreshold || blocked)) {
            if (clearWall(walls, target)) {
                return Wait.random(80, 140);
            }
        }

        // 7. Attack
        attack(target, meleeOk);
        return Wait.random(60, 110);
    }

    /**
     * The middle of the arena, measured in two instances: the titans start on the middle row, 4 tiles to the left and
     * right, and land in phase 2 on 5 rows above and below the middle (3x3, so the outer 3 rows).
     */
    private WorldPoint arenaMid;
    /** This many rows from the middle is safe at the landing. */
    private static final int SAFE_ROWS = 3;
    /** Phase 2 starts at 35%; be in position a few good hits earlier, because teleport to landing only takes 1 s. */
    private static final int PREPARE_HP = 45;
    private int bandTick = -10;

    private static final int ZOOM_MARGIN = 40;
    private static final double TOP_VIEW = 0.92;
    private long zoomAt;
    private int tiltTick = -100;

    /**
     * From above and zoomed out: the whole arena is in view and the API does not need to turn the camera to a target.
     * Only outside the fight, because scrolling holds up the script for a moment.
     */
    private void setCamera() {
        long now = System.currentTimeMillis();
        boolean far = Camera.zoom() > 0 && Camera.zoom() <= Camera.ZOOM_MIN + ZOOM_MARGIN;
        if (far && Camera.pitchFraction() >= TOP_VIEW || now - zoomAt < 20_000) {
            return;
        }
        zoomAt = now;
        setStatus(I18n.tr("Camera from above and zoomed out"));
        if (!far) {
            Camera.zoomTo(Camera.ZOOM_MIN, ZOOM_MARGIN);
        }
        if (Camera.pitchFraction() < TOP_VIEW) {
            Camera.tiltTo(1.0);
            Wait.sleepUntil(() -> !Camera.isRotating(), 2_500);
        }
        Log.info("[titans] " + I18n.tr("camera: zoom %s (minimum %s), pitch %s%%", Camera.zoom(),
                    Camera.ZOOM_MIN, Math.round(Camera.pitchFraction() * 100)));
    }

    /** In the fight only tilt back: that is one key and holds nothing up. */
    private void keepTopView() {
        int now = Game.tick();
        if (Camera.pitchFraction() >= TOP_VIEW || Camera.isRotating() || now - tiltTick >= 0 && now - tiltTick < 10) {
            return;
        }
        tiltTick = now;
        Camera.tiltTo(1.0);
    }

    private void findMiddle(List<Npc> titans) {
        if (arenaMid != null || titans.size() != 2) {
            return;
        }
        WorldPoint a = PvmCombat.southWest(titans.get(0));
        WorldPoint b = PvmCombat.southWest(titans.get(1));
        if (a == null || b == null) {
            return;
        }
        boolean start = a.y() == b.y() && Math.abs(a.x() - b.x()) == 8 && Game.tick() - fightTick < 10;
        boolean landed = a.x() == b.x() && Math.abs(a.y() - b.y()) == 10 && blastTile() != null;
        if (start || landed) {
            arenaMid = midpoint(titans.get(0), titans.get(1));
            Log.info("[titans] " + I18n.tr("middle of the arena: %s%s", arenaMid, start ? " " + I18n.tr("(start position)") : " " + I18n.tr("(blast)")));
        }
    }

    private boolean inSafeRows(WorldPoint p) {
        return arenaMid == null || p == null || Math.abs(p.y() - arenaMid.y()) <= SAFE_ROWS;
    }

    /** Phase 1, but the transition can come any moment. */
    private boolean landingSoon(List<Npc> titans) {
        return !phase2 && arenaMid != null && titans.size() == 2 && titans.stream().anyMatch(t -> hp(t) <= PREPARE_HP);
    }

    /** Leave the landing rows before the transition. */
    private boolean leaveLandingRows(List<Npc> titans) {
        WorldPoint me = Players.position();
        if (me == null || !landingSoon(titans) || inSafeRows(me)) {
            return false;
        }
        int now = Game.tick();
        if (now - bandTick >= 0 && now - bandTick <= 2) {
            return true; // already clicked
        }
        WorldPoint to = safeTileNear(me, titans, 7);
        if (to == null || !inSafeRows(to)) {
            return false;
        }
        setStatus(I18n.tr("To the middle rows for phase 2"));
        Log.info("[titans] " + I18n.tr("leaving the landing rows: %s -> %s", me, to));
        bandTick = now;
        if (!Fast.walkTile(to)) {
            djurs.api.Walking.walkTo(to);
        }
        return true;
    }

    private void updatePhase(List<Npc> titans, boolean lastTitan) {
        if (!phase2) {
            boolean teleporting = false;
            int lowest = 100;
            for (Npc t : titans) {
                int a = t.animation();
                teleporting |= a == Ids.ANIM_ICE_TELEPORT || a == Ids.ANIM_FIRE_TELEPORT;
                lowest = Math.min(lowest, hp(t));
            }
            // Not by HP: the titans can stay in phase 1 for minutes at 35%. The teleport counts; if we miss it, the first
            // blast turns phase 2 on.
            if (teleporting) {
                phase2 = true;
                phase2Tick = Game.tick();
                centreDone = false;
                phase2Centre = arenaMid != null ? arenaMid : titans.size() == 2 ? midpoint(titans.get(0), titans.get(1)) : null;
                Log.info("[titans] " + I18n.tr("phase 2 starts (%s), middle %s, me at %s", teleporting ? I18n.tr("teleport animation") : I18n.tr("HP %s%%",
                    lowest), phase2Centre, Players.position()));
            }
        }
        phase = lastTitan ? I18n.tr("last titan") : phase2 ? I18n.tr("phase 2") : I18n.tr("phase 1");
    }

    private static WorldPoint midpoint(Npc a, Npc b) {
        WorldPoint pa = PvmCombat.southWest(a);
        WorldPoint pb = PvmCombat.southWest(b);
        if (pa == null || pb == null) {
            return null;
        }
        int off = Ids.TITAN_SIZE / 2;
        return new WorldPoint((pa.x() + pb.x()) / 2 + off, (pa.y() + pb.y()) / 2 + off, pa.plane());
    }

    /** Just in phase 2: to the middle, because the titans land on the 3 rows at both ends. */
    private boolean moveForPhase2() {
        if (!phase2 || centreDone || phase2Centre == null) {
            return false;
        }
        WorldPoint me = Players.position();
        if (me == null || arenaMid != null && inSafeRows(me) && !Players.isMoving()
                || me.distanceTo(phase2Centre) <= 1 || Game.tick() - phase2Tick > 10) {
            centreDone = true;
            Log.info("[titans] " + I18n.tr("phase 2: position %s (middle %s)", me, phase2Centre));
            return false;
        }
        setStatus(I18n.tr("Phase 2: to the middle (avoiding the landing spots)"));
        if (!Fast.walkTile(phase2Centre)) {
            djurs.api.Walking.walkTo(phase2Centre);
        }
        return true;
    }

    private int betweenKills() {
        fightTick = Game.tick();
        if (phase2) {
            phase2 = false;
            phase2Centre = null;
            holdTile = null;
            stayTile = null;
            LAST_HP.clear();
        }
        List<Npc> bodies = Npcs.query().withId(Ids.DEAD_TITANS).list();
        if (alive(Ids.TITANS).isEmpty() && dropJunk()) {
            return Wait.reactionMs();
        }
        if (!bodies.isEmpty() && !lootedThisRound && alive(Ids.TITANS).isEmpty()) {
            phase = I18n.tr("loot");
            lootBody(bodies);
            return Wait.reactionMs();
        }
        if (pickUpLoot()) {
            return Wait.reactionMs();
        }
        if (lootedThisRound) {
            if (maxKills > 0 && kills >= maxKills) {
                setStatus(I18n.tr("Done: %s kills - leaving the arena", kills));
                leaveArena();
                stop();
                return -1;
            }
            String missing = suppliesProblem();
            if (missing != null) {
                Log.info("[titans] " + I18n.tr("out of supplies after %s kills: %s", kills, missing));
                leaveArena();
                if (restockAtBank) {
                    stage = Stage.BANK;
                    return Wait.reactionMs();
                }
                setStatus(I18n.tr("Out of supplies (%s)", missing));
                stop();
                return -1;
            }
        }
        if (moonDue(MOON_RECHECK_MS, false)) {
            setStatus(I18n.tr("Moon gear almost broken - leaving the arena"));
            leaveArena();
            return inArena() ? 1200 : startRepair();
        }
        setCamera();
        phase = I18n.tr("waiting for respawn");
        setStatus(I18n.tr("Waiting for the titans (%s kills)", kills));
        Prayer.deactivateAll();
        longrange(false);
        topUp();
        return Wait.reactionMs();
    }

    // ------------------------------------------------------------------
    // Blast
    // ------------------------------------------------------------------

    /** The tile of the current blast; stays after the NPC is gone, because that disappears before the hits land. */
    private WorldPoint holdTile;
    private int holdTick;
    private int fireTick = -100;
    private boolean timerSeen;
    /** Last safe tile: in phase 2 we stay there between blasts too. */
    private WorldPoint stayTile;
    private static final int HOLD_MAX_TICKS = 22;
    private static final int HOLD_AFTER_FIRE_TICKS = 4;
    private int blastLogTick = -1;
    private long blastClickAt;
    private WorldPoint blastClickTile;

    /**
     * The safe tile while an Elemental Blast is going on, else null. The ground object (56003) has no name and is not in
     * the object list; the invisible NPC 14154 stands on that tile. It disappears as soon as the blast goes off, so the
     * tile is remembered until after the hits.
     */
    private WorldPoint blastTile() {
        int now = Game.tick();
        GameObject o = Objects.query().withId(Ids.BLAST_SAFESPOT).within(25).nearest();
        WorldPoint timer = newestTimer(now);
        WorldPoint seen = o != null ? o.position() : timer;
        if (seen != null && (!timerSeen || newTimer || !seen.equals(holdTile) && !seen.equals(stayTile))) {
            tileConfirmed = true;
            holdTile = seen;
            stayTile = seen;
            holdTick = now;
        }
        timerSeen = seen != null;
        List<Npc> titans = alive(Ids.TITANS);
        if (titans.stream().anyMatch(t -> t.animation() == Ids.ANIM_ICE_BLAST1 || t.animation() == Ids.ANIM_FIRE_BLAST1)) {
            if (now - chargeSeen > 3 || now < chargeSeen) {
                chargeStart = now;
            }
            chargeSeen = now;
        }
        // No new tile seen: wait on the previous one. If another tile shows up after all, it is taken over above.
        if (holdTile == null && chargeSeen == now && stayTile != null && holdTick < chargeStart - 3
                && (stayTile.equals(Players.position()) || now - chargeStart >= CHARGE_GRACE_TICKS)) {
            Log.info("[titans] " + I18n.tr("no new tile seen: waiting for the blast on the previous tile %s", stayTile));
            holdTile = stayTile;
            holdTick = now;
            tileConfirmed = false;
            dumped = false;
        }
        if (holdTile == null) {
            return null;
        }
        if (!tileConfirmed && !dumped && now - holdTick >= 2) {
            dumped = true;
            dumpUnconfirmed();
        }
        for (Npc t : titans) {
            int a = t.animation();
            if (a == Ids.ANIM_ICE_BLAST2 || a == Ids.ANIM_FIRE_BLAST2) {
                fireTick = now;
            }
        }
        boolean fired = fireTick >= holdTick && now - fireTick >= HOLD_AFTER_FIRE_TICKS;
        if (seen == null && fired || now - holdTick >= HOLD_MAX_TICKS) {
            Log.info("[titans] " + I18n.tr("blast over after %s ticks, HP %s%%, me at %s, tile %s",
                    now - holdTick, Health.percent(), Players.position(), holdTile));
            holdTile = null;
        }
        return holdTile;
    }

    /** False: the tile is a guess (the previous one), because no new one was seen. That guess is usually wrong. */
    private boolean tileConfirmed = true;
    private boolean dumped;
    private boolean newTimer;
    private final Map<String, Integer> timerFirstTick = new HashMap<>();

    /**
     * The newest NPC 14154. Never "the nearest": when the one from the previous blast is still there, that is always the
     * tile we stand on, and the new one would go unnoticed.
     */
    private WorldPoint newestTimer(int now) {
        newTimer = false;
        Set<String> present = new HashSet<>();
        WorldPoint best = null;
        int bestTick = Integer.MIN_VALUE;
        for (Npc n : Npcs.query().withId(Ids.BLAST_TIMER).within(30).list()) {
            WorldPoint p = n.position();
            if (p == null) {
                continue;
            }
            String key = n.index() + "@" + p;
            present.add(key);
            if (!timerFirstTick.containsKey(key)) {
                timerFirstTick.put(key, now);
                newTimer = true;
                Log.info("[titans] " + I18n.tr("blast npc %s at %s (real tile %s) tick %s, previous tile %s",
                    n.index(), p, Game.state().npcTrueTiles().get(n.index()),
                    now, stayTile));
            }
            int first = timerFirstTick.get(key);
            if (first > bestTick || first == bestTick && !p.equals(stayTile)) {
                bestTick = first;
                best = p;
            }
        }
        timerFirstTick.keySet().retainAll(present);
        return best;
    }

    /** What can be seen when the safe tile is missing? */
    private void dumpUnconfirmed() {
        StringBuilder sb = new StringBuilder();
        for (Npc n : Npcs.all()) {
            sb.append(' ').append(n.id()).append('#').append(n.index()).append('@').append(n.position());
        }
        StringBuilder gfx = new StringBuilder();
        for (GraphicsObject g : Game.state().graphicsObjects()) {
            gfx.append(' ').append(g.id()).append('@').append(g.position());
        }
        Log.info("[titans] " + I18n.tr("tile uncertain, npcs:%s", sb));
        Log.info("[titans] " + I18n.tr("tile uncertain, graphics:%s", gfx));
    }

    private int chargeStart = -100;
    private int chargeSeen = -100;
    /** NPC 14154 normally appears in the same tick as the charge animation. */
    private static final int CHARGE_GRACE_TICKS = 4; // at 2 the real tile sometimes came just after that
    private static final int CHARGE_MAX_TICKS = 8;

    /** The titans charge a blast but no safe tile was found, not even a previous one. The three hits do up to 30 each. */
    private boolean chargeWithoutTile() {
        if (blastTile() != null || holdTick >= chargeStart - 3 && holdTick <= Game.tick()) {
            return false;
        }
        int since = Game.tick() - chargeStart;
        return since >= CHARGE_GRACE_TICKS && since <= CHARGE_MAX_TICKS;
    }

    private void reportMissingTile() {
        Log.warn("[titans] " + I18n.tr("blast is charging but no safe tile found, HP %s%% at %s, previous tile %s - teleporting",
                    Health.percent(), Players.position(), stayTile));
        for (Npc n : Npcs.all()) {
            Log.info("[titans] " + I18n.tr("npc at missed tile: %s '%s' at %s", n.id(), n.name(), n.position()));
        }
    }

    /** A blast is coming and we are not in position: drop everything and walk. */
    private boolean mustRunForBlast() {
        WorldPoint spot = blastTile();
        return spot != null && (!spot.equals(Players.position()) || runningPast(spot));
    }

    /** We are on the tile but still walking to another one. */
    private static boolean runningPast(WorldPoint spot) {
        WorldPoint flag = Minimap.destination();
        return Players.isMoving() && flag != null && !flag.equals(spot);
    }

    /** Blast coming or a wall on our tile: stop switching and casting, and walk. */
    /** Also stop when we are in position already: melee walks to the titan. */
    private boolean stopMelee() {
        return blastTile() != null || mustMove();
    }

    private boolean mustMove() {
        return mustRunForBlast() || chargeWithoutTile() || blastTile() == null && wallDanger(Players.position());
    }

    private boolean wallDanger(WorldPoint me) {
        if (me == null) {
            return false;
        }
        markWallWarnings();
        return danger.getOrDefault(me, -1) >= Game.tick() || onWall(me);
    }

    private void markWallWarnings() {
        int until = Game.tick() + 5;
        for (GraphicsObject g : Game.state().graphicsObjects()) {
            if (g.id() == Ids.GFX_FIRE_WALL_WARN || g.id() == Ids.GFX_ICE_WALL_WARN) {
                danger.put(g.position(), until);
            }
        }
    }

    private static boolean onWall(WorldPoint p) {
        return alive(Ids.WALLS).stream().anyMatch(w -> p.equals(w.position()));
    }

    private int lastHp = -1;

    /** Logging: where were we when the HP dropped? */
    private void logDamage() {
        int hp = Health.percent();
        WorldPoint me = Players.position();
        if (lastHp > 0 && hp < lastHp && me != null) {
            Log.info("[titans] " + I18n.tr("HP %s%% -> %s%% at %s%s%s%s", lastHp, hp, me, onWall(me) ? " " + I18n.tr("IN WALL") : "",
                    danger.containsKey(me) ? " " + I18n.tr("danger tile") : "",
                    phase2 ? " " + I18n.tr("phase 2") : " " + I18n.tr("phase 1")));
        }
        lastHp = hp;
    }

    /** Phase 2 from the safe tile: no walking, only ranged and waves. */
    private boolean stationary() {
        return phase2 && stayOnTile && !rangedGear.isBlank();
    }

    /** Walks to the tile; only click again when we stand still, because clicks while running sometimes land next to it. */
    private void toBlastTile(WorldPoint spot) {
        if (spot.equals(Players.position()) && !runningPast(spot)) {
            return;
        }
        long since = System.currentTimeMillis() - blastClickAt;
        // A click sometimes lands one tile off. When the flag is wrong, click again right away.
        WorldPoint flag = Minimap.destination();
        boolean missed = spot.equals(blastClickTile) && since >= 250 && flag != null && !flag.equals(spot);
        if (!missed && spot.equals(blastClickTile) && (since < 900 || Players.isMoving() && since < 2_400)) {
            return;
        }
        if (missed) {
            Log.debug("[titans] click off target: flag at " + flag + ", tile " + spot + " - again");
        }
        setStatus(I18n.tr("Phase 2: to the safe tile"));
        if (!clickTileExact(spot) && !Fast.walkTile(spot)) {
            djurs.api.Walking.walkTo(spot);
        }
        blastClickTile = spot;
        blastClickAt = System.currentTimeMillis();
    }

    /** Points within a tile (0-127): the middle first, then the edges for a tile that is half out of view. */
    private static final int[][] TILE_POINTS = {{64, 64}, {64, 100}, {64, 28}, {100, 64}, {28, 64},
            {100, 100}, {28, 100}, {100, 28}, {28, 28}};

    /**
     * Clicks "Walk here" only when the menu names exactly this tile. For a tile at the edge of the screen the normal walk
     * click picks a neighbouring tile.
     */
    private static boolean clickTileExact(WorldPoint spot) {
        long until = System.currentTimeMillis() + 700;
        for (int[] o : TILE_POINTS) {
            if (System.currentTimeMillis() > until) {
                return false;
            }
            java.awt.Point p = Perspective.toScreen(spot, o[0], o[1], 0);
            if (p == null || !Actions.inViewport(p, 4)) {
                continue;
            }
            Mouse.move(p.x, p.y, 20.0);
            if (!Mouse.waitUntilIdle(600)) {
                return false;
            }
            if (!Wait.sleepUntil(() -> walkEntryIs(spot), 60)) {
                continue;
            }
            if (Menu.leftClickIs("Walk here", null)) {
                if (Mouse.clickIfTop("Walk here", null) == Mouse.ClickResult.PRESSED) {
                    return true;
                }
            } else if (Menu.rightClickSelect(p, "Walk here", null, 20.0)) {
                return true;
            }
        }
        return false;
    }

    private static boolean walkEntryIs(WorldPoint spot) {
        return Menu.entries().stream().anyMatch(e -> "Walk here".equals(e.option()) && e.x() == spot.x() && e.y() == spot.y());
    }

    private static int gap(Npc t) {
        return gap(t, Players.position());
    }

    private static int gap(Npc t, WorldPoint me) {
        WorldPoint sw = PvmCombat.southWest(t);
        if (sw == null || me == null) {
            return Integer.MAX_VALUE;
        }
        int dx = Math.max(0, Math.max(sw.x() - me.x(), me.x() - (sw.x() + Ids.TITAN_SIZE - 1)));
        int dy = Math.max(0, Math.max(sw.y() - me.y(), me.y() - (sw.y() + Ids.TITAN_SIZE - 1)));
        return Math.max(dx, dy);
    }

    /** Ranged from where we stand; skip a titan out of range, otherwise we would walk to it. */
    private void shootFromTile(List<Npc> titans) {
        // Last titan: the safe tile is in the furthest row then, out of range of the atlatl.
        if (titans.size() == 1) {
            rangeLastTitan(titans.get(0));
            return;
        }
        wear(rangedGear);
        longrange(false);
        offense(AttackStyle.RANGED);
        if (mustMove() || !names(rangedGear).stream().noneMatch(Inventory::contains)) {
            return;
        }
        Npc target = chooseTarget(titans);
        if (gap(target) > baseRange()) {
            target = titans.stream().filter(t -> gap(t) <= baseRange()).findFirst().orElse(null);
        }
        if (target == null) {
            return;
        }
        setStatus(I18n.tr("Phase 2: from the safe tile, ranged on %s %s%%", Ids.titanName(target.id()), hp(target)));
        Npc cur = PvmCombat.target();
        if (cur == null || cur.index() != target.index() || !Players.isInteracting()) {
            attackTitan(target);
        }
    }

    /**
     * Last titan, never with magic. Ranged between blasts, a step closer if needed; during a blast we stay on the tile
     * (in the furthest row, out of range) with the ranged gear already on.
     */
    private void rangeLastTitan(Npc t) {
        wear(rangedGear);
        // Longrange is a tick slower: only when the titan is out of range from the safe tile otherwise.
        longrange(gap(t, stayTile != null ? stayTile : Players.position()) > baseRange());
        offense(AttackStyle.RANGED);
        if (mustMove()) {
            return;
        }
        if (blastTile() != null && gap(t) > rangeNow()) {
            setStatus(I18n.tr("Last titan: waiting for the blast on the safe tile"));
            return;
        }
        setStatus(I18n.tr("Last titan: ranged on %s %s%%", Ids.titanName(t.id()), hp(t)));
        Npc cur = PvmCombat.target();
        if (cur == null || cur.index() != t.index() || !Players.isInteracting()) {
            attackTitan(t);
        }
    }
    private static final int RAPID = 1; // a tick faster than Accurate and Longrange (3 against 4 ticks)

    /** Range on Rapid according to the wiki: Hunters' sunlight crossbow 8, other crossbows 7, atlatl 6. Longrange is 2 more. */
    private int baseRange() {
        String list = rangedGear.toLowerCase(Locale.ROOT);
        return list.contains("sunlight crossbow") ? 8 : list.contains("crossbow") ? 7 : 6;
    }

    private int rangeNow() {
        return baseRange() + (isLongrange() ? 2 : 0);
    }

    private int styleTick = -100;

    private static boolean isLongrange() {
        return WeaponStyles.currentKind() == WeaponStyles.Kind.LONGRANGE;
    }

    /** Ranged weapon to longrange or (back) to Rapid; does nothing when the style is right or another weapon is worn. */
    private void longrange(boolean on) {
        Item w = Equipment.slot(Equipment.Slot.WEAPON);
        if (w == null || names(rangedGear).stream().noneMatch(w.name()::equalsIgnoreCase)
                || (on ? isLongrange() : Combat.attackStyle() == RAPID)) {
            return;
        }
        int now = Game.tick();
        if (now - styleTick >= 0 && now - styleTick < 5 || inArena() && mustMove()) {
            return; // do not repeat a failed click right away, and a blast or wall comes first
        }
        int index = on ? -1 : RAPID;
        if (on) {
            List<WeaponStyles.Kind> kinds = WeaponStyles.current();
            index = kinds == null ? -1 : kinds.indexOf(WeaponStyles.Kind.LONGRANGE);
        }
        styleTick = now;
        boolean ok = index >= 0 && Combat.setAttackStyle(index);
        Log.info("[titans] " + I18n.tr("ranged style to %s (slot %s): %s", on ? I18n.tr("longrange") : I18n.tr("rapid"),
                    index, ok ? I18n.tr("done") : I18n.tr("FAILED")));
    }

    /** The weapon from the melee list, remembered once it has been worn. */
    private String meleeWeapon;
    private static final int MELEE_MIN_HP = 70;
    /** Measured: 22 to 38 ticks between two blasts; after that we no longer trust it. */
    private static final int MELEE_MAX_TICKS = 45;

    /** There is time for melee between two blasts: a blast is announced more than 2 seconds ahead. */
    private boolean meleeWindow(List<Npc> titans) {
        return meleeInPhase2 && meleeWeapon != null && stayTile != null && titans.size() == 2
                && Health.percent() >= MELEE_MIN_HP && Game.tick() - holdTick <= MELEE_MAX_TICKS;
    }

    /** Weapon and attack first, then the rest of the set while walking and hitting; wear() stops when a blast comes. */
    private void meleeBetweenBlasts(List<Npc> titans) {
        Npc target = chooseTarget(titans);
        if (special(target) || stopMelee()) {
            return;
        }
        wear(meleeWeapon);
        offense(AttackStyle.MELEE);
        Npc now = fresh(target);
        if (now == null || stopMelee()) {
            return;
        }
        setStatus(I18n.tr("Phase 2: melee on %s %s%% until the next blast", Ids.titanName(now.id()), hp(now)));
        Npc cur = PvmCombat.target();
        if (cur == null || cur.index() != now.index() || !Players.isInteracting()) {
            if (now.interact("Attack", Actions.ACTOR_POINTS)) {
                Wait.sleepUntil(() -> {
                    Npc c = PvmCombat.target();
                    return c != null && c.index() == now.index() || stopMelee();
                }, 800);
            }
        }
        if (!stopMelee()) {
            wear(meleeGear);
        }
    }
    private int blast(WorldPoint spot, List<Npc> titans) {
        phase = I18n.tr("blast");
        centreDone = true;
        if (!spot.equals(lastSafespot)) {
            lastSafespot = spot;
            StringBuilder rel = new StringBuilder();
            for (Npc t : titans) {
                rel.append(' ').append(Ids.titanName(t.id())).append('@').append(t.position());
            }
            Log.info("[titans] " + I18n.tr("blast safe tile at %s, me at %s;%s", spot, Players.position(), rel));
        }
        WorldPoint me = Players.position();
        if (blastLogTick != Game.tick()) {
            blastLogTick = Game.tick();
            Log.info("[titans] " + I18n.tr("blast tick %s: me at %s%s, HP %s%%", blastLogTick, me,
                    spot.equals(me) ? " " + I18n.tr("(on the tile)") : " " + I18n.tr("(next to it)"),
                    Health.percent()));
        }
        if (!spot.equals(me) || Players.isMoving()) {
            toBlastTile(spot);
            return 40;
        }
        // Elementals come first during a blast too: the staff reaches them from the tile. Ranged gear after that.
        if (elementalMode == ElementalMode.ALWAYS_KILL) {
            List<Npc> elementals = alive(Ids.ELEMENTALS);
            if (!elementals.isEmpty() && killElemental(elementals)) {
                return Wait.random(60, 110);
            }
        }
        if (!rangedGear.isBlank()) {
            shootFromTile(titans);
        } else {
            setStatus(I18n.tr("Blast: on the safe tile"));
        }
        return 50;
    }

    // ------------------------------------------------------------------
    // Dodging
    // ------------------------------------------------------------------

    private boolean dodge(List<Npc> titans) {
        int now = Game.tick();
        markWallWarnings();
        for (Npc e : alive(Ids.ELEMENTALS)) {
            int a = e.animation();
            if (a == Ids.ANIM_FIRE_ELEM_EXPLODE || a == Ids.ANIM_ICE_ELEM_EXPLODE) {
                WorldPoint c = e.position();
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        danger.put(c.translate(dx, dy), now + 3);
                    }
                }
            }
        }
        danger.values().removeIf(until -> until < now);

        WorldPoint me = Players.position();
        if (me == null) {
            return false;
        }
        boolean underTitan = !stationary() && insideTitan(me, titans);
        if (!underTitan && !danger.containsKey(me) && !onWall(me)) {
            return false;
        }
        if (me.equals(dodgeFrom) && now - dodgeTick >= 0 && now - dodgeTick <= 1) {
            return true; // already clicked: do not keep clicking
        }
        WorldPoint safe = safeTileNear(me, titans, 3);
        if (safe == null) {
            safe = safeTileNear(me, titans, 7); // two walls at once: keep looking
        }
        if (safe == null) {
            if (now - noSafeTick >= 5 || now < noSafeTick) {
                noSafeTick = now;
                Log.warn("[titans] " + I18n.tr("in danger at %s but no safe tile found", me));
            }
            return false;
        }
        setStatus(underTitan ? I18n.tr("Moving out from under a titan") : I18n.tr("Stepping away from a wall/explosion"));
        Log.debug("[titans] dodging " + me + " -> " + safe);
        // The waiting time counts from the click (which takes 1-2 ticks itself); when the fast click fails, use the
        // normal one right away.
        long clickStart = System.currentTimeMillis();
        boolean clicked = Fast.walkTile(safe);
        if (!clicked && me.equals(Players.position())) {
            djurs.api.Walking.walkTo(safe);
        }
        Log.debug("[titans] dodge click " + (clicked ? "done" : "FAILED, tried the normal click") + " after "
                + (System.currentTimeMillis() - clickStart) + " ms, me at " + Players.position());
        dodgeFrom = me;
        dodgeTick = Game.tick();
        if (stationary()) {
            stayTile = safe; // otherwise we walk straight back into the wall
        }
        return true;
    }

    private WorldPoint dodgeFrom;
    private int dodgeTick = -10;
    private int noSafeTick = -10;

    /** Is this tile next to a titan (melee range)? */
    private static boolean besideTitan(WorldPoint p, List<Npc> titans) {
        for (Npc t : titans) {
            WorldPoint sw = PvmCombat.southWest(t);
            if (sw == null) {
                continue;
            }
            int dx = Math.max(0, Math.max(sw.x() - p.x(), p.x() - (sw.x() + Ids.TITAN_SIZE - 1)));
            int dy = Math.max(0, Math.max(sw.y() - p.y(), p.y() - (sw.y() + Ids.TITAN_SIZE - 1)));
            if (dx + dy == 1) {
                return true;
            }
        }
        return false;
    }

    private WorldPoint safeTileNear(WorldPoint me, List<Npc> titans, int radius) {
        Collision.Distances dist = Collision.distances(me, radius + 2);
        Set<WorldPoint> wallTiles = new HashSet<>();
        for (Npc w : alive(Ids.WALLS)) {
            wallTiles.add(w.position());
        }
        WorldPoint best = null;
        int bestSteps = Integer.MAX_VALUE;
        boolean keepMelee = besideTitan(me, titans);
        boolean keepRows = landingSoon(titans);
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                WorldPoint p = me.translate(dx, dy);
                if (danger.containsKey(p) || wallTiles.contains(p) || insideTitan(p, titans)) {
                    continue;
                }
                int steps = dist.get(p);
                if (steps < 0) {
                    continue;
                }
                if (keepMelee && !besideTitan(p, titans)) {
                    steps += 2; // prefer a tile from where we can keep hitting
                }
                if (keepRows && !inSafeRows(p)) {
                    steps += 20;
                }
                if (steps < bestSteps) {
                    bestSteps = steps;
                    best = p;
                }
            }
        }
        return best;
    }

    private static boolean insideTitan(WorldPoint p, List<Npc> titans) {
        for (Npc t : titans) {
            WorldPoint sw = PvmCombat.southWest(t); // position() is the middle tile
            if (sw != null && p.x() >= sw.x() && p.x() < sw.x() + Ids.TITAN_SIZE
                    && p.y() >= sw.y() && p.y() < sw.y() + Ids.TITAN_SIZE) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Elementals and walls
    // ------------------------------------------------------------------

    /** Elementals: a Wave or Surge kills them in one cast (75 Magic); Blast only as a last resort. */
    private static final Spell[] WATER_ELEM = {Spell.WATER_SURGE, Spell.WATER_WAVE, Spell.WATER_BLAST};
    private static final Spell[] FIRE_ELEM = {Spell.FIRE_SURGE, Spell.FIRE_WAVE, Spell.FIRE_BLAST};
    /** Walls: Blast or higher always clears them (whatever the magic bonus, without attack delay); cheapest first. */
    private static final Spell[] WATER_WALL = {Spell.WATER_BLAST, Spell.WATER_WAVE, Spell.WATER_SURGE};
    private static final Spell[] FIRE_WALL = {Spell.FIRE_BLAST, Spell.FIRE_WAVE, Spell.FIRE_SURGE};

    /** Elementals a wave is on its way to: index -> tick until we leave them alone. */
    private final Map<Integer, Integer> waved = new HashMap<>();
    private static final int WAVE_TICKS = 6;
    private static final int BLAST_MAGIC_RANGE = 8;

    private boolean killElemental(List<Npc> all) {
        int now = Game.tick();
        waved.values().removeIf(until -> until < now || until > now + WAVE_TICKS);
        // One wave hits the whole group (3x3): do not click again while it is on its way.
        List<Npc> elementals = all.stream().filter(n -> !waved.containsKey(n.index())).toList();
        WorldPoint me = Players.position();
        // During a blast only what is in range, otherwise we walk off the safe tile.
        int reach = blastTile() != null ? BLAST_MAGIC_RANGE : 12;
        // Fire and water spells hit 3x3: the elemental with the most neighbours first, then the nearest.
        Npc first = middle(elementals, me, reach);
        if (first == null) {
            return false;
        }
        boolean fire = first.id() == Ids.FIRE_ELEMENTAL;
        Spell spell = bestSpell(fire ? WATER_ELEM : FIRE_ELEM);
        if (spell == null) {
            setStatus(I18n.tr("No %s spell available for the elemental", fire ? I18n.tr("water") : I18n.tr("fire")));
            return false;
        }
        wear(magicGear);
        String staff = magicStaff();
        if (staff != null && (TWINFLAME.equalsIgnoreCase(staff) && Inventory.contains(staff) || !hasRunes(spell, false))
                && !Wait.sleepUntil(() -> Equipment.isWearing(staff), 1_200)) {
            return true; // the staff must really be on; again next round
        }
        if (mustMove() || holdTile != null && !tileConfirmed && fireTick < holdTick) {
            return true; // do not cast while the safe tile is unknown either: that blocks looking for 1 to 2 s
        }
        // Choose the middle one only now: they moved while switching gear.
        List<Npc> group = alive(Ids.ELEMENTALS).stream()
                .filter(n -> n.id() == first.id() && !waved.containsKey(n.index())).toList();
        Npc e = middle(group, Players.position(), reach);
        if (e == null) {
            return true;
        }
        Log.info("[titans] " + I18n.tr("elemental: %s of the %s within 3x3 of %s, group %s", neighbours(e,
                    group) + 1, group.size(), e.position(), group.stream().map(n -> n.index() + "@" + n.position()).toList()));
        setStatus(I18n.tr("Elemental: %s at %s", spell.displayName(), fire ? I18n.tr("fire") : I18n.tr("ice")));
        int xp = Skills.xp(Skill.MAGIC);
        boolean auto = canAutocast();
        if (auto ? !staffAttack(e, xp) : !Magic.castOn(spell, e)) {
            return true;
        }
        // Only continue when the spell really went off (Magic xp): switching or clicking earlier cancels it.
        boolean fired = Wait.sleepUntil(() -> Skills.xp(Skill.MAGIC) > xp || mustMove(), 3_000)
                && Skills.xp(Skill.MAGIC) > xp;
        if (fired) {
            int until = Game.tick() + WAVE_TICKS;
            WorldPoint hit = e.position();
            Npc moved = Npcs.byIndex(e.index());
            WorldPoint hitNow = moved == null || moved.id() != e.id() ? hit : moved.position();
            for (Npc n : alive(Ids.ELEMENTALS)) {
                if (n.id() == e.id() && (n.index() == e.index() || n.position().distanceTo(hitNow) <= 1)) {
                    waved.put(n.index(), until);
                }
            }
            waved.put(e.index(), until);
        }
        return true;
    }

    /** "Autocast is on" according to the known varbit; not trusted when autocast works while it is 0. */
    private static final int VARBIT_AUTOCAST_SET = 275;
    private static final int VARBIT_AUTOCAST_SPELL = 276;
    private boolean autocastWorks;
    private boolean varbitTrusted = true;
    private int autocastFails;

    /**
     * With autocast the Twinflame staff picks fire or water by the weakness of the target: one click is enough.
     * In phase 2 only when proven already, because without autocast "Attack" with the staff walks to the target.
     */
    private boolean canAutocast() {
        if (!Equipment.isWearing(TWINFLAME)) {
            return false;
        }
        boolean set = Vars.varbit(VARBIT_AUTOCAST_SET).orElse(0) != 0;
        if (set) {
            return true; // it is on: never through the spellbook
        }
        if (autocastFails >= 2) {
            return false;
        }
        return phase2 ? autocastWorks && (set || !varbitTrusted) : true;
    }

    /**
     * Click an elemental from the safe tile. A misclick becomes "Walk here" and then we walk into the blast, so check
     * after every click whether a walking flag appeared, and go back right away.
     */
    private boolean attackElemental(Npc t, WorldPoint spot) {
        if (spot != null) {
            return attackDuringBlast(t, spot);
        }
        WorldPoint before = Minimap.destination();
        long until = System.currentTimeMillis() + 1_500;
        for (int[] point : Actions.ACTOR_POINTS) {
            if (mustMove() || System.currentTimeMillis() > until || Health.percent() < fleePercent) {
                return false;
            }
            if (t.interact("Attack", new int[][]{point})) {
                return true;
            }
            WorldPoint flag = Minimap.destination();
            if (spot != null && flag != null && !flag.equals(spot) && !flag.equals(before)) {
                Log.info("[titans] " + I18n.tr("misclick on an elemental: flag at %s, back to %s", flag, spot));
                if (!Fast.walkTile(spot)) {
                    djurs.api.Walking.walkTo(spot);
                }
                blastClickTile = spot;
                blastClickAt = System.currentTimeMillis();
                return false;
            }
        }
        return false;
    }

    private static final int[] BODY_HEIGHTS = {60, 100, 30};

    /**
     * During a blast at most one click, and only when "Attack" is on top at that moment. When the elemental walks away under
     * the mouse, the click becomes "Walk here" and retrying would keep us next to the safe tile.
     */
    private boolean attackDuringBlast(Npc t, WorldPoint spot) {
        for (int height : BODY_HEIGHTS) {
            Npc now = Npcs.byIndex(t.index());
            if (now == null || now.id() != t.id() || now.isDead() || now.isMoving() || mustMove()) {
                return false;
            }
            java.awt.Point p = Perspective.toScreen(now.position(), 64, 64, height);
            if (p == null || !Actions.inViewport(p, 4)) {
                continue;
            }
            Mouse.move(p.x, p.y, 20.0);
            if (!Mouse.waitUntilIdle(400) || mustMove()) {
                return false;
            }
            if (!Wait.sleepUntil(() -> topIs(t), 60)) {
                continue;
            }
            if (Mouse.clickIfTopStrict("Attack", t.name()) != Mouse.ClickResult.PRESSED) {
                return false;
            }
            // Became a walk click after all? Go back right away.
            boolean walking = Wait.sleepUntil(() -> {
                WorldPoint flag = Minimap.destination();
                return flag != null && !flag.equals(spot) || !spot.equals(Players.position());
            }, 150);
            if (walking) {
                Log.info("[titans] " + I18n.tr("misclick during the blast: flag at %s, back to %s", Minimap.destination(), spot));
                blastClickTile = null; // otherwise toBlastTile still waits for the previous click
                toBlastTile(spot);
                return false;
            }
            return true;
        }
        return false;
    }

    /** Attacks with the staff and waits for the wave (Magic xp); true when it went off. */
    private boolean staffAttack(Npc t, int xp) {
        WorldPoint spot = blastTile();
        if (!attackElemental(t, spot)) {
            // The elemental can be behind a titan and impossible to click: another target for a while.
            waved.put(t.index(), Game.tick() + 3);
            return false;
        }
        boolean cast = Wait.sleepUntil(() -> Skills.xp(Skill.MAGIC) > xp || mustMove(), 4_500)
                && Skills.xp(Skill.MAGIC) > xp;
        int set = Vars.varbit(VARBIT_AUTOCAST_SET).orElse(-1);
        if (cast) {
            if (!autocastWorks) {
                autocastWorks = true;
                varbitTrusted = set > 0;
                Log.info("[titans] " + I18n.tr("autocast of the Twinflame staff works (varbits %s/%s): one click per group of elementals",
                    set, Vars.varbit(VARBIT_AUTOCAST_SPELL).orElse(-1)));
            }
            autocastFails = 0;
        } else if (set <= 0 && !mustMove() && ++autocastFails >= 2) {
            Log.warn("[titans] " + I18n.tr("no autocast on the Twinflame staff (varbit %s): waves go through the spellbook. Set Fire Wave or Water Wave as autocast.",
                    set));
        }
        return cast;
    }

    /** The middle one: most of its kind within 3x3, then the smallest distance to the whole group, then the nearest. */
    private static Npc middle(List<Npc> all, WorldPoint me, int reach) {
        if (me == null) {
            return null;
        }
        return all.stream()
                .filter(n -> n.position().distanceTo(me) <= reach)
                .min(Comparator.comparingInt((Npc n) -> -neighbours(n, all))
                        .thenComparingInt(n -> all.stream().filter(o -> o.id() == n.id())
                                .mapToInt(o -> o.position().distanceTo(n.position())).sum())
                        .thenComparingInt(n -> n.position().distanceTo(me)))
                .orElse(null);
    }

    /** Is exactly this NPC on top under the mouse? The name alone is not enough: the three elementals have the same name. */
    private static boolean topIs(Npc t) {
        djurs.api.model.MenuEntry top = Menu.leftClick();
        return top != null && "Attack".equals(top.option()) && "npc".equals(top.kind()) && top.arg() == t.index();
    }

    private static int neighbours(Npc n, List<Npc> all) {
        int c = 0;
        for (Npc o : all) {
            if (o.index() != n.index() && o.id() == n.id() && o.position().distanceTo(n.position()) <= 1) {
                c++;
            }
        }
        return c;
    }

    private boolean clearWall(List<Npc> walls, Npc target) {
        WorldPoint me = Players.position();
        // The wall closest to the line between me and the target first
        Npc w = walls.stream()
                .min(Comparator.comparingInt(n -> n.position().distanceTo(me)
                        + n.position().distanceTo(target.position())))
                .orElse(null);
        if (w == null) {
            return false;
        }
        boolean fire = w.id() == Ids.FIRE_WALL;
        String option = fire ? "Douse" : "Melt";
        int tries = wallTries.getOrDefault(w.index(), 0);
        wallTries.put(w.index(), tries + 1);
        phase = I18n.tr("walls (%s)", walls.size());
        if (tries >= 6) {
            return false; // this tile does not work; do not get stuck on it
        }
        Spell spell = bestSpell(fire ? WATER_WALL : FIRE_WALL);
        if (spell != null) {
            setStatus(I18n.tr("Wall: %s", spell.displayName()));
            String staff = magicStaff();
            if (staff != null && !hasRunes(spell, false) && !Equipment.isWearing(staff)) {
                wear(staff); // it provides the missing runes
                if (!Wait.sleepUntil(() -> Equipment.isWearing(staff), 1_200)) {
                    return true;
                }
            }
            Magic.castOn(spell, w);
        } else if (!w.hasKnownOptions() || w.hasOption(option)) {
            // Wiki: clearing takes a Blast or higher; "Douse"/"Melt" works with autocast at most.
            setStatus(I18n.tr("Wall: %s (no spell to cast)", option));
            if (tries == 0) {
                Log.info("[titans] " + I18n.tr("no spell for wall %s, trying '%s'", w.position(), option));
            }
            w.interact(option);
        } else {
            return false;
        }
        if (wallTries.size() > 64) {
            wallTries.clear();
        }
        return true;
    }

    private Spell bestSpell(Spell[] options) {
        for (Spell s : options) {
            // canCast only looks at the level and spellbook, not at runes
            if (Magic.canCast(s) && (hasRunes(s, false) || hasRunes(s, true))) {
                return s;
            }
        }
        return null;
    }

    private static final String TWINFLAME = "Twinflame staff";

    /** The staff from the magic list that provides runes, or null. */
    private String magicStaff() {
        return names(magicGear).stream().filter(n -> !CastRunes.staff(n).isEmpty()).findFirst().orElse(null);
    }

    /** Enough runes for a cast? With {@code staff} the runes from our own staff count, also while it is still in the inventory. */
    private boolean hasRunes(Spell s, boolean staff) {
        String own = staff ? magicStaff() : null;
        if (staff && (own == null || !Equipment.isWearing(own) && !Inventory.contains(own))) {
            return false;
        }
        Set<Runes.Rune> free = CastRunes.staff(own);
        for (Map.Entry<Runes.Rune, Integer> e : Runes.cost(s).entrySet()) {
            if (!free.contains(e.getKey()) && Runes.count(e.getKey()) < e.getValue()) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Attacking titans
    // ------------------------------------------------------------------

    private Npc chooseTarget(List<Npc> titans) {
        if (titans.size() == 1) {
            targetIndex = titans.get(0).index();
            return titans.get(0);
        }
        Npc branda = null;
        Npc current = null;
        for (Npc t : titans) {
            if (t.id() == Ids.BRANDA) {
                branda = t;
            }
            if (t.index() == targetIndex) {
                current = t;
            }
        }
        // Phase 1, "Branda first": only Branda until the transition to phase 2.
        if (!phase2 && targetOrder == TargetOrder.BRANDA_FIRST && branda != null) {
            targetIndex = branda.index();
            return branda;
        }
        Npc highest = titans.stream().max(Comparator.comparingInt(RoyalTitans::hp)).orElse(titans.get(0));
        if (current == null || hp(highest) > hp(current) + balanceMargin) {
            current = highest;
        }
        // Only finish when the other one is low too: after the first kill the stomp goes through prayer.
        Npc other = current == titans.get(0) ? titans.get(1) : titans.get(0);
        if (hp(current) <= finishPercent && hp(other) > hp(current)) {
            current = other;
        }
        targetIndex = current.index();
        return current;
    }

    /** Last known HP% per titan: without a visible HP bar the game gives nothing, and that is not 100%. */
    private static final Map<Integer, Integer> LAST_HP = new java.util.concurrent.ConcurrentHashMap<>();

    private static int hp(Npc n) {
        int p = n.healthPercent();
        if (p < 0) {
            return LAST_HP.getOrDefault(n.index(), 100);
        }
        LAST_HP.put(n.index(), p);
        return p;
    }

    private boolean canMelee(Npc t) {
        WorldPoint sw = PvmCombat.southWest(t); // position() is the middle tile
        if (sw == null) {
            return false;
        }
        // Right before phase 2 do not follow a titan on the landing rows: use ranged then (6x accuracy there).
        if (!rangedGear.isBlank() && landingSoon(alive(Ids.TITANS))
                && !inSafeRows(sw.translate(0, Ids.TITAN_SIZE / 2))) {
            return false;
        }
        if (adjacent(t)) {
            return true;
        }
        // Start of the fight: the titans stand still for a moment and seem reachable, but come with walls right away.
        // Switching to melee and back would cost seconds.
        if (!phase2 && !rangedGear.isBlank() && Game.tick() - fightTick < OPENING_TICKS) {
            return false;
        }
        for (int i = 0; i < Ids.TITAN_SIZE; i++) {
            if (reachable(sw.translate(i, -1)) || reachable(sw.translate(i, Ids.TITAN_SIZE))
                    || reachable(sw.translate(-1, i)) || reachable(sw.translate(Ids.TITAN_SIZE, i))) {
                return true;
            }
        }
        return false;
    }

    /** Are we right next to the titan, so a melee attack needs no walking? */
    private static boolean adjacent(Npc t) {
        WorldPoint sw = PvmCombat.southWest(t);
        WorldPoint me = Players.position();
        if (sw == null || me == null) {
            return false;
        }
        int dx = Math.max(0, Math.max(sw.x() - me.x(), me.x() - (sw.x() + Ids.TITAN_SIZE - 1)));
        int dy = Math.max(0, Math.max(sw.y() - me.y(), me.y() - (sw.y() + Ids.TITAN_SIZE - 1)));
        return dx + dy == 1;
    }

    /** The same titan as it stands now; after a few clicks it can have walked away. */
    private static Npc fresh(Npc t) {
        return alive(Ids.TITANS).stream().filter(n -> n.index() == t.index()).findFirst().orElse(null);
    }

    private static void attackTitan(Npc t) {
        if (Reach.isMarkedNpc(t.index())) {
            // After "I can't reach that!" the API refuses this NPC for a minute; clicking through its tile still works.
            if (t.interact("Attack", Actions.ACTOR_POINTS)) {
                Wait.sleepUntil(() -> {
                    Npc cur = PvmCombat.target();
                    return cur != null && cur.index() == t.index();
                }, 1_500);
            }
            return;
        }
        PvmCombat.attack(t, Ids.TITAN_SIZE, 2_000);
    }

    private static boolean armSpecial() {
        if (Combat.isSpecialEnabled()) {
            return true;
        }
        // The orb at the minimap: one click and no tab switch. Otherwise the button in the combat tab (F-key).
        return (Combat.toggleSpecial(Combat.SpecRoute.ORB) || Combat.toggleSpecial(Combat.SpecRoute.BAR))
                && Wait.sleepUntil(Combat::isSpecialEnabled, 1_200);
    }

    private static boolean reachable(WorldPoint p) {
        return Collision.isWalkable(p) && Collision.isReachable(p);
    }

    /** Special with the special weapon; true while it still has to be done. */
    private boolean special(Npc target) {
        if (specGear.isBlank() || hp(target) <= finishPercent) {
            return false;
        }
        String name = specGear.trim();
        SpecWeapon spec = SpecWeapon.ofName(name);
        if (spec == null || !spec.affordable() || !Equipment.isWearing(name) && !Inventory.contains(name)) {
            return false;
        }
        // Only when we stand next to it already: in phase 1 it walks away and the special cannot be used.
        if (!adjacent(target)) {
            return false;
        }
        offense(AttackStyle.MELEE);
        // two-handed: with a shield on, a free slot is needed
        if (!Equipment.isWearing(name)) {
            Npc now = fresh(target);
            if (now == null || !adjacent(now)
                    || Equipment.slot(Equipment.Slot.SHIELD) != null && Inventory.isFull()) {
                return false;
            }
            wear(name);
            if (!Wait.sleepUntil(() -> Equipment.isWearing(name), 1_200)) {
                return false;
            }
        }
        if (stopMelee()) {
            return true;
        }
        Npc now = fresh(target);
        if (now == null || !adjacent(now)) {
            Log.debug("[titans] special cancelled: the titan walked away");
            return false;
        }
        setStatus(I18n.tr("Special: %s at %s", name, Ids.titanName(now.id())));
        if (!armSpecial()) {
            return false;
        }
        if (stopMelee()) {
            return true;
        }
        now = fresh(target);
        if (now == null || !adjacent(now)) {
            Log.debug("[titans] special cancelled: the titan walked away");
            return false;
        }
        Npc cur = PvmCombat.target();
        if (cur == null || cur.index() != now.index() || !Players.isInteracting()) {
            attackTitan(now);
        }
        return true;
    }

    private void attack(Npc target, boolean meleeOk) {
        // Phase 2: titans stand still in melee range -> melee. Phase 1: melee if reachable, else ranged (6x).
        if (meleeOk && special(target)) {
            return;
        }
        Npc now = fresh(target); // the special attempt can have taken a few seconds
        if (now == null) {
            return;
        }
        boolean melee = rangedGear.isBlank() || canMelee(now);
        AttackStyle style = melee ? AttackStyle.MELEE : AttackStyle.RANGED;
        wear(melee ? meleeGear : rangedGear);
        if (!melee) {
            longrange(false);
        }
        offense(style);
        if (mustMove()) {
            return;
        }
        now = fresh(target);
        if (now == null || melee && !rangedGear.isBlank() && !canMelee(now)) {
            return; // walked away while switching: ranged next round
        }
        setStatus(Ids.titanName(now.id()) + " " + hp(now) + "% (" + style.name().toLowerCase(Locale.ROOT) + ", " + phase + ")");
        Npc cur = PvmCombat.target();
        if (cur != null && cur.index() == now.index() && Players.isInteracting()) {
            return;
        }
        attackTitan(now);
    }
    // ------------------------------------------------------------------
    // Loot
    // ------------------------------------------------------------------

    /** Wait this long for the body of the chosen titan; they stay for 30 ticks. */
    private static final int BODY_WAIT = 10;
    private int bodyWaitTick = -1000;

    private void lootBody(List<Npc> bodies) {
        int wantId;
        switch (lootTitan) {
            case BRANDA -> wantId = Ids.BRANDA_DEAD;
            case ELDRIC -> wantId = Ids.ELDRIC_DEAD;
            default -> wantId = lootedBrandaLast ? Ids.ELDRIC_DEAD : Ids.BRANDA_DEAD;
        }
        // The one that dies last cannot be looted for a moment, so wait for the chosen one.
        if (bodies.stream().noneMatch(b -> b.id() == wantId)) {
            int waited = Game.tick() - bodyWaitTick;
            if (waited < 0 || waited > 50) {
                bodyWaitTick = Game.tick();
                waited = 0;
                Log.info("[titans] " + I18n.tr("waiting for the body of %s", Ids.titanName(wantId)));
            }
            if (waited < BODY_WAIT) {
                setStatus(I18n.tr("Waiting for the body of %s", Ids.titanName(wantId)));
                return;
            }
        }
        Npc body = bodies.stream().filter(b -> b.id() == wantId).findFirst().orElse(bodies.get(0));
        String option = lootChoice.option;
        setStatus(I18n.tr("Looting: %s from %s", option, Ids.titanName(body.id())));
        Log.info("[titans] " + I18n.tr("%s from %s, options: %s", option, Ids.titanName(body.id()), body.options()));
        Map<Integer, Long> before = carried();
        if (body.interact(option)) {
            // not on any change: an arrow from the Ava's can arrive while we still walk to the body
            Wait.sleepUntil(() -> !gained(before).isEmpty(), 6_000);
            lootedThisRound = true;
            lootedBrandaLast = body.id() == Ids.BRANDA_DEAD;
            kills++;
            track(body.id() == Ids.BRANDA_DEAD ? "Branda" : "Eldric", gained(before));
            fleesInARow = 0;
            markProgress();
            Log.info("[titans] " + I18n.tr("kill %s looted", kills));
        }
    }

    /** These end up in the inventory and take up room for loot. */
    private static final String JUNK = "Mithril arrow";
    private static final String VIAL = "Vial";
    private static final int LOOT_SLOTS = 4;
    private int junkTries;

    /** Between kills, only when there is little room for loot. After 3 failed attempts just continue looting. */
    private boolean dropJunk() {
        Item junk = Inventory.get(JUNK, VIAL);
        if (junk == null) {
            junkTries = 0;
            return false;
        }
        if (Inventory.emptySlots() >= LOOT_SLOTS || junkTries >= 3) {
            return false;
        }
        junkTries++;
        setStatus(I18n.tr("Making room for loot: %s", junk.name()));
        int free = Inventory.emptySlots();
        boolean ok = Inventory.drop(junk) && Wait.sleepUntil(() -> Inventory.emptySlots() > free, 2_000);
        if (ok) {
            junkTries = 0;
        }
        Log.info("[titans] " + junk.quantity() + "x " + junk.name() + (ok ? " dropped to make room for loot" : " cannot be dropped"));
        return true;
    }

    private boolean pickUpLoot() {
        if (Inventory.isFull()) {
            return false;
        }
        GroundItem item = GroundItems.query().within(12)
                .where(g -> g.isMine() && !JUNK.equalsIgnoreCase(g.name()) && !VIAL.equalsIgnoreCase(g.name()))
                .nearest();
        if (item == null) {
            return false;
        }
        setStatus(I18n.tr("Picking up: %s", item.name()));
        Map<Integer, Long> before = carried();
        Inventory.Contents contents = Inventory.contents();
        if (item.take() && Inventory.awaitChange(contents, 4_000)) {
            track(null, gained(before));
        }
        return true;
    }

    private final LootTracker loot = new LootTracker();

    private static Map<Integer, Long> carried() {
        Map<Integer, Long> out = new HashMap<>();
        for (Item i : Inventory.items()) {
            if (i != null && i.id() > 0) {
                out.merge(i.id(), (long) i.quantity(), Long::sum);
            }
        }
        return out;
    }

    /** What was added since {@code before}, without our own ammunition, arrows from the Ava's and vials. */
    private List<LootTracker.Drop> gained(Map<Integer, Long> before) {
        List<LootTracker.Drop> out = new ArrayList<>();
        LootTracker.gained(before, carried()).forEach((id, n) -> {
            djurs.api.model.ItemDefinition d = djurs.api.Items.definition(id).orElse(null);
            String name = d == null || d.name() == null ? "item " + id : d.name();
            if (name.equalsIgnoreCase(JUNK) || name.equalsIgnoreCase(VIAL) || name.equalsIgnoreCase(ammoName.trim())) {
                return;
            }
            // notes have no price of their own
            int priced = d != null && d.noted() ? d.unnotedId() : id;
            out.add(new LootTracker.Drop(name, n, id == MoonGear.COINS ? n : n * Math.max(0, Prices.price(priced))));
        });
        return out;
    }

    /** {@code titan} null = picked up from the ground, belongs to the previous kill. */
    private void track(String titan, List<LootTracker.Drop> drops) {
        if (titan == null && drops.isEmpty()) {
            return;
        }
        loot.add(drops, titan != null);
        Log.info("[titans] " + I18n.tr("loot: %s (%s gp), this session %s gp", drops.isEmpty() ? I18n.tr("none") : LootTracker.text(drops),
                Overlay.thousands(LootTracker.value(drops)), Overlay.thousands(loot.total())));
    }

    // ------------------------------------------------------------------
    // Survival
    // ------------------------------------------------------------------

    private static final String KARAMBWAN = "Cooked karambwan";
    private static final int KARAMBWAN_ID = 3144;
    /** Normal food gives 3 ticks of eating delay; no normal food again during that time. */
    private static final int EAT_DELAY_TICKS = 3;
    private int lastEatTick = -100;

    private static boolean isKarambwanName(String name) {
        return name != null && name.toLowerCase(Locale.ROOT).contains("karambwan");
    }

    private static boolean isKarambwan(Item i) {
        return i.id() == KARAMBWAN_ID || isKarambwanName(i.name());
    }

    /**
     * Eat below {@code threshold}%. Normal food first; karambwans are kept for combos: below the combo limit normal food +
     * karambwan in the same tick (a karambwan has its own delay). With only karambwans left, those.
     */
    private boolean eatFood(int threshold, boolean allowCombo) {
        int hp = Health.percent();
        if (hp >= threshold) {
            return false;
        }
        int now = Game.tick();
        if (now - lastEatTick < EAT_DELAY_TICKS) {
            return false;
        }
        List<Item> food = Health.food();
        if (food.isEmpty()) {
            return false;
        }
        List<Item> main = food.stream().filter(i -> !isKarambwan(i)).toList();
        Item karam = food.stream().filter(RoyalTitans::isKarambwan).findFirst().orElse(null);
        Item first = main.isEmpty() ? karam
                : main.stream().max(Comparator.comparingInt(Food::healOf)).orElse(main.get(0));
        if (first == null) {
            return false;
        }
        boolean combo = allowCombo && comboEat && karam != null && !main.isEmpty() && hp < comboPercent;
        if (!Inventory.interact(first, "Eat")) {
            return false;
        }
        lastEatTick = now;
        if (combo) {
            Item k = Inventory.get(KARAMBWAN_ID);
            if (k == null) {
                k = Inventory.get(KARAMBWAN);
            }
            if (k != null && Inventory.interact(k, "Eat")) {
                Log.debug("[titans] combo: " + first.name() + " + karambwan at " + hp + "%");
            }
        }
        return true;
    }

    private void sustain(boolean lastTitan) {
        // Phase 2: a blast (up to 30 per hit) plus exploding elementals can come shortly after each other.
        int eatAt = lastTitan ? eatPercentLast : eatPercent;
        eatFood(phase2 ? Math.max(eatAt, 72) : eatAt, true); // a missed blast costs up to half of the HP
        if (mustMove()) {
            return; // first away from the wall or to the blast tile, only then drink
        }
        if (Prayer.points() < prayerPoints) {
            Potions.drink(Potions.Potion.PRAYER, Potions.Potion.SUPER_RESTORE);
        }
        drinkBoosts();
    }

    /** Ranged boost (almost) gone while there is still a ranging potion. */
    private boolean rangedBoostMissing() {
        return !rangedGear.isBlank() && Potions.boostBelow(Skill.RANGED, 4)
                && Potions.doses(Potions.Potion.DIVINE_RANGING) + Potions.doses(Potions.Potion.RANGING) > 0;
    }

    /** Super combat and ranging; only drinks when the boost is (almost) gone. */
    private void drinkBoosts() {
        if (!drinkBoosts || inArena() && mustMove()) {
            return;
        }
        Potions.keepBoosted(Skill.STRENGTH, 4, Potions.Potion.SUPER_COMBAT, Potions.Potion.SUPER_STRENGTH,
                Potions.Potion.COMBAT, Potions.Potion.STRENGTH);
        if (inArena() && mustMove()) {
            return;
        }
        Potions.keepBoosted(Skill.ATTACK, 4, Potions.Potion.SUPER_COMBAT, Potions.Potion.SUPER_ATTACK,
                Potions.Potion.COMBAT, Potions.Potion.ATTACK);
        if (rangedGear.isBlank() || inArena() && mustMove()) {
            return;
        }
        Potions.keepBoosted(Skill.RANGED, 4, Potions.Potion.DIVINE_RANGING, Potions.Potion.RANGING);
    }

    /** Between kills: eat up to ~80% so the next kill starts full. */
    private void topUp() {
        eatFood(80, false);
    }

    private boolean shouldFlee() {
        boolean noFood = !Health.hasFood();
        if (noFood && Health.percent() < fleePercent) {
            Log.warn("[titans] " + I18n.tr("no food left and HP %s%% - fleeing", Health.percent()));
            return true;
        }
        if (prayerDoses() == 0 && Prayer.points() < 5 && !alive(Ids.TITANS).isEmpty()) {
            Log.warn("[titans] " + I18n.tr("out of prayer - fleeing"));
            return true;
        }
        return false;
    }

    private int fleesInARow;
    private static final int MAX_FLEES = 3;

    /** Out of the arena and then to Ferox to restore and bank. Stops after 3 times without a kill. */
    private int flee() {
        setStatus(I18n.tr("Fleeing!")); // prayers stay on until we are really gone
        // Under attack the menu of the ring often does not appear: the tablet first, that takes one click.
        for (String tab : RETURN_TELEPORTS) {
            for (int i = 0; i < 2 && inArena() && Inventory.contains(tab); i++) {
                if (Inventory.interact(tab, RETURN_TELEPORT.equals(tab) ? "Outside" : "Break")) {
                    sleepUntil(() -> !inArena(), 4_000);
                }
            }
        }
        if (!inArena()) {
            Log.info("[titans] " + I18n.tr("fled with a teleport tablet to %s", Players.position()));
        } else if (isRing(escapeItem)) {
            rubToFerox();
        } else if (!escapeItem.isBlank()) {
            for (String opt : new String[]{"Break", "Teleport", "Outside", "Rub", "Read"}) {
                Item it = Inventory.get(escapeItem.trim());
                if (it != null && Inventory.interact(it, opt)) {
                    sleepUntil(() -> !inArena(), 6_000);
                    break;
                }
            }
        }
        if (inArena()) {
            leaveArena();
        }
        if (inArena()) {
            return 100; // not gone yet: keep trying, stopping here would be deadly
        }
        Prayer.deactivateAll();
        phase2 = false;
        phase2Centre = null;
        holdTile = null;
        stayTile = null;
        LAST_HP.clear();
        if (!restockAtBank || ++fleesInARow >= MAX_FLEES) {
            Log.warn("[titans] " + I18n.tr("fled (%sx without a kill in between) - script stops", fleesInARow));
            stop();
            return -1;
        }
        Log.info("[titans] " + I18n.tr("fled: to Ferox to restore and bank (%s/%s)", fleesInARow, MAX_FLEES));
        feroxReady = true;
        stage = Stage.BANK;
        return Wait.reactionMs();
    }

    private void leaveArena() {
        GameObject exit = Objects.query().withId(Ids.EXIT_TUNNEL).nearest();
        if (exit != null) {
            exit.interact("Quick-escape");
            sleepUntil(() -> !inArena(), 10_000);
        } else {
            Log.warn("[titans] " + I18n.tr("exit tunnel not found"));
        }
    }

    /** Use for a whole kill: about 20 doses of prayer and 1 to 7 pieces of food. */
    private static final int KILL_DOSES = 20;
    /** What we really had after the bank; we cannot ask for more, or we would walk back and forth. */
    private int packedFood = Integer.MAX_VALUE;
    private int packedDoses = Integer.MAX_VALUE;

    /** Enough for a whole kill? Food: the configured minimum. Prayer: at least a whole kill. */
    private String suppliesProblem() {
        int needFood = Math.min(packedFood, minFood);
        int needDoses = Math.min(packedDoses, Math.max(KILL_DOSES, minPrayerDoses));
        return shortage(Math.max(1, needFood), Math.max(1, needDoses));
    }

    private String shortage(int needFood, int needDoses) {
        int food = Health.food().size();
        if (food < needFood) {
            return I18n.tr("food %s/%s", food, needFood);
        }
        int doses = prayerDoses();
        if (doses < needDoses) {
            return I18n.tr("prayer doses %s/%s", doses, needDoses);
        }
        return null;
    }

    private static int prayerDoses() {
        return Potions.doses(Potions.Potion.PRAYER) + Potions.doses(Potions.Potion.SUPER_RESTORE);
    }

    // ------------------------------------------------------------------
    // Prayer
    // ------------------------------------------------------------------

    private void setProtect(boolean on) {
        if (on && !Prayer.isActive(Prayer.PROTECT_FROM_MELEE) && Prayer.points() > 0) {
            Fast.prayer(Prayer.PROTECT_FROM_MELEE, true);
        }
    }

    private static final int VARBIT_DEADEYE_UNLOCKED = 16097;
    private int deadeyeFails;
    private boolean deadeyeLogged;

    private static boolean deadeyeUnlocked() {
        return Vars.varbit(VARBIT_DEADEYE_UNLOCKED).orElse(0) == 1 && Skills.realLevel(Skill.PRAYER) >= 62 && !Prayer.isAvailable(Prayer.RIGOUR);
    }

    private void offense(AttackStyle style) {
        if (!offensivePrayer || Prayer.points() <= 0) {
            return;
        }
        // After reading the scroll Deadeye takes the place of Eagle Eye; Prayer.bestOffensive does not know it.
        if (style == AttackStyle.RANGED && deadeyeUnlocked() && deadeyeFails < 3) {
            if (Prayer.isActive(Prayer.DEADEYE) || inArena() && mustMove()) {
                return;
            }
            switchPause(false);
            // Fast.prayer gives up on a prayer for good when its button loads late once; toggle just tries again.
            if (!Fast.prayer(Prayer.DEADEYE, true) && !(inArena() && mustMove())
                    && !Prayer.toggle(Prayer.DEADEYE, true)) {
                deadeyeFails++;
                Log.info("[titans] " + I18n.tr("turning on Deadeye fails (%s/3)", deadeyeFails));
            } else if (!deadeyeLogged) {
                deadeyeLogged = true;
                Log.info("[titans] " + I18n.tr("using Deadeye with ranged instead of Eagle Eye"));
            }
            return;
        }
        for (Prayer p : Prayer.bestOffensive(style)) {
            if (inArena() && mustMove()) {
                return;
            }
            if (!Prayer.isActive(p)) {
                switchPause(false);
                Fast.prayer(p, true);
            }
        }
    }

    // ------------------------------------------------------------------
    // Gear
    // ------------------------------------------------------------------

    private final Map<String, List<String>> gearCache = new HashMap<>();

    private List<String> names(String csv) {
        return gearCache.computeIfAbsent(csv, s -> Arrays.stream(s.split(","))
                .map(String::trim).filter(n -> !n.isEmpty()).toList());
    }

    /** This much ammunition worn is enough for a trip; the rest stays in the bank. */
    private static final int ENOUGH_AMMO = 500;

    private int wornAmmo() {
        Item worn = Equipment.get(ammoName);
        return worn == null ? 0 : worn.quantity();
    }

    /** Equip loose ammunition, also when some is worn already (it is added). */
    private void wearAmmo() {
        Item loose = ammoName.isBlank() ? null : Inventory.get(ammoName);
        if (loose == null) {
            return;
        }
        Inventory.interact(loose, "Wield"); // ammunition always has "Wield"
        if (!Wait.sleepUntil(() -> !Inventory.contains(ammoName), 2_000)) {
            Log.warn("[titans] " + I18n.tr("%s is still loose in the inventory, %s worn", ammoName, wornAmmo()));
        }
    }

    /** Varying pause for a click on gear or prayer; a longer one now and then, and no pause when a blast comes. */
    private void switchPause(boolean first) {
        if (switchPause <= 0 || mustMove()) {
            return;
        }
        // average of two draws: usually around the middle, sometimes clearly shorter or longer
        int ms = (Wait.random(switchPause * 3 / 10, switchPause * 17 / 10) + Wait.random(switchPause * 3 / 10, switchPause * 17 / 10)) / 2;
        if (first) {
            ms += switchPause / 2; // a short look before the first click
        }
        if (Wait.random(0, 99) < 8) {
            ms += Wait.random(switchPause, switchPause * 2 + 1);
        }
        Wait.sleep(ms);
    }

    /** Previous switch: which list, what was clicked and when. */
    private String swapCsv = "";
    private final List<String> swapNames = new ArrayList<>();
    private long swapAt;

    /** Puts on the items from the list that are still in the inventory. */
    private void wear(String csv) {
        if (csv == null || csv.isBlank()) {
            return;
        }
        // Let clicks from another list land first: the staff can still seem to be on while the crossbow was clicked
        // already, and the elementals then get an arrow instead of a wave.
        if (!swapNames.isEmpty() && !csv.equals(swapCsv) && System.currentTimeMillis() - swapAt < 1_300) {
            Wait.sleepUntil(() -> swapNames.stream().noneMatch(n -> Inventory.contains(n)) || mustMove(), 900);
        }
        swapNames.clear();
        List<Integer> ids = new ArrayList<>();
        List<String> clicked = new ArrayList<>();
        for (String n : names(csv)) {
            if (Equipment.isWearing(n)) {
                continue;
            }
            Item it = Inventory.get(n);
            if (it != null) {
                ids.add(it.id());
                clicked.add(it.name());
            }
        }
        // The two-handed melee weapon also puts the shield back: without a free slot the game refuses that.
        if (!ids.isEmpty() && csv.equals(meleeGear) && inArena() && Inventory.isFull()
                && Equipment.slot(Equipment.Slot.SHIELD) != null && !mustMove()) {
            Item junk = Inventory.get(JUNK, VIAL);
            if (junk != null) {
                Inventory.drop(junk);
            }
        }
        if (!ids.isEmpty()) {
            // Not always exactly the same order: sometimes two neighbours swapped (the weapon stays first).
            if (ids.size() > 2 && Wait.random(0, 99) < 35) {
                int i = Wait.random(1, ids.size() - 2);
                java.util.Collections.swap(ids, i, i + 1);
            }
            swapCsv = csv;
            boolean first = true;
            for (int id : ids) {
                if (inArena() && mustMove()) {
                    return; // the rest follows on the safe tile
                }
                switchPause(first);
                first = false;
                Fast.equip(id);
                swapAt = System.currentTimeMillis();
                if (swapNames.isEmpty()) {
                    swapNames.addAll(clicked);
                }
            }
        }
    }

    private void warnSetup() {
        int magic = Skills.realLevel(Skill.MAGIC);
        Spell water = CastRunes.spell(magic, true);
        Spell fire = CastRunes.spell(magic, false);
        Log.info("[titans] " + I18n.tr("spells: %s and %s, staff: %s, runes to bring: %s", water, fire, magicStaff(), waveRunes(1).keySet()));
        if (magic < 75) {
            Log.warn("[titans] " + I18n.tr("Magic %s: below 75 Fire Wave does not kill an ice elemental in one cast%s",
                    magic, magic < 59 ? I18n.tr(", and below 59 Fire Blast (walls) does not work") : ""));
        }
        if (Skills.realLevel(Skill.PRAYER) < 43) {
            Log.warn("[titans] " + I18n.tr("Prayer below 43: no Protect from Melee - the stomp does up to 26 damage!"));
        }
        if (meleeGear.isBlank() && rangedGear.isBlank()) {
            Log.warn("[titans] " + I18n.tr("no gear lists filled in: the script switches nothing"));
        }
        if (stage == Stage.FIGHT && (bestSpell(WATER_ELEM) == null || bestSpell(FIRE_ELEM) == null)) {
            Log.warn("[titans] " + I18n.tr("no Water/Fire Blast-Wave-Surge to cast: elementals and walls will not work. Bring runes or a staff."));
        }
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /** Instances are far outside the normal map (the arena was always at x 10,500 to 14,000). */
    private static boolean inInstance() {
        WorldPoint p = Players.position();
        return p != null && p.x() >= 6_400;
    }

    private boolean inArena() {
        return Npcs.query().withId(Ids.ARENA_NPCS).within(30).exists()
                || Objects.query().withId(Ids.EXIT_TUNNEL).within(30).exists();
    }

    private static List<Npc> alive(int[] ids) {
        return Npcs.query().withId(ids).where(n -> !n.isDead()).list();
    }

    /** Logging: animations, graphics, new objects and NPCs in the arena. */
    private void observe() {
        for (Npc n : Npcs.query().within(30).list()) {
            if (seenNpcs.add(n.id())) {
                Log.debug("[titans] " + I18n.tr("npc %s '%s' at %s options %s", n.id(), n.name(), n.position(), n.options()));
            }
            if (Ids.isTitan(n.id()) || n.id() == Ids.FIRE_ELEMENTAL || n.id() == Ids.ICE_ELEMENTAL) {
                int a = n.animation();
                Integer prev = lastAnim.put(n.index(), a);
                if (prev == null || prev != a) {
                    Log.debug("[titans] " + I18n.tr("%s anim %s (%s) hp %s%% at %s, me at %s", Ids.titanName(n.id()),
                    a, Ids.animName(a), n.healthPercent(), n.position(), Players.position()));
                }
            }
        }
        for (GraphicsObject g : Game.state().graphicsObjects()) {
            if (seenGraphics.add(g.id())) {
                Log.debug("[titans] " + I18n.tr("graphics %s at %s", g.id(), g.position()));
            }
        }
        for (GameObject o : Objects.query().within(25).list()) {
            if (seenObjects.add(o.id())) {
                Log.debug("[titans] object " + o.id() + " '" + o.name() + "' at " + o.position() + " " + o.options());
            }
        }
        if (lastAnim.size() > 64) {
            lastAnim.clear();
        }
        for (Iterator<Integer> it = wallTries.keySet().iterator(); it.hasNext(); ) {
            int idx = it.next();
            Npc n = Npcs.byIndex(idx);
            if (n == null || (n.id() != Ids.FIRE_WALL && n.id() != Ids.ICE_WALL)) {
                it.remove();
            }
        }
    }
}
