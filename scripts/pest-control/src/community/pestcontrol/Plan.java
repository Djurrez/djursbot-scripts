package community.pestcontrol;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import djurs.api.I18n;

/** Calculations without the game: portals, shield order, route and points. Coordinates are 0..63 within the island. */
final class Plan {
    private Plan() {
    }

    enum Portal {
        PURPLE(8, 30, false), BLUE(55, 29, true), YELLOW(48, 13, true), RED(22, 12, false);

        final int x;
        final int y;
        final boolean east;

        Portal(int x, int y, boolean east) {
            this.x = x;
            this.y = y;
            this.east = east;
        }

        /** Npc ids are in the same order as this enum. */
        static Portal ofNpc(int id) {
            return id >= 1739 && id <= 1754 ? values()[(id - 1739) % 4] : null;
        }

        static boolean shieldedNpc(int id) {
            return id >= 1743 && id <= 1746 || id >= 1751 && id <= 1754;
        }

        String label() {
            return switch (this) {
                case PURPLE -> I18n.tr("purple (west)");
                case BLUE -> I18n.tr("blue (east)");
                case YELLOW -> I18n.tr("yellow (south-east)");
                case RED -> I18n.tr("red (south-west)");
            };
        }
    }

    /** The three double gates. Closed they are on the inner tile, open on the tile next to it outside the fence. */
    enum Gate {
        WEST(19, 32, 18, 32, 20, 32, 16, 32), EAST(46, 32, 47, 32, 45, 32, 49, 32),
        SOUTH(32, 25, 32, 24, 32, 27, 32, 22);

        final int[] closed;
        final int[] opened;
        final int[] inner;
        final int[] outer;

        Gate(int cx, int cy, int ox, int oy, int ix, int iy, int ux, int uy) {
            closed = new int[] {cx, cy};
            opened = new int[] {ox, oy};
            inner = new int[] {ix, iy};
            outer = new int[] {ux, uy};
        }

        /** Completely through the gate, so no longer on the tile of the open door. */
        boolean passed(int x, int y) {
            return switch (this) {
                case WEST -> x < 18;
                case EAST -> x > 47;
                case SOUTH -> y < 24;
            };
        }

        String label() {
            return switch (this) {
                case WEST -> I18n.tr("west");
                case EAST -> I18n.tr("east");
                case SOUTH -> I18n.tr("south");
            };
        }
    }

    /** Working gates, closed or open. 14245 to 14248 are destroyed: you just walk through. */
    static boolean workingGate(int id) {
        return id >= 14233 && id <= 14244;
    }

    /** The gate with the shortest way to the portal, from a place inside the fence. */
    static Gate gateFor(int x, int y, Portal p) {
        Gate best = null;
        int least = Integer.MAX_VALUE;
        for (Gate g : Gate.values()) {
            int cost = distance(x, y, g.inner) + distance(g.inner[0], g.inner[1], g.outer)
                    + travel(g.outer[0], g.outer[1], p);
            if (cost < least) {
                least = cost;
                best = g;
            }
        }
        return best;
    }

    static int distance(int x, int y, int[] to) {
        return Math.max(Math.abs(to[0] - x), Math.abs(to[1] - y));
    }

    /** The six fixed orders in which the shields drop. */
    private static final List<List<Portal>> ROTATIONS = List.of(
            List.of(Portal.PURPLE, Portal.BLUE, Portal.YELLOW, Portal.RED),
            List.of(Portal.PURPLE, Portal.YELLOW, Portal.BLUE, Portal.RED),
            List.of(Portal.BLUE, Portal.RED, Portal.YELLOW, Portal.PURPLE),
            List.of(Portal.BLUE, Portal.PURPLE, Portal.RED, Portal.YELLOW),
            List.of(Portal.YELLOW, Portal.RED, Portal.PURPLE, Portal.BLUE),
            List.of(Portal.YELLOW, Portal.PURPLE, Portal.RED, Portal.BLUE));

    private static final Pattern DROP =
            Pattern.compile("the\\s+(purple|blue|yellow|red)\\s*,.*?shield has dropped", Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMBER = Pattern.compile("\\d[\\d,.]*");

    static Portal dropped(String message) {
        Matcher m = DROP.matcher(message.replaceAll("<[^>]*>", ""));
        return m.find() ? Portal.valueOf(m.group(1).toUpperCase(Locale.ROOT)) : null;
    }

    static int number(String text) {
        Matcher m = NUMBER.matcher(text == null ? "" : text.replaceAll("<[^>]*>", ""));
        return m.find() ? Integer.parseInt(m.group().replaceAll("\\D", "")) : -1;
    }

    /** How many casts this stock allows; runes provided by the staff do not count. */
    static <R> int casts(Map<R, Integer> cost, Set<R> free, ToIntFunction<R> owned) {
        int least = Integer.MAX_VALUE;
        for (Map.Entry<R, Integer> e : cost.entrySet()) {
            if (!free.contains(e.getKey())) {
                least = Math.min(least, owned.applyAsInt(e.getKey()) / e.getValue());
            }
        }
        return least;
    }

    /** The price of one cast, without the runes provided by the staff. */
    static <R> int price(Map<R, Integer> cost, Set<R> free, ToIntFunction<R> each) {
        int total = 0;
        for (Map.Entry<R, Integer> e : cost.entrySet()) {
            if (!free.contains(e.getKey())) {
                total += each.applyAsInt(e.getKey()) * e.getValue();
            }
        }
        return total;
    }

    /** Which shields can drop next, given the order so far. */
    static Set<Portal> next(List<Portal> drops) {
        Set<Portal> out = EnumSet.noneOf(Portal.class);
        for (List<Portal> r : ROTATIONS) {
            if (drops.size() < r.size() && r.subList(0, drops.size()).equals(drops)) {
                out.add(r.get(drops.size()));
            }
        }
        return out;
    }

    /** Roughly how many tiles to walk, including the gate or the south side. */
    static int travel(int x, int y, Portal p) {
        int total = 0;
        for (int hop = 0; hop < 5; hop++) {
            int[] to = waypoint(x, y, p);
            total += Math.max(Math.abs(to[0] - x), Math.abs(to[1] - y));
            if (to[0] == p.x && to[1] == p.y) {
                return total;
            }
            x = to[0];
            y = to[1];
        }
        return total;
    }

    static Portal nearest(int x, int y, Set<Portal> options, Portal keep) {
        if (keep != null && options.contains(keep)) {
            return keep;
        }
        Portal best = null;
        for (Portal p : options) {
            if (best == null || travel(x, y, p) < travel(x, y, best)) {
                best = p;
            }
        }
        return best;
    }

    /** Inside the fence around the Void Knight, which you only leave through a gate. */
    static boolean inside(int x, int y) {
        return x >= 19 && x <= 46 && y >= 25;
    }

    /** The next point on the way to a portal: first out of the gate, from east to west along the south side. */
    static int[] waypoint(int x, int y, Portal p) {
        if (inside(x, y)) {
            Gate g = gateFor(x, y, p);
            return distance(x, y, g.inner) <= 2 ? g.outer : g.inner;
        }
        boolean south = y <= 25;
        boolean westSide = x < 32;
        if (!south && westSide == p.east) {
            return new int[] {westSide ? 15 : 48, 23};
        }
        if (south && p == Portal.BLUE && x < 46) {
            return new int[] {48, 23};
        }
        if (south && p == Portal.PURPLE && x > 17) {
            return new int[] {15, 23};
        }
        return new int[] {p.x, p.y};
    }

    /** Point to walk to: a little before the portal, on the side of the middle. */
    static int[] staging(Portal p, int back) {
        double dx = 32 - p.x;
        double dy = 32 - p.y;
        double len = Math.max(Math.abs(dx), Math.abs(dy));
        return new int[] {p.x + (int) Math.round(dx / len * back), p.y + (int) Math.round(dy / len * back)};
    }
}
