package community.pestcontrol;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import djurs.api.AttackStyle;
import djurs.api.Bank;
import djurs.api.Equipment;
import djurs.api.GearPlan;
import djurs.api.I18n;
import djurs.api.Inventory;
import djurs.api.Log;
import djurs.api.Magic;
import djurs.api.MagicCombat;
import djurs.api.Prices;
import djurs.api.Ranged;
import djurs.api.Runes;
import djurs.api.Skills;
import djurs.api.Spell;
import djurs.api.model.Item;
import djurs.api.model.Skill;
import djurs.script.Wait;

/** Takes gear, ammunition and runes for a combat style from the bank and puts them on. */
final class Gear {
    /** Plenty for a whole game. */
    static final int MIN_SUPPLY = 80;
    /** From strong to weak. */
    static final List<Spell> SPELLS = List.of(
            Spell.FIRE_SURGE, Spell.EARTH_SURGE, Spell.WATER_SURGE, Spell.WIND_SURGE,
            Spell.FIRE_WAVE, Spell.EARTH_WAVE, Spell.WATER_WAVE, Spell.WIND_WAVE,
            Spell.FIRE_BLAST, Spell.EARTH_BLAST, Spell.WATER_BLAST, Spell.WIND_BLAST,
            Spell.FIRE_BOLT, Spell.EARTH_BOLT, Spell.WATER_BOLT, Spell.WIND_BOLT,
            Spell.FIRE_STRIKE, Spell.EARTH_STRIKE, Spell.WATER_STRIKE, Spell.WIND_STRIKE);
    /** Assembler, accumulator, attractor. */
    private static final int[] AVAS = {22109, 10499, 10498};

    private final AttackStyle style;
    private final String weaponName;
    private final String ammoName;
    private final int supply;
    private final int maxPrice;
    /** Staves that cannot autocast our spell. */
    private final Set<Integer> badStaffs = new HashSet<>();
    private Spell spell;
    private int autocastFails;

    Gear(AttackStyle style, String weaponName, String ammoName, int supply, int maxPrice) {
        this.style = style;
        this.weaponName = weaponName.trim();
        this.ammoName = ammoName.trim();
        this.supply = supply;
        this.maxPrice = maxPrice;
    }

    String label() {
        return spell == null ? style.name().toLowerCase(Locale.ROOT) : "magic, " + spell.displayName();
    }

    /** With the bank open: take and wear everything. Returns the reason when that is not possible. */
    String equip() {
        if (style == AttackStyle.MAGIC && Magic.spellbook() != Magic.Spellbook.STANDARD) {
            return I18n.tr("magic only works with the standard spellbook");
        }
        emptyInventory();
        Item bad = Equipment.slot(Equipment.Slot.WEAPON);
        if (bad != null && badStaffs.contains(bad.id())) {
            // What you wear counts in the plan, so take it off first.
            Bank.depositEquipped(bad.id());
            Wait.sleepUntil(() -> !Equipment.isWearing(bad.id()), 2500);
        }
        wear();
        Item weapon = Equipment.slot(Equipment.Slot.WEAPON);
        if (weapon == null || badStaffs.contains(weapon.id())) {
            return I18n.tr("no usable weapon found for %s", label());
        }
        // The weapon type can lag a tick behind.
        if (!Wait.sleepUntil(() -> (style == AttackStyle.RANGED) == Ranged.isRangedWeapon(), 2000)) {
            return I18n.tr("no weapon found for %s, now wearing: %s", label(), weapon.name());
        }
        // Old gear back into the bank, so there is room for runes.
        emptyInventory();
        if (style == AttackStyle.MAGIC) {
            String problem = runes();
            if (problem != null) {
                return problem;
            }
        }
        Log.info("[pest] " + I18n.tr("gear (%s): %s", label(), Equipment.items().stream().map(Item::name).toList()));
        return low() ? I18n.tr("not enough ammunition or runes for a game (at least %d)", MIN_SUPPLY) : null;
    }

    /** Not enough ammunition or runes left for a whole game. */
    boolean low() {
        return switch (style) {
            case RANGED -> Ranged.ammoCount() >= 0 && Ranged.ammoCount() < MIN_SUPPLY;
            case MAGIC -> spell == null || Runes.castsLeft(spell) < MIN_SUPPLY;
            case MELEE -> false;
        };
    }

    /** Autocast ready? If not, try to set it. After three failures this staff is rejected. */
    boolean autocast() {
        if (style != AttackStyle.MAGIC || MagicCombat.isAutocasting(spell) || MagicCombat.setAutocast(spell)) {
            autocastFails = 0;
            return true;
        }
        autocastFails++;
        return false;
    }

    /** True when another staff is needed. */
    boolean rejectStaff() {
        Item staff = Equipment.slot(Equipment.Slot.WEAPON);
        if (autocastFails < 3 || staff == null) {
            return false;
        }
        autocastFails = 0;
        badStaffs.add(staff.id());
        Log.warn("[pest] " + I18n.tr("%s cannot autocast %s, looking for another staff", staff.name(), spell.displayName()));
        return true;
    }

    private static void emptyInventory() {
        if (!Inventory.isEmpty() && !Bank.depositInventoryAndWait()) {
            Log.warn("[pest] " + I18n.tr("could not empty the inventory completely"));
        }
    }

    private void wear() {
        List<GearPlan.Required> must = new ArrayList<>();
        Item named = weaponName.isEmpty() ? null : owned(weaponName);
        if (named != null && !badStaffs.contains(named.id())) {
            must.add(GearPlan.require(Equipment.Slot.WEAPON, named.id()));
        } else if (!weaponName.isEmpty()) {
            Log.warn("[pest] " + I18n.tr("cannot use %s, choosing the best other weapon", weaponName));
            named = null;
        }
        boolean ownAmmo = style == AttackStyle.RANGED && named != null && !ammoName.isEmpty()
                && owned(ammoName) != null;
        if (style == AttackStyle.RANGED) {
            // Returns a large part of the ammunition.
            for (int id : AVAS) {
                if (Bank.quantity(id) > 0 || Equipment.isWearing(id)) {
                    must.add(GearPlan.require(Equipment.Slot.CAPE, id));
                    break;
                }
            }
        }
        GearPlan.Prefs prefs = GearPlan.Prefs.only(d -> !badStaffs.contains(d.id()));
        if (style != AttackStyle.MELEE) {
            prefs = prefs.offensive();
        }
        GearPlan.Ammo ammo = style == AttackStyle.RANGED ? new GearPlan.Ammo(supply, maxPrice) : null;
        // The plan only lists what is not worn yet, so another round covers a missed click.
        for (int round = 0; round < 3 && Bank.isOpen(); round++) {
            // No enemy style: dying is safe here, so only damage counts.
            List<GearPlan.Choice> plan = new ArrayList<>(
                    GearPlan.plan(style, null, true, Set.of(), must, prefs, ammo));
            if (ownAmmo) {
                plan.removeIf(c -> c.slot() == Equipment.Slot.AMMO.index());
            }
            if (plan.isEmpty()) {
                break;
            }
            if (ammo == null) {
                GearPlan.withdrawAll(plan);
            } else {
                GearPlan.withdrawAll(plan, ammo);
            }
            GearPlan.apply(plan);
        }
        if (ownAmmo) {
            ammo();
        }
    }

    /** Chosen ammunition separately, because the plan does not know every weapon and ammunition pair. */
    private void ammo() {
        Item worn = Equipment.get(ammoName);
        int want = supply - (worn == null ? 0 : worn.quantity());
        Item stack = Bank.get(i -> i.is(ammoName) && i.quantity() > 0);
        if (want <= 0 || stack == null) {
            return;
        }
        int before = worn == null ? 0 : worn.quantity();
        if (!Bank.withdrawXAndWait(stack.id(), Math.min(want, stack.quantity())) || !Bank.wear(stack.id())) {
            Log.warn("[pest] " + I18n.tr("could not wear the ammunition: %s", ammoName));
            return;
        }
        Wait.sleepUntil(() -> {
            Item now = Equipment.get(ammoName);
            return now != null && now.quantity() > before;
        }, 2500);
    }

    /** Picks the strongest spell we can cast and are willing to pay for, and takes the runes. */
    private String runes() {
        Set<Runes.Rune> free = Runes.fromEquipment();
        int level = Skills.realLevel(Skill.MAGIC);
        spell = null;
        for (Spell s : SPELLS) {
            Map<Runes.Rune, Integer> cost = Runes.cost(s);
            if (s.level() <= level && !cost.isEmpty()
                    && Plan.price(cost, free, r -> Prices.price(r.id())) <= maxPrice
                    && Plan.casts(cost, free, r -> Bank.quantity(r.id())) >= MIN_SUPPLY) {
                spell = s;
                break;
            }
        }
        if (spell == null) {
            return I18n.tr("no spell with enough runes in the bank (at least %d casts, at most %d gp each)", MIN_SUPPLY, maxPrice);
        }
        for (Map.Entry<Runes.Rune, Integer> e : Runes.cost(spell).entrySet()) {
            int id = e.getKey().id();
            if (!free.contains(e.getKey())
                    && !Bank.withdrawXAndWait(id, Math.min(Bank.quantity(id), e.getValue() * supply))) {
                return I18n.tr("could not take the runes for %s", spell.displayName());
            }
        }
        return null;
    }

    private static Item owned(String name) {
        Item worn = Equipment.get(name);
        return worn != null ? worn : Bank.get(i -> i.is(name) && i.quantity() > 0);
    }
}
