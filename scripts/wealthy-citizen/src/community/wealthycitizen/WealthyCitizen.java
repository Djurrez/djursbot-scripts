package community.wealthycitizen;

import djurs.api.Bank;
import djurs.api.BankLocation;
import djurs.api.Chat;
import djurs.api.ClickGuard;
import djurs.api.Energy;
import djurs.api.Equipment;
import djurs.api.Food;
import djurs.api.Game;
import djurs.api.Health;
import djurs.api.Inventory;
import djurs.api.Items;
import djurs.api.Log;
import djurs.api.Magic;
import djurs.api.Npcs;
import djurs.api.Players;
import djurs.api.Reach;
import djurs.api.Runes;
import djurs.api.Settings;
import djurs.api.Skills;
import djurs.api.Spell;
import djurs.api.Tab;
import djurs.api.Tabs;
import djurs.api.model.Item;
import djurs.api.model.Npc;
import djurs.api.model.Skill;
import djurs.api.query.Query;
import djurs.coords.WorldPoint;
import djurs.script.Option;
import djurs.script.Overlay;
import djurs.script.Script;
import djurs.script.ScriptManifest;
import djurs.script.Wait;
import djurs.walker.TransportType;
import djurs.walker.Walker;
import djurs.walker.WalkerConfig;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Wealthy citizen pickpocketing in the Bazaar of Civitas illa Fortis (Varlamore).
 *
 * Built around the Varlamore mechanics:
 *  - Wealthy citizen coin pouches have item ID 28822 and are not recognised by
 *    Bank.COIN_POUCH. This script opens them by name ("coin pouch") or by ID 28822.
 *  - A pickpocket action takes 2 ticks (1.2 s); the default cooldown is 1250 ms.
 *  - A failed pickpocket stuns for 4 seconds (instead of the usual 4.8 s).
 *  - AFK distraction mode (default on): waits for the purple chat message
 *    "You notice an urchin distract a wealthy citizen nearby.", clicks the
 *    distracted citizen next to the urchin (Leo/Julia/Aurelia) once and lets
 *    the game auto-pickpocket for about 24 s (100% success, no stun).
 *  - Active mode (AFK off): keeps clicking, with a 1250 ms cooldown.
 *
 * It also eats automatically, wears Dodgy necklaces, banks and restocks food
 * and necklaces, opens coin pouches and can optionally drop loot.
 */
@ScriptManifest(
        name = "Wealthy Citizen",
        version = "1.0.1",
        author = "ziplexx",
        description = "Thieving 50+: pickpockets Wealthy citizens in the Fortis Bazaar. Uses urchin distractions for AFK auto-pickpocketing or steals actively, and can high alch while waiting.",
        onDeath = ScriptManifest.DeathPolicy.STOP
)
public class WealthyCitizen extends Script {

    // A pickpocket action takes 2 ticks (1.2 s); a little margin avoids clicking too early.
    private static final long DEFAULT_ACTION_COOLDOWN_MS = 1250L;

    // A Wealthy citizen stuns for 4 seconds (shorter than the usual 4.8 s).
    private static final long DEFAULT_STUN_MS = 4000L;

    // Without an xp or inventory change within this time the click did not go through.
    private static final long PICKPOCKET_TIMEOUT_MS = 3000L;

    // An urchin distraction lasts at most about 24 seconds.
    private static final long DISTRACTION_WINDOW_MS = 24000L;

    // As long as auto-pickpocket keeps giving xp or loot (every ~1.2 s), we do not click again.
    private static final long DISTRACTION_STALE_MS = 2600L;

    // The distracted citizen does these emote(s) during the distraction
    // (observed on the server: 857 and 865) and says "What's all the
    // commotion about?" while walking to the urchin.
    private static final int DISTRACTED_ANIMATION = 857;
    private static final int DISTRACTED_ANIMATION_2 = 865;

    // While there is no clear distracted citizen yet (emote 857/865,
    // "commotion" overhead or standing next to the urchin), we wait and
    // already walk towards the urchin. Only after that do we fall back to
    // the nearest citizen.
    private static final long DISTRACTION_MARKER_WAIT_MS = 6000L;

    // Give up after this many clicks in a row that gave no xp, loot or chat feedback.
    private static final int MAX_NO_RESPONSE_ATTEMPTS = 12;

    private static final int XP_PER_STEAL = 96;
    private static final int COINS = 995;

    // High Level Alchemy while waiting for the urchin.
    private static final int HIGH_ALCH_LEVEL = 55;
    private static final int HIGH_ALCH_XP = 65;
    private static final long ALCH_COOLDOWN_MS = 3000L;
    private static final int NATURE_RUNE = 561;
    private static final int FIRE_RUNE = 554;
    private static final int WEALTHY_COIN_POUCH_ID = 28822;
    private static final String COIN_POUCH_NAME = "coin pouch";
    private static final String DODGY_NECKLACE = "Dodgy necklace";
    private static final int DODGY_NECKLACE_ID = 21143;

    // Only these known pickpocket loot items may ever be dropped; gear, runes, teleports and supplies never are.
    private static final String[] DROPPABLE_LOOT_NAMES = {
            "House keys",
            "Clue scroll (easy)",
            "Scroll box (easy)"
    };

    // Urchins that distract a Wealthy citizen: Leo (Bazaar), Julia (east), Aurelia (south).
    private static final int[] URCHIN_IDS = {13306, 13307, 13308};
    private static final WorldPoint[] URCHIN_SPOTS = {
            new WorldPoint(1680, 3107, 0),
            new WorldPoint(1713, 3104, 0),
            new WorldPoint(1681, 3087, 0)
    };

    // Best spot: in the middle of the Bazaar next to Leo (1680,3107).
    private static final WorldPoint DEFAULT_SPOT = new WorldPoint(1680, 3107, 0);

    @Option(label = "NPC names", section = "General",
            description = "Comma-separated NPC names to pickpocket (default Wealthy citizen, lowercase c).")
    String npcNamesOption = "Wealthy citizen";

    @Option(label = "Target level", section = "General", description = "Stop at this Thieving level.", min = 1, max = 99)
    int targetLevel = 99;

    @Option(label = "Max steals", section = "General",
            description = "Safety limit: stop after this many successful steals.", min = 1, max = 1000000)
    int maxSteals = 500000;

    @Option(label = "Search radius", section = "General",
            description = "How many tiles around the player (or the urchin) to look for the NPC.", min = 2, max = 20)
    int searchRadius = 8;

    @Option(label = "AFK distraction mode", section = "Distraction",
            description = "On = uses the urchin distraction: clicks the distracted citizen once (100% success, ~24 s auto-pickpocket). Off = always steals actively without distraction detection.")
    boolean afkMode = true;

    @Option(label = "Keep pickpocketing between distractions", section = "Distraction",
            description = "Only in AFK mode: on = keep stealing actively while waiting for the next urchin distraction (hybrid, maximum xp). Off = wait quietly between distractions (one click per ~90 s, no damage or stuns).")
    boolean activeWhileWaiting = true;

    @Option(label = "Go active after X s without distraction", section = "Distraction",
            description = "Only in AFK mode with 'Keep pickpocketing between distractions' off: start stealing actively after this many seconds without an urchin distraction. 0 = never (keep waiting). 120-150 works well.")
    int activeFallbackSeconds = 0;

    @Option(label = "High alch while waiting", section = "High alchemy",
            description = "Only in AFK mode: while the alch item and runes are in the inventory, casts High Level Alchemy between urchin distractions instead of stealing actively. Alching stops as soon as an urchin appears and resumes afterwards. When the supplies run out, normal pickpocketing continues.")
    boolean alchWhileWaiting = true;

    @Option(label = "Alch item", section = "High alchemy",
            description = "Exact item name to alch while waiting, e.g. Yew longbow. Keep the item and nature and fire runes (or a fire staff) in the inventory; the script keeps them when banking.")
    String alchItem = "Yew longbow";

    @Option(label = "Alch noted too", section = "High alchemy",
            description = "Only enable this if your server allows alching noted items. On normal OSRS it does not.")
    boolean alchNoted = false;

    @Option(label = "Eat below HP %", section = "Food & banking",
            description = "Eat food when HP drops below this percentage. 0 = never eat.", min = 0, max = 99)
    int eatBelowHp = 55;

    @Option(label = "Auto-bank when out of food", section = "Food & banking",
            description = "On = when the food runs out, walk to the nearest bank, deposit loot, restock food and return to the pickpocket tile.")
    boolean autoBank = true;

    @Option(label = "Food from bank", section = "Food & banking",
            description = "Name of the food to withdraw from the bank, e.g. Shark or Jug of wine. Multiple names separated by commas. Empty = the food you started with, otherwise the best food in the bank.")
    String bankFood = "Shark";

    @Option(label = "Food to restock to", section = "Food & banking",
            description = "After a bank trip, fill up to this many food items (default 8 Sharks). 0 = fill every free inventory slot.", min = 0, max = 28)
    int foodPerTrip = 8;

    @Option(label = "Dodgy necklace target", section = "Food & banking",
            description = "Always keep this many Dodgy necklaces on you (one is worn). When they run out, the script banks to restock. 0 = no automatic restocking.", min = 0, max = 28)
    int necklaceTarget = 15;

    @Option(label = "Pickpocket tile", section = "General",
            description = "Tile to walk to before stealing, as 'x,y' or 'x,y,plane'. Empty or 'off' = never walk. Default is the Bazaar next to Leo: 1680,3107.")
    String pickpocketSpot = DEFAULT_SPOT.x() + "," + DEFAULT_SPOT.y();

    @Option(label = "Stun wait (ms)", section = "General",
            description = "Wait after a failed pickpocket in ms, counted from the click. A Wealthy citizen stuns for 4000 ms (4 s).", min = 1000, max = 6000)
    int stunWaitMs = (int) DEFAULT_STUN_MS;

    @Option(label = "Action cooldown (ms)", section = "General",
            description = "Minimum time between pickpocket clicks in ms. A pickpocket is allowed again after 2 ticks (1200 ms); default 1250.", min = 1000, max = 2500)
    int actionCooldownMs = (int) DEFAULT_ACTION_COOLDOWN_MS;

    @Option(label = "Open coin pouches at", section = "Loot",
            description = "Opens coin pouches (ID 28822 or name 'coin pouch') automatically when you carry this many. 28 = the default limit; with the Ardougne diary it can be 56, 84 or 140. 0 = never open automatically.", min = 0, max = 140)
    int pouchOpenAt = 28;

    @Option(label = "Stop without food", section = "Food & banking",
            description = "Only when auto-banking is off: stop when HP drops below the eat threshold and there is no food left.")
    boolean stopWithoutFood = true;

    @Option(label = "Wear Dodgy necklace", section = "Food & banking",
            description = "Automatically equips a Dodgy necklace from the inventory.")
    boolean useDodgyNecklace = true;

    @Option(label = "Drop loot", section = "Loot",
            description = "On = drop loot when the inventory fills up. Off = keep house keys and clue scrolls and take them to the bank.")
    boolean dropLoot = false;

    @Option(label = "Drop at free slots <=", section = "Loot",
            description = "Drop loot as soon as there are this many free slots or fewer. 0 = only when the inventory is completely full.", min = 0, max = 20)
    int dropAtFreeSlots = 0;

    @Option(label = "Keep items", section = "Loot",
            description = "Comma-separated item names that are never dropped, e.g. Clue scroll (easy),House keys.")
    String keepItems = "Clue scroll (easy),Scroll box (easy),House keys";

    private enum Phase {
        CHECK,
        WAIT_STEAL,
        DROP,
        WALK_TO_SPOT,
        SEEK_NPC,
        BANK,
        DONE
    }

    private Phase phase = Phase.CHECK;
    private boolean initialized;
    private long startedAt;
    private int startXp = -1;
    private int lastXp = -1;
    private int manualSuccesses;
    private int failures;
    private int consecutiveFailures;
    private int noResponseAttempts;
    private int dropFailures;
    private int eatFailures;
    private int bankFailures;
    private int spotFailures;
    private int bankTrips;
    private int pouchOpenFailures;
    private int necklaceId = DODGY_NECKLACE_ID;
    private boolean necklaceUnavailable;
    private int beforeXp;
    private int startMagicXp = -1;
    private int lastMagicXp = -1;
    private int alchCasts;
    private int alchFails;
    private long nextAlchAt;
    private long lastAlchWarnAt;
    private boolean alchDisabled;
    private long clickAt;
    private long nextClickAt;
    private long stunnedUntil;
    private long deadline;
    private long missingSince;
    private long missingWarnedAt;
    private long dodgeAttemptAt;
    private long nextPouchOpenAt;
    private long nextSeekAt;
    private long lastBankAt;
    private boolean needSpotWalk = true;
    private String stopReason = "";
    private String foodName = "";
    private WorldPoint spot;

    // Chat / urchin-distractie
    private long chatSince;
    private long lastChatTime = -1L;
    private String lastChatText = "";
    private long lastDistractionSeenAt;
    private long distractionUntil;
    private long distractionClickedAt;
    private long lastClickAttemptAt;
    private long lastActivityAt;
    private long distractionStartedAt;
    private long lastDistractDiagAt;
    private WorldPoint distractionCenter;
    private int distractionCount;
    private int lastDistractTargetIndex = -1;
    private int distractTargetIndex = -1;
    private int clickedNpcIndex = -1;
    private boolean clickedDuringDistraction;
    private Inventory.Contents lastObservedContents;

    private final List<String> npcNames = new ArrayList<>();
    private final List<String> keepNames = new ArrayList<>();
    private final List<String> preferredFoodNames = new ArrayList<>();
    private final Map<Integer, Long> npcIgnoreUntil = new HashMap<>();
    private final Map<Integer, Long> distractionIgnoreUntil = new HashMap<>();
    private Inventory.Contents beforeContents;

    @Override
    public void onStart() {
        this.startedAt = System.currentTimeMillis();
        this.chatSince = this.startedAt;
        this.lastDistractionSeenAt = this.startedAt;
        this.startXp = Skills.xpOrUnknown(Skill.THIEVING);
        this.lastXp = this.startXp;
        this.startMagicXp = Skills.xpOrUnknown(Skill.MAGIC);
        this.lastMagicXp = this.startMagicXp;
        parseLists();
        parseSpot();
        Item startFood = bestFood();
        if (startFood != null) {
            this.foodName = startFood.name();
        }
        Log.info("Wealthy Citizen 1.0.1 start: level=%d, xp=%d, position=%s, npcs=%s, radius=%d, AFK=%s, activeBetween=%s, alch=%s ('%s'), fallback=%ds, eatBelow=%d%%, bank=%s, tile=%s, food=%s, necklaces=%d/%d, cooldown=%dms, stun=%dms",
                level(), this.startXp, Players.position(), this.npcNames, this.searchRadius,
                this.afkMode, this.activeWhileWaiting, this.alchWhileWaiting, this.alchItem,
                this.activeFallbackSeconds, this.eatBelowHp, this.autoBank, this.spot,
                this.foodName.isEmpty() ? "-" : this.foodName,
                carriedNecklaces(), this.necklaceTarget,
                this.actionCooldownMs, this.stunWaitMs);
        if (this.eatBelowHp > 0 && countFood() == 0 && !this.autoBank) {
            Log.warn("No food found in the inventory; the script cannot eat after a failed pickpocket.");
        }
    }

    @Override
    public void onOptionsChanged() {
        parseLists();
        parseSpot();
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
        pollChat();
        if (this.phase == Phase.DONE) {
            return -1;
        }

        setStatus(String.format(Locale.ROOT,
                "%s | %d steals | %d xp | %d hp | %d food | %d necklaces | %d pouches | %d free slots",
                this.phase, stealCount(), xpGained(), Health.percent(), countFood(), carriedNecklaces(),
                coinPouchCount(), Inventory.emptySlots()));

        switch (this.phase) {
            case CHECK:
                return doCheck();
            case WAIT_STEAL:
                return doWaitSteal();
            case DROP:
                return doDrop();
            case WALK_TO_SPOT:
                return doWalkToSpot();
            case SEEK_NPC:
                return doSeekNpc();
            case BANK:
                return doBank();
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

        if (this.npcNames.isEmpty()) {
            return finish("No NPC name configured.");
        }

        if (this.dropLoot && !Settings.isShiftDropEnabled()) {
            Log.info("Enable shift-drop: %s", Settings.enableShiftDrop() ? "ok" : "failed");
        }

        if (Energy.percent() > 5 && !Energy.isRunEnabled()) {
            Log.info("Enable run: %s (energy %d%%)", Energy.setRun(true), Energy.percent());
        }

        List<Npc> found = nearbyNpcs();
        if (found.isEmpty()) {
            warnf("No '%s' with the Pickpocket option within %d tiles. Go to the Bazaar in Civitas illa Fortis.",
                    this.npcNames, this.searchRadius);
        } else {
            for (Npc npc : found) {
                Log.info("NPC found: %s id=%d at %s distance=%d options=%s",
                        npc.name(), npc.id(), npc.position(), npc.distance(), npc.options());
            }
        }

        this.initialized = true;
        Log.info("Wealthy Citizen running: level=%d, startXp=%d, npcs=%s, tile=%s, mode=%s, bank=%s",
                level(), this.startXp, this.npcNames, this.spot,
                this.afkMode ? "AFK distraction" : "active", this.autoBank);
        return 300;
    }

    private void updateXp() {
        int xp = Skills.xpOrUnknown(Skill.THIEVING);
        if (xp >= 0) {
            if (this.lastXp >= 0 && xp > this.lastXp) {
                this.lastActivityAt = System.currentTimeMillis();
            }
            this.lastXp = xp;
        }
        int magic = Skills.xpOrUnknown(Skill.MAGIC);
        if (magic >= 0) {
            if (this.startMagicXp < 0) {
                this.startMagicXp = magic;
            }
            if (this.lastMagicXp >= 0 && magic > this.lastMagicXp) {
                int gained = magic - this.lastMagicXp;
                this.alchCasts += Math.max(1, gained / HIGH_ALCH_XP);
            }
            this.lastMagicXp = magic;
        }
    }

    /**
     * Tracks whether the inventory changed since the previous loop. During an
     * urchin distraction the game hands out coin pouches or keys without clicks,
     * so such a change means the auto-pickpocket is running.
     */
    private void observeInventoryActivity() {
        Inventory.Contents current = Inventory.contents();
        if (this.lastObservedContents != null && !current.sameAs(this.lastObservedContents)) {
            this.lastActivityAt = System.currentTimeMillis();
        }
        this.lastObservedContents = current;
    }

    /**
     * Reads new chat messages and detects the urchin distraction.
     */
    private void pollChat() {
        long now = System.currentTimeMillis();
        List<Chat.Entry> entries;
        try {
            entries = Chat.since(this.chatSince);
        } catch (RuntimeException exception) {
            Log.debug("Reading chat failed: " + exception);
            this.chatSince = now;
            return;
        }
        long newest = 0L;
        for (Chat.Entry entry : entries) {
            if (entry == null) {
                continue;
            }
            if (entry.time() > newest) {
                newest = entry.time();
            }
            String text = norm(entry.text());
            if (text.isEmpty()) {
                continue;
            }
            if (entry.time() == this.lastChatTime && text.equals(this.lastChatText)) {
                continue;
            }
            this.lastChatTime = entry.time();
            this.lastChatText = text;

            boolean distraction = (text.contains("urchin") && (text.contains("distract") || text.contains("wealthy")))
                    || (text.contains("distract") && text.contains("wealthy citizen"));
            if (distraction) {
                onDistractionDetected(entry.time());
            } else if (text.contains("sweaty") && text.contains("citizen")) {
                Log.info("Urchin distraction missed (sweaty message); waiting for the next cycle.");
            }
        }
        this.chatSince = entries.isEmpty() ? now : Math.max(now, newest + 1L);
    }

    private void onDistractionDetected(long eventAt) {
        long now = System.currentTimeMillis();
        long until = eventAt + DISTRACTION_WINDOW_MS;
        this.lastDistractionSeenAt = Math.max(this.lastDistractionSeenAt, eventAt);
        this.distractionCount++;
        if (until <= now) {
            Log.info("Urchin distraction #%d missed (message is %d s old).",
                    this.distractionCount, Math.max(0L, (now - eventAt) / 1000L));
            return;
        }
        this.distractionUntil = Math.max(this.distractionUntil, until);
        this.distractionCenter = findDistractionCenter();
        this.distractionClickedAt = 0L;
        this.lastClickAttemptAt = 0L;
        this.lastActivityAt = 0L;
        this.lastObservedContents = Inventory.contents();
        this.distractionStartedAt = eventAt;
        this.lastDistractDiagAt = now;
        this.lastDistractTargetIndex = -1;
        this.distractTargetIndex = -1;
        this.distractionIgnoreUntil.clear();
        this.noResponseAttempts = 0;
        Log.info("Urchin distraction #%d detected; window %d ms, centre %s, player %s (mode %s).",
                this.distractionCount, Math.max(0L, until - now), this.distractionCenter,
                Players.position(), this.afkMode ? "AFK" : "active");
        logDistractionCandidates();
    }

    /**
     * Diagnostic log: which Wealthy citizens are near the urchin and how far
     * from the centre. Only visible in debug mode.
     */
    private void logDistractionCandidates() {
        if (this.distractionCenter == null) {
            return;
        }
        try {
            WorldPoint here = Players.position();
            WorldPoint origin = here == null ? this.distractionCenter : here;
            List<Npc> candidates = Npcs.query()
                    .within(origin, 15)
                    .withName(this.npcNames.toArray(new String[0]))
                    .list();
            for (Npc npc : candidates) {
                if (npc == null || npc.position() == null) {
                    continue;
                }
                Log.debug(String.format(Locale.ROOT,
                        "Distraction candidate: %s id=%d at %s distance urchin=%d player=%d overhead='%s' anim=%d moving=%s facing=%s options=%s",
                        npc.name(), npc.id(), npc.position(),
                        this.distractionCenter.distanceTo(npc.position()), npc.distance(),
                        npc.overheadText() == null ? "" : npc.overheadText(),
                        npc.animation(), npc.isMoving(), npc.facingTile(), npc.options()));
            }
        } catch (RuntimeException exception) {
            Log.debug("Logging distraction candidates failed: " + exception);
        }
    }

    /**
     * Finds the urchin NPC (Leo/Julia/Aurelia) nearby and returns its tile;
     * falls back to the fixed urchin spots when the NPC is not in view.
     */
    private WorldPoint findDistractionCenter() {
        WorldPoint here = Players.position();
        WorldPoint best = null;
        int bestDistance = Integer.MAX_VALUE;
        try {
            List<Npc> all = Npcs.all();
            if (all != null) {
                for (Npc npc : all) {
                    if (npc == null || npc.position() == null || !isUrchinId(npc.id())) {
                        continue;
                    }
                    if (here != null && npc.position().plane() != here.plane()) {
                        continue;
                    }
                    int distance = here == null ? 0 : here.distanceTo(npc.position());
                    if (distance < bestDistance) {
                        bestDistance = distance;
                        best = npc.position();
                    }
                }
            }
        } catch (RuntimeException exception) {
            Log.debug("Finding the urchin failed: " + exception);
        }
        if (best != null) {
            return best;
        }
        int plane = here == null ? 0 : here.plane();
        for (WorldPoint candidate : URCHIN_SPOTS) {
            WorldPoint point = new WorldPoint(candidate.x(), candidate.y(), plane);
            int distance = here == null ? 0 : here.distanceTo(point);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = point;
            }
        }
        return best;
    }

    private static boolean isUrchinId(int id) {
        for (int urchinId : URCHIN_IDS) {
            if (id == urchinId) {
                return true;
            }
        }
        return false;
    }

    private boolean nearDistraction(long now) {
        if (now >= this.distractionUntil || this.distractionCenter == null) {
            return false;
        }
        WorldPoint here = Players.position();
        if (here == null) {
            return false;
        }
        return here.plane() == this.distractionCenter.plane()
                && here.distanceTo(this.distractionCenter) <= 14;
    }

    private boolean activeFallback(long now) {
        return this.afkMode && this.activeFallbackSeconds > 0
                && now - this.lastDistractionSeenAt > this.activeFallbackSeconds * 1000L;
    }

    private int doCheck() {
        if (level() >= this.targetLevel) {
            return finish("Target level " + this.targetLevel + " reached.");
        }
        if (stealCount() >= this.maxSteals) {
            return finish("Limit of " + this.maxSteals + " steals reached.");
        }

        long now = System.currentTimeMillis();

        // Eating comes before the stun: a failed pickpocket deals damage and
        // eating is allowed during the stun.
        if (eatIfNeeded()) {
            return 650;
        }
        if (this.phase == Phase.DONE) {
            return -1;
        }

        // AFK distraction window: only active when we are near the urchin.
        // For example while banking, ignore the message.
        boolean afkWindow = this.afkMode && now < this.distractionUntil && nearDistraction(now);
        if (this.afkMode && now < this.distractionUntil && !afkWindow) {
            this.distractionUntil = 0L;
        }
        if (afkWindow) {
            if (openCoinPouchesIfNeeded(now)) {
                return 500;
            }
            if (now < this.stunnedUntil) {
                setStatus("Waiting out stun (" + ((this.stunnedUntil - now) / 1000.0) + " s)");
                return (int) Math.min(300L, this.stunnedUntil - now);
            }
            return doDistraction(now);
        }

        if (now < this.stunnedUntil) {
            setStatus("Waiting out stun (" + ((this.stunnedUntil - now) / 1000.0) + " s)");
            return (int) Math.min(500L, this.stunnedUntil - now);
        }

        // Go to the bank as soon as the food or the Dodgy necklaces run out.
        boolean foodOut = this.eatBelowHp > 0 && this.autoBank && countFood() == 0;
        boolean necklacesOut = this.useDodgyNecklace && this.necklaceTarget > 0
                && !this.necklaceUnavailable
                && !Equipment.isWearing(DODGY_NECKLACE) && !Inventory.contains(DODGY_NECKLACE);
        if (foodOut || necklacesOut) {
            this.phase = Phase.BANK;
            return 100;
        }

        if (this.needSpotWalk && this.spot != null) {
            WorldPoint here = Players.position();
            if (here == null || here.distanceTo(this.spot) > 1) {
                this.phase = Phase.WALK_TO_SPOT;
                return 100;
            }
            this.needSpotWalk = false;
        }

        if (manageNecklace(now)) {
            return 650;
        }

        if (openCoinPouchesIfNeeded(now)) {
            return 500;
        }

        // Pure AFK mode (not active between distractions) or high alch mode:
        // wait and only do maintenance (eating, pouches, dropping loot,
        // banking, alching). With 'High alch while waiting' on and alch
        // supplies available, it alchs instead of stealing actively.
        boolean alchIdle = this.afkMode && this.alchWhileWaiting && !activeFallback(now) && canAlchNow();
        if (this.afkMode && !activeFallback(now) && (!this.activeWhileWaiting || alchIdle)) {
            if (this.dropLoot && !Inventory.isEmpty()
                    && Inventory.emptySlots() <= this.dropAtFreeSlots && hasDroppable()) {
                this.phase = Phase.DROP;
                return 150;
            }
            if (Inventory.isFull() && !hasDroppable()) {
                if ((this.autoBank || (this.useDodgyNecklace && this.necklaceTarget > 0))
                        && System.currentTimeMillis() - this.lastBankAt > 15000L) {
                    Log.info("Inventory is full; going to the bank to deposit and restock.");
                    this.phase = Phase.BANK;
                    return 100;
                }
                return finish("Inventory is full and there is nothing to drop. Free up space or enable 'Drop loot'.");
            }
            if (this.alchWhileWaiting) {
                int alchDelay = doAlchWhileWaiting(now);
                if (alchDelay > 0) {
                    return alchDelay;
                }
            }
            long sinceDistraction = (now - this.lastDistractionSeenAt) / 1000L;
            setStatus(String.format(Locale.ROOT,
                    "Waiting for urchin distraction (%ds since the last) | %d steals | %d xp",
                    sinceDistraction, stealCount(), xpGained()));
            return 300;
        }

        if (this.dropLoot && !Inventory.isEmpty()
                && Inventory.emptySlots() <= this.dropAtFreeSlots && hasDroppable()) {
            this.phase = Phase.DROP;
            return 150;
        }

        if (Inventory.isFull() && !hasDroppable()) {
            if ((this.autoBank || (this.useDodgyNecklace && this.necklaceTarget > 0))
                    && System.currentTimeMillis() - this.lastBankAt > 15000L) {
                Log.info("Inventory is full; going to the bank to deposit and restock.");
                this.phase = Phase.BANK;
                return 100;
            }
            return finish("Inventory is full and there is nothing to drop. Free up space or enable 'Drop loot'.");
        }

        if (now < this.nextClickAt) {
            return (int) Math.min(500L, this.nextClickAt - now);
        }

        Npc npc = findNpc();
        if (npc == null) {
            if (this.missingSince == 0L) {
                this.missingSince = now;
            }
            WorldPoint here = Players.position();
            if (this.spot != null && here != null
                    && here.distanceTo(this.spot) > 2 && now - this.missingSince > 1000L) {
                this.needSpotWalk = true;
                this.missingSince = 0L;
                this.phase = Phase.WALK_TO_SPOT;
                return 100;
            }
            Npc far = findNpc(12);
            if (far != null && far.position() != null && here != null
                    && now >= this.nextSeekAt && here.distanceTo(far.position()) > this.searchRadius) {
                this.nextSeekAt = now + 3000L;
                this.missingSince = 0L;
                this.phase = Phase.SEEK_NPC;
                return 100;
            }
            if (now - this.missingWarnedAt > 30000L) {
                this.missingWarnedAt = now;
                if (this.spot == null) {
                    warnf("NPC not found right now; waiting for a new spawn.");
                } else {
                    warnf("NPC not found right now at/near pickpocket tile %s; waiting for a new spawn.", this.spot);
                }
            }
            return 500;
        }
        this.missingSince = 0L;

        if (npc.distance() > 1) {
            if (now >= this.nextSeekAt) {
                this.missingSince = 0L;
                this.phase = Phase.SEEK_NPC;
                return 100;
            }
            return 200;
        }

        long blocked = ClickGuard.blockedMs("pickpocket|" + norm(npc.name()));
        if (blocked > 0L) {
            Log.info("Pickpocket waiting %.1f s for the click budget.", blocked / 1000.0);
            return (int) Math.min(blocked + 250L, 10000L);
        }

        this.beforeXp = xp();
        this.beforeContents = Inventory.contents();

        boolean clicked = npc.interact("Pickpocket");
        long clickedAt = System.currentTimeMillis();
        this.clickAt = clickedAt;
        this.clickedNpcIndex = npc.index();
        this.clickedDuringDistraction = false;
        if (!clicked) {
            this.failures++;
            this.npcIgnoreUntil.put(npc.index(), clickedAt + 15_000L);
            Log.debug(String.format(Locale.ROOT,
                    "Pickpocket click failed on %s (unreachable, distance=%d).",
                    npc.position(), npc.distance()));
            this.nextClickAt = clickedAt + 500L;
            if (++this.noResponseAttempts >= MAX_NO_RESPONSE_ATTEMPTS) {
                return finish("Could not pickpocket " + MAX_NO_RESPONSE_ATTEMPTS
                        + " times in a row. Check that you are standing next to the NPC.");
            }
            return 400;
        }

        this.deadline = clickedAt + PICKPOCKET_TIMEOUT_MS;
        this.phase = Phase.WAIT_STEAL;
        return 120;
    }

    /**
     * AFK distraction: click the distracted citizen next to the urchin once and
     * let the game auto-pickpocket. Only click again if the xp flow stalls (for
     * example after opening coin pouches).
     */
    private int doDistraction(long now) {
        if (now >= this.distractionUntil) {
            setStatus("Distraction over; waiting for the next one.");
            return 120;
        }
        observeInventoryActivity();
        // Diagnostics: log the candidates a few more times during the first
        // seconds of the distraction (overhead, emote and facing change).
        if (now - this.distractionStartedAt <= 6000L && now - this.lastDistractDiagAt >= 1200L) {
            this.lastDistractDiagAt = now;
            logDistractionCandidates();
        }

        long sinceActivity = this.lastActivityAt <= 0L ? Long.MAX_VALUE : now - this.lastActivityAt;
        boolean autoRunning = this.distractionClickedAt > 0L
                && this.lastActivityAt >= this.distractionClickedAt
                && sinceActivity < DISTRACTION_STALE_MS;
        if (autoRunning) {
            setStatus(String.format(Locale.ROOT,
                    "Auto-pickpocketing during distraction (%d ms left, %d steals)",
                    this.distractionUntil - now, stealCount()));
            return 250;
        }
        // Just clicked and no xp or loot yet: wait a moment before clicking again.
        if (this.distractionClickedAt > 0L && this.lastActivityAt < this.distractionClickedAt
                && now - this.lastClickAttemptAt < 1500L) {
            return 120;
        }

        WorldPoint here = Players.position();
        if (here == null) {
            return 200;
        }
        WorldPoint center = this.distractionCenter;
        if (center == null) {
            center = findDistractionCenter();
            this.distractionCenter = center;
        }
        List<Npc> candidates = distractionCandidates(here, now);
        long waited = Math.max(0L, now - this.distractionStartedAt);

        // Find the distracted citizen: first the clear signs (emote 857/865
        // or "What's all the commotion about?"), otherwise a citizen standing
        // still next to the urchin. Once recognised (distractTargetIndex) we
        // stick with that citizen, even if the emote briefly disappears while
        // it walks to the urchin.
        Npc citizen = findDistractedCitizen(candidates, center, here);
        if (citizen == null && waited >= DISTRACTION_MARKER_WAIT_MS) {
            citizen = pickDistractionFallback(candidates, center, here);
        }
        if (citizen == null) {
            // Nothing recognised yet: walk next to the urchin and wait there
            // until the distracted citizen arrives.
            if (center != null && here.distanceTo(center) > 1 && now >= this.nextSeekAt) {
                this.nextSeekAt = now + 2600L;
                Log.info("No distracted citizen visible yet; walking to the urchin (%s -> %s).",
                        here, center);
                Walker.WalkResult result = Walker.walkTo(center, 1, walkerConfig(), 3200);
                if (result == Walker.WalkResult.ARRIVED) {
                    this.nextSeekAt = 0L;
                }
                Log.info("Walking to the urchin: %s (now at %s).", result, Players.position());
            }
            setStatus(String.format(Locale.ROOT,
                    "Waiting for the distracted citizen at the urchin (%d/%d ms) | %d steals",
                    waited, DISTRACTION_MARKER_WAIT_MS, stealCount()));
            return 100;
        }
        if (citizen.index() != this.lastDistractTargetIndex) {
            this.lastDistractTargetIndex = citizen.index();
            int centerDistance = center == null ? -1 : center.distanceTo(citizen.position());
            Log.info("Distracted citizen recognised: id=%d at %s (anim=%d, distance to urchin=%d, player=%d).",
                    citizen.id(), citizen.position(), citizen.animation(), centerDistance, citizen.distance());
        }

        if (citizen.distance() > 1) {
            if (now >= this.nextSeekAt) {
                // If the distracted citizen is still walking to the urchin,
                // stand next to the urchin and wait there. If you are already
                // next to the urchin, stay: it comes to you (do not follow it,
                // or you walk past each other). If it stands still farther
                // from the urchin, walk straight to it.
                boolean walkingToUrchin = center != null && citizen.isMoving()
                        && center.distanceTo(citizen.position()) > 1;
                if (walkingToUrchin && here.distanceTo(center) <= 1) {
                    setStatus(String.format(Locale.ROOT,
                            "Waiting for the distracted citizen to reach the urchin (%d ms left) | %d steals",
                            Math.max(0L, this.distractionUntil - now), stealCount()));
                    return 100;
                }
                this.nextSeekAt = now + 2000L;
                WorldPoint walkTarget = walkingToUrchin ? center : citizen.position();
                Log.info("Walking to the distracted citizen: target %s (%s, citizen distance %d, centre %s).",
                        walkTarget, walkingToUrchin ? "intercept at urchin" : "at citizen",
                        citizen.distance(), center);
                Walker.WalkResult result = Walker.walkTo(walkTarget, 1, walkerConfig(), 3200);
                if (result == Walker.WalkResult.ARRIVED) {
                    this.nextSeekAt = 0L;
                }
                Log.info("Walk to distraction citizen: %s (now at %s).", result, Players.position());
            }
            return 100;
        }
        this.nextSeekAt = 0L;

        long blocked = ClickGuard.blockedMs("pickpocket|" + norm(citizen.name()));
        if (blocked > 0L) {
            Log.info("Distraction click waiting %.1f s for the click budget.", blocked / 1000.0);
            return (int) Math.min(blocked + 250L, 5000L);
        }

        this.beforeXp = xp();
        this.beforeContents = Inventory.contents();
        boolean clicked = citizen.interact("Pickpocket");
        long clickedAt = System.currentTimeMillis();
        this.clickAt = clickedAt;
        this.lastClickAttemptAt = clickedAt;
        this.distractionClickedAt = clickedAt;
        this.clickedNpcIndex = citizen.index();
        this.clickedDuringDistraction = true;
        if (!clicked) {
            this.failures++;
            this.distractionIgnoreUntil.put(citizen.index(), clickedAt + 2500L);
            Log.debug(String.format(Locale.ROOT,
                    "Distraction click failed on %s (distance=%d).", citizen.position(), citizen.distance()));
            return 200;
        }
        this.deadline = clickedAt + PICKPOCKET_TIMEOUT_MS;
        this.phase = Phase.WAIT_STEAL;
        int fromUrchin = this.distractionCenter == null ? -1
                : this.distractionCenter.distanceTo(citizen.position());
        Log.info("Clicked the distracted citizen during the distraction at %s (id=%d, anim=%d, distance to urchin %d); auto-pickpocketing is running.",
                citizen.position(), citizen.id(), citizen.animation(), fromUrchin);
        return 120;
    }

    private List<Npc> distractionCandidates(WorldPoint here, long now) {
        List<Npc> result = new ArrayList<>();
        try {
            List<Npc> raw = Npcs.query()
                    .within(here, 15)
                    .withName(this.npcNames.toArray(new String[0]))
                    .list();
            for (Npc npc : raw) {
                if (npc == null || npc.position() == null) {
                    continue;
                }
                if (npc.position().plane() != here.plane() || npc.isDead()) {
                    continue;
                }
                Long ignoreUntil = this.distractionIgnoreUntil.get(npc.index());
                if (ignoreUntil != null && ignoreUntil > now) {
                    continue;
                }
                if (npc.hasKnownOptions() && !npc.hasOption("Pickpocket")) {
                    continue;
                }
                result.add(npc);
            }
        } catch (RuntimeException exception) {
            Log.debug("Searching for the distraction citizen failed: " + exception);
        }
        return result;
    }

    private static boolean isDistractedAnimation(int animation) {
        return animation == DISTRACTED_ANIMATION || animation == DISTRACTED_ANIMATION_2;
    }

    /**
     * Recognises the distracted citizen by clear signs:
     *  - the distraction emote (anim 857 or 865);
     *  - overhead text "What's all the commotion about?";
     *  - or standing still next to the urchin (distance <= 1).
     * A citizen recognised by a clear sign is kept in distractTargetIndex as
     * long as it stays nearby, because the emote sometimes briefly disappears
     * while it walks to the urchin.
     */
    private Npc findDistractedCitizen(List<Npc> candidates, WorldPoint center, WorldPoint here) {
        Npc sticky = null;
        if (this.distractTargetIndex >= 0) {
            for (Npc npc : candidates) {
                if (npc.index() == this.distractTargetIndex && npc.position() != null) {
                    sticky = npc;
                    break;
                }
            }
            if (sticky != null) {
                int fromCenter = center == null ? 0 : center.distanceTo(sticky.position());
                if (fromCenter <= 12) {
                    return sticky;
                }
                this.distractTargetIndex = -1;
            } else {
                this.distractTargetIndex = -1;
            }
        }

        Npc confirmed = null;
        int bestConfirmedCenter = Integer.MAX_VALUE;
        int bestConfirmedPlayer = Integer.MAX_VALUE;
        Npc arrived = null;
        int bestArrivedCenter = Integer.MAX_VALUE;
        int bestArrivedPlayer = Integer.MAX_VALUE;
        for (Npc npc : candidates) {
            if (npc == null || npc.position() == null) {
                continue;
            }
            int centerDistance = center == null ? Integer.MAX_VALUE : center.distanceTo(npc.position());
            int playerDistance = here.distanceTo(npc.position());
            String overhead = norm(npc.overheadText());
            boolean emote = isDistractedAnimation(npc.animation());
            boolean commotion = overhead.contains("commotion");
            if (emote || commotion) {
                if (centerDistance < bestConfirmedCenter
                        || (centerDistance == bestConfirmedCenter && playerDistance < bestConfirmedPlayer)) {
                    confirmed = npc;
                    bestConfirmedCenter = centerDistance;
                    bestConfirmedPlayer = playerDistance;
                }
            } else if (centerDistance <= 1 && !npc.isMoving()) {
                if (centerDistance < bestArrivedCenter
                        || (centerDistance == bestArrivedCenter && playerDistance < bestArrivedPlayer)) {
                    arrived = npc;
                    bestArrivedCenter = centerDistance;
                    bestArrivedPlayer = playerDistance;
                }
            }
        }
        if (confirmed != null) {
            this.distractTargetIndex = confirmed.index();
            return confirmed;
        }
        if (arrived != null) {
            this.distractTargetIndex = arrived.index();
            return arrived;
        }
        return null;
    }

    private Npc pickDistractionFallback(List<Npc> candidates, WorldPoint center, WorldPoint here) {
        Npc best = null;
        int bestRank = Integer.MAX_VALUE;
        int bestCenterDistance = Integer.MAX_VALUE;
        int bestPlayerDistance = Integer.MAX_VALUE;
        for (Npc npc : candidates) {
            if (npc == null || npc.position() == null) {
                continue;
            }
            int centerDistance = center == null ? Integer.MAX_VALUE : center.distanceTo(npc.position());
            int playerDistance = here.distanceTo(npc.position());
            String overhead = norm(npc.overheadText());
            int overheadRank = overhead.isEmpty() ? 1 : (overhead.contains("pocket") ? 2 : 0);
            boolean better = centerDistance < bestCenterDistance
                    || (centerDistance == bestCenterDistance && overheadRank < bestRank)
                    || (centerDistance == bestCenterDistance && overheadRank == bestRank
                        && playerDistance < bestPlayerDistance);
            if (better) {
                best = npc;
                bestRank = overheadRank;
                bestCenterDistance = centerDistance;
                bestPlayerDistance = playerDistance;
            }
        }
        return best;
    }

    private int doWaitSteal() {
        int nowXp = xp();
        boolean xpGained = nowXp > this.beforeXp;
        boolean inventoryChanged = this.beforeContents != null
                && !Inventory.contents().sameAs(this.beforeContents);

        if (xpGained || inventoryChanged) {
            onStealSuccess();
            return 100;
        }

        long now = System.currentTimeMillis();
        // "I can't reach that!": not a pickpocket failure and no stun, but this
        // NPC is apparently blocked (pillar or guard). Skip it right away
        // instead of retrying through the walker three times.
        if (reachMessageSince(this.clickAt)) {
            int index = this.clickedNpcIndex;
            // Active mode: skip for 6 minutes. The API Reach layer only forgets
            // an NPC 5 minutes after the last "can't reach" and refuses it for
            // 10 minutes after 3 clicks within 5 minutes; 6 minutes avoids that.
            long skip = this.clickedDuringDistraction ? 5000L : 360_000L;
            if (index >= 0) {
                if (this.clickedDuringDistraction) {
                    this.distractionIgnoreUntil.put(index, now + skip);
                    if (this.distractTargetIndex == index) {
                        this.distractTargetIndex = -1;
                    }
                } else {
                    this.npcIgnoreUntil.put(index, now + skip);
                }
            }
            Log.info("Pickpocket unreachable (can't reach) on NPC index %d; skipping for %d s.",
                    index, skip / 1000L);
            this.phase = Phase.CHECK;
            return 100;
        }
        boolean failedChat = failMessageSince(this.clickAt);
        if (failedChat) {
            this.failures++;
            this.consecutiveFailures++;
            this.noResponseAttempts = 0;
            long stun = Math.max(500L, this.stunWaitMs);
            this.stunnedUntil = Math.max(now, this.clickAt + stun + Wait.random(50, 250));
            Log.debug(String.format(Locale.ROOT,
                    "Pickpocket failed (chat, attempt %d, xp %d -> %d, animation=%d).",
                    this.consecutiveFailures, this.beforeXp, nowXp,
                    Players.local() == null ? -1 : Players.local().animation()));
            if (this.clickedDuringDistraction && this.clickedNpcIndex >= 0) {
                // During a distraction the distracted citizen has 100% success;
                // a failure therefore means this was not the distracted citizen.
                this.distractionIgnoreUntil.put(this.clickedNpcIndex, now + 8000L);
                if (this.distractTargetIndex == this.clickedNpcIndex) {
                    this.distractTargetIndex = -1;
                }
            }
            if (this.consecutiveFailures >= 12 && now >= this.distractionUntil) {
                return finish("12 pickpockets in a row failed. Check your level, food and whether you are standing at the right NPC.");
            }
            this.phase = Phase.CHECK;
            return 250;
        }
        if (now > this.deadline) {
            this.failures++;
            Log.debug(String.format(Locale.ROOT,
                    "Pickpocket timeout without a chat message (xp %d -> %d); trying again.",
                    this.beforeXp, nowXp));
            this.nextClickAt = now + 250L;
            this.phase = Phase.CHECK;
            if (++this.noResponseAttempts >= MAX_NO_RESPONSE_ATTEMPTS) {
                return finish("No pickpocket result after " + MAX_NO_RESPONSE_ATTEMPTS
                        + " attempts in a row. Check your level, food and connection.");
            }
            return 100;
        }
        return 60;
    }

    private void onStealSuccess() {
        this.manualSuccesses++;
        this.consecutiveFailures = 0;
        this.noResponseAttempts = 0;
        this.lastActivityAt = System.currentTimeMillis();
        // The action cooldown runs from the click, not from the detection.
        this.nextClickAt = this.clickAt + Math.max(1000L, this.actionCooldownMs);
        this.phase = Phase.CHECK;
        int steals = stealCount();
        if (steals > 0 && steals % 25 == 0) {
            Log.info("Progress: %d steals, %d xp, %d hp, %d food, %d pouches, %d free slots.",
                    steals, xpGained(), Health.percent(), countFood(), coinPouchCount(), Inventory.emptySlots());
        }
    }

    private boolean manageNecklace(long now) {
        if (!this.useDodgyNecklace || Equipment.isWearing(DODGY_NECKLACE)) {
            return false;
        }
        if (now - this.dodgeAttemptAt < 2000L) {
            return false;
        }
        if (!Inventory.contains(DODGY_NECKLACE)) {
            return false;
        }
        this.dodgeAttemptAt = now;
        if (equipNecklaceIfPossible()) {
            return true;
        }
        Log.debug("Equipping Dodgy necklace failed; trying again later.");
        return false;
    }

    private boolean equipNecklaceIfPossible() {
        if (!this.useDodgyNecklace || Equipment.isWearing(DODGY_NECKLACE)) {
            return true;
        }
        if (!Inventory.contains(DODGY_NECKLACE)) {
            return false;
        }
        boolean equipped = Equipment.equip(DODGY_NECKLACE);
        if (equipped) {
            Log.info("Equipped Dodgy necklace.");
        }
        return equipped;
    }

    private boolean isNecklace(Item item) {
        return item != null && (item.id() == this.necklaceId
                || norm(item.name()).equals(norm(DODGY_NECKLACE)));
    }

    private int inventoryNecklaces() {
        int count = 0;
        for (Item item : Inventory.items()) {
            if (item != null && item.quantity() > 0 && isNecklace(item)) {
                count += item.quantity();
            }
        }
        return count;
    }

    private int bankNecklaces() {
        int count = 0;
        for (Item item : Bank.items()) {
            if (item != null && item.quantity() > 0 && isNecklace(item) && !Items.isNoted(item.id())) {
                count += item.quantity();
            }
        }
        return count;
    }

    /** Number of Dodgy necklaces worn plus carried in the inventory. */
    private int carriedNecklaces() {
        return (Equipment.isWearing(DODGY_NECKLACE) ? 1 : 0) + inventoryNecklaces();
    }

    /**
     * Coin pouch of a Wealthy citizen: item ID 28822. Bank.COIN_POUCH only knows
     * 22521-22538, so we match on both ID and name.
     */
    private boolean isCoinPouch(Item item) {
        if (item == null || item.quantity() <= 0) {
            return false;
        }
        return item.id() == WEALTHY_COIN_POUCH_ID || norm(item.name()).equals(COIN_POUCH_NAME);
    }

    private int coinPouchCount() {
        int count = 0;
        for (Item item : Inventory.items()) {
            if (isCoinPouch(item)) {
                count += item.quantity();
            }
        }
        return count;
    }

    private boolean openCoinPouchesIfNeeded(long now) {
        if (this.pouchOpenAt <= 0 || coinPouchCount() < this.pouchOpenAt) {
            return false;
        }
        if (now < this.nextPouchOpenAt) {
            return true;
        }
        this.nextPouchOpenAt = now + 1500L;
        int before = coinPouchCount();
        for (int attempt = 0; attempt < 2 && coinPouchCount() > 0; attempt++) {
            Item pouch = Inventory.get(item -> isCoinPouch(item));
            if (pouch == null) {
                break;
            }
            boolean clicked = Inventory.interact(pouch, "Open-all");
            if (!clicked) {
                clicked = Inventory.interact(pouch, "Open");
            }
            if (!clicked) {
                break;
            }
            Wait.sleepUntil(() -> coinPouchCount() < before, 1500);
        }
        int after = coinPouchCount();
        if (after < before) {
            this.pouchOpenFailures = 0;
            // Our own inventory action: not counted as auto-pickpocket activity.
            // Opening also stops the auto-pickpocket, so clearing lastActivityAt
            // makes doDistraction click again right away.
            this.lastObservedContents = Inventory.contents();
            this.lastActivityAt = 0L;
            Log.info("Coin pouches opened (%d -> %d, coins now %d).",
                    before, after, Inventory.quantity(COINS));
            return true;
        }
        this.pouchOpenFailures++;
        warnf("Opening coin pouches failed (%d/5, %d left).", this.pouchOpenFailures, after);
        if (this.pouchOpenFailures >= 5) {
            finish("Could not open the coin pouches (ID 28822 / 'coin pouch').");
        }
        return true;
    }

    // ------------------------------------------------------------------
    // High alch while waiting for the urchin
    // ------------------------------------------------------------------

    private boolean isAlchItem(Item item) {
        if (item == null || item.quantity() <= 0) {
            return false;
        }
        String wanted = norm(this.alchItem);
        if (wanted.isEmpty()) {
            return false;
        }
        if (Items.isNoted(item.id()) && !this.alchNoted) {
            return false;
        }
        return item.name() != null && norm(item.name()).equals(wanted);
    }

    private Item findAlchItem() {
        for (Item item : Inventory.items()) {
            if (isAlchItem(item)) {
                return item;
            }
        }
        return null;
    }

    private boolean isAlchSupply(Item item) {
        if (!this.alchWhileWaiting || item == null) {
            return false;
        }
        if (isAlchItem(item)) {
            return true;
        }
        return item.id() == NATURE_RUNE || item.id() == FIRE_RUNE;
    }

    private boolean canAlchNow() {
        if (!this.alchWhileWaiting || this.alchDisabled) {
            return false;
        }
        try {
            if (Skills.realLevel(Skill.MAGIC) < HIGH_ALCH_LEVEL) {
                return false;
            }
            Magic.Spellbook book = Magic.spellbook();
            if (book != null && book != Magic.Spellbook.STANDARD) {
                return false;
            }
            if (Runes.castsLeft(Spell.HIGH_LEVEL_ALCHEMY) <= 0) {
                return false;
            }
            if (findAlchItem() == null) {
                return false;
            }
            return Magic.canCast(Spell.HIGH_LEVEL_ALCHEMY);
        } catch (RuntimeException exception) {
            Log.debug("High alch check failed: " + exception);
            return false;
        }
    }

    private void alchWarnOnce(String message) {
        long now = System.currentTimeMillis();
        if (now - this.lastAlchWarnAt < 60_000L) {
            return;
        }
        this.lastAlchWarnAt = now;
        Log.warn(message);
    }

    /**
     * Casts High Level Alchemy on the alch item while waiting. Returns a short
     * loop delay so pollChat keeps running often enough to pick up an urchin
     * distraction immediately.
     */
    private int doAlchWhileWaiting(long now) {
        if (this.alchDisabled) {
            return 300;
        }
        String wanted = norm(this.alchItem);
        if (wanted.isEmpty()) {
            alchWarnOnce("High alch while waiting: no alch item configured.");
            return 300;
        }
        Magic.Spellbook book = Magic.spellbook();
        if (book != null && book != Magic.Spellbook.STANDARD) {
            alchWarnOnce("High alch skipped: not on the standard spellbook (" + book + ").");
            return 500;
        }
        int magicLevel = Skills.realLevel(Skill.MAGIC);
        if (magicLevel < HIGH_ALCH_LEVEL) {
            alchWarnOnce("High alch skipped: Magic level " + magicLevel + " (55 required).");
            return 500;
        }
        if (Runes.castsLeft(Spell.HIGH_LEVEL_ALCHEMY) <= 0) {
            alchWarnOnce("High alch stopped: no nature and fire runes (or fire staff) left in the inventory.");
            return 500;
        }
        Item item = findAlchItem();
        if (item == null) {
            alchWarnOnce("High alch stopped: no '" + this.alchItem
                    + (this.alchNoted ? "'" : "' (unnoted)") + " in the inventory.");
            return 500;
        }
        if (!Magic.canCast(Spell.HIGH_LEVEL_ALCHEMY)) {
            alchWarnOnce("High alch cannot cast right now (Magic.canCast = false); check runes and spellbook.");
            return 800;
        }
        if (now < this.nextAlchAt) {
            setStatus(String.format(Locale.ROOT,
                    "Waiting for the urchin + alching: %s (%d casts left, %d alchs)",
                    this.alchItem, Runes.castsLeft(Spell.HIGH_LEVEL_ALCHEMY), this.alchCasts));
            return (int) Math.min(300L, Math.max(30L, this.nextAlchAt - now));
        }
        boolean cast = Magic.castOn(Spell.HIGH_LEVEL_ALCHEMY, item);
        if (cast) {
            this.alchFails = 0;
            this.nextAlchAt = System.currentTimeMillis() + ALCH_COOLDOWN_MS + Wait.random(30, 120);
            setStatus(String.format(Locale.ROOT,
                    "Alching while waiting: %s (%d casts left, %d alchs)",
                    this.alchItem, Runes.castsLeft(Spell.HIGH_LEVEL_ALCHEMY), this.alchCasts));
            return (int) Math.min(250L, Math.max(30L, this.nextAlchAt - System.currentTimeMillis()));
        }
        this.alchFails++;
        alchWarnOnce("High alch click failed (" + this.alchFails + "/5).");
        if (this.alchFails >= 5) {
            this.alchDisabled = true;
            Log.warn("High alch while waiting disabled after 5 failed clicks.");
        }
        this.nextAlchAt = System.currentTimeMillis() + 600L;
        return 250;
    }

    private int doSeekNpc() {
        Npc target = findNpc(12);
        if (target == null || target.position() == null) {
            this.phase = Phase.CHECK;
            return 300;
        }
        WorldPoint here = Players.position();
        setStatus("Walking to the nearest " + target.name() + ": " + target.position());
        Log.info("No NPC within %d tiles; walking to the nearest %s at %s (distance %s).",
                this.searchRadius, target.name(), target.position(),
                here == null ? "?" : String.valueOf(here.distanceTo(target.position())));
        Walker.WalkResult result = Walker.walkTo(target.position(), 1, walkerConfig(), 20_000);
        Log.info("Walking to the NPC: %s (now at %s, NPC at %s).",
                result, Players.position(), target.position());
        if (result != Walker.WalkResult.ARRIVED) {
            this.npcIgnoreUntil.put(target.index(), System.currentTimeMillis() + 10000L);
        }
        this.nextSeekAt = System.currentTimeMillis() + 2500L;
        this.missingSince = 0L;
        this.phase = Phase.CHECK;
        return 250;
    }

    private int doWalkToSpot() {
        if (this.spot == null) {
            this.needSpotWalk = false;
            this.phase = Phase.CHECK;
            return 50;
        }
        WorldPoint here = Players.position();
        if (here != null && here.distanceTo(this.spot) <= 1) {
            this.needSpotWalk = false;
            this.spotFailures = 0;
            this.missingSince = 0L;
            this.missingWarnedAt = 0L;
            this.phase = Phase.CHECK;
            return 100;
        }
        setStatus("Walking to the pickpocket tile: " + this.spot);
        Log.info("Walking to the pickpocket tile: %s (from %s, distance %s).",
                this.spot, here, here == null ? "?" : String.valueOf(here.distanceTo(this.spot)));
        Walker.WalkResult result = Walker.walkTo(this.spot, 1, walkerConfig(), 120_000);
        WorldPoint after = Players.position();
        Log.info("Walk to pickpocket tile: %s (now at %s).", result, after);
        if (result == Walker.WalkResult.ARRIVED
                || (after != null && after.distanceTo(this.spot) <= 2)) {
            this.needSpotWalk = false;
            this.spotFailures = 0;
            this.missingSince = 0L;
            this.missingWarnedAt = 0L;
            this.nextSeekAt = 0L;
            this.phase = Phase.CHECK;
            return 100;
        }
        this.spotFailures++;
        if (this.spotFailures >= 3) {
            return finish("Could not walk to the pickpocket tile " + this.spot + " (" + result + ").");
        }
        return 500;
    }

    private int doBank() {
        setStatus("Banking: restocking");
        if (Bank.isOpen()) {
            return bankRestock();
        }
        WorldPoint here = Players.position();
        if (here == null) {
            return 500;
        }
        boolean members = membersWorld();
        BankLocation nearby = BankLocation.nearest(here, BankLocation.available(members));
        if (nearby != null && here.distanceTo(nearby.tile()) <= BankLocation.AT_BANK_RADIUS
                && Bank.open()) {
            return bankRestock();
        }
        if (Bank.isOpenBlocked()) {
            setStatus("Opening the bank is blocked; waiting.");
            return 800;
        }

        BankLocation location = BankLocation.nearestByPath(here, BankLocation.available(members));
        if (location == null) {
            location = BankLocation.nearest(here, BankLocation.available(members));
        }
        if (location == null) {
            return finish("No bank found from " + here + ".");
        }

        setStatus("Walking to the bank: " + location.label());
        Log.info("Walking to the bank: %s (%s), %d tiles away.",
                location.label(), location.tile(), here.distanceTo(location.tile()));
        Walker.WalkResult result = Walker.walkTo(location.standTile(), 4, walkerConfig(), 240_000);
        if (result != Walker.WalkResult.ARRIVED) {
            warnf("Walking to bank %s returned %s (position %s).", location.label(), result, Players.position());
        }
        if (!Bank.open()) {
            Wait.sleep(600);
        }
        if (!Bank.open()) {
            this.bankFailures++;
            if (this.bankFailures >= 3) {
                return finish("Could not open the bank at " + location.label() + ".");
            }
            return 700;
        }
        this.bankFailures = 0;
        return bankRestock();
    }

    /**
     * Restocks the inventory from an open bank: food (default 8 Sharks) and
     * Dodgy necklaces (default 15, one of them worn). If the bank does not have
     * enough necklaces, the script continues without a necklace (no Grand
     * Exchange trip from Varlamore).
     */
    private int bankRestock() {
        if (!Bank.isOpen()) {
            return 300;
        }

        Bank.depositAllKeeping(item -> isKept(item) || isFood(item) || isNecklace(item)
                || isCoinPouch(item) || isAlchSupply(item));

        Item bankNeck = Bank.get(item -> item != null && item.quantity() > 0
                && isNecklace(item) && !Items.isNoted(item.id()));
        if (bankNeck != null && bankNeck.id() > 0) {
            this.necklaceId = bankNeck.id();
        }

        if (this.useDodgyNecklace && this.necklaceTarget > 0) {
            int worn = Equipment.isWearing(DODGY_NECKLACE) ? 1 : 0;
            int carried = worn + inventoryNecklaces();
            if (carried > this.necklaceTarget) {
                int excess = Math.min(carried - this.necklaceTarget, inventoryNecklaces());
                if (excess > 0) {
                    Item invNeck = Inventory.get(item -> item != null && item.quantity() > 0 && isNecklace(item));
                    if (invNeck != null) {
                        boolean deposited = Bank.depositX(invNeck.id(), excess);
                        Log.info("Bank: deposited %d spare %s -> %s (necklaces now %d).",
                                excess, DODGY_NECKLACE, deposited ? "ok" : "failed", carriedNecklaces());
                    }
                }
            }
            int bankNeckQty = bankNecklaces();
            if (carried < this.necklaceTarget) {
                int need = this.necklaceTarget - carried;
                int take = Math.min(Math.min(need, bankNeckQty), Inventory.emptySlots());
                if (take > 0) {
                    boolean ok = Bank.withdrawXAndWait(this.necklaceId, take);
                    Log.info("Bank: withdrawing %d x %s -> %s (necklaces now %d).",
                            take, DODGY_NECKLACE, ok ? "ok" : "failed", carriedNecklaces());
                }
            }
            equipNecklaceIfPossible();
            this.necklaceUnavailable = carriedNecklaces() == 0;
            if (this.necklaceUnavailable) {
                warnf("No Dodgy necklaces in the bank; continuing without a necklace.");
            }
        } else {
            this.necklaceUnavailable = false;
        }

        int currentFood = countFood();
        if (this.foodPerTrip > 0 && currentFood > this.foodPerTrip) {
            int excessFood = currentFood - this.foodPerTrip;
            while (excessFood > 0) {
                Item fi = Inventory.get(item -> item != null && item.quantity() > 0 && isFood(item));
                if (fi == null) {
                    break;
                }
                int take = Math.min(excessFood, fi.quantity());
                if (!Bank.depositX(fi.id(), take)) {
                    break;
                }
                excessFood -= take;
            }
            currentFood = countFood();
        }

        int foodWanted = this.foodPerTrip > 0
                ? Math.max(0, this.foodPerTrip - currentFood)
                : Inventory.emptySlots();
        foodWanted = Math.min(foodWanted, Inventory.emptySlots());
        if (foodWanted <= 0 && currentFood == 0 && (this.eatBelowHp > 0 || this.foodPerTrip > 0)) {
            closeBank();
            return finish("No room in the inventory for food. Free up space, lower the necklace target or turn off high alchemy.");
        }
        if (foodWanted > 0) {
            Item food = findBankFood();
            if (food != null) {
                Bank.setWithdrawNoted(false);
                int take = Math.min(foodWanted, Bank.quantity(food.id()));
                if (take > 0) {
                    boolean ok = Bank.withdrawXAndWait(food.id(), take);
                    Log.info("Bank: withdrawing %d x %s -> %s (food now %d).",
                            take, food.name(), ok ? "ok" : "failed", countFood());
                    if (ok || countFood() > currentFood) {
                        this.foodName = food.name();
                    }
                }
            }
            if (countFood() == 0 && (this.eatBelowHp > 0 || this.foodPerTrip > 0)) {
                closeBank();
                String wanted = this.bankFood == null ? "" : this.bankFood.trim();
                return finish("No food found in the bank"
                        + (wanted.isEmpty() ? "." : " ('" + wanted + "')."));
            }
        }

        this.bankFailures = 0;
        this.bankTrips++;
        this.lastBankAt = System.currentTimeMillis();
        this.needSpotWalk = this.spot != null;
        closeBank();
        this.phase = this.needSpotWalk ? Phase.WALK_TO_SPOT : Phase.CHECK;
        return 200;
    }

    private void closeBank() {
        if (!Bank.isOpen()) {
            return;
        }
        if (!Bank.close()) {
            Bank.closeWithEscape();
        }
    }

    private Item findBankFood() {
        for (String pref : this.preferredFoodNames) {
            final String wanted = norm(pref);
            if (wanted.isEmpty()) {
                continue;
            }
            Item exact = Bank.get(item -> item != null && item.quantity() > 0
                    && norm(item.name()).equals(wanted));
            if (exact != null) {
                return exact;
            }
        }
        if (!this.foodName.isEmpty()) {
            final String wanted = norm(this.foodName);
            Item exact = Bank.get(item -> item != null && item.quantity() > 0
                    && norm(item.name()).equals(wanted));
            if (exact != null) {
                return exact;
            }
        }
        Item best = null;
        int bestHeal = -1;
        for (Item item : Bank.items()) {
            if (item == null || item.quantity() <= 0) {
                continue;
            }
            int heal = foodHeal(item);
            if (heal > bestHeal) {
                bestHeal = heal;
                best = item;
            }
        }
        return best;
    }

    private WalkerConfig walkerConfig() {
        return Walker.config()
                .withMembers(membersWorld())
                .withSupplyTrips(false)
                .withAvoidWilderness(true)
                .withTeleports(false)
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
    }

    private static boolean membersWorld() {
        return !Game.isAvailable() || Game.isMembersWorld();
    }

    private boolean eatIfNeeded() {
        if (this.eatBelowHp <= 0 || Health.percent() > this.eatBelowHp) {
            return false;
        }
        Item food = bestFood();
        if (food == null) {
            if (this.autoBank && this.eatBelowHp > 0) {
                return false;
            }
            if (this.stopWithoutFood) {
                finish("HP is " + Health.percent() + "% and there is no food left.");
            }
            return false;
        }
        boolean eaten = Inventory.interact(food, "Eat") || Inventory.interact(food, "Drink");
        if (eaten) {
            this.eatFailures = 0;
            this.foodName = food.name();
            Log.info("Ate: %s (HP %d%%).", food.name(), Health.percent());
            Wait.sleep(450);
            return true;
        }
        this.eatFailures++;
        if (this.eatFailures >= 3) {
            finish("Could not eat food while HP is low.");
            return true;
        }
        return false;
    }

    private int doDrop() {
        List<Item> dropItems = new ArrayList<>();
        for (Item item : Inventory.items()) {
            if (item.quantity() > 0 && isDroppableItem(item)) {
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

        long blocked = dropBlockedMs();
        if (blocked > 0L) {
            Log.info("Drop waiting %.1f s for the click budget.", blocked / 1000.0);
            return (int) Math.min(blocked + 300L, 15000L);
        }

        int dropped = Inventory.dropAll(item -> item.quantity() > 0 && isDroppableItem(item), null, null);
        int after = Inventory.emptySlots();
        Log.info("Dropped loot: %d items in %d ms (free slots %d -> %d).",
                dropped, System.currentTimeMillis() - started, before, after);

        if (after > before) {
            this.dropFailures = 0;
            if (hasDroppable()) {
                return 700;
            }
        } else {
            this.dropFailures++;
            Item item = firstDroppable();
            if (item != null) {
                Inventory.drop(item);
            }
            if (this.dropFailures >= 5) {
                return finish("Could not drop the loot; the inventory stays full.");
            }
        }

        this.phase = Phase.CHECK;
        return 250;
    }

    private long dropBlockedMs() {
        long blocked = 0L;
        for (Item item : Inventory.items()) {
            if (item.quantity() > 0 && isDroppableItem(item)) {
                blocked = Math.max(blocked, ClickGuard.blockedMs("drop|" + norm(item.name())));
            }
        }
        return blocked;
    }

    private Npc findNpc() {
        int range = Math.max(2, this.searchRadius);
        return findNpc(range);
    }

    private Npc findNpc(int range) {
        WorldPoint here = Players.position();
        return findNpcNear(here, range, true);
    }

    private Npc findNpcNear(WorldPoint center, int range, boolean respectIgnore) {
        if (center == null) {
            return null;
        }
        Query<Npc> query = Npcs.query()
                .within(center, range)
                .withName(this.npcNames.toArray(new String[0]));
        List<?> candidates = query.sortedByDistance();
        long now = System.currentTimeMillis();
        for (Object value : candidates) {
            if (!(value instanceof Npc)) {
                continue;
            }
            Npc npc = (Npc) value;
            WorldPoint position = npc.position();
            if (position == null || position.plane() != center.plane() || npc.isDead()) {
                continue;
            }
            if (respectIgnore) {
                Long ignoreUntil = this.npcIgnoreUntil.get(npc.index());
                if (ignoreUntil != null && ignoreUntil > now) {
                    continue;
                }
                // Do not keep clicking NPCs that the API Reach layer marked as
                // unreachable; otherwise it escalates to a 10-minute refusal.
                if (Reach.isMarkedNpc(npc.index())) {
                    continue;
                }
            }
            if (npc.hasKnownOptions() && !npc.hasOption("Pickpocket")) {
                continue;
            }
            return npc;
        }
        return null;
    }

    private List<Npc> nearbyNpcs() {
        List<Npc> result = new ArrayList<>();
        WorldPoint here = Players.position();
        if (here == null) {
            return result;
        }
        List<?> candidates = Npcs.query()
                .within(here, this.searchRadius)
                .withName(this.npcNames.toArray(new String[0]))
                .sortedByDistance();
        for (Object value : candidates) {
            if (value instanceof Npc) {
                result.add((Npc) value);
            }
        }
        return result;
    }

    private boolean reachMessageSince(long since) {
        List<?> messages = Chat.gameMessagesSince(since);
        for (Object value : messages) {
            if (!(value instanceof Chat.Entry)) {
                continue;
            }
            String text = norm(((Chat.Entry) value).text());
            if (text.contains("reach") && (text.contains("can't") || text.contains("cant")
                    || text.contains("cannot") || text.contains("unable"))) {
                return true;
            }
        }
        return false;
    }

    private boolean failMessageSince(long since) {
        List<?> messages = Chat.gameMessagesSince(since);
        for (Object value : messages) {
            if (!(value instanceof Chat.Entry)) {
                continue;
            }
            String text = norm(((Chat.Entry) value).text());
            if (text.contains("stunned")) {
                return true;
            }
            if (text.contains("fail") && (text.contains("pick") || text.contains("pocket"))) {
                return true;
            }
        }
        return false;
    }

    private int foodHeal(Item item) {
        if (item == null) {
            return -1;
        }
        Food food = Food.of(item.id());
        if (food != null) {
            return food.heal();
        }
        if (item.id() == 1993 || norm(item.name()).equals("jug of wine")) {
            return 11;
        }
        return -1;
    }

    private boolean isFood(Item item) {
        if (item == null) {
            return false;
        }
        if (foodHeal(item) >= 0) {
            return true;
        }
        String name = norm(item.name());
        if (name.isEmpty()) {
            return false;
        }
        if (!this.foodName.isEmpty() && name.equals(norm(this.foodName))) {
            return true;
        }
        for (String pref : this.preferredFoodNames) {
            if (name.equals(pref)) {
                return true;
            }
        }
        return false;
    }

    private Item bestFood() {
        Item best = null;
        int bestHeal = -1;
        for (Item item : Inventory.items()) {
            if (item.quantity() <= 0 || !isFood(item)) {
                continue;
            }
            int heal = foodHeal(item);
            if (heal < 0) {
                heal = 10;
            }
            if (heal > bestHeal) {
                bestHeal = heal;
                best = item;
            }
        }
        return best;
    }

    private int countFood() {
        int count = 0;
        for (Item item : Inventory.items()) {
            if (item.quantity() > 0 && isFood(item)) {
                count += item.quantity();
            }
        }
        return count;
    }

    private boolean isKept(Item item) {
        String name = norm(item.name());
        if (name.equals(norm(DODGY_NECKLACE))) {
            return true;
        }
        for (String keep : this.keepNames) {
            if (name.startsWith(keep)) {
                return true;
            }
        }
        return false;
    }

    private boolean isCoin(Item item) {
        return item.id() == COINS || norm(item.name()).equals("coins");
    }

    private boolean isKnownLoot(Item item) {
        if (item == null || item.name() == null) {
            return false;
        }
        String name = norm(item.name());
        for (String loot : DROPPABLE_LOOT_NAMES) {
            if (name.startsWith(norm(loot))) {
                return true;
            }
        }
        return false;
    }

    private boolean isDroppableItem(Item item) {
        if (!this.dropLoot || item == null || item.quantity() <= 0 || Items.isNoted(item.id())) {
            return false;
        }
        return isKnownLoot(item) && !isKept(item) && !isFood(item) && !isCoin(item)
                && !isCoinPouch(item) && !isAlchSupply(item) && !isNecklace(item);
    }

    private boolean hasDroppable() {
        return firstDroppable() != null;
    }

    private Item firstDroppable() {
        for (Item item : Inventory.items()) {
            if (item.quantity() > 0 && isDroppableItem(item)) {
                return item;
            }
        }
        return null;
    }

    private void parseLists() {
        this.npcNames.clear();
        if (this.npcNamesOption != null) {
            for (String part : this.npcNamesOption.split(",")) {
                String name = part.trim();
                if (!name.isEmpty()) {
                    this.npcNames.add(name);
                }
            }
        }
        if (this.npcNames.isEmpty()) {
            this.npcNames.add("Wealthy citizen");
        }

        this.keepNames.clear();
        if (this.keepItems != null) {
            for (String part : this.keepItems.split(",")) {
                String name = norm(part);
                if (!name.isEmpty()) {
                    this.keepNames.add(name);
                }
            }
        }

        this.preferredFoodNames.clear();
        if (this.bankFood != null) {
            for (String part : this.bankFood.split(",")) {
                String name = norm(part);
                if (!name.isEmpty()) {
                    this.preferredFoodNames.add(name);
                }
            }
        }
    }

    private void parseSpot() {
        this.spot = null;
        String raw = this.pickpocketSpot == null ? "" : this.pickpocketSpot.trim();
        // "uit" and "geen" are the Dutch words for off and none; kept for existing settings.
        if (raw.isEmpty() || raw.equalsIgnoreCase("uit") || raw.equalsIgnoreCase("off")
                || raw.equalsIgnoreCase("geen") || raw.equalsIgnoreCase("none")) {
            return;
        }
        String[] parts = raw.split("[,;\\s]+");
        try {
            int x = Integer.parseInt(parts[0].trim());
            int y = Integer.parseInt(parts[1].trim());
            int plane = parts.length > 2 ? Integer.parseInt(parts[2].trim()) : 0;
            this.spot = new WorldPoint(x, y, plane);
        } catch (RuntimeException exception) {
            warnf("Invalid pickpocket tile '%s'; use 'x,y' or 'x,y,plane'. Not walking to a tile.", raw);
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
        int real = Skills.realLevel(Skill.THIEVING);
        if (real > 0 && this.startXp >= 0) {
            int xp = this.startXp + Math.max(0, this.lastXp - this.startXp);
            int level = 1;
            while (level < 99 && Skills.xpForLevel(level + 1) <= xp) {
                level++;
            }
            return level;
        }
        return real;
    }

    private int xpGained() {
        if (this.lastXp < 0 || this.startXp < 0) {
            return 0;
        }
        return Math.max(0, this.lastXp - this.startXp);
    }

    /**
     * Number of successful pickpockets. A Wealthy citizen gives 96 xp per
     * success, so the automatic pickpockets during an urchin distraction count
     * as well.
     */
    private int stealCount() {
        int fromXp = xpGained() / XP_PER_STEAL;
        return Math.max(this.manualSuccesses, fromXp);
    }

    private int xpPerHour() {
        long elapsed = Math.max(1000L, System.currentTimeMillis() - this.startedAt);
        return (int) ((long) xpGained() * 3600000L / elapsed);
    }

    private double stealsPerHour() {
        long elapsed = Math.max(1000L, System.currentTimeMillis() - this.startedAt);
        return (double) stealCount() * 3600000.0 / elapsed;
    }

    private String stats() {
        return String.format(Locale.ROOT,
                "%d steals | %d xp | %d xp/h | %.0f steals/h | %d failed | %d bank trips | %d distractions | %d alchs",
                stealCount(), xpGained(), xpPerHour(), stealsPerHour(), this.failures,
                this.bankTrips, this.distractionCount, this.alchCasts);
    }

    private int finish(String reason) {
        if (this.phase == Phase.DONE) {
            return -1;
        }
        this.stopReason = reason;
        this.phase = Phase.DONE;
        setStatus("Stopped: " + reason);
        warnf("Wealthy Citizen stopped: %s | %s", reason, stats());
        return -1;
    }

    @Override
    public boolean canBreak() {
        // Do not start a break in the middle of an urchin distraction: the window is short.
        return !(this.afkMode && System.currentTimeMillis() < this.distractionUntil);
    }

    @Override
    public void onStop() {
        if (this.initialized) {
            Log.info("Wealthy Citizen finished: %s", stats());
        }
    }

    @Override
    public Overlay overlay() {
        Overlay overlay = new Overlay("Wealthy Citizen");
        overlay.row("Phase", this.phase);
        overlay.row("Steals", stealCount() + " / " + this.maxSteals);
        overlay.row("Level", level() + " / " + this.targetLevel);
        overlay.row("XP", xpGained() + " (" + xpPerHour() + "/h)");
        overlay.row("HP", Health.percent() + "% | food " + countFood());
        overlay.row("Necklace", (Equipment.isWearing(DODGY_NECKLACE) ? "worn" : "NOT worn")
                + " | " + carriedNecklaces() + "/" + this.necklaceTarget);
        overlay.row("Pouches", coinPouchCount() + " (open at " + this.pouchOpenAt + ")");
        if (this.alchWhileWaiting) {
            int castsLeft;
            try {
                castsLeft = Runes.castsLeft(Spell.HIGH_LEVEL_ALCHEMY);
            } catch (RuntimeException exception) {
                castsLeft = 0;
            }
            overlay.row("Alch", this.alchCasts + " x " + this.alchItem + " | " + castsLeft + " casts"
                    + (canAlchNow() ? " (active)" : " (waiting/empty)"));
        } else {
            overlay.row("Alch", "off");
        }
        long now = System.currentTimeMillis();
        String mode;
        if (!this.afkMode) {
            mode = "active";
        } else if (now < this.distractionUntil) {
            mode = "DISTRACTION (" + Math.max(0L, (this.distractionUntil - now + 999L) / 1000L) + " s)";
        } else if (this.activeWhileWaiting) {
            mode = "active (waiting for distraction)";
        } else if (activeFallback(now)) {
            mode = "active (no distraction)";
        } else {
            mode = "AFK waiting";
        }
        overlay.row("Mode", mode + " | " + this.distractionCount + " distractions");
        overlay.row("Tile", this.spot == null ? "none" : this.spot.toString());
        overlay.row("Bank", this.bankTrips + " trips | " + (this.autoBank ? "auto" : "off"));
        overlay.row("Status", this.stopReason.isEmpty() ? this.phase.name() : this.stopReason);
        return overlay;
    }
}
