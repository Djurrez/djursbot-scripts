package community.magetrainingarena;

import java.util.List;

/** What we save for: one or more shop items in the order they are bought, or the player's own point totals. */
public enum Goal {
    RUNE_POUCH("Rune pouch", ShopItem.RUNE_POUCH),
    BONES_TO_PEACHES("Bones to Peaches", ShopItem.BONES_TO_PEACHES),
    INFINITY_SET("Infinity: full set", ShopItem.INFINITY_HAT, ShopItem.INFINITY_TOP, ShopItem.INFINITY_BOTTOMS,
            ShopItem.INFINITY_GLOVES, ShopItem.INFINITY_BOOTS),
    INFINITY_HAT("Infinity hat", ShopItem.INFINITY_HAT),
    INFINITY_TOP("Infinity top", ShopItem.INFINITY_TOP),
    INFINITY_BOTTOMS("Infinity bottoms", ShopItem.INFINITY_BOTTOMS),
    INFINITY_GLOVES("Infinity gloves", ShopItem.INFINITY_GLOVES),
    INFINITY_BOOTS("Infinity boots", ShopItem.INFINITY_BOOTS),
    BEGINNER_WAND("Beginner wand", ShopItem.BEGINNER_WAND),
    APPRENTICE_WAND("Apprentice wand", ShopItem.BEGINNER_WAND, ShopItem.APPRENTICE_WAND),
    TEACHER_WAND("Teacher wand", ShopItem.BEGINNER_WAND, ShopItem.APPRENTICE_WAND, ShopItem.TEACHER_WAND),
    MASTER_WAND("Master wand", ShopItem.BEGINNER_WAND, ShopItem.APPRENTICE_WAND, ShopItem.TEACHER_WAND,
            ShopItem.MASTER_WAND),
    MAGES_BOOK("Mage's book", ShopItem.MAGES_BOOK),
    CUSTOM("Own points (buy nothing)");

    final String label;
    final List<ShopItem> items;

    Goal(String label, ShopItem... items) {
        this.label = label;
        this.items = List.of(items);
    }

    @Override
    public String toString() {
        return label;
    }

    /** Shop prices according to the OSRS Wiki (December 2026). */
    enum ShopItem {
        //                                         tele alch  ench  grave
        RUNE_POUCH("Rune pouch", 12791,             150, 200, 1500, 150),
        BONES_TO_PEACHES("Bones to Peaches", 6926,  200, 300, 2000, 200),
        INFINITY_HAT("Infinity hat", 6918,          350, 400, 3000, 350),
        INFINITY_TOP("Infinity top", 6916,          400, 450, 4000, 400),
        INFINITY_BOTTOMS("Infinity bottoms", 6924,  450, 500, 5000, 450),
        INFINITY_GLOVES("Infinity gloves", 6922,    175, 225, 1500, 175),
        INFINITY_BOOTS("Infinity boots", 6920,      120, 120, 1200, 120),
        BEGINNER_WAND("Beginner wand", 6908,         30,  30,  300,  30),
        APPRENTICE_WAND("Apprentice wand", 6910,     60,  60,  600,  60),
        TEACHER_WAND("Teacher wand", 6912,          150, 200, 1500, 150),
        MASTER_WAND("Master wand", 6914,            240, 240, 2400, 240),
        MAGES_BOOK("Mage's book", 6889,             500, 550, 6000, 500);

        final String label;
        final int id;
        private final int[] cost;

        ShopItem(String label, int id, int tele, int alch, int ench, int grave) {
            this.label = label;
            this.id = id;
            this.cost = new int[]{tele, alch, ench, grave};
        }

        int cost(Room r) {
            return cost[r.ordinal()];
        }

        /** The wand you hand in for this upgrade, or null. */
        ShopItem tradeIn() {
            return switch (this) {
                case APPRENTICE_WAND -> BEGINNER_WAND;
                case TEACHER_WAND -> APPRENTICE_WAND;
                case MASTER_WAND -> TEACHER_WAND;
                default -> null;
            };
        }

        boolean isWand() {
            return this == BEGINNER_WAND || tradeIn() != null;
        }

        @Override
        public String toString() {
            return label;
        }
    }
}
