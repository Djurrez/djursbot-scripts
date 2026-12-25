package community.nightmarezone;

import java.util.List;
import java.util.Locale;

/** Calculations and choices without the client, so they can be tested offline. */
final class Plan {
    private Plan() {
    }

    /** START: Protect from Melee and own potions. ABSORPTION: overloads, absorptions and 1 HP. */
    enum Mode { START, ABSORPTION }

    static final int OVERLOAD_COST = 1500;
    static final int ABSORPTION_COST = 1000;
    static final int BARREL_MAX = 255;
    /** The game does not count past 1,048,575 points in one dream. */
    static final int DREAM_LIMIT = 1_000_000;

    /** Melee only: Protect from Melee blocks everything. */
    static final List<String> MELEE_BOSSES = List.of("Count Draynor", "King Roald", "The Kendal", "Me",
            "Skeleton Hellhound", "Tree spirit", "Khazard warlord", "Bouncer", "Black demon", "Jungle Demon");
    /** The Desert Treasure I bosses belong here: leaving them out costs most of the points. */
    static final List<String> EXTRA_BOSSES = List.of("The Inadequacy", "The Everlasting", "The Untouchable",
            "Dessous", "Damis", "Fareed", "Kamil", "Nezikchened");

    static String bosses(Mode mode) {
        String base = String.join(", ", MELEE_BOSSES);
        return mode == Mode.START ? base : base + ", " + String.join(", ", EXTRA_BOSSES);
    }

    /** Doses still to buy for this many bottles. */
    static int toBuy(int bottles, int carriedDoses, int stored) {
        return Math.max(0, bottles * 4 - carriedDoses - stored);
    }

    static int cost(int overloadDoses, int absorptionDoses) {
        return overloadDoses * OVERLOAD_COST + absorptionDoses * ABSORPTION_COST;
    }

    /** Doses in the name: "Overload (3)" and "Super restore(4)" give 3 and 4. */
    static int doses(String name) {
        if (name == null || !name.endsWith(")")) {
            return 0;
        }
        int at = name.lastIndexOf('(');
        if (at < 0 || at + 2 != name.length() - 1 || !Character.isDigit(name.charAt(at + 1))) {
            return 0;
        }
        return name.charAt(at + 1) - '0';
    }

    interface Step {
        boolean canMove(int x, int y, int dx, int dy);
    }

    /** Middle of the enclosed area we stand in, as a walkable tile; null if it does not look like an arena. */
    static int[] center(int startX, int startY, Step step) {
        final int reach = 48;
        final int size = reach * 2 + 1;
        boolean[] seen = new boolean[size * size];
        java.util.ArrayDeque<int[]> queue = new java.util.ArrayDeque<>();
        List<int[]> tiles = new java.util.ArrayList<>();
        queue.add(new int[]{startX, startY});
        seen[reach * size + reach] = true;
        int minX = startX;
        int maxX = startX;
        int minY = startY;
        int maxY = startY;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty()) {
            int[] t = queue.poll();
            tiles.add(t);
            minX = Math.min(minX, t[0]);
            maxX = Math.max(maxX, t[0]);
            minY = Math.min(minY, t[1]);
            maxY = Math.max(maxY, t[1]);
            for (int[] d : dirs) {
                int ix = t[0] + d[0] - startX + reach;
                int iy = t[1] + d[1] - startY + reach;
                if (ix < 0 || iy < 0 || ix >= size || iy >= size) {
                    return null; // not enclosed
                }
                if (!seen[iy * size + ix] && step.canMove(t[0], t[1], d[0], d[1])) {
                    seen[iy * size + ix] = true;
                    queue.add(new int[]{t[0] + d[0], t[1] + d[1]});
                }
            }
        }
        if (maxX - minX < 11 || maxY - minY < 11) {
            return null;
        }
        int cx = (minX + maxX) / 2;
        int cy = (minY + maxY) / 2;
        int[] best = null;
        for (int[] t : tiles) {
            if (best == null || Math.hypot(t[0] - cx, t[1] - cy) < Math.hypot(best[0] - cx, best[1] - cy)) {
                best = t;
            }
        }
        return best;
    }

    /** Which line in the talk with Dominic leads to a customisable hard rumble; -1 if none does. */
    static int dreamOption(List<String> options) {
        int previous = -1;
        int custom = -1;
        int rumble = -1;
        int choose = -1;
        int yes = -1;
        for (int i = 0; i < options.size(); i++) {
            String o = options.get(i) == null ? "" : options.get(i).toLowerCase(Locale.ROOT);
            if (o.contains("don't cancel")) {
                return i;
            }
            boolean customHard = o.contains("custom") && o.contains("hard");
            if (o.startsWith("previous")) {
                if (customHard) {
                    previous = i;
                }
            } else if (customHard) {
                custom = i;
            } else if (o.contains("rumble")) {
                rumble = i;
            } else if (o.contains("choose a dream")) {
                choose = i;
            } else if ((o.startsWith("yes") || o.startsWith("agree")) && !o.contains("cancel")) {
                yes = i;
            }
        }
        for (int i : new int[]{previous, custom, rumble, choose, yes}) {
            if (i >= 0) {
                return i;
            }
        }
        return -1;
    }
}
