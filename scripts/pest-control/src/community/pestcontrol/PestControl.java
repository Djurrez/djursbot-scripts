package community.pestcontrol;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import djurs.api.AttackStyle;
import djurs.api.Bank;
import djurs.api.BankLocation;
import djurs.api.Chat;
import djurs.api.Collision;
import djurs.api.Combat;
import djurs.api.Dialogue;
import djurs.api.Energy;
import djurs.api.Equipment;
import djurs.api.Game;
import djurs.api.I18n;
import djurs.api.Log;
import djurs.api.Npcs;
import djurs.api.Objects;
import djurs.api.Players;
import djurs.api.Prayer;
import djurs.api.PvmCombat;
import djurs.api.Walking;
import djurs.api.WeaponStyles;
import djurs.api.Widgets;
import djurs.api.WorldHopper;
import djurs.api.model.GameObject;
import djurs.api.model.Npc;
import djurs.api.model.Player;
import djurs.api.model.Skill;
import djurs.api.model.Widget;
import djurs.coords.WorldPoint;
import djurs.script.Option;
import djurs.script.Overlay;
import djurs.script.Script;
import djurs.script.ScriptManifest;
import djurs.walker.Walker;

import community.pestcontrol.Plan.Gate;
import community.pestcontrol.Plan.Portal;

/**
 * Pest Control for commendation points.
 *
 * Takes gear for the chosen style from the bank and buys nothing. Dying in a game is safe: you restart on the lander.
 */
@ScriptManifest(name = "Pest Control", version = "0.1.0", author = "b3scared", stuckMinutes = 12,
        description = "Plays Pest Control for Void Knight points with melee, ranged or magic gear from your bank.",
        onDeath = ScriptManifest.DeathPolicy.SCRIPT)
public class PestControl extends Script {

    public enum Boat {
        AUTO, NOVICE, INTERMEDIATE, VETERAN
    }

    @Option(tab = "Goal", section = "Points", label = "Stop at points", unit = "points", min = 10, max = 4000,
            description = "Top 250, robe 250, gloves 150, helms 200 each. A set with one helm is 850.")
    int goal = 850;

    @Option(tab = "Goal", section = "Boat", label = "Boat", description = "AUTO: the highest one your combat level allows.")
    Boat boat = Boat.AUTO;

    @Option(tab = "Goal", section = "Boat", label = "World", min = 0, max = 999,
            description = "344 is the Pest Control world. 0 = stay on the current world.")
    int world = 344;

    @Option(tab = "Goal", section = "Points", label = "Maximum games", unit = "games", min = 1, max = 1000,
            description = "Stops after this many games, also without reaching the points. Limits what you spend on ammunition or runes.")
    int maxGames = 250;

    @Option(tab = "Combat", section = "Style", label = "Combat style",
            description = "With melee the script walks up to the portal. Magic uses autocast.")
    AttackStyle style = AttackStyle.RANGED;

    @Option(tab = "Combat", section = "Style", label = "Use an offensive prayer",
            description = "Your prayer is restored after every game.")
    boolean offensivePrayer = true;

    @Option(tab = "Combat", section = "Activity", label = "Attack monsters below", unit = "%", min = 10, max = 70,
            description = "At 0% you get no points.")
    int activityLow = 40;

    @Option(tab = "Combat", section = "Gates", label = "Close gates behind you",
            description = "Keeps monsters away from the Void Knight. Not when a teammate wants to pass.")
    boolean closeGates = true;

    @Option(tab = "Supplies", section = "Gear", label = "Choose gear for me",
            description = "Takes the best gear for the style from your bank and deposits your inventory. Off = fight with what you wear.")
    boolean autoGear = true;

    @Option(tab = "Supplies", section = "Weapon", label = "Melee weapon", description = "Name as in the bank. Empty = the best one.")
    String meleeWeapon = "";

    @Option(tab = "Supplies", section = "Weapon", label = "Ranged weapon", description = "Name as in the bank. Empty = the best one.")
    String rangedWeapon = "";

    @Option(tab = "Supplies", section = "Weapon", label = "Magic staff", description = "Name as in the bank. Empty = the best one.")
    String magicWeapon = "";

    @Option(tab = "Supplies", section = "Stock", label = "Ammunition",
            description = "Only used with the ranged weapon named above. Empty = the best that fits.")
    String ammoName = "";

    @Option(tab = "Supplies", section = "Stock", label = "Amount to take", unit = "pcs", min = 100, max = 5000,
            description = "This much ammunition, or runes for this many casts. Nearly out = back to the bank.")
    int supply = 1000;

    @Option(tab = "Supplies", section = "Stock", label = "Maximum cost per shot", unit = "gp", min = 1, max = 5000,
            description = "The script does not pick more expensive ammunition or spells. Does not apply to the ammunition named above.")
    int maxPrice = 200;

    private static final int BOAT = 407;
    private static final int BOAT_POINTS = 5;
    private static final int GAME = 408;
    private static final int BAR_FULL = 10;
    private static final int BAR = 12;
    private static final int PORTAL_HP = 21;
    private static final int[] PLANKS = {14315, 25631, 25632};
    private static final int[] LADDERS = {14314, 25629, 25630};
    private static final int[] LEVELS = {40, 70, 100};
    /** Tile on the pier next to each gangplank. */
    private static final WorldPoint[] DOCKS = {
        new WorldPoint(2657, 2639, 0), new WorldPoint(2644, 2644, 0), new WorldPoint(2638, 2653, 0)};
    private static final int FIRST_SPINNER = 1709;
    private static final int LAST_SPINNER = 1713;
    private static final int FIRST_BRAWLER = 1734;
    private static final int LAST_BRAWLER = 1738;
    private static final int FIRST_PEST = 1689;
    /** Attempts per game to close the same gate. */
    private static final int MAX_CLOSE = 3;
    /** Attempts per game to open the same gate. */
    private static final int MAX_OPEN = 10;
    private static final int MAX_LEAVE = 6;

    private boolean inGame;
    private int leaveTries;
    private boolean styleChecked;
    private Gear gear;
    private boolean geared;
    private long boatSince;
    private long gameSince;
    private long chatFrom;
    private int points = -1;
    private int startPoints = -1;
    private int games;
    private int wins;
    private int tries;
    private long startedAt;
    private long worldTried;
    private int worldTries;

    private final List<Portal> drops = new ArrayList<>();
    private final Set<Portal> open = EnumSet.noneOf(Portal.class);
    private final Set<Portal> dead = EnumSet.noneOf(Portal.class);
    private Portal goingTo;
    private boolean recovering;
    private int lowest = 100;
    private long lastWalk;
    private WorldPoint lastStep;
    private long lastGate;
    private final Map<Gate, Integer> closeTries = new EnumMap<>(Gate.class);
    private final Map<Gate, Integer> openTries = new EnumMap<>(Gate.class);
    private long lastFight;
    private long portalGone;
    private int gatesOpened;
    private int gatesClosed;
    private long lastPrayer;
    private long lastRun;
    private long lastAttack;
    private int attackIndex = -1;
    private int attackHp;
    private long attackChanged;
    private int skipIndex = -1;
    private long skipUntil;
    private WorldPoint lastPos;
    private long lastMoved;
    private long lastStuckLog;
    private String lastPlan = "";

    // ------------------------------------------------------------------ life cycle

    @Override
    public void onStart() {
        startedAt = System.currentTimeMillis();
        gear = new Gear(style, switch (style) {
            case MELEE -> meleeWeapon;
            case RANGED -> rangedWeapon;
            case MAGIC -> magicWeapon;
        }, ammoName, supply, maxPrice);
        info(I18n.tr("Goal: %d points", goal));
    }

    @Override
    public boolean canBreak() {
        return !Widgets.isOpen(GAME) && !Widgets.isOpen(BOAT) && super.canBreak();
    }

    @Override
    public Overlay overlay() {
        int gained = points >= 0 && startPoints >= 0 ? points - startPoints : 0;
        return new Overlay("Pest Control")
                .row(I18n.tr("Status"), status())
                .row(I18n.tr("Style"), gear == null ? style.name() : gear.label())
                .row(I18n.tr("Points"), (points < 0 ? "?" : points) + " / " + goal)
                .row(I18n.tr("Gained"), gained + " (" + Overlay.perHour(gained, System.currentTimeMillis() - startedAt) + "/h)")
                .row(I18n.tr("Games"), I18n.tr("%d with points of %d", wins, games));
    }

    @Override
    public int loop() {
        if (!Game.isLoggedIn() || Players.position() == null) {
            return 600;
        }
        if (Widgets.isOpen(GAME)) {
            if (!inGame) {
                begin();
            }
            return play();
        }
        if (inGame) {
            // The game interface can be gone for a moment while loading.
            if (sleepUntil(() -> Widgets.isOpen(GAME), 1500)) {
                return 200;
            }
            finish();
        }
        return Widgets.isOpen(BOAT) ? waitInBoat() : outpost();
    }

    // ------------------------------------------------------------------ outpost and boat

    private int boatIndex() {
        if (boat != Boat.AUTO) {
            return boat.ordinal() - 1;
        }
        Player me = Players.local();
        int level = me == null ? 0 : me.combatLevel();
        return level >= LEVELS[2] ? 2 : level >= LEVELS[1] ? 1 : 0;
    }

    private int outpost() {
        boatSince = 0;
        if (points >= goal) {
            return end(I18n.tr("goal reached: %d points. Buy your rewards from the Void Knight at the outpost", points));
        }
        if (games >= maxGames) {
            return end(I18n.tr("maximum number of games reached (%d)", maxGames));
        }
        Player self = Players.local();
        int b = boatIndex();
        if (self != null && self.combatLevel() > 0 && self.combatLevel() < LEVELS[b]) {
            return end(I18n.tr("combat level %d is too low for this boat (%d)", self.combatLevel(), LEVELS[b]));
        }
        if (!autoGear && far() && Equipment.slot(Equipment.Slot.WEAPON) == null) {
            return end(I18n.tr("no weapon worn: put on your gear first"));
        }
        if (Dialogue.isOpen() && Dialogue.canContinue()) {
            info(I18n.tr("dialogue: %s", Dialogue.text()));
            Dialogue.continueDialog();
            return 600;
        }
        for (Prayer p : new ArrayList<>(Prayer.active())) {
            Prayer.toggle(p, false);
            return 600;
        }
        if (world > 0 && Game.world() != world) {
            long now = System.currentTimeMillis();
            if (now - worldTried < 15_000) {
                return 1000;
            }
            if (++worldTries > 6) {
                return end(I18n.tr("cannot hop to world %d; hop yourself or set World to 0", world));
            }
            worldTried = now;
            setStatus(I18n.tr("Hopping to world %d", world));
            if (!WorldHopper.hopTo(world, "Pest Control")) {
                info(I18n.tr("hopping to world %d failed (%d/6)", world, worldTries));
            }
            return 2000;
        }
        worldTries = 0;
        if (autoGear) {
            if (geared && gear.low()) {
                info(I18n.tr("nearly out of ammunition or runes: back to the bank"));
                geared = false;
            }
            if (!geared) {
                return gearUp();
            }
            if (Bank.isOpen()) {
                Bank.close();
                return 600;
            }
            if (!gear.autocast()) {
                if (gear.rejectStaff()) {
                    geared = false;
                }
                return 1000;
            }
        }
        WorldPoint me = Players.position();
        GameObject plank = Objects.query().withId(PLANKS[b]).nearest();
        if (plank == null || me.distanceTo(plank.position()) > 10) {
            setStatus(I18n.tr("Walking to the boat"));
            Walker.WalkResult r = Walker.walkTo(DOCKS[b], 3, Walker.config(), 600_000);
            if (r == Walker.WalkResult.ARRIVED) {
                return plank == null ? retry(I18n.tr("find the gangplank"), 1500) : 400;
            }
            return retry(I18n.tr("walk to the boat. Go to the Void Knights' Outpost yourself (squire in Port Sarim)"), 1500);
        }
        setStatus(I18n.tr("Boarding"));
        String option = plank.options().stream().filter(o -> o != null && !o.isBlank()).findFirst().orElse("Cross");
        if (!plank.interact(option) || !sleepUntil(() -> Widgets.isOpen(BOAT) || Widgets.isOpen(GAME), 7000)) {
            return retry(I18n.tr("board the boat"), 1200);
        }
        tries = 0;
        markProgress();
        return 600;
    }

    /** Go to the bank and put on the gear for the chosen style. */
    private int gearUp() {
        if (!Bank.isOpen()) {
            WorldPoint me = Players.position();
            BankLocation bank = BankLocation.nearestByPath(me, true);
            if (bank == null) {
                bank = BankLocation.PEST_CONTROL;
            }
            if (me.distanceTo(bank.tile()) > 6) {
                setStatus(I18n.tr("Walking to the bank"));
                Walker.WalkResult r = Walker.walkTo(bank.tile(), 4, Walker.config(), 600_000);
                return r == Walker.WalkResult.ARRIVED ? 600 : retry(I18n.tr("walk to the bank"), 1500);
            }
            setStatus(I18n.tr("Opening the bank"));
            Bank.open();
            return sleepUntil(Bank::isOpen, 5000) ? 300 : retry(I18n.tr("open the bank"), 1200);
        }
        setStatus(I18n.tr("Putting on gear"));
        String problem = gear.equip();
        if (problem != null) {
            return Bank.isOpen() ? end(problem) : retry(I18n.tr("take the gear, the bank closed"), 1200);
        }
        Bank.close();
        geared = true;
        styleChecked = false;
        tries = 0;
        markProgress();
        return 600;
    }

    private int leaveBoat(String why) {
        setStatus(why);
        if (++leaveTries > MAX_LEAVE) {
            return end(I18n.tr("cannot leave the boat"));
        }
        GameObject ladder = Objects.query().withId(LADDERS).nearest();
        if (ladder != null && !ladder.options().isEmpty()) {
            ladder.interact(ladder.options().stream().filter(o -> o != null && !o.isBlank())
                    .findFirst().orElse("Climb"));
        }
        sleepUntil(() -> !Widgets.isOpen(BOAT), 4000);
        return 1200;
    }

    private int waitInBoat() {
        long now = System.currentTimeMillis();
        if (boatSince == 0) {
            boatSince = now;
            leaveTries = 0;
            sleepUntil(() -> boatPoints() >= 0, 2500);
        }
        int read = boatPoints();
        if (read >= 0 && read != points) {
            if (startPoints < 0) {
                startPoints = read;
            } else if (read > points) {
                wins++;
            }
            info(I18n.tr("points: %d (was %d)", read, points));
            points = read;
        }
        if (points >= goal) {
            return leaveBoat(I18n.tr("Goal reached, leaving the boat"));
        }
        if (autoGear && !geared) {
            // The script was started on the boat: gear up first.
            return leaveBoat(I18n.tr("Leaving the boat to get gear"));
        }
        setStatus(I18n.tr("Waiting for departure"));
        if (now - boatSince > 15 * 60_000L) {
            return end(I18n.tr("15 minutes on the boat without a start: too few players on world %d", Game.world()));
        }
        markProgress();
        return 500;
    }

    private static int boatPoints() {
        Widget w = Widgets.get(BOAT, BOAT_POINTS);
        return w == null ? -1 : Plan.number(w.plainText());
    }

    private int retry(String what, int ms) {
        if (++tries >= 6) {
            return end(I18n.tr("failed 6 times: %s", what));
        }
        info(I18n.tr("retrying (%d/6): %s", tries, what));
        return ms;
    }

    // ------------------------------------------------------------------ game

    private void begin() {
        inGame = true;
        boatSince = 0;
        games++;
        tries = 0;
        gameSince = lastMoved = System.currentTimeMillis();
        chatFrom = gameSince - 2000;
        drops.clear();
        open.clear();
        dead.clear();
        closeTries.clear();
        openTries.clear();
        lastGate = lastFight = portalGone = 0;
        gatesOpened = gatesClosed = 0;
        goingTo = null;
        recovering = false;
        lowest = 100;
        attackIndex = skipIndex = -1;
        lastStep = null;
        lastPlan = "";
        info(I18n.tr("game %d started", games));
        markProgress();
    }

    private void finish() {
        inGame = false;
        long s = (System.currentTimeMillis() - gameSince) / 1000;
        info(I18n.tr("game %d over after %d s, portals destroyed %s, order %s, lowest activity %d%%, gates opened %d closed %d",
                games, s, dead, drops, lowest, gatesOpened, gatesClosed));
        for (Chat.Entry e : Chat.gameMessagesSince(System.currentTimeMillis() - 15_000)) {
            Log.debug("[pest] message: " + e.text());
        }
        markProgress();
    }

    private int play() {
        long now = System.currentTimeMillis();
        WorldPoint me = Players.position();
        if (!me.equals(lastPos)) {
            lastPos = me;
            lastMoved = now;
        }
        readPortals(now);
        int activity = activity();
        if (activity >= 0) {
            lowest = Math.min(lowest, activity);
            if (activity < activityLow) {
                recovering = true;
            } else if (activity >= Math.min(95, activityLow + 30)) {
                recovering = false;
            }
        }
        if (!Combat.isAutoRetaliateOn()) {
            Combat.setAutoRetaliate(true);
            return 600;
        }
        if (style != AttackStyle.MAGIC && !styleChecked) {
            styleChecked = true;
            if (style == AttackStyle.RANGED) {
                WeaponStyles.ensure(Set.of(Skill.RANGED, Skill.HITPOINTS), Skill.RANGED, true);
            } else {
                WeaponStyles.ensure(Set.of(Skill.ATTACK, Skill.STRENGTH, Skill.HITPOINTS), Skill.STRENGTH, true);
            }
            return 300;
        }
        if (now - lastRun > 5000) {
            lastRun = now;
            Energy.ensureRun(20);
        }
        int x = me.x() & 63;
        int y = me.y() & 63;

        Set<Portal> targets = EnumSet.noneOf(Portal.class);
        targets.addAll(open);
        targets.removeAll(dead);
        boolean attackable = !targets.isEmpty();
        if (!attackable) {
            targets.addAll(Plan.next(drops));
            targets.removeAll(dead);
        }
        Portal before = goingTo;
        goingTo = Plan.nearest(x, y, targets, goingTo);
        if (goingTo == null) {
            return fightNearby(now, I18n.tr("no portal left")) ? 300 : 500;
        }
        if (before != goingTo) {
            attackIndex = -1;
        }
        plan(attackable ? I18n.tr("attack %s", goingTo.label()) : I18n.tr("wait at %s", goingTo.label()));

        Npc portal = portalNpc(goingTo);
        int reach = far() ? 7 : 2;
        // Portals are three tiles wide; the position is the corner.
        boolean near = portal != null && me.distanceTo(portal.position()) <= reach + 1;
        if (near && offensivePrayer && prayers(now)) {
            return 300;
        }
        if (attackable && near && !Plan.inside(x, y)) {
            Npc spinner = spinner(portal.position());
            Npc target = spinner != null ? spinner : portal;
            setStatus(spinner != null ? I18n.tr("Spinner at %s", goingTo.label())
                    : I18n.tr("Portal %s", goingTo.label()));
            if (hit(target, now)) {
                lastFight = now;
                return 300;
            }
        }
        if (recovering && fightNearby(now, I18n.tr("activity %d%%", activity))) {
            lastFight = now;
            return 300;
        }
        // Inside the fence we are not there yet, even with the portal close by: go through the gate first.
        boolean arrived = !Plan.inside(x, y)
                && Math.max(Math.abs(x - goingTo.x), Math.abs(y - goingTo.y)) <= reach + 2;
        if (!attackable && arrived) {
            lastFight = now;
            // The east and west gates are so close to the portal that we already wait here: a good moment to close.
            if (closeBehind(me, x, y, List.of(), now)) {
                return 300;
            }
            return fightNearby(now, I18n.tr("waiting for the shield of %s", goingTo.label())) ? 300 : 400;
        }
        // We are there and the portal is gone: the interface lags a little behind.
        if (attackable && portal == null && arrived) {
            if (portalGone == 0) {
                portalGone = now;
            }
            if (now - portalGone > 6000) {
                portalGone = 0;
                dead.add(goingTo);
                info(I18n.tr("portal gone, so destroyed: %s", goingTo.label()));
            }
            lastFight = now;
            return fightNearby(now, I18n.tr("portal just destroyed")) ? 300 : 400;
        }
        portalGone = 0;
        setStatus(I18n.tr("Walking to %s", goingTo.label()));
        travel(me, x, y, now);
        // Not moved for a while: usually a brawler or a closed gate is in the way.
        if (now - Math.max(lastMoved, lastFight) > 7000) {
            if (now - lastStuckLog > 10_000) {
                lastStuckLog = now;
                info(I18n.tr("stuck at %d,%d on the way to %s, fighting what is there", x, y, goingTo.label()));
            }
            fightNearby(now, I18n.tr("stuck on the way"));
        }
        return 300;
    }

    /** Shield messages from the chat, dead portals from the interface, and what we see ourselves. */
    private void readPortals(long now) {
        for (Chat.Entry e : Chat.gameMessagesSince(chatFrom)) {
            Portal p = Plan.dropped(e.text());
            if (p != null && !drops.contains(p)) {
                drops.add(p);
                open.add(p);
                info(I18n.tr("shield down: %s", p.label()));
            }
        }
        for (Portal p : Portal.values()) {
            Widget hp = Widgets.get(GAME, PORTAL_HP + p.ordinal());
            if (hp != null && "0".equals(hp.plainText().trim()) && dead.add(p)) {
                info(I18n.tr("portal destroyed: %s", p.label()));
                markProgress();
            }
        }
        // All shields are down after 1:45; this also covers a missed message.
        if (now - gameSince > 115_000 && open.size() < 4) {
            open.addAll(EnumSet.allOf(Portal.class));
        }
        for (Npc n : Npcs.all()) {
            Portal p = Portal.ofNpc(n.id());
            if (p == null) {
                continue;
            }
            if (Portal.shieldedNpc(n.id())) {
                if (!drops.contains(p)) {
                    open.remove(p);
                }
            } else if (open.add(p)) {
                info(I18n.tr("saw a portal without shield: %s", p.label()));
            }
        }
    }

    private static Npc portalNpc(Portal p) {
        return Npcs.query().where(n -> Portal.ofNpc(n.id()) == p && !n.isDead()).nearest();
    }

    private static Npc spinner(WorldPoint portal) {
        return Npcs.query().where(n -> n.id() >= FIRST_SPINNER && n.id() <= LAST_SPINNER && !n.isDead()
                && n.position().distanceTo(portal) <= 5).nearest();
    }

    /** The activity bar as a percentage of its full width; -1 when it cannot be read. */
    private static int activity() {
        int full = width(BAR_FULL);
        int now = width(BAR);
        return full <= 0 || now < 0 ? -1 : Math.min(100, Math.round(100f * now / full));
    }

    private static int width(int child) {
        for (Widget w : Widgets.children(GAME, child)) {
            if (w.dynamicIndex() == 0) {
                return w.width();
            }
        }
        return -1;
    }

    private boolean prayers(long now) {
        if (now - lastPrayer < 1500 || Prayer.points() <= 0) {
            return false;
        }
        for (Prayer p : Prayer.bestOffensive(style)) {
            if (!Prayer.isActive(p)) {
                lastPrayer = now;
                Prayer.toggle(p, true);
                return true;
            }
        }
        return false;
    }

    private boolean fightNearby(long now, String why) {
        int reach = far() ? 9 : 7;
        Npc current = PvmCombat.target();
        Npc target = current != null && !current.isDead() && current.id() >= FIRST_PEST && current.id() <= LAST_BRAWLER
                && current.index() != skipIndex ? current : null;
        if (target == null) {
            // Brawlers have a lot of hitpoints: only when nothing else is there.
            target = pest(reach, false);
            if (target == null) {
                target = pest(reach, true);
            }
        }
        if (target == null) {
            return false;
        }
        setStatus(I18n.tr("Fighting %s (%s)", target.name(), why));
        return hit(target, now);
    }

    private Npc pest(int reach, boolean brawlers) {
        long now = System.currentTimeMillis();
        return Npcs.query().withOption("Attack").within(reach)
                .where(n -> n.id() >= FIRST_PEST && n.id() <= LAST_BRAWLER && !n.isDead()
                        && (n.id() >= FIRST_BRAWLER) == brawlers
                        && (n.index() != skipIndex || now > skipUntil))
                .nearestReachable();
    }

    /** One click per target, and only again when we no longer attack it. */
    private boolean hit(Npc target, long now) {
        if (target.index() == skipIndex && now < skipUntil) {
            return false;
        }
        boolean same = target.index() == attackIndex;
        if (!same || target.healthPercent() != attackHp) {
            attackIndex = target.index();
            attackHp = target.healthPercent();
            attackChanged = now;
        }
        Npc current = PvmCombat.target();
        boolean busy = current != null && current.index() == target.index();
        // Others damage the portal too, so only no change at all counts as failed.
        if (now - attackChanged > 20_000) {
            info(I18n.tr("no damage on %s, trying something else", target.name()));
            skipIndex = target.index();
            skipUntil = now + 12_000;
            attackIndex = -1;
            return false;
        }
        if (busy || now - lastAttack < (same ? 4000 : 900)) {
            return true;
        }
        lastAttack = now;
        lastStep = null;
        if (!target.interact("Attack")) {
            walk(target.position(), now);
        }
        return true;
    }

    // ------------------------------------------------------------------ walking on the island

    private void travel(WorldPoint me, int x, int y, long now) {
        // With an open or destroyed gate there is a normal route.
        WorldPoint to = null;
        List<WorldPoint> path = null;
        for (int back = 0; back <= 6 && to == null; back += 3) {
            WorldPoint t = tile(me, Plan.staging(goingTo, back));
            path = Collision.path(me, t, true);
            if (path != null && !path.isEmpty()) {
                to = t;
            }
        }
        if (!Plan.inside(x, y)) {
            if (to != null && closeBehind(me, x, y, path, now)) {
                return;
            }
            walk(to != null ? to : tile(me, Plan.waypoint(x, y, goingTo)), now);
            return;
        }
        Gate gate = Plan.gateFor(x, y, goingTo);
        GameObject closed = leaf(me, gate, false);
        // An open gate on the wrong side can be a long detour: then open the right one ourselves.
        if (to != null && (closed == null || path.size() <= Plan.travel(x, y, goingTo) + 10)) {
            walk(to, now);
        } else if (closed == null) {
            walk(tile(me, Plan.waypoint(x, y, goingTo)), now);
        } else if (me.distanceTo(closed.position()) > 4) {
            walk(tile(me, gate.inner), now);
        } else {
            openGate(gate, closed, now);
        }
    }

    /** A door of this gate that is closed now (or open); null when there is none. */
    private static GameObject leaf(WorldPoint me, Gate gate, boolean opened) {
        return Objects.query().withOption(opened ? "Close" : "Open")
                .within(tile(me, opened ? gate.opened : gate.closed), 1)
                .where(o -> Plan.workingGate(o.id())).nearest();
    }

    /** Is there still a door with this option on this tile? Not after a successful click. */
    private static boolean still(WorldPoint at, String option) {
        return Objects.query().withOption(option).at(at).where(o -> Plan.workingGate(o.id())).exists();
    }

    private void openGate(Gate gate, GameObject door, long now) {
        int tried = openTries.getOrDefault(gate, 0);
        if (now - lastGate < 1200 || tried >= MAX_OPEN) {
            return;
        }
        openTries.put(gate, tried + 1);
        setStatus(I18n.tr("Opening the %s gate", gate.label()));
        // Someone who is closer opens it. Clicking too only costs time.
        if (someoneCloser(door.position()) && sleepUntil(() -> !still(door.position(), "Open"), 1200)) {
            gateDone(I18n.tr("open"), gate, I18n.tr("done by someone else"));
            return;
        }
        boolean clicked = door.interact("Open");
        // Wait until it is really open: looking too early caused seconds of pointless clicking.
        boolean done = clicked ? sleepUntil(() -> !still(door.position(), "Open"), 3000)
                : !still(door.position(), "Open");
        if (clicked && done) {
            gatesOpened++;
        }
        gateDone(I18n.tr("open"), gate, result(clicked, done));
    }

    /** Closes a gate we just passed, as long as nobody else wants to pass. True when it clicked. */
    private boolean closeBehind(WorldPoint me, int x, int y, List<WorldPoint> path, long now) {
        if (!closeGates || recovering || now - lastGate < 1200) {
            return false;
        }
        for (Gate gate : Gate.values()) {
            int tried = closeTries.getOrDefault(gate, 0);
            if (tried >= MAX_CLOSE || !gate.passed(x, y) || Plan.distance(x, y, gate.opened) > 4) {
                continue;
            }
            GameObject door = leaf(me, gate, true);
            // If our own route still crosses the middle, we need the gate ourselves.
            if (door == null || path.stream().anyMatch(t -> Plan.inside(t.x() & 63, t.y() & 63))
                    || someoneAt(me, gate)) {
                continue;
            }
            closeTries.put(gate, tried + 1);
            setStatus(I18n.tr("Closing the %s gate", gate.label()));
            boolean clicked = door.interact("Close");
            boolean done = clicked && sleepUntil(() -> !still(door.position(), "Close"), 2500);
            if (done) {
                gatesClosed++;
            }
            gateDone(I18n.tr("closed"), gate, result(clicked, done));
            return true;
        }
        return false;
    }

    /** Teammate in the gate or just behind it on the inside. */
    private static boolean someoneAt(WorldPoint me, Gate gate) {
        Player self = Players.local();
        WorldPoint inner = tile(me, gate.inner);
        WorldPoint opened = tile(me, gate.opened);
        return Players.query().where(p -> (self == null || p.index() != self.index())
                && (p.position().distanceTo(opened) <= 1 || p.position().distanceTo(inner) <= 5
                        && Plan.inside(p.position().x() & 63, p.position().y() & 63))).exists();
    }

    /** Is a teammate at least as close to the door as we are? */
    private static boolean someoneCloser(WorldPoint door) {
        Player self = Players.local();
        WorldPoint me = Players.position();
        int mine = me == null ? 0 : me.distanceTo(door);
        return Players.query().where(p -> (self == null || p.index() != self.index())
                && p.position().distanceTo(door) <= mine).exists();
    }

    private static String result(boolean clicked, boolean done) {
        return clicked ? done ? I18n.tr("done") : I18n.tr("clicked, nothing changed")
                : done ? I18n.tr("done by someone else") : I18n.tr("click failed");
    }

    private void gateDone(String what, Gate gate, String result) {
        info(I18n.tr("%s gate %s: %s", gate.label(), what, result));
        lastGate = System.currentTimeMillis();
        // Keep walking right away.
        lastStep = null;
        lastWalk = 0;
    }

    private void walk(WorldPoint to, long now) {
        WorldPoint me = Players.position();
        boolean underway = lastStep != null && me != null && me.distanceTo(lastStep) > 3 && now - lastMoved < 1500;
        if (now - lastWalk < (underway ? 5000 : 1500)) {
            return;
        }
        lastWalk = now;
        attackIndex = -1;
        lastStep = Walking.walkToward(to);
    }

    /** Island coordinate to world tile, in the region we are in. */
    private static WorldPoint tile(WorldPoint me, int[] local) {
        return new WorldPoint((me.x() & ~63) + local[0], (me.y() & ~63) + local[1], me.plane());
    }

    // ------------------------------------------------------------------ helpers

    /** Do we fight from a distance? */
    private boolean far() {
        return style != AttackStyle.MELEE;
    }

    private void plan(String text) {
        if (!text.equals(lastPlan)) {
            lastPlan = text;
            info(I18n.tr("plan: %s", text));
        }
    }

    private int end(String why) {
        Log.warn("[pest] " + I18n.tr("Stopped: %s", why));
        setStatus(I18n.tr("Stopped: %s", why));
        stop();
        return -1;
    }

    private static void info(String text) {
        Log.info("[pest] " + text);
    }
}
