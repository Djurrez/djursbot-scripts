package community.canifismarks;

import djurs.api.Camera;
import djurs.api.Collision;
import djurs.api.Energy;
import djurs.api.Game;
import djurs.api.GroundItems;
import djurs.api.Inventory;
import djurs.api.Items;
import djurs.api.Log;
import djurs.api.Magic;
import djurs.api.Objects;
import djurs.api.Perspective;
import djurs.api.Players;
import djurs.api.Runes;
import djurs.api.Skills;
import djurs.api.Spell;
import djurs.api.Tab;
import djurs.api.Tabs;
import djurs.api.Walking;
import djurs.api.model.GameObject;
import djurs.api.model.GroundItem;
import djurs.api.model.Item;
import djurs.api.model.Skill;
import djurs.coords.WorldArea;
import djurs.coords.WorldPoint;
import djurs.script.Option;
import djurs.script.Overlay;
import djurs.script.Script;
import djurs.script.ScriptManifest;
import djurs.script.Wait;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Canifis rooftop agility with mark of grace timing and High Level Alchemy.
 *
 * On the Canifis rooftop a mark of grace has a 3-minute cooldown. That cooldown
 * runs from the moment the mark spawns (completing the lap), not from picking
 * it up. This script therefore waits at the final jump (off the bank roof)
 * until the cooldown has passed and only then makes the last jump. That jump
 * completes the lap and rolls the 2/3 chance for a mark again.
 *
 * During the wait it optionally casts High Level Alchemy.
 *
 * Important:
 *  - Canifis has a 2/3 chance per lap instead of 1/3 on most courses.
 *  - The 20-level penalty does not apply on Canifis (coding error), so the
 *    chance stays the same above level 60 too.
 *  - A mark stays on the ground for 10 minutes; the 3 minutes is only the
 *    spawn cooldown.
 *  - The cooldown works in whole minutes. We therefore round back to the start
 *    of the minute in which the spawn lap finished.
 */
@ScriptManifest(
        name = "Canifis Marks + Alch",
        version = "1.0.0",
        author = "ziplexx",
        description = "Canifis rooftop agility with 3-minute mark timing, waiting at the last jump, and High Level Alchemy while waiting."
)
public class CanifisMarks extends Script {

    // --- Canifis rooftop obstacles (OSRS object ids) ---
    private static final int TALL_TREE = 14843;   // Climb
    private static final int GAP_1 = 14844;       // Jump, 8 xp
    private static final int GAP_2 = 14845;       // Jump, 8 xp
    private static final int GAP_3 = 14848;       // Jump, 10 xp, can fail
    private static final int GAP_4 = 14846;       // Jump, 8 xp
    private static final int POLE_VAULT = 14894;  // Vault, 10 xp
    private static final int GAP_5 = 14847;       // Jump, 11 xp
    private static final int GAP_6 = 14897;       // Jump, 175 xp, final jump

    private static final int MARK_OF_GRACE = 11849;
    private static final int AGILITY_REQUIRED = 40;
    private static final long COOLDOWN_MS = 3L * 60L * 1000L;
    private static final long MINUTE_MS = 60L * 1000L;
    // Small margin after the minute boundary, so we are in the right game
    // tick and do not make the final jump too early.
    private static final long ROLL_SAFETY_MS = 1000L;

    // Order in which the obstacles are taken. Index 6 is the final jump off
    // the bank roof; the waiting spot is there too.
    private static final int[] OBSTACLE_IDS = {
            GAP_1, GAP_2, GAP_3, GAP_4, POLE_VAULT, GAP_5, GAP_6
    };
    private static final String[] OBSTACLE_OPTIONS = {
            "Jump", "Jump", "Jump", "Jump", "Vault", "Jump", "Jump"
    };

    // Exact obstacle tiles from the wiki. By searching within 4 tiles of this
    // tile, we never click another object with the same id by accident.
    private static final WorldPoint[] OBSTACLE_POSITIONS = {
            new WorldPoint(3505, 3498, 2), // Gap 1
            new WorldPoint(3496, 3504, 2), // Gap 2
            new WorldPoint(3485, 3499, 2), // Gap 3
            new WorldPoint(3478, 3491, 3), // Gap 4
            new WorldPoint(3480, 3483, 2), // Pole-vault
            new WorldPoint(3503, 3476, 3), // Gap 5
            new WorldPoint(3510, 3483, 2)  // Gap 6 (final jump)
    };

    private static final int FINAL_INDEX = OBSTACLE_IDS.length - 1;

    /**
     * Zones where the player stands before the matching obstacle. Based on the
     * known Canifis rooftop layout; a bit wider than the bare obstacle tiles so
     * landing and animation tiles are included too.
     */
    private static final WorldArea[] ZONES = {
            area(3503, 3490, 3509, 3499, 2),
            area(3495, 3502, 3505, 3508, 2),
            area(3484, 3497, 3494, 3506, 2),
            area(3473, 3490, 3481, 3501, 3),
            area(3476, 3480, 3482, 3488, 2),
            area(3487, 3467, 3505, 3482, 3),
            area(3508, 3473, 3517, 3485, 2)
    };

    private static final WorldPoint TREE_POINT = new WorldPoint(3508, 3489, 0);

    // Wide bounding box to find marks across the whole course, including other
    // roof layers, so we do not miss a spawn on a previous roof.
    private static final int COURSE_MIN_X = 3460;
    private static final int COURSE_MAX_X = 3530;
    private static final int COURSE_MIN_Y = 3450;
    private static final int COURSE_MAX_Y = 3520;

    private static final int MAX_START_DISTANCE = 45;

    // Give up walking towards the tree or an obstacle after this many tries (about 15 s).
    private static final int MAX_WALK_TRIES = 30;

    @Option(label = "Stop at marks", section = "Marks",
            description = "Stop when the inventory holds this many marks (a full graceful set = 260). 0 = never.",
            min = 0, max = 100000)
    int targetMarks = 260;

    @Option(label = "Max laps", section = "Marks",
            description = "Safety limit: stop after this many completed laps.",
            min = 1, max = 100000)
    int maxLaps = 10000;

    @Option(label = "Wait for cooldown", section = "Marks",
            description = "On = wait at the last jump until the 3-minute cooldown has passed (maximum marks). Off = only wait when another full lap no longer fits.")
    boolean waitForCooldown = true;

    @Option(label = "Start cooldown (sec)", section = "Marks",
            description = "If you picked up a mark just before starting, enter about 180. 0 = unknown; the script synchronises after the first spawn.",
            min = 0, max = 600)
    int startCooldownSec = 0;

    @Option(label = "Alch while waiting", section = "High alchemy",
            description = "Cast High Level Alchemy during the idle time at the last jump.")
    boolean alchDuringWait = true;

    @Option(label = "Alch item", section = "High alchemy",
            description = "Exact item name to alch, e.g. Yew longbow. Empty = no alching.")
    String alchItem = "Yew longbow";

    @Option(label = "Alch noted too", section = "High alchemy",
            description = "Only enable this if your server allows alching noted items. On normal OSRS it does not.")
    boolean alchNoted = false;

    @Option(label = "Diagnose", section = "Diagnostics",
            description = "Logs the player position and nearby objects; does not click. Useful to check the zones.")
    boolean diagnose = false;

    private enum Phase {
        START,
        OBSTACLE,
        WAIT_FINAL,
        DONE
    }

    private Phase phase = Phase.START;
    private boolean initialized;
    private long startedAt;
    private int startXp = -1;
    private int lastXp = -1;
    private int startMarks = -1;
    private int lastInventoryMarks = -1;
    private int laps;
    private int marksCollected;
    private int marksSpawned;
    private int alchCasts;
    private int alchFails;
    private int failures;
    private int takeFailures;
    private int treeWalkTries;
    private int obstacleWalkTries;
    private long nextRollAt;
    private long lastRollAt;
    private boolean rollPending;
    private int expectedIndex = -1;
    private long expectedSince;
    private long unknownSince;
    private long lastDiagAt;
    private long lastTakeAt;
    private boolean alchWarned;
    private String stopReason = "";
    private final Map<String, Integer> lastMarkSeen = new HashMap<>();

    @Override
    public void onStart() {
        this.startedAt = System.currentTimeMillis();
        this.startXp = Skills.xpOrUnknown(Skill.AGILITY);
        this.lastXp = this.startXp;
        this.startMarks = marksInInventory();
        this.lastInventoryMarks = this.startMarks;
        Log.info("Canifis Marks + Alch 1.0.0 start: agility=%d, xp=%d, marks=%d, target=%d, wait=%s, alch=%s (%s), startCooldown=%ds",
                level(), this.startXp, this.startMarks, this.targetMarks, this.waitForCooldown,
                this.alchDuringWait, this.alchItem, this.startCooldownSec);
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

        if (Players.position() == null) {
            return 500;
        }

        if (this.diagnose) {
            return diagnose();
        }

        if (this.targetMarks > 0 && marksInInventory() >= this.targetMarks) {
            return finish("Target of " + this.targetMarks + " marks in the inventory reached.");
        }
        if (this.laps >= this.maxLaps) {
            return finish("Maximum of " + this.maxLaps + " laps reached.");
        }

        // Safety net: if a mark enters the inventory without us seeing it in
        // the ground scan (e.g. picked up manually), we still know a spawn
        // happened.
        int inventoryMarks = marksInInventory();
        if (this.lastInventoryMarks >= 0 && inventoryMarks > this.lastInventoryMarks) {
            int gained = inventoryMarks - this.lastInventoryMarks;
            this.marksCollected += gained;
            if (this.rollPending) {
                onMarkSpawnDetected();
            }
        }
        this.lastInventoryMarks = inventoryMarks;

        scanForMarkSpawn();
        takeVisibleMark();

        if (this.phase == Phase.DONE) {
            return -1;
        }

        setStatus(String.format(Locale.ROOT, "%s | %d laps | %d marks | next roll %s | %d alchs",
                this.phase, this.laps, marksInInventory(), cooldownText(), this.alchCasts));

        int zone = currentZone();
        long now = System.currentTimeMillis();

        // After a successful jump the landing can briefly fall inside the old
        // zone. In that case use the expected next zone once, so we do not
        // click the previous obstacle again.
        if (this.expectedIndex >= 0) {
            if (zone == this.expectedIndex) {
                this.expectedIndex = -1;
            } else if (zone == -1) {
                this.expectedIndex = -1;
            } else if ((zone == this.expectedIndex - 1 || zone == -2)
                    && now - this.expectedSince < 2500L) {
                zone = this.expectedIndex;
            } else if (now - this.expectedSince > 2500L) {
                this.expectedIndex = -1;
            }
        }

        if (zone == -1) {
            this.phase = Phase.START;
            return startLap();
        }
        if (zone == -2) {
            return handleUnknownPosition();
        }

        this.unknownSince = 0L;
        if (zone == FINAL_INDEX) {
            this.phase = Phase.WAIT_FINAL;
            int waitResult = waitAtFinalIfNeeded();
            if (waitResult > 0) {
                return waitResult;
            }
        } else {
            this.phase = Phase.OBSTACLE;
        }

        return doObstacle(zone);
    }

    private int init() {
        int xp = Skills.xpOrUnknown(Skill.AGILITY);
        if (xp < 0 || Skills.realLevel(Skill.AGILITY) <= 0) {
            return 500;
        }
        this.lastXp = xp;
        if (this.startXp < 0) {
            this.startXp = xp;
        }

        if (Skills.realLevel(Skill.AGILITY) < AGILITY_REQUIRED) {
            return finish("Agility level " + AGILITY_REQUIRED + " required.");
        }
        if (Game.isAvailable() && !Game.isMembersWorld()) {
            return finish("Canifis is only available on a members world.");
        }

        WorldPoint pos = Players.position();
        if (pos == null) {
            return 500;
        }
        if (pos.plane() == 0 && pos.distanceTo(TREE_POINT) > MAX_START_DISTANCE) {
            return finish("Start at the Canifis bank / the Tall tree (distance to start: "
                    + pos.distanceTo(TREE_POINT) + ").");
        }

        // Remember which marks are already on the ground, so an old mark is not
        // seen as a new spawn of this session.
        snapshotMarks();

        if (this.startCooldownSec > 0) {
            this.nextRollAt = System.currentTimeMillis() + this.startCooldownSec * 1000L;
            Log.info("Start cooldown assumed: next roll in %s.",
                    remainingText(this.nextRollAt));
        }

        Tabs.open(Tab.INVENTORY);
        if (Energy.percent() > 5 && !Energy.isRunEnabled()) {
            Log.info("Enable run: %s (energy %d%%)", Energy.setRun(true), Energy.percent());
        }

        if (this.alchDuringWait) {
            checkAlchSetup(true);
            int stock = alchStock();
            if (stock > 0) {
                Log.info("Alch stock: %d x %s, runes for %d casts.",
                        stock, this.alchItem, Runes.castsLeft(Spell.HIGH_LEVEL_ALCHEMY));
                if (stock < 30) {
                    Log.warn(String.format(Locale.ROOT,
                            "Note: %d x %s runs out quickly (about %d casts of ~3 s). "
                                    + "Yew longbows do not stack; bring enough or use a stackable alch item.",
                            stock, this.alchItem, stock));
                }
            } else if (!this.alchNoted && notedAlchStock() > 0) {
                Log.warn(String.format(Locale.ROOT,
                        "You have %d x %s, but they are NOTED. In normal OSRS you cannot alch noted items. "
                                + "Bank them and withdraw them as items, or enable 'Alch noted too' if your server allows it.",
                        notedAlchStock(), this.alchItem));
            }
        }

        this.initialized = true;
        Log.info("Canifis running: position=%s, zone=%d, tree=%s", pos, currentZone(), Objects.nearest(new int[]{TALL_TREE}));
        return 300;
    }

    private void updateXp() {
        int xp = Skills.xpOrUnknown(Skill.AGILITY);
        if (xp >= 0) {
            this.lastXp = xp;
        }
    }

    // ------------------------------------------------------------------
    // Walking / obstacles
    // ------------------------------------------------------------------

    private int startLap() {
        GameObject tree = Objects.nearest(new int[]{TALL_TREE});
        WorldPoint pos = Players.position();
        if (pos == null) {
            return 500;
        }

        if (tree == null) {
            if (pos.distanceTo(TREE_POINT) > 5) {
                if (++this.treeWalkTries >= MAX_WALK_TRIES) {
                    return finish("Could not reach the Tall tree. Start at the Canifis bank / the Tall tree.");
                }
                if (!Walking.walkTo(TREE_POINT)) {
                    Log.debug("Walking to the Tall tree failed; trying again.");
                }
                return 500;
            }
            // Right after the final jump the tree can be missing from the
            // snapshot for a moment. Do not stop immediately.
            this.failures++;
            if (this.failures >= 8) {
                return finish("Tall tree not found at the start. Are you at the Canifis bank?");
            }
            return 500;
        }

        if (tree.distance() > 7) {
            if (++this.treeWalkTries >= MAX_WALK_TRIES) {
                return finish("Could not reach the Tall tree. Start at the Canifis bank / the Tall tree.");
            }
            Walking.walkTo(tree.position());
            return 500;
        }
        this.treeWalkTries = 0;

        int beforeXp = agilityXp();
        int beforePlane = pos.plane();
        if (!tree.interact("Climb")) {
            this.failures++;
            Log.debug(String.format(Locale.ROOT,
                    "Clicking the Tall tree (Climb) failed (attempt %d). Options=%s", this.failures, tree.options()));
            if (this.failures >= 5) {
                return finish("Could not climb the Tall tree. Are you at the Canifis bank?");
            }
            return 700;
        }

        boolean ok = Wait.sleepUntil(() -> {
            int nowXp = agilityXp();
            WorldPoint now = Players.position();
            return (beforeXp >= 0 && nowXp > beforeXp) || now.plane() != beforePlane;
        }, 8000);

        Wait.sleepUntil(() -> !Players.isMoving() && !Players.isAnimating(), 2500);

        if (!ok) {
            this.failures++;
            Log.debug(String.format(Locale.ROOT,
                    "Climbing the Tall tree not detected (xp %d -> %d, plane %d -> %d).",
                    beforeXp, agilityXp(), beforePlane, Players.position().plane()));
            if (this.failures >= 5) {
                return finish("Climbing the Tall tree does not work.");
            }
            return 700;
        }

        this.failures = 0;
        this.treeWalkTries = 0;
        this.phase = Phase.OBSTACLE;
        Log.debug("Lap started; on the roof.");
        return 300;
    }

    private int doObstacle(int index) {
        int id = OBSTACLE_IDS[index];
        String option = OBSTACLE_OPTIONS[index];

        WorldPoint targetPos = OBSTACLE_POSITIONS[index];
        GameObject obstacle = Objects.query()
                .withId(id)
                .within(targetPos, 4)
                .nearest();
        if (obstacle == null) {
            obstacle = Objects.nearest(new int[]{id});
        }
        if (obstacle == null) {
            this.failures++;
            Log.debug(String.format(Locale.ROOT,
                    "Obstacle %d (%s) not found nearby; position=%s, target=%s.",
                    id, option, Players.position(), targetPos));
            if (this.failures >= 6) {
                return finish("Obstacle " + id + " not found. Check the position / enable Diagnose.");
            }
            return 600;
        }

        if (obstacle.distance() > 12) {
            if (++this.obstacleWalkTries >= MAX_WALK_TRIES) {
                return finish("Could not walk to obstacle " + id + ". Enable Diagnose and check the position.");
            }
            Walking.walkTo(obstacle.position());
            return 500;
        }
        this.obstacleWalkTries = 0;

        int beforeXp = agilityXp();
        WorldPoint before = Players.position();
        int beforePlane = before.plane();
        long clickedAt = System.currentTimeMillis();

        // Make sure the camera faces the obstacle; otherwise the client clicks
        // next to the silhouette and we keep trying right-click menus.
        Camera.maybeFace(obstacle.position());
        if (!Perspective.isOnScreen(obstacle.position())) {
            Camera.rotateTowards(obstacle.position(), 30);
            Wait.sleep(350);
        }

        if (obstacle.hasKnownOptions() && !obstacle.hasOption(option)) {
            this.failures++;
            Log.debug(String.format(Locale.ROOT,
                    "Obstacle %s (%d) does not have option '%s' (attempt %d). Options=%s",
                    obstacle.name(), id, option, this.failures, obstacle.options()));
            if (this.failures >= 6) {
                return finish("Cannot use obstacle " + id + ". Options=" + obstacle.options());
            }
            return 650;
        }
        if (!obstacle.interact(option)) {
            this.failures++;
            Log.debug(String.format(Locale.ROOT,
                    "Clicking %s (%d) with '%s' failed (attempt %d). Options=%s",
                    obstacle.name(), id, option, this.failures, obstacle.options()));
            if (obstacle.distance() > 3) {
                Walking.walkToAndWait(obstacle.position(), 3, 8000);
            } else {
                Camera.rotateTowards(obstacle.position(), 45);
                Wait.sleep(250);
            }
            if (this.failures >= 6) {
                return finish("Cannot use obstacle " + id + ". Options=" + obstacle.options());
            }
            return 650;
        }

        // Recognise success by xp or a plane change. Distance alone is not
        // reliable: the player sometimes walks towards the obstacle before the
        // jump has actually happened.
        boolean acted = Wait.sleepUntil(() -> {
            int nowXp = agilityXp();
            WorldPoint now = Players.position();
            return (beforeXp >= 0 && nowXp > beforeXp)
                    || now.plane() != beforePlane;
        }, 8000);

        Wait.sleepUntil(() -> !Players.isMoving() && !Players.isAnimating(), 3000);

        if (!acted) {
            this.failures++;
            Log.debug(String.format(Locale.ROOT,
                    "Obstacle %s (%d) no result after %d ms: xp %d -> %d, pos %s -> %s, animation=%d.",
                    obstacle.name(), id, System.currentTimeMillis() - clickedAt,
                    beforeXp, agilityXp(), before, Players.position(),
                    Players.local() == null ? -1 : Players.local().animation()));
            if (this.failures >= 6) {
                return finish("Obstacle " + id + " does not work. Enable Diagnose and check the position.");
            }
            return 700;
        }

        this.failures = 0;

        if (index == FINAL_INDEX) {
            this.expectedIndex = -1;
            onLapCompleted(System.currentTimeMillis());
            // Scan right after the jump: the mark can lie on this roof or
            // elsewhere in the course.
            scanForMarkSpawn();
            takeVisibleMark();
        } else {
            this.expectedIndex = index + 1;
            this.expectedSince = System.currentTimeMillis();
        }

        return 250;
    }

    private int waitAtFinalIfNeeded() {
        long now = System.currentTimeMillis();
        long readyAt = this.nextRollAt + ROLL_SAFETY_MS;
        if (readyAt <= now) {
            return 0;
        }

        long remaining = readyAt - now;

        // Only when the player explicitly wants to keep running for xp: if
        // there is enough time for a full lap, jump now (no roll).
        if (!this.waitForCooldown && remaining > 50000L) {
            Log.debug(String.format(Locale.ROOT,
                    "Still %d s cooldown; doing another lap for xp first.", remaining / 1000L));
            return 0;
        }

        // While waiting, pick up marks on this roof and keep an eye on the timer.
        takeVisibleMark();
        scanForMarkSpawn();

        if (this.alchDuringWait && canAlch()) {
            Item alchItem = findAlchItem();
            if (alchItem != null) {
                int beforeStock = alchStock();
                int beforeMagic = Skills.xpOrUnknown(Skill.MAGIC);
                if (Magic.castOn(Spell.HIGH_LEVEL_ALCHEMY, alchItem)) {
                    // High alch takes 5 ticks (~3 s). Then check whether
                    // something actually happened (xp or item gone). This
                    // catches the case where the server does not allow alching
                    // noted items.
                    Wait.sleep(2800);
                    int afterStock = alchStock();
                    int afterMagic = Skills.xpOrUnknown(Skill.MAGIC);
                    boolean worked = (beforeMagic >= 0 && afterMagic > beforeMagic)
                            || afterStock < beforeStock;
                    if (worked) {
                        this.alchCasts++;
                        this.alchFails = 0;
                        if (this.alchCasts % 10 == 0) {
                            Log.info("Alch progress: %d casts, %d s until the next mark roll.",
                                    this.alchCasts, Math.max(0L, (this.nextRollAt - System.currentTimeMillis()) / 1000L));
                        }
                    } else {
                        this.alchFails++;
                        Log.warn(String.format(Locale.ROOT,
                                "Alch gave no xp and the item did not disappear (%d/3). "
                                        + "The server probably does not allow alching noted items.",
                                this.alchFails));
                        if (this.alchFails >= 3) {
                            this.alchWarned = true;
                            Log.warn("Alching disabled; the script keeps waiting without alching.");
                        }
                    }
                    return 180;
                } else {
                    this.alchFails++;
                    Log.warn(String.format(Locale.ROOT,
                            "Alch click failed (%d/3); the item is probably noted or not alchable.",
                            this.alchFails));
                    if (this.alchFails >= 3) {
                        this.alchWarned = true;
                        Log.warn("Alching disabled; the script keeps waiting without alching.");
                    }
                    return 400;
                }
            }
        }

        Wait.sleep((int) Math.min(800L, Math.max(150L, remaining)));
        return 200;
    }

    private void onLapCompleted(long now) {
        this.laps++;
        boolean rollAttempt = now >= this.nextRollAt;
        if (rollAttempt) {
            this.lastRollAt = now;
            this.rollPending = true;
            Log.debug(String.format(Locale.ROOT,
                    "Lap %d completed at %s: roll attempt (2/3 chance of a mark).",
                    this.laps, clockText(now)));
        } else {
            Log.debug(String.format(Locale.ROOT,
                    "Lap %d completed at %s: %d s cooldown left, so no roll.",
                    this.laps, clockText(now), Math.max(0L, (this.nextRollAt - now) / 1000L)));
        }
    }

    // ------------------------------------------------------------------
    // Marks
    // ------------------------------------------------------------------

    private void scanForMarkSpawn() {
        Map<String, Integer> current = collectMarks();

        for (Map.Entry<String, Integer> entry : current.entrySet()) {
            int previous = this.lastMarkSeen.getOrDefault(entry.getKey(), 0);
            if (entry.getValue() > previous) {
                onMarkSpawnDetected();
                break;
            }
        }

        this.lastMarkSeen.clear();
        this.lastMarkSeen.putAll(current);
        this.lastInventoryMarks = marksInInventory();
    }

    private void snapshotMarks() {
        this.lastMarkSeen.clear();
        this.lastMarkSeen.putAll(collectMarks());
    }

    private Map<String, Integer> collectMarks() {
        Map<String, Integer> marks = new HashMap<>();
        for (Object value : GroundItems.all()) {
            if (!(value instanceof GroundItem)) {
                continue;
            }
            GroundItem item = (GroundItem) value;
            if (!isMarkOfGrace(item)) {
                continue;
            }
            WorldPoint p = item.position();
            if (!isCourseArea(p)) {
                continue;
            }
            marks.merge(key(p), Math.max(1, item.quantity()), Integer::sum);
        }
        return marks;
    }

    private void onMarkSpawnDetected() {
        long base = this.rollPending && this.lastRollAt > 0 ? this.lastRollAt : System.currentTimeMillis();
        long next = (base / MINUTE_MS) * MINUTE_MS + COOLDOWN_MS;
        if (next > this.nextRollAt) {
            this.nextRollAt = next;
            this.marksSpawned++;
            this.rollPending = false;
            Log.info("Mark of Grace spawned (total %d this session). Next roll in %s.",
                    this.marksSpawned, remainingText(next));
        }
    }

    private void takeVisibleMark() {
        long now = System.currentTimeMillis();
        if (now - this.lastTakeAt < 600L) {
            return;
        }

        WorldPoint pos = Players.position();
        List<GroundItem> candidates = new ArrayList<>();
        for (Object value : GroundItems.all()) {
            if (!(value instanceof GroundItem)) {
                continue;
            }
            GroundItem item = (GroundItem) value;
            if (!isMarkOfGrace(item)) {
                continue;
            }
            if (item.position().plane() != pos.plane()) {
                continue;
            }
            if (item.position().distanceTo(pos) > 9) {
                continue;
            }
            if (item.position().distanceTo(pos) > 1 && !Collision.isReachable(item.position())) {
                continue;
            }
            candidates.add(item);
        }

        candidates.sort((a, b) -> Integer.compare(a.position().distanceTo(pos), b.position().distanceTo(pos)));

        for (GroundItem item : candidates) {
            int before = marksInInventory();
            this.lastTakeAt = now;
            boolean clicked = item.take() || item.interact("Take");
            if (clicked) {
                Wait.sleepUntil(() -> marksInInventory() > before, 1800);
                int gained = marksInInventory() - before;
                if (gained > 0) {
                    this.marksCollected += gained;
                    this.takeFailures = 0;
                    this.lastInventoryMarks = marksInInventory();
                    Log.info("Picked up a mark at %s (+%d, total in inventory %d).",
                            item.position(), gained, marksInInventory());
                    // Update the ground-item snapshot so picking it up is not
                    // seen as a new spawn.
                    scanForMarkSpawn();
                    return;
                }
            }
            this.takeFailures++;
            Log.debug(String.format(Locale.ROOT,
                    "Could not pick up the mark at %s (%d/5).", item.position(), this.takeFailures));
            if (this.takeFailures >= 5) {
                finish("Could not pick up a Mark of Grace 5 times. Enable Diagnose and check the ground item.");
            }
            return;
        }
    }

    private boolean isMarkOfGrace(GroundItem item) {
        String name = item.name();
        return name != null && name.toLowerCase(Locale.ROOT).contains("mark of grace");
    }

    private boolean isCourseArea(WorldPoint p) {
        return p.x() >= COURSE_MIN_X && p.x() <= COURSE_MAX_X
                && p.y() >= COURSE_MIN_Y && p.y() <= COURSE_MAX_Y;
    }

    private String key(WorldPoint p) {
        return p.x() + ":" + p.y() + ":" + p.plane();
    }

    // ------------------------------------------------------------------
    // Alchemy
    // ------------------------------------------------------------------

    private boolean canAlch() {
        if (this.alchWarned) {
            return false;
        }
        if (this.alchItem == null || this.alchItem.trim().isEmpty()) {
            return false;
        }
        if (!checkAlchSetup(false)) {
            return false;
        }
        if (findAlchItem() == null) {
            return false;
        }
        return Runes.castsLeft(Spell.HIGH_LEVEL_ALCHEMY) > 0;
    }

    /**
     * Finds a non-noted item with the configured name. Noted items cannot be
     * alched; filtering on id here prevents a noted stack from making the cast
     * fail.
     */
    private Item findAlchItem() {
        if (this.alchItem == null || this.alchItem.trim().isEmpty()) {
            return null;
        }
        for (Item item : Inventory.items()) {
            if (item.quantity() <= 0) {
                continue;
            }
            if (Items.isNoted(item.id()) && !this.alchNoted) {
                continue;
            }
            if (item.name() != null && item.name().equalsIgnoreCase(this.alchItem.trim())) {
                return item;
            }
        }
        return null;
    }

    private boolean checkAlchSetup(boolean logAlways) {
        if (this.alchItem == null || this.alchItem.trim().isEmpty()) {
            return false;
        }
        String lower = this.alchItem.toLowerCase(Locale.ROOT);
        if (lower.contains("mark of grace") || lower.contains("graceful")
                || lower.equals("nature rune") || lower.equals("fire rune")) {
            if (logAlways || !this.alchWarned) {
                this.alchWarned = true;
                Log.warn(String.format(Locale.ROOT,
                        "Alch item '%s' is not a safe choice; alching disabled.", this.alchItem));
            }
            return false;
        }
        if (Magic.spellbook() != Magic.Spellbook.STANDARD) {
            if (logAlways || !this.alchWarned) {
                this.alchWarned = true;
                Log.warn("Alching off: you need to be on the standard spellbook.");
            }
            return false;
        }
        if (!Magic.canCast(Spell.HIGH_LEVEL_ALCHEMY)) {
            if (logAlways || !this.alchWarned) {
                this.alchWarned = true;
                Log.warn("Alching off: High Level Alchemy cannot be cast (Magic level, runes or staff missing).");
            }
            return false;
        }
        if (findAlchItem() == null) {
            if (logAlways) {
                Log.warn(String.format(Locale.ROOT,
                        "Alch item '%s' not (unnoted) in the inventory; skipping alching.",
                        this.alchItem));
            }
            return false;
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Position / diagnostics
    // ------------------------------------------------------------------

    private int currentZone() {
        WorldPoint pos = Players.position();
        if (pos == null) {
            return -2;
        }
        if (pos.plane() == 0) {
            return -1;
        }
        for (int i = 0; i < ZONES.length; i++) {
            if (ZONES[i].contains(pos)) {
                return i;
            }
        }
        return -2;
    }

    private int handleUnknownPosition() {
        long now = System.currentTimeMillis();
        if (this.unknownSince == 0L) {
            this.unknownSince = now;
            Log.debug(String.format(Locale.ROOT,
                    "Position %s is not in a known zone; waiting a moment.", Players.position()));
        }
        if (now - this.unknownSince < 5000L) {
            return 250;
        }
        if (Players.position().plane() == 0) {
            return startLap();
        }
        return finish("Player position " + Players.position()
                + " is not in a known Canifis zone. Enable Diagnose and send the log.");
    }

    private int diagnose() {
        long now = System.currentTimeMillis();
        if (now - this.lastDiagAt < 3000L) {
            return 300;
        }
        this.lastDiagAt = now;
        Log.info("DIAGNOSE: position=%s, zone=%d, xp=%d, marks=%d",
                Players.position(), currentZone(), agilityXp(), marksInInventory());
        for (Object value : Objects.query().within(Players.position(), 20).list()) {
            if (!(value instanceof GameObject)) {
                continue;
            }
            GameObject object = (GameObject) value;
            if (object.name() == null) {
                continue;
            }
            String name = object.name().toLowerCase(Locale.ROOT);
            if (name.contains("gap") || name.contains("tree") || name.contains("vault")
                    || name.contains("wall") || name.contains("ledge") || name.contains("beam")
                    || name.contains("rope")) {
                Log.info("  object %s id=%d pos=%s options=%s",
                        object.name(), object.id(), object.position(), object.options());
            }
        }
        for (Object value : GroundItems.all()) {
            if (value instanceof GroundItem) {
                GroundItem item = (GroundItem) value;
                if (isMarkOfGrace(item)) {
                    Log.info("  mark at %s (qty %d, distance %d)",
                            item.position(), item.quantity(), item.position().distanceTo(Players.position()));
                }
            }
        }
        return 400;
    }

    private static WorldArea area(int minX, int minY, int maxX, int maxY, int plane) {
        return new WorldArea(minX, minY, maxX - minX + 1, maxY - minY + 1, plane);
    }

    // ------------------------------------------------------------------
    // Stats / overlay
    // ------------------------------------------------------------------

    private int agilityXp() {
        return Skills.xpOrUnknown(Skill.AGILITY);
    }

    private int level() {
        return Skills.realLevel(Skill.AGILITY);
    }

    private int marksInInventory() {
        return Inventory.quantity(new int[]{MARK_OF_GRACE});
    }

    private int alchStock() {
        if (this.alchItem == null || this.alchItem.trim().isEmpty()) {
            return 0;
        }
        int total = 0;
        for (Item item : Inventory.items()) {
            if (item.quantity() <= 0) {
                continue;
            }
            if (Items.isNoted(item.id()) && !this.alchNoted) {
                continue;
            }
            if (item.name() != null && item.name().equalsIgnoreCase(this.alchItem.trim())) {
                total += item.quantity();
            }
        }
        return total;
    }

    private int notedAlchStock() {
        if (this.alchItem == null || this.alchItem.trim().isEmpty()) {
            return 0;
        }
        int total = 0;
        for (Item item : Inventory.items()) {
            if (item.quantity() <= 0 || !Items.isNoted(item.id())) {
                continue;
            }
            if (item.name() != null && item.name().equalsIgnoreCase(this.alchItem.trim())) {
                total += item.quantity();
            }
        }
        return total;
    }

    private int xpGained() {
        return this.lastXp < 0 || this.startXp < 0 ? 0 : Math.max(0, this.lastXp - this.startXp);
    }

    private int xpPerHour() {
        long elapsed = Math.max(1000L, System.currentTimeMillis() - this.startedAt);
        return (int) ((long) xpGained() * 3600000L / elapsed);
    }

    private long marksPerHour() {
        long elapsed = Math.max(1000L, System.currentTimeMillis() - this.startedAt);
        return (long) ((double) Math.max(0, marksInInventory() - Math.max(0, this.startMarks))
                * 3600000.0 / elapsed);
    }

    private String cooldownText() {
        long now = System.currentTimeMillis();
        if (this.nextRollAt <= now) {
            return "now";
        }
        long sec = (this.nextRollAt - now + 999L) / 1000L;
        return String.format(Locale.ROOT, "in %d:%02d", sec / 60L, sec % 60L);
    }

    private String remainingText(long millis) {
        long sec = Math.max(0L, (millis - System.currentTimeMillis()) / 1000L);
        return String.format(Locale.ROOT, "%d:%02d", sec / 60L, sec % 60L);
    }

    private String clockText(long millis) {
        java.time.LocalTime time = java.time.Instant.ofEpochMilli(millis)
                .atZone(java.time.ZoneId.systemDefault()).toLocalTime();
        return String.format(Locale.ROOT, "%02d:%02d:%02d",
                time.getHour(), time.getMinute(), time.getSecond());
    }

    private String stats() {
        return String.format(Locale.ROOT,
                "%d laps | %d marks in inventory | %d picked up | %d spawns | %d alchs | %d xp | %d xp/h",
                this.laps, marksInInventory(), this.marksCollected, this.marksSpawned,
                this.alchCasts, xpGained(), xpPerHour());
    }

    private int finish(String reason) {
        if (this.phase == Phase.DONE) {
            return -1;
        }
        this.stopReason = reason;
        this.phase = Phase.DONE;
        setStatus("Stopped: " + reason);
        Log.warn(String.format(Locale.ROOT,
                "Canifis Marks + Alch stopped: %s | %s", reason, stats()));
        return -1;
    }

    @Override
    public boolean canBreak() {
        // Do not start a break while an obstacle action is still animating or a mark is being picked up.
        return !Players.isAnimating() && !Players.isMoving() && System.currentTimeMillis() - this.lastTakeAt > 1000L;
    }

    @Override
    public void onStop() {
        if (this.initialized) {
            Log.info("Canifis Marks + Alch finished: %s", stats());
        }
    }

    @Override
    public Overlay overlay() {
        Overlay overlay = new Overlay("Canifis Marks + Alch");
        overlay.row("Phase", this.phase);
        overlay.row("Laps", this.laps + " / " + this.maxLaps);
        overlay.row("Marks", marksInInventory() + " / " + (this.targetMarks > 0 ? this.targetMarks : "?"));
        overlay.row("Picked up", this.marksCollected + " (" + marksPerHour() + "/h)");
        overlay.row("Spawns", this.marksSpawned);
        overlay.row("Cooldown", cooldownText());
        overlay.row("Alchs", this.alchCasts);
        String stockText = alchStock() + " x " + (this.alchItem == null || this.alchItem.isBlank() ? "-" : this.alchItem);
        if (alchStock() <= 0 && notedAlchStock() > 0) {
            stockText += this.alchNoted ? " (noted, option on)" : " (noted, not alchable)";
        }
        overlay.row("Alch stock", stockText);
        overlay.row("Agility", level() + " (" + xpGained() + " xp, " + xpPerHour() + "/h)");
        overlay.row("Status", this.stopReason.isEmpty() ? this.phase.name() : this.stopReason);
        return overlay;
    }
}
