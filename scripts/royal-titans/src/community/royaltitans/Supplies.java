package community.royaltitans;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import djurs.api.Food;

/**
 * GE names and item ids for everything the script can buy.
 * Not on the GE (get them yourself): fire cape, fighter torso, dragon defender, barrows gloves,
 * Ava's accumulator, magic shortbow (i), berserker ring (i), dramen staff, rune pouch.
 */
final class Supplies {
    private Supplies() {}

    static final String PRAYER_POTION = "Prayer potion(4)";
    static final String SUPER_RESTORE = "Super restore(4)";
    static final String SUPER_COMBAT = "Super combat potion(4)";
    static final String SUPER_ATTACK = "Super attack(4)";
    static final String SUPER_STRENGTH = "Super strength(4)";
    static final String RANGING = "Ranging potion(4)";

    /** Lower case -> {id, proper name}. */
    private static final Map<String, Object[]> CATALOG = new LinkedHashMap<>();

    private static void add(int id, String name) {
        CATALOG.put(name.toLowerCase(Locale.ROOT), new Object[]{id, name});
    }

    static {
        // potions
        add(2434, PRAYER_POTION);
        add(3024, SUPER_RESTORE);
        add(12695, SUPER_COMBAT);
        add(2436, SUPER_ATTACK);
        add(2440, SUPER_STRENGTH);
        add(2444, RANGING);
        // runes
        add(554, "Fire rune");
        add(555, "Water rune");
        add(556, "Air rune");
        add(560, "Death rune");
        add(565, "Blood rune");
        // teleports
        add(8009, "Falador teleport");
        add(8013, "Teleport to house");
        add(8007, "Varrock teleport");
        add(11741, "Rimmington teleport");
        // ammunition
        add(9242, "Ruby bolts (e)");
        add(21944, "Ruby dragon bolts (e)");
        add(9144, "Runite bolts");
        add(892, "Rune arrow");
        // melee
        add(10828, "Helm of neitiznot");
        add(11978, "Amulet of glory(6)");
        add(1725, "Amulet of strength");
        add(4587, "Dragon scimitar");
        add(4151, "Abyssal whip");
        add(28810, "Zombie axe");
        add(23528, "Sarachnis cudgel");
        add(1215, "Dragon dagger");
        add(11840, "Dragon boots");
        add(4131, "Rune boots");
        add(3105, "Climbing boots");
        add(11118, "Combat bracelet(4)");
        for (MoonGear.Piece p : MoonGear.Piece.values()) {
            add(p.fresh, p.label);
        }
        add(MoonGear.MACUAHUITL_ID, MoonGear.MACUAHUITL);
        add(29577, "Burning claws");
        add(6585, "Amulet of fury");
        add(6737, "Berserker ring");
        // ranged
        add(29000, "Eclipse atlatl");
        add(28991, "Atlatl dart");
        add(9185, "Rune crossbow");
        add(28869, "Hunters' sunlight crossbow");
        add(28878, "Moonlight antler bolts");
        add(11924, "Malediction ward");
        add(2503, "Black d'hide body");
        add(2497, "Black d'hide chaps");
        add(2491, "Black d'hide vambraces");
        // magic
        add(30634, "Twinflame staff");
        add(4089, "Mystic hat");
        add(4091, "Mystic robe top");
        add(4093, "Mystic robe bottom");
        add(1381, "Staff of air");
        add(1383, "Staff of water");
        add(1387, "Staff of fire");
        // food
        for (Food f : Food.values()) {
            int[] ids = f.ids();
            if (ids != null && ids.length > 0 && !CATALOG.containsKey(f.label().toLowerCase(Locale.ROOT))) {
                add(ids[0], f.label());
            }
        }
        // Food.ids()[0] is not always the cooked version; the known fixed values win
        add(385, "Shark");
        add(7946, "Monkfish");
        add(391, "Manta ray");
        add(11936, "Dark crab");
        add(13441, "Anglerfish");
        add(3144, "Cooked karambwan");
        add(379, "Lobster");
        add(373, "Swordfish");
    }

    /** Item id for a GE name, or -1 when the script does not know it. */
    static int id(String name) {
        Object[] e = CATALOG.get(name.trim().toLowerCase(Locale.ROOT));
        return e == null ? -1 : (int) e[0];
    }

    /** The proper name as in the catalogue (capitals), or the input itself. */
    static String canonical(String name) {
        Object[] e = CATALOG.get(name.trim().toLowerCase(Locale.ROOT));
        return e == null ? name.trim() : (String) e[1];
    }
}
