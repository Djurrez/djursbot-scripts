package community.magetrainingarena;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import djurs.coords.WorldPoint;

/**
 * A Telekinetic Theatre maze: the statue slides towards the side you stand on until it hits a wall.
 * The walls are nameless and not in the object list, so the maze is read from the collision map.
 */
final class Maze {

    enum Side {
        NORTH(0, 1), SOUTH(0, -1), EAST(1, 0), WEST(-1, 0);

        final int dx;
        final int dy;

        Side(int dx, int dy) {
            this.dx = dx;
            this.dy = dy;
        }
    }

    /** Can the statue move one tile from (x, y) in direction (dx, dy)? */
    interface Passable {
        boolean test(int x, int y, int dx, int dy);
    }

    /** Can the player get to (x, y)? */
    interface Outside {
        boolean test(int x, int y);
    }

    /** One of the ten mazes: its fingerprint (see {@link #shape}) and the finish relative to the bounds. */
    record Known(String shape, int finishX, int finishY) {}

    /** All ten mazes; shapes and finishes were confirmed in game. */
    static final List<Known> KNOWN = List.of(
            new Known("3220332221133131331113313133111220302201233333333132220322211331313311133131331112203122012222022220", 5, 10),
            new Known("2323333131333333322023323313311133323131333311333133333323313333333331331232113113323332312222202200", 8, 1),
            new Known("3333131331333333333133233333313333333331333333333133333333313133231331333333133133333313312222220220", 10, 10),
            new Known("3213331331311313113131131331113113023111320113111132111311013111111111310110101131311333112220222220", 10, 1),
            new Known("3313220111111333111111111111111111111111111111111111111111111111111111111111111111111111112022202220", 1, 10),
            new Known("3211321131111001011111333311111111131111011112111131112011113202131111122211111122220132012222202200", 1, 1),
            new Known("0322112221113101221111222120111322222201012012222122221322203210111321112201011112220220002222222220", 10, 10),
            new Known("3233333331103332333133231033212103323101033210233033103103103233233330103103330023333331010222222220", 2, 10),
            new Known("3033331311232113320113311333301132123330002322332032312033213133223111313333311111332321110200222020", 3, 10),
            new Known("3220133331222111221133111322213312033310122212333122311322013213313331111333003130122033312022202220", 7, 10));

    /** Differences in the fingerprint we still accept. */
    private static final int MAX_DIFFERENCES = 8;
    private static final int MAX_SLIDE = 40;

    private Maze() {}

    /** The row of tiles just outside the maze. */
    record Bounds(int minX, int minY, int maxX, int maxY) {

        /** Is p on this side of the maze (and not in a corner)? */
        boolean onSide(WorldPoint p, Side s) {
            boolean inX = p.x() > minX && p.x() < maxX;
            boolean inY = p.y() > minY && p.y() < maxY;
            return switch (s) {
                case NORTH -> p.y() >= maxY && inX;
                case SOUTH -> p.y() <= minY && inX;
                case EAST -> p.x() >= maxX && inY;
                case WEST -> p.x() <= minX && inY;
            };
        }

        /** The row of tiles on this side, {@code out} tiles further away. */
        List<WorldPoint> line(Side s, int out, int plane) {
            List<WorldPoint> l = new ArrayList<>();
            if (s.dx == 0) {
                int y = s == Side.NORTH ? maxY + out : minY - out;
                for (int x = minX + 1; x < maxX; x++) {
                    l.add(new WorldPoint(x, y, plane));
                }
            } else {
                int x = s == Side.EAST ? maxX + out : minX - out;
                for (int y = minY + 1; y < maxY; y++) {
                    l.add(new WorldPoint(x, y, plane));
                }
            }
            return l;
        }
    }

    /**
     * The maze around the statue: everything the statue can reach step by step, stretched with closed tiles up to
     * where the player walks. Null when it doesn't look like a maze (walls not loaded yet).
     */
    static Bounds around(WorldPoint at, Passable map, Outside outside) {
        Set<WorldPoint> seen = new HashSet<>();
        ArrayDeque<WorldPoint> queue = new ArrayDeque<>();
        seen.add(at);
        queue.add(at);
        int x0 = at.x();
        int x1 = at.x();
        int y0 = at.y();
        int y1 = at.y();
        while (!queue.isEmpty()) {
            WorldPoint p = queue.poll();
            for (Side s : Side.values()) {
                if (!map.test(p.x(), p.y(), s.dx, s.dy)) {
                    continue;
                }
                WorldPoint n = new WorldPoint(p.x() + s.dx, p.y() + s.dy, p.plane());
                if (!seen.add(n)) {
                    continue;
                }
                if (seen.size() > 200) {
                    return null;
                }
                x0 = Math.min(x0, n.x());
                x1 = Math.max(x1, n.x());
                y0 = Math.min(y0, n.y());
                y1 = Math.max(y1, n.y());
                queue.add(n);
            }
        }
        for (int i = 0; i < 3 && !touches(outside, x0 - 1, y0, x0 - 1, y1); i++) {
            x0--;
        }
        for (int i = 0; i < 3 && !touches(outside, x1 + 1, y0, x1 + 1, y1); i++) {
            x1++;
        }
        for (int i = 0; i < 3 && !touches(outside, x0, y0 - 1, x1, y0 - 1); i++) {
            y0--;
        }
        for (int i = 0; i < 3 && !touches(outside, x0, y1 + 1, x1, y1 + 1); i++) {
            y1++;
        }
        if (x1 - x0 < 6 || y1 - y0 < 6 || x1 - x0 > 14 || y1 - y0 > 14) {
            return null;
        }
        return new Bounds(x0 - 1, y0 - 1, x1 + 1, y1 + 1);
    }

    private static boolean touches(Outside o, int x0, int y0, int x1, int y1) {
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                if (o.test(x, y)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** North open = 1, east open = 2. */
    private static int open(Passable map, int x, int y) {
        return (map.test(x, y, 0, 1) ? 1 : 0) + (map.test(x, y, 1, 0) ? 2 : 0);
    }

    /** Fingerprint: the open sides of every tile, row by row from the south-west corner. */
    static String shape(Bounds b, Passable map) {
        StringBuilder s = new StringBuilder();
        for (int y = b.minY + 1; y < b.maxY; y++) {
            for (int x = b.minX + 1; x < b.maxX; x++) {
                s.append(open(map, x, y));
            }
        }
        return s.toString();
    }

    /** The known maze with this fingerprint, or null. */
    static Known recognise(String shape) {
        Known best = null;
        int least = MAX_DIFFERENCES + 1;
        for (Known k : KNOWN) {
            if (k.shape.length() != shape.length()) {
                continue;
            }
            int diff = 0;
            for (int i = 0; i < shape.length(); i++) {
                diff += k.shape.charAt(i) == shape.charAt(i) ? 0 : 1;
            }
            if (diff < least) {
                least = diff;
                best = k;
            }
        }
        return best;
    }

    /** The nearest known maze around (cx, cy) on the collision map; null when there is none. */
    static Bounds find(Passable map, int cx, int cy, int radius) {
        Bounds best = null;
        int near = Integer.MAX_VALUE;
        for (int x = cx - radius - 10; x <= cx + radius; x++) {
            for (int y = cy - radius - 10; y <= cy + radius; y++) {
                int dist = Math.max(Math.abs(x + 5 - cx), Math.abs(y + 5 - cy));
                if (dist < near && knownAt(map, x, y)) {
                    near = dist;
                    best = new Bounds(x - 1, y - 1, x + 10, y + 10);
                }
            }
        }
        return best;
    }

    private static boolean knownAt(Passable map, int x, int y) {
        for (Known m : KNOWN) {
            int diff = 0;
            for (int k = 0; k < m.shape.length() && diff <= MAX_DIFFERENCES; k++) {
                diff += m.shape.charAt(k) - '0' == open(map, x + k % 10, y + k / 10) ? 0 : 1;
            }
            if (diff <= MAX_DIFFERENCES) {
                return true;
            }
        }
        return false;
    }

    static WorldPoint slide(WorldPoint from, Side s, Passable map) {
        int x = from.x();
        int y = from.y();
        for (int i = 0; i < MAX_SLIDE && map.test(x, y, s.dx, s.dy); i++) {
            x += s.dx;
            y += s.dy;
        }
        return new WorldPoint(x, y, from.plane());
    }

    /** Shortest list of sides from start to finish; null when there is no solution. */
    static List<Side> solve(WorldPoint start, WorldPoint finish, Passable map) {
        Map<WorldPoint, WorldPoint> parent = new HashMap<>();
        Map<WorldPoint, Side> via = new HashMap<>();
        ArrayDeque<WorldPoint> queue = new ArrayDeque<>();
        parent.put(start, null);
        queue.add(start);
        while (!queue.isEmpty()) {
            WorldPoint p = queue.poll();
            if (p.equals(finish)) {
                List<Side> moves = new ArrayList<>();
                for (WorldPoint q = p; parent.get(q) != null; q = parent.get(q)) {
                    moves.add(via.get(q));
                }
                Collections.reverse(moves);
                return moves;
            }
            for (Side s : Side.values()) {
                WorldPoint next = slide(p, s, map);
                if (!parent.containsKey(next)) {
                    parent.put(next, p);
                    via.put(next, s);
                    queue.add(next);
                }
            }
        }
        return null;
    }
}
