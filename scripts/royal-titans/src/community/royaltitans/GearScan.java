package community.royaltitans;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import djurs.api.AttackStyle;
import djurs.api.Equipment;
import djurs.api.I18n;

/**
 * Turns what you wear and carry into the gear lists. Everything you wear is the melee set; loose items in the
 * inventory are split over ranged, magic and the special weapon by their bonuses.
 */
final class GearScan {
    /** An item with the bonuses we need. {@code special} = melee weapon with a special attack. */
    record Piece(String name, int slot, int melee, int ranged, int magic, boolean special) {}

    record Result(String problem, List<String> melee, List<String> ranged, List<String> magic, String spec, String ammo,
                  List<String> ignored) {}

    private static final int WEAPON = Equipment.Slot.WEAPON.index();
    private static final int AMMO = Equipment.Slot.AMMO.index();

    private GearScan() {
    }

    static Result scan(List<Piece> worn, List<Piece> carried) {
        List<String> melee = new ArrayList<>();
        List<String> ranged = new ArrayList<>();
        List<String> magic = new ArrayList<>();
        List<String> ignored = new ArrayList<>();
        String spec = "";
        String ammo = "";
        Piece weapon = null;
        for (Piece p : worn) {
            if (p.slot() == AMMO) {
                ammo = p.name();
            } else if (p.slot() == WEAPON) {
                weapon = p;
                melee.add(0, p.name()); // the weapon goes first in every list
            } else {
                melee.add(p.name());
            }
        }
        if (weapon == null || style(weapon) != AttackStyle.MELEE) {
            return new Result(I18n.tr("Put on your melee set first%s", weapon == null ? " " + I18n.tr("(you have no weapon equipped)") : " " + I18n.tr("(you are holding %s)",
                    weapon.name())),  melee,  ranged,  magic,  spec,  ammo,  ignored);
        }
        Set<Integer> rangedSlots = new HashSet<>();
        Set<Integer> magicSlots = new HashSet<>();
        for (Piece p : carried) {
            AttackStyle s = style(p);
            if (p.slot() == AMMO || s == null) {
                continue; // loose ammunition, ring of dueling and other teleports
            }
            if (s == AttackStyle.MELEE) {
                if (p.slot() == WEAPON && p.special() && spec.isEmpty()) {
                    spec = p.name();
                } else {
                    ignored.add(p.name());
                }
                continue;
            }
            List<String> list = s == AttackStyle.RANGED ? ranged : magic;
            if (!(s == AttackStyle.RANGED ? rangedSlots : magicSlots).add(p.slot())) {
                ignored.add(p.name()); // already something for this slot
            } else if (p.slot() == WEAPON) {
                list.add(0, p.name());
            } else {
                list.add(p.name());
            }
        }
        return new Result(null,  melee,  ranged,  magic,  spec,  ammo,  ignored);
    }

    /** Null = does not count for the fight. */
    static AttackStyle style(Piece p) {
        String n = p.name().toLowerCase(Locale.ROOT);
        if (n.startsWith("giantsoul amulet") || n.startsWith("ring of dueling")) {
            return null;
        }
        // Void helmets have no attack bonus of their own.
        if (n.startsWith("void ranger helm")) {
            return AttackStyle.RANGED;
        }
        if (n.startsWith("void mage helm")) {
            return AttackStyle.MAGIC;
        }
        if (n.startsWith("void melee helm")) {
            return AttackStyle.MELEE;
        }
        if (p.slot() == WEAPON) {
            // By name, because a battlestaff has more crush than magic.
            AttackStyle byName = AttackStyle.ofWeaponName(p.name());
            if (byName != AttackStyle.MELEE) {
                return byName;
            }
            return p.ranged() > p.melee() && p.ranged() > p.magic() ? AttackStyle.RANGED : AttackStyle.MELEE;
        }
        int best = Math.max(p.melee(), Math.max(p.ranged(), p.magic()));
        if (best <= 0) {
            return null;
        }
        return p.melee() == best ? AttackStyle.MELEE : p.ranged() == best ? AttackStyle.RANGED : AttackStyle.MAGIC;
    }
}