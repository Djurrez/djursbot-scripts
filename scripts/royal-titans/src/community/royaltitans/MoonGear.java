package community.royaltitans;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import djurs.api.Bank;
import djurs.api.Chat;
import djurs.api.Dialogue;
import djurs.api.Equipment;
import djurs.api.I18n;
import djurs.api.Inventory;
import djurs.api.Log;
import djurs.api.Tab;
import djurs.api.Tabs;
import djurs.api.Widgets;
import djurs.api.model.Item;
import djurs.api.model.Npc;
import djurs.api.model.Widget;
import djurs.coords.WorldPoint;
import djurs.script.Wait;

/**
 * Moon gear (Blood = melee, Eclipse = ranged, Blue = magic): reads charges and repairs at Bob in Lumbridge.
 *
 * Each piece has 3000 charges and loses 1 per 90 ticks of combat (45 hours). A repair costs 500 gp per lost
 * charge (wiki: Moon equipment), so repairing early is not more expensive per charge.
 * The dual macuahuitl and the eclipse atlatl do not degrade.
 *
 * Check message: "Your Blood moon helm has 123 charges remaining."
 * Bob's dialogue according to the wiki: "Repair that item: [x] coins." / "Cancel."
 */
final class MoonGear {

    enum Piece {
        HELM(29028, 29047, 29073, "Blood Moon helm"),
        CHESTPLATE(29022, 29043, 29067, "Blood Moon chestplate"),
        TASSETS(29025, 29045, 29070, "Blood Moon tassets"),
        ECLIPSE_HELM(29010, 29035, 29055, "Eclipse Moon helm"),
        ECLIPSE_CHESTPLATE(29004, 29031, 29049, "Eclipse Moon chestplate"),
        ECLIPSE_TASSETS(29007, 29033, 29052, "Eclipse Moon tassets"),
        BLUE_HELM(29019, 29041, 29064, "Blue Moon helm"),
        BLUE_CHESTPLATE(29013, 29037, 29058, "Blue Moon chestplate"),
        BLUE_TASSETS(29016, 29039, 29061, "Blue Moon tassets");

        /** The melee set; without these three pieces the script does not fight. */
        static final List<Piece> BLOOD = List.of(HELM, CHESTPLATE, TASSETS);

        final int fresh;
        final int used;
        final int broken;
        final String label;

        Piece(int fresh, int used, int broken, String label) {
            this.fresh = fresh;
            this.used = used;
            this.broken = broken;
            this.label = label;
        }
    }

    static final int MAX_CHARGES = 3000;
    static final int GP_PER_CHARGE = 500;
    static final int MAX_COST = MAX_CHARGES * GP_PER_CHARGE;
    static final int COINS = 995;
    static final int BOB = 10619;
    static final int MACUAHUITL_ID = 28997;
    static final String MACUAHUITL = "Dual macuahuitl";
    /** Bob's Brilliant Axes, south Lumbridge. */
    static final WorldPoint BOB_TILE = new WorldPoint(3231, 3203, 0);

    private static final int UNKNOWN = -1;
    private static final Pattern CHARGES = Pattern.compile(
            "your (.+?)(?: only)? has ([\\d,]+|one) charges? (?:remaining|left)", Pattern.CASE_INSENSITIVE);
    private static final Pattern COST = Pattern.compile("([\\d,]+) coins", Pattern.CASE_INSENSITIVE);

    /** Last charges read from used pieces. */
    private final Map<Piece, Integer> read = new EnumMap<>(Piece.class);
    private long lastCheck;

    // ------------------------------------------------------------------
    // Charges
    // ------------------------------------------------------------------

    private static boolean has(int id) {
        return Equipment.isWearing(id) || Inventory.contains(id);
    }

    /** Charges of a piece you carry; -1 = not with you or not readable yet. */
    private int charges(Piece p) {
        if (has(p.broken)) {
            return 0;
        }
        if (has(p.used)) {
            return read.getOrDefault(p, UNKNOWN);
        }
        return has(p.fresh) ? MAX_CHARGES : UNKNOWN;
    }

    /** Reads the used pieces when the last reading is older than {@code maxAgeMs}. */
    void refresh(long maxAgeMs, boolean mayUnequip) {
        long now = System.currentTimeMillis();
        if (now - lastCheck < maxAgeMs) {
            return;
        }
        lastCheck = now;
        for (Piece p : Piece.values()) {
            if (has(p.used)) {
                int c = check(p, mayUnequip);
                if (c == UNKNOWN) {
                    Log.warn("[titans] " + I18n.tr("could not read the charges of %s", p.label));
                } else {
                    read.put(p, c);
                    Log.info("[titans] " + I18n.tr("%s: %s/%s charges", p.label, c, MAX_CHARGES));
                }
            }
        }
    }

    /** True when a piece is broken or at/below the limit. */
    boolean due(int threshold) {
        for (Piece p : Piece.values()) {
            int c = charges(p);
            if (c != UNKNOWN && c <= threshold) {
                return true;
            }
        }
        return false;
    }

    String summary() {
        StringBuilder sb = new StringBuilder();
        for (Piece p : Piece.values()) {
            if (has(p.fresh) || has(p.used) || has(p.broken)) {
                int c = charges(p);
                sb.append(sb.length() == 0 ? "" : " / ").append(c == UNKNOWN ? "?" : String.valueOf(c));
            }
        }
        return sb.length() == 0 ? "-" : sb.toString();
    }

    private int check(Piece p, boolean mayUnequip) {
        long since = System.currentTimeMillis();
        Item inv = Inventory.get(p.used);
        if (inv != null) {
            return Inventory.interact(inv, "Check") ? awaitCharges(p, since) : UNKNOWN;
        }
        Widget worn = Tabs.ensureVisible(Tab.EQUIPMENT, () -> checkWidget(p.used));
        if (worn != null && worn.interact("Check")) {
            int c = awaitCharges(p, since);
            if (c != UNKNOWN) {
                return c;
            }
        }
        // No "Check" on the worn piece: take it off for a moment and read it in the inventory.
        if (!mayUnequip || Inventory.isFull() || !Equipment.unequip(p.used)) {
            return UNKNOWN;
        }
        Wait.sleepUntil(() -> Inventory.contains(p.used), 2_000);
        since = System.currentTimeMillis();
        inv = Inventory.get(p.used);
        int c = inv != null && Inventory.interact(inv, "Check") ? awaitCharges(p, since) : UNKNOWN;
        if (!Equipment.equip(p.used)) {
            Equipment.equip(p.used);
        }
        return c;
    }

    /** The clickable equipment slot with this item, if it has "Check". */
    private static Widget checkWidget(int itemId) {
        List<Widget> all = Widgets.group(Equipment.GROUP);
        for (Widget w : all) {
            if (w.itemId() != itemId) {
                continue;
            }
            for (Widget slot : all) {
                if (slot.id() == w.id() && slot.isVisible() && slot.hasAction("Check")) {
                    return slot;
                }
            }
        }
        return null;
    }

    private static int awaitCharges(Piece p, long since) {
        Integer c = Wait.sleepUntilNotNull(() -> parse(p, since), 2_500);
        if (c != null) {
            return c;
        }
        List<String> seen = new ArrayList<>();
        for (Chat.Entry e : Chat.gameMessagesSince(since)) {
            seen.add(e.text());
        }
        Log.warn("[titans] " + I18n.tr("no charges recognised after Check on %s; messages: %s", p.label, seen));
        return UNKNOWN;
    }

    private static Integer parse(Piece p, long since) {
        for (Chat.Entry e : Chat.gameMessagesSince(since)) {
            Matcher m = CHARGES.matcher(e.text().replaceAll("<[^>]*>", ""));
            if (m.find() && m.group(1).trim().equalsIgnoreCase(p.label)) {
                String n = m.group(2);
                return n.equalsIgnoreCase("one") ? 1 : Integer.parseInt(n.replace(",", ""));
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Repairs
    // ------------------------------------------------------------------

    /** All used and broken pieces you carry. */
    List<Piece> toRepair() {
        List<Piece> list = new ArrayList<>();
        for (Piece p : Piece.values()) {
            if (has(p.used) || has(p.broken)) {
                list.add(p);
            }
        }
        return list;
    }

    /** Takes broken pieces from the bank that are in a gear list but not available whole (bank must be open). */
    static boolean brokenInBank(List<String> gear, boolean withdraw) {
        boolean found = false;
        for (Piece p : Piece.values()) {
            boolean wanted = gear.stream().anyMatch(n -> n.equalsIgnoreCase(p.label));
            if (wanted && !has(p.fresh) && !has(p.used) && !has(p.broken)
                    && !Bank.contains(p.fresh, p.used) && Bank.contains(p.broken)) {
                found = true;
                if (withdraw) {
                    Bank.withdrawXAndWait(p.broken, 1);
                }
            }
        }
        return found;
    }

    /** Coins to bring. Unknown charges count as fully worn. */
    int coinsNeeded() {
        int total = 0;
        for (Piece p : toRepair()) {
            int lost = MAX_CHARGES - Math.max(0, charges(p));
            // small margin: charges can still drop between reading and repairing
            total += Math.min(MAX_COST, (lost + 20) * GP_PER_CHARGE);
        }
        return total;
    }

    boolean allKnown() {
        return toRepair().stream().allMatch(p -> charges(p) != UNKNOWN);
    }

    /** Does this name belong to the set (three pieces + weapon)? The script does not fight without those. */
    static boolean isCore(String name) {
        if (name.equalsIgnoreCase(MACUAHUITL)) {
            return true;
        }
        for (Piece p : Piece.BLOOD) {
            if (name.equalsIgnoreCase(p.label)) {
                return true;
            }
        }
        return false;
    }

    /** Is there a broken one of this piece (on you or in the bank)? Then repair instead of buying. */
    static boolean brokenOwned(String name) {
        for (Piece p : Piece.values()) {
            if (name.equalsIgnoreCase(p.label)) {
                return has(p.broken) || Bank.contains(p.broken);
            }
        }
        return false;
    }

    static String[] keepNames() {
        List<String> names = new ArrayList<>(List.of("Rune pouch", "Divine rune pouch", "Rune pouch (l)", "Divine rune pouch (l)", "Coins"));
        for (Piece p : Piece.values()) {
            names.add(p.label);
            names.add(p.label + " (broken)");
        }
        return names.toArray(new String[0]);
    }

    /** Repairs one piece: use the item on Bob, check the price, confirm. */
    boolean repair(Piece p, Npc bob) {
        for (int id : new int[]{p.used, p.broken}) {
            if (Equipment.isWearing(id)) {
                Equipment.unequip(id);
                Wait.sleepUntil(() -> Inventory.contains(id), 2_000);
            }
        }
        Item item = Inventory.get(p.used, p.broken);
        if (item == null) {
            Log.warn("[titans] " + I18n.tr("%s is not in the inventory, cannot repair", p.label));
            return false;
        }
        int freshBefore = Inventory.count(p.fresh);
        int coinsBefore = Inventory.quantity(COINS);
        if (!Inventory.useOn(item, bob)) {
            return false;
        }
        if (!Wait.sleepUntil(Dialogue::isOpen, 8_000)) {
            Log.warn("[titans] " + I18n.tr("Bob does not respond to %s", p.label));
            return false;
        }
        long deadline = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < deadline) {
            if (Inventory.count(p.fresh) > freshBefore) {
                read.remove(p);
                Log.info("[titans] " + I18n.tr("%s repaired for %s gp", p.label, coinsBefore - Inventory.quantity(COINS)));
                return true;
            }
            if (Dialogue.hasOptions()) {
                List<String> opts = Dialogue.options();
                Log.info("[titans] " + I18n.tr("Bob: %s", opts));
                String pick = opts.stream()
                        .filter(o -> o.toLowerCase(Locale.ROOT).contains("repair")).findFirst().orElse(null);
                if (pick == null) {
                    Log.warn("[titans] " + I18n.tr("no repair option at Bob"));
                    return false;
                }
                Matcher m = COST.matcher(pick);
                if (m.find()) {
                    long cost = Long.parseLong(m.group(1).replace(",", ""));
                    if (cost > MAX_COST || cost > Inventory.quantity(COINS)) {
                        Log.warn("[titans] " + I18n.tr("repairing %s costs %s gp, I have %s gp with me (maximum per piece %s)",
                    p.label, cost, Inventory.quantity(COINS), MAX_COST));
                        return false;
                    }
                }
                Dialogue.selectOption(pick);
                Wait.sleepUntil(() -> Inventory.count(p.fresh) > freshBefore || !Dialogue.hasOptions(), 3_000);
            } else if (Dialogue.canContinue()) {
                Log.info("[titans] " + I18n.tr("Bob: %s", Dialogue.text()));
                Dialogue.continueDialog();
            }
            Wait.sleep(300, 600);
        }
        Log.warn("[titans] " + I18n.tr("repairing %s failed (dialogue: %s)", p.label, Dialogue.text()));
        return false;
    }

    /** Puts the whole/used Blood Moon pieces from the inventory back on. */
    static void wearAll() {
        for (Piece p : Piece.BLOOD) {
            for (int id : new int[]{p.fresh, p.used}) {
                if (Inventory.contains(id) && !Equipment.isWearing(p.fresh, p.used)) {
                    Equipment.equip(id);
                }
            }
        }
    }
}
