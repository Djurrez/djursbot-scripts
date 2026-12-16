package community.prayerlibationbowl;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntSupplier;

import djurs.api.Bank;
import djurs.api.BankLocation;
import djurs.api.Dialogue;
import djurs.api.GeVisit;
import djurs.api.I18n;
import djurs.api.Inventory;
import djurs.api.Log;
import djurs.api.Npcs;
import djurs.api.Objects;
import djurs.api.Players;
import djurs.api.Prayer;
import djurs.api.Prices;
import djurs.api.Production;
import djurs.api.Quests;
import djurs.api.Skills;
import djurs.api.XpTracker;
import djurs.api.model.GameObject;
import djurs.api.model.Item;
import djurs.api.model.Npc;
import djurs.api.model.Skill;
import djurs.coords.WorldPoint;
import djurs.script.Option;
import djurs.script.Overlay;
import djurs.script.Script;
import djurs.script.ScriptManifest;
import djurs.script.Wait;
import djurs.walker.Walker;

/**
 * Prayer training with blessed bone shards at the libation bowl in the Teomat (Varlamore).
 *
 * Method (OSRS Wiki, Pay-to-play Prayer training):
 *   1. Virilis, next to the exposed altar, un-notes the bones for 10 coins each
 *   2. bless the bones on the exposed altar and break them with a chisel: blessed bone shards
 *   3. when all bones are shards: bank trips with all shards and an inventory of jugs of wine
 *   4. bless the wine, fill the libation bowl (1 jug = 400 shards) and sacrifice the shards
 *   5. restore prayer points at the Shrine of Ralos when they run out
 */
@ScriptManifest(
        name = "Prayer - Libation bowl",
        version = "0.1.1",
        author = "b3scared",
        description = "Prayer 30+: turns bones into blessed bone shards and sacrifices them at the libation bowl in the Teomat, with bank trips and optional GE buying."
)
public class PrayerLibationBowl extends Script {

    // ------------------------------------------------------------------
    // Places (OSRS Wiki map pins)
    // ------------------------------------------------------------------
    private static final WorldPoint AT_ALTAR = new WorldPoint(1432, 3144, 0);
    private static final WorldPoint AT_VIRILIS = new WorldPoint(1442, 3154, 0);
    /** In front of the bowl (1457, 3187), where the game puts you; the south side is behind the wall. */
    private static final WorldPoint AT_BOWL = new WorldPoint(1457, 3188, 0);
    private static final WorldPoint AT_SHRINE = new WorldPoint(1449, 3171, 0);

    private static final int SEARCH_RANGE = 40;
    private static final int REACH = 6;

    // ------------------------------------------------------------------
    // Ids
    // ------------------------------------------------------------------
    private static final int[] BOWL_IDS = {52797, 52798, 53016, 53017};
    private static final int[] ALTAR_IDS = {52799};
    private static final int[] SHRINE_IDS = {52405, 52413};
    private static final int VIRILIS_ID = 13346;

    private static final int SHARDS_ID = 29381;
    private static final int COINS_ID = 995;
    private static final int WINE_ID = 1993;
    private static final int SUNFIRE_WINE_ID = 29382;
    private static final int SPLINTERS_ID = 28924;
    private static final int PESTLE_ID = 233;
    private static final int CHISEL_ID = 1755;
    private static final String SHARDS = "Blessed bone shards";
    private static final String WINE = "Jug of wine";
    private static final String SPLINTERS = "Sunfire splinters";
    private static final String PESTLE = "Pestle and mortar";
    private static final String CHISEL = "Chisel";

    private static final int MIN_PRAYER = 30;
    private static final int SHARDS_PER_WINE = 400;
    private static final int MAX_MISSES = 5;
    private static final int MAX_WALK_FAILURES = 6;
    /** Arrivals or dialogue clicks in a row without any successful action in between. */
    private static final int MAX_WITHOUT_PROGRESS = 20;

    /** Bones that can be blessed. The noted id is id + 1, except where given. */
    public enum BoneType {
        NONE("None", -1, 0),
        BONES("Bones", 526, 4),
        BAT_BONES("Bat bones", 530, 5),
        BIG_BONES("Big bones", 532, 12),
        BABYDRAGON_BONES("Babydragon bones", 534, 24),
        WYRM_BONES("Wyrm bones", 22780, 42),
        DRAGON_BONES("Dragon bones", 536, 58),
        WYVERN_BONES("Wyvern bones", 6812, 58, 6816),
        DRAKE_BONES("Drake bones", 22783, 67),
        LAVA_DRAGON_BONES("Lava dragon bones", 11943, 68),
        HYDRA_BONES("Hydra bones", 22786, 93),
        DAGANNOTH_BONES("Dagannoth bones", 6729, 100),
        SUPERIOR_DRAGON_BONES("Superior dragon bones", 22124, 121);

        final String item;
        final int id;
        final int shards;
        final int noted;

        BoneType(String item, int id, int shards) {
            this(item, id, shards, id + 1);
        }

        BoneType(String item, int id, int shards, int noted) {
            this.item = item;
            this.id = id;
            this.shards = shards;
            this.noted = noted;
        }

        @Override
        public String toString() {
            return this == NONE ? item : item + " (" + shards + " shards)";
        }
    }

    // ------------------------------------------------------------------
    // Options
    // ------------------------------------------------------------------
    @Option(label = "Bones", section = "Bones",
            description = "Which bones to use from the bank (and to buy, if buying is on).")
    BoneType bone1 = BoneType.BIG_BONES;

    @Option(label = "Second type of bones", section = "Bones",
            description = "Another type of bones to use from the bank; None = only the first type.")
    BoneType bone2 = BoneType.NONE;

    @Option(label = "Stop at level", section = "Bones", unit = "lvl", min = 0, max = 99,
            description = "Stop once Prayer reaches this level; 0 = until all bones and shards are used.")
    int stopLevel = 0;

    @Option(label = "Buy bones", section = "Grand Exchange",
            description = "Buy the first type of bones on the Grand Exchange, once per start, when the bank is nearly out of them.")
    boolean buyBones = false;

    @Option(label = "Bones to buy", section = "Grand Exchange", unit = "pcs", min = 1, max = 100000,
            enabledBy = "buyBones=true",
            description = "How many bones to buy.")
    int buyBoneAmount = 500;

    @Option(label = "Buy supplies", section = "Grand Exchange",
            description = "Buy missing jugs of wine, a chisel and (for sunfire wine) splinters and a pestle and mortar.")
    boolean buySupplies = true;

    @Option(label = "Keep coins in bank", section = "Grand Exchange", unit = "gp", min = 0, max = 2_000_000_000,
            description = "Cost limit: nothing is bought when the estimated price would leave fewer coins than this.")
    int coinReserve = 100_000;

    @Option(label = "Use sunfire wine", section = "Wine",
            description = "Add 2 sunfire splinters to each jug: 6 instead of 5 xp per shard.")
    boolean sunfire = false;

    // ------------------------------------------------------------------
    // State
    // ------------------------------------------------------------------
    private enum Phase { BANK, BUY_BONES, BUY_SUPPLIES, TRAIN }

    /** Something to buy on the Grand Exchange. */
    private record Need(int id, String name, int quantity) { }

    private Phase phase;
    private GeVisit visit;
    private final List<Need> needs = new ArrayList<>();
    private boolean bonesBought;
    private boolean suppliesBought;
    private int misses;
    private int walkFailures;
    private int arrivals;
    /** Walk in progress: finished before anything is clicked, because clicks while running tend to miss. */
    private WorldPoint walkTarget;
    private int walkRadius;
    private int dialogClicks;
    private int bonesDone;
    private int wineTrips;
    private int emptyBowl;
    /** The bowl may still hold wine; false = without wine in the inventory go straight to the bank. */
    private boolean bowlLoaded;
    private final XpTracker xp = new XpTracker();

    // An action that repeats by itself (blessing, breaking, sacrificing): followed over several loops.
    private IntSupplier watched;
    private int watchedLast;
    private long watchedChangedAt;
    private int watchedStallMs;

    @Override
    public void onStart() {
        xp.reset();
        phase = hasSupplies() ? Phase.TRAIN : Phase.BANK;
        Log.info(I18n.tr("Started: Prayer %d, bones: %s / %s.", prayerLevel(), bone1, bone2));
    }

    @Override
    public void onStop() {
        Log.info(I18n.tr("Stopped: %d Prayer xp gained.", xp.gained(Skill.PRAYER)));
    }

    @Override
    public Overlay overlay() {
        String st = status();
        return new Overlay("Prayer - Libation bowl")
                .row("Bones broken", bonesDone)
                .row("Shards", Inventory.quantity(SHARDS_ID))
                .row("Wine trips", wineTrips)
                .skills(xp)
                .footer(st == null ? "" : st);
    }

    @Override
    public boolean canBreak() {
        return !Bank.isOpen() && !Dialogue.isOpen() && visit == null;
    }

    @Override
    public int loop() {
        xp.update();
        int level = prayerLevel();
        if (level <= 0 || Players.position() == null) {
            setStatus(I18n.tr("Waiting for the game data"));
            return 1000;
        }
        if (level < MIN_PRAYER) {
            return halt(I18n.tr("Prayer %d is needed for the libation bowl.", MIN_PRAYER));
        }
        if (level < 70 && bones().contains(BoneType.SUPERIOR_DRAGON_BONES)) {
            return halt(I18n.tr("Blessing superior dragon bones needs Prayer 70."));
        }
        if (stopLevel > 0 && level >= stopLevel) {
            return halt(I18n.tr("Reached stop level %d.", stopLevel));
        }
        if (stillBusy()) {
            return 600;
        }
        if (walkTarget != null) {
            return walk(walkTarget, walkRadius);
        }
        return switch (phase) {
            case BUY_BONES, BUY_SUPPLIES -> buy();
            case BANK -> bank();
            case TRAIN -> train();
        };
    }

    // ------------------------------------------------------------------
    // Grand Exchange
    // ------------------------------------------------------------------
    private int buy() {
        if (visit == null) {
            visit = new GeVisit().logPrefix("[Libation bowl] ").ownerKey("prayer-libation-bowl")
                    .retries(3).status(this::setStatus);
            for (Need n : needs) {
                Log.info(I18n.tr("GE: buying %d x %s.", n.quantity(), n.name()));
                visit.buy(n.id(), n.name(), n.quantity());
            }
        }
        if (!visit.done()) {
            visit.step();
            return Wait.reactionMs();
        }
        String failure = visit.failure();
        String skipped = visit.skipped().isEmpty() ? "" : " " + visit.skipped();
        visit = null;
        if (failure != null && !failure.isEmpty()) {
            return halt(I18n.tr("Buying on the GE failed: %s", failure + skipped));
        }
        if (phase == Phase.BUY_BONES) bonesBought = true;
        else suppliesBought = true;
        phase = Phase.BANK;
        return Wait.reactionMs();
    }

    /** Estimated price with a margin, because the offer is usually placed above the guide price. */
    private static long estimate(int id, int quantity) {
        return (long) (Math.max(1, Prices.ge(id)) * 1.25 * quantity);
    }

    // ------------------------------------------------------------------
    // Bank
    // ------------------------------------------------------------------
    private int bank() {
        if (!Quests.isFinished(Quests.Quest.CHILDREN_OF_THE_SUN)) {
            return halt(I18n.tr("The quest Children of the Sun is needed to enter Varlamore."));
        }
        if (bones().isEmpty() && !Bank.isOpen()) {
            setStatus(I18n.tr("No bones chosen: using shards only"));
        }
        if (!Bank.isOpen()) {
            return openBank();
        }
        if (!Inventory.isEmpty() && !Bank.depositInventoryAndWait()) {
            return miss(I18n.tr("Could not empty the inventory"));
        }

        long coins = Bank.quantity(COINS_ID);
        long spendable = coins - coinReserve;

        // Bones are bought once per start, and not while stock of an earlier purchase is left.
        if (buyBones && bone1 != BoneType.NONE && !bonesBought) {
            long stock = inBank(bone1) + Bank.quantity(SHARDS_ID) / bone1.shards;
            if (stock * 20 < buyBoneAmount) {
                int amount = (int) Math.min(buyBoneAmount, Math.max(0, spendable) / Math.max(1, estimate(bone1.id, 1)));
                if (amount <= 0) {
                    return halt(I18n.tr("Not enough coins to buy bones and keep %d in the bank.", coinReserve));
                }
                if (amount < buyBoneAmount) {
                    Log.warn(I18n.tr("Cost limit: buying %d bones instead of %d.", amount, buyBoneAmount));
                }
                needs.clear();
                needs.add(new Need(bone1.id, bone1.item, amount));
                return leaveFor(Phase.BUY_BONES);
            }
            Log.info(I18n.tr("Still stock for about %d x %s: using that first.", stock, bone1.item));
            bonesBought = true;
        }

        int boneCount = 0;
        int bankShards = Bank.quantity(SHARDS_ID);
        int totalShards = bankShards;
        for (BoneType b : bones()) {
            boneCount += inBank(b);
            totalShards += inBank(b) * b.shards;
        }
        if (totalShards == 0) {
            return halt(I18n.tr("Done: no bones or shards left in the bank."));
        }

        // Supplies for all trips in one purchase.
        int winesNeeded = (totalShards + SHARDS_PER_WINE - 1) / SHARDS_PER_WINE;
        if (buySupplies && !suppliesBought) {
            needs.clear();
            if (boneCount > 0) need(CHISEL_ID, CHISEL, 1, 1);
            need(WINE_ID, WINE, winesNeeded, winesNeeded + 3);
            if (sunfire) {
                need(SPLINTERS_ID, SPLINTERS, winesNeeded * 2, winesNeeded * 2 + 6);
                need(PESTLE_ID, PESTLE, 1, 1);
            }
            if (!needs.isEmpty()) {
                long cost = boneCount * 10L + 200;
                for (Need n : needs) cost += estimate(n.id(), n.quantity());
                if (cost > spendable) {
                    return halt(I18n.tr("Supplies cost about %d coins; that leaves fewer than %d in the bank.",
                            cost, coinReserve));
                }
                return leaveFor(Phase.BUY_SUPPLIES);
            }
        }
        return boneCount > 0 ? takeBones(boneCount) : takeWine(winesNeeded, bankShards);
    }

    private void need(int id, String name, int minimum, int target) {
        int have = Bank.quantity(id);
        if (have < minimum) needs.add(new Need(id, name, target - have));
    }

    private int openBank() {
        WorldPoint me = Players.position();
        boolean inVarlamore = me.x() < 1950 && me.y() > 2900 && me.y() < 3400;
        BankLocation loc = inVarlamore
                ? BankLocation.nearest(me, b -> b.name().startsWith("VARLAMORE") && b.requirementsMet())
                : BankLocation.nearest(me);
        if (loc == null) {
            return miss(I18n.tr("No bank found"));
        }
        if (loc.tile().distanceTo(me) > 12) {
            setStatus(I18n.tr("Walking to the bank"));
            return walk(loc.tile(), 4);
        }
        setStatus(I18n.tr("Opening the bank"));
        if (Bank.isOpenBlocked()) {
            return halt(I18n.tr("The bank won't open."));
        }
        if (!Bank.open() || !Wait.sleepUntil(Bank::isOpen, 5000)) {
            return miss(I18n.tr("The bank did not open"));
        }
        return Wait.reactionMs();
    }

    /** All bones first, noted, so the inventory stays free for un-noting. */
    private int takeBones(int boneCount) {
        int coins = boneCount * 10 + 200;
        if (Bank.quantity(CHISEL_ID) == 0) {
            return halt(I18n.tr("There is no chisel in the bank."));
        }
        if (Bank.quantity(COINS_ID) < coins) {
            return halt(I18n.tr("Virilis needs %d coins to un-note the bones.", coins));
        }
        Bank.setWithdrawNoted(true);
        for (BoneType b : bones()) {
            int quantity = inBank(b);
            if (quantity > 0 && !Bank.withdrawXAndWait(b.item, quantity)) {
                Bank.setWithdrawNoted(false);
                return miss(I18n.tr("Could not withdraw %s", b.item));
            }
        }
        Bank.setWithdrawNoted(false);
        if (!Bank.withdrawAndWait(CHISEL, "Withdraw-1")) {
            return miss(I18n.tr("Could not withdraw %s", CHISEL));
        }
        if (!Bank.withdrawXAndWait(COINS_ID, coins)) {
            return miss(I18n.tr("Could not withdraw %s", "Coins"));
        }
        Log.info(I18n.tr("Bones trip: %d bones.", boneCount));
        progress();
        return leaveFor(Phase.TRAIN);
    }

    private int takeWine(int winesNeeded, int shards) {
        boolean sun = sunfire && Bank.quantity(SPLINTERS_ID) >= 2 && Bank.quantity(PESTLE_ID) > 0;
        int wine = Math.min(Math.min(winesNeeded, sun ? 24 : 26), Bank.quantity(WINE_ID));
        if (sun) wine = Math.min(wine, Bank.quantity(SPLINTERS_ID) / 2);
        if (wine <= 0) {
            return halt(I18n.tr("No jugs of wine left; %d shards remain.", shards));
        }
        if (!Bank.withdrawAll(SHARDS) || !Wait.sleepUntil(() -> Inventory.quantity(SHARDS_ID) > 0, 3000)) {
            return miss(I18n.tr("Could not withdraw %s", SHARDS));
        }
        if (sun && (!Bank.withdrawAndWait(PESTLE, "Withdraw-1") || !Bank.withdrawXAndWait(SPLINTERS, wine * 2))) {
            return miss(I18n.tr("Could not withdraw %s", SPLINTERS));
        }
        if (!Bank.withdrawXAndWait(WINE, wine)) {
            return miss(I18n.tr("Could not withdraw %s", WINE));
        }
        wineTrips++;
        Log.info(I18n.tr("Wine trip %d: %d shards, %d jugs.", wineTrips, shards, wine));
        progress();
        return leaveFor(Phase.TRAIN);
    }

    private int leaveFor(Phase next) {
        Bank.close();
        phase = next;
        return Wait.reactionMs();
    }

    private List<BoneType> bones() {
        List<BoneType> out = new ArrayList<>(2);
        if (bone1 != BoneType.NONE) out.add(bone1);
        if (bone2 != BoneType.NONE && bone2 != bone1) out.add(bone2);
        return out;
    }

    private static int inBank(BoneType b) {
        return Bank.quantity(b.id) + Bank.quantity(b.noted);
    }

    private boolean hasSupplies() {
        return Inventory.contains(CHISEL) && (notedBones() > 0 || plainBones() > 0 || blessedBones() > 0)
                || Inventory.quantity(SHARDS_ID) > 0 && plainWine() + blessedWine() > 0;
    }

    // ------------------------------------------------------------------
    // Training
    // ------------------------------------------------------------------
    private int train() {
        if (Bank.isOpen()) {
            Bank.close();
            return Wait.reactionMs();
        }
        if (Dialogue.canContinue() && !Dialogue.hasOptions()) {
            if (++dialogClicks > MAX_WITHOUT_PROGRESS) {
                return halt(I18n.tr("A dialogue does not close."));
            }
            Dialogue.continueDialog();
            return Wait.reactionMs();
        }
        Item jug = Inventory.get("Jug");
        if (jug != null) {
            int before = Inventory.count("Jug");
            if (!Inventory.drop(jug) || !Wait.sleepUntil(() -> Inventory.count("Jug") < before, 2500)) {
                return miss(I18n.tr("Could not drop an empty jug"));
            }
            return Wait.reactionMs();
        }

        int shards = Inventory.quantity(SHARDS_ID);
        if (shards == 0 && notedBones() + plainBones() + blessedBones() == 0) {
            return halt(I18n.tr("Done: all bones and shards are used."));
        }
        if (sunfire && Inventory.quantity(SPLINTERS_ID) >= 2 && Inventory.contains(PESTLE)
                && Inventory.count(WINE_ID) > 0) {
            return makeSunfire();
        }
        if (blessedBones() > 0) return breakBones();
        if (plainBones() > 0 || plainWine() > 0) return bless();
        if (notedBones() > 0) return unnote();
        if (blessedWine() == 0 && !bowlLoaded) {
            Log.info(I18n.tr("%d shards left, out of wine: going to the bank.", shards));
            phase = Phase.BANK;
            return Wait.reactionMs();
        }
        return sacrifice();
    }

    private int makeSunfire() {
        setStatus(I18n.tr("Making sunfire wine"));
        int before = Inventory.count(WINE_ID);
        if (!Inventory.useOn(Inventory.get(SPLINTERS_ID), Inventory.get(WINE_ID))) {
            return miss(I18n.tr("Could not make sunfire wine"));
        }
        Wait.sleepUntil(() -> Inventory.count(WINE_ID) < before || Production.isOpen(), 3000);
        chooseAll();
        if (!Wait.sleepUntil(() -> Inventory.count(WINE_ID) < before, 4000)) {
            return miss(I18n.tr("Could not make sunfire wine"));
        }
        return follow(() -> Inventory.count(WINE_ID), 2500);
    }

    private int unnote() {
        Npc virilis = Npcs.query()
                .where(n -> n.id() == VIRILIS_ID || "Virilis".equals(n.name()))
                .nearest(SEARCH_RANGE);
        if (virilis == null || far(virilis.position())) {
            setStatus(I18n.tr("Walking to %s", "Virilis"));
            return approach("Virilis", virilis == null ? null : virilis.position(), AT_VIRILIS);
        }
        setStatus(I18n.tr("Un-noting bones at Virilis"));
        if (Inventory.quantity(COINS_ID) < 10) {
            return halt(I18n.tr("Out of coins to un-note the bones."));
        }
        int before = plainBones();
        if (!Inventory.useOn(Inventory.get(PrayerLibationBowl::isNotedBone), virilis)) {
            return miss(I18n.tr("Virilis did not un-note the bones"));
        }
        long end = System.currentTimeMillis() + 8000;
        while (System.currentTimeMillis() < end && plainBones() == before) {
            if (Dialogue.hasOptions()) {
                String all = optionAll(Dialogue.options());
                if (all == null) {
                    return miss(I18n.tr("Virilis did not un-note the bones"));
                }
                Dialogue.selectOption(all);
                Wait.sleepUntil(() -> !Dialogue.hasOptions(), 2000);
            } else if (Dialogue.canContinue()) {
                Dialogue.continueDialog();
            }
            Wait.sleepUntil(() -> plainBones() != before || Dialogue.isOpen(), 1200);
        }
        if (plainBones() <= before) {
            return miss(I18n.tr("Virilis did not un-note the bones"));
        }
        progress();
        return Wait.reactionMs();
    }

    private int bless() {
        GameObject altar = findObject(ALTAR_IDS, "exposed altar");
        if (altar == null || far(altar.position())) {
            setStatus(I18n.tr("Walking to %s", "Exposed altar"));
            return approach("Exposed altar", altar == null ? null : altar.position(), AT_ALTAR);
        }
        setStatus(I18n.tr("Blessing"));
        int before = plainBones() + plainWine();
        if (!altar.interact("Bless")) {
            return miss(I18n.tr("Blessing did not work"));
        }
        Wait.sleepUntil(() -> plainBones() + plainWine() < before
                || Production.isOpen() || Dialogue.hasOptions(), 6000);
        chooseAll();
        if (!Wait.sleepUntil(() -> plainBones() + plainWine() < before, 4000)) {
            return miss(I18n.tr("Blessing did not work"));
        }
        return follow(() -> plainBones() + plainWine(), 4000);
    }

    private int breakBones() {
        Item chisel = Inventory.get(CHISEL);
        if (chisel == null) {
            return halt(I18n.tr("The chisel is missing from the inventory."));
        }
        setStatus(I18n.tr("Breaking bones"));
        int before = blessedBones();
        if (!Inventory.useOn(chisel, Inventory.get(PrayerLibationBowl::isBlessedBone))) {
            return miss(I18n.tr("Breaking the bones did not work"));
        }
        Wait.sleepUntil(() -> blessedBones() < before || Production.isOpen(), 4000);
        chooseAll();
        if (!Wait.sleepUntil(() -> blessedBones() < before, 4000)) {
            return miss(I18n.tr("Breaking the bones did not work"));
        }
        bonesDone += before;
        return follow(PrayerLibationBowl::blessedBones, 4000);
    }

    private int sacrifice() {
        if (Prayer.points() < 2) {
            return restorePrayer();
        }
        GameObject bowl = findObject(BOWL_IDS, "libation bowl");
        if (!atBowl()) {
            setStatus(I18n.tr("Walking to %s", "Libation bowl"));
            return walk(AT_BOWL, 1);
        }
        if (bowl == null) {
            return miss(I18n.tr("%s not found", "Libation bowl"));
        }
        int shards = Inventory.quantity(SHARDS_ID);
        setStatus(I18n.tr("Sacrificing shards"));
        if (bowl.interact("Sacrifice")
                && Wait.sleepUntil(() -> Inventory.quantity(SHARDS_ID) < shards || Dialogue.isOpen(), 4000)
                && Inventory.quantity(SHARDS_ID) < shards) {
            return follow(() -> Inventory.quantity(SHARDS_ID), 5000);
        }

        // Nothing sacrificed: the bowl is probably empty, so fill it.
        Item wine = bestBlessedWine();
        if (wine == null) {
            if (++emptyBowl >= 2) {
                emptyBowl = 0;
                bowlLoaded = false;   // train() now goes to the bank
            }
            return 1200;
        }
        bowl = findObject(BOWL_IDS, "libation bowl");
        if (bowl == null) {
            return miss(I18n.tr("%s not found", "Libation bowl"));
        }
        setStatus(I18n.tr("Filling the bowl"));
        int wines = blessedWine();
        boolean clicked = bowl.interact("Fill") || Inventory.useOn(wine, bowl);
        if (!clicked || !Wait.sleepUntil(() -> blessedWine() < wines, 5000)) {
            return miss(I18n.tr("Could not fill the bowl"));
        }
        bowlLoaded = true;
        emptyBowl = 0;
        progress();
        return Wait.reactionMs();
    }

    private int restorePrayer() {
        GameObject shrine = findObject(SHRINE_IDS, "shrine of ralos");
        if (shrine == null || far(shrine.position())) {
            setStatus(I18n.tr("Walking to %s", "Shrine of Ralos"));
            return approach("Shrine of Ralos", shrine == null ? null : shrine.position(), AT_SHRINE);
        }
        setStatus(I18n.tr("Restoring prayer points"));
        int max = prayerLevel();
        if (!shrine.interact("Bask") || !Wait.sleepUntil(() -> Prayer.points() >= max, 8000)) {
            return miss(I18n.tr("Could not restore prayer points"));
        }
        progress();
        return Wait.reactionMs();
    }

    // ------------------------------------------------------------------
    // Actions that repeat by themselves
    // ------------------------------------------------------------------
    /** Follow a count that keeps going down by itself; loop() stays short, so pauses and level-ups get through. */
    private int follow(IntSupplier count, int stallMs) {
        progress();
        watched = count;
        watchedLast = count.getAsInt();
        watchedChangedAt = System.currentTimeMillis();
        watchedStallMs = stallMs;
        return 600;
    }

    private boolean stillBusy() {
        if (watched == null) return false;
        int now = watched.getAsInt();
        if (now != watchedLast) {
            watchedLast = now;
            watchedChangedAt = System.currentTimeMillis();
        }
        if (now <= 0 || Dialogue.isOpen() || System.currentTimeMillis() - watchedChangedAt > watchedStallMs) {
            watched = null;
            return false;
        }
        return true;
    }

    private static void chooseAll() {
        if (Production.isOpen()) {
            List<String> products = Production.products();
            Production.selectQuantity("All");
            if (!products.isEmpty()) Production.make(products.get(0));
        } else if (Dialogue.hasOptions()) {
            String all = optionAll(Dialogue.options());
            if (all != null) Dialogue.selectOption(all);
        }
    }

    private static String optionAll(List<String> options) {
        for (String o : options) {
            String t = Dialogue.normalize(o).toLowerCase(Locale.ROOT);
            if (t.contains("all") || t.contains("bless") || t.contains("yes")) return o;
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Inventory
    // ------------------------------------------------------------------
    private static boolean isNotedBone(Item i) {
        for (BoneType b : BoneType.values()) if (b.id > 0 && i.id() == b.noted) return true;
        return false;
    }

    private static boolean isPlainBone(Item i) {
        for (BoneType b : BoneType.values()) if (b.id > 0 && i.id() == b.id) return true;
        return false;
    }

    private static boolean isBlessedBone(Item i) {
        String n = i.name();
        return n != null && n.startsWith("Blessed ") && n.endsWith("bones");
    }

    private static boolean isBlessedWine(Item i) {
        String n = i.name();
        return n != null && n.startsWith("Jug of blessed");
    }

    private static int notedBones() {
        int total = 0;
        for (Item i : Inventory.items()) if (isNotedBone(i)) total += i.quantity();
        return total;
    }

    private static int plainBones() {
        return Inventory.count(PrayerLibationBowl::isPlainBone);
    }

    private static int blessedBones() {
        return Inventory.count(PrayerLibationBowl::isBlessedBone);
    }

    private static int plainWine() {
        return Inventory.count(WINE_ID) + Inventory.count(SUNFIRE_WINE_ID);
    }

    private static int blessedWine() {
        return Inventory.count(PrayerLibationBowl::isBlessedWine);
    }

    /** Sunfire wine first: more xp per shard. */
    private static Item bestBlessedWine() {
        Item sun = Inventory.get(i -> isBlessedWine(i) && i.name().contains("sunfire"));
        return sun != null ? sun : Inventory.get(PrayerLibationBowl::isBlessedWine);
    }

    // ------------------------------------------------------------------
    // World
    // ------------------------------------------------------------------
    private static GameObject findObject(int[] ids, String name) {
        return Objects.query()
                .where(o -> {
                    for (int id : ids) if (o.id() == id) return true;
                    return o.name() != null && o.name().toLowerCase(Locale.ROOT).contains(name);
                })
                .nearest(SEARCH_RANGE);
    }

    private static boolean atBowl() {
        WorldPoint me = Players.position();
        return me.y() >= AT_BOWL.y() - 1 && me.distanceTo(AT_BOWL) <= 3;
    }

    private static boolean far(WorldPoint p) {
        return p.distanceTo(Players.position()) > REACH;
    }

    /** Walk to the target, or to its known place while it is not in sight; standing there without it is a miss. */
    private int approach(String what, WorldPoint seen, WorldPoint anchor) {
        if (seen == null && anchor.distanceTo(Players.position()) <= 5) {
            return miss(I18n.tr("%s not found", what));
        }
        return walk(seen == null ? anchor : seen, 3);
    }

    private int walk(WorldPoint target, int radius) {
        walkTarget = target;
        walkRadius = radius;
        switch (Walker.step(target, radius)) {
            case MOVING:
                walkFailures = 0;
                return 400;
            case ARRIVED:
                walkTarget = null;
                walkFailures = 0;
                if (++arrivals > MAX_WITHOUT_PROGRESS) {
                    return halt(I18n.tr("Walking does not get close enough to %s.", target));
                }
                return Wait.reactionMs();
            case LOGGED_OUT:
                return 1000;
            default:
                walkTarget = null;
                if (++walkFailures >= MAX_WALK_FAILURES) {
                    return halt(I18n.tr("Could not walk to %s.", target));
                }
                return 1200;
        }
    }

    // ------------------------------------------------------------------
    // Progress and stopping
    // ------------------------------------------------------------------
    private static int prayerLevel() {
        return Skills.realLevel(Skill.PRAYER);
    }

    private void progress() {
        misses = 0;
        arrivals = 0;
        dialogClicks = 0;
        markProgress();
    }

    private int miss(String why) {
        misses++;
        Log.warn(why + " (" + misses + "/" + MAX_MISSES + ")");
        setStatus(why);
        if (misses >= MAX_MISSES) {
            return halt(I18n.tr("Failed too often: %s", why));
        }
        // Wait longer after every miss: the client blocks a target for about 20 seconds after missed clicks.
        return 3000 * misses;
    }

    private int halt(String reason) {
        Log.info(reason);
        setStatus(reason);
        return -1;
    }
}
