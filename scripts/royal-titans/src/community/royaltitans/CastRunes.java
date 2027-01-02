package community.royaltitans;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import djurs.api.Runes.Rune;
import djurs.api.Spell;

/** Which spells we cast against elementals and walls, and the runes to bring for them. */
final class CastRunes {
    private CastRunes() {
    }

    /** Runes a staff provides, by name; the API only knows the plain elemental staves. */
    static Set<Rune> staff(String name) {
        Set<Rune> out = EnumSet.noneOf(Rune.class);
        String n = name == null ? "" : name.trim().toLowerCase(Locale.ROOT).replaceFirst(" \\(or\\)$", "");
        if (n.equals("twinflame staff")) {
            out.add(Rune.FIRE);
            out.add(Rune.WATER);
            return out;
        }
        if (n.equals("kodai wand")) {
            out.add(Rune.WATER);
            return out;
        }
        String element = n.startsWith("staff of ") ? n.substring(9)
                : n.endsWith(" battlestaff") ? n.substring(0, n.length() - 12)
                : n.startsWith("mystic ") && n.endsWith(" staff") ? n.substring(7, Math.max(7, n.length() - 6)) : "";
        switch (element) {
            case "air", "dust" -> out.add(Rune.AIR);
            case "water", "mud" -> out.add(Rune.WATER);
            case "fire", "lava" -> out.add(Rune.FIRE);
            case "steam" -> {
                out.add(Rune.FIRE);
                out.add(Rune.WATER);
            }
            case "smoke" -> {
                out.add(Rune.FIRE);
                out.add(Rune.AIR);
            }
            case "mist" -> {
                out.add(Rune.WATER);
                out.add(Rune.AIR);
            }
            default -> { }
        }
        return out;
    }

    /** The Wave for this Magic level, else the Blast, else null. */
    static Spell spell(int magic, boolean water) {
        Spell wave = water ? Spell.WATER_WAVE : Spell.FIRE_WAVE;
        Spell blast = water ? Spell.WATER_BLAST : Spell.FIRE_BLAST;
        return magic >= wave.level() ? wave : magic >= blast.level() ? blast : null;
    }

    /** Runes for this many casts against both elements, without what the staff provides. */
    static Map<Rune, Integer> needed(int magic, String staff, int casts, java.util.function.Function<Spell, Map<Rune, Integer>> cost) {
        Map<Rune, Integer> total = new EnumMap<>(Rune.class);
        for (boolean water : new boolean[]{true, false}) {
            Spell s = spell(magic, water);
            if (s != null) {
                cost.apply(s).forEach((r, n) -> total.merge(r, n * casts, Integer::sum));
            }
        }
        total.keySet().removeAll(staff(staff));
        return total;
    }
}
