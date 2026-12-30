package community.valetotems;

import djurs.api.Vars;
import djurs.coords.WorldPoint;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

/** Totem sites in clockwise order from the Auburnvale bank, with the game's own numbers. */
enum Site {
    S7(7, 1453, 3341), S6(6, 1477, 3332), S5(5, 1438, 3305), S4(4, 1413, 3286),
    S3(3, 1385, 3274), S2(2, 1346, 3319), S1(1, 1370, 3375), S8(8, 1398, 3329);

    static final String[] ANIMALS = {"Buffalo", "Jaguar", "Eagle", "Snake", "Scorpion"};
    private static final int VARBITS = 18;
    private static final int CARVED_OFFSET = 9;

    final int number;
    final WorldPoint tile;
    final int totemObject;
    final int offeringsObject;
    private final int varbit;

    Site(int number, int x, int y) {
        this.number = number;
        this.tile = new WorldPoint(x, y, 0);
        this.totemObject = 57016 + (number - 1) * 6;
        this.offeringsObject = totemObject + 4;
        this.varbit = 17611 + (number - 1) * VARBITS;
    }

    /** What the game says about this site now, or null when a value is unknown. */
    State read() {
        int[] ids = new int[12];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = varbit + i;
        }
        Map<Integer, OptionalInt> values = Vars.varbits(ids);
        int[] v = new int[ids.length];
        for (int i = 0; i < ids.length; i++) {
            OptionalInt o = values.get(ids[i]);
            if (o == null || o.isEmpty()) {
                return null;
            }
            v[i] = o.getAsInt();
        }
        return new State(v);
    }

    static final class State {
        private final int[] v;

        private State(int[] v) {
            this.v = v;
        }

        /** 0 = nothing built, otherwise the wood: oak 1 to redwood 6 (yew = 4 seen live, the others follow the log order). */
        int base() {
            return v[0];
        }

        boolean built() {
            return v[0] > 0;
        }

        int carved() {
            int n = 0;
            for (int i = 3; i <= 5; i++) {
                if (v[i] > CARVED_OFFSET) {
                    n++;
                }
            }
            return n;
        }

        int decorations() {
            return v[6];
        }

        int offerings() {
            return v[11];
        }

        boolean done() {
            return built() && carved() == 3 && decorations() >= 4;
        }

        int logsNeeded() {
            return built() ? 0 : 1;
        }

        int decorationsNeeded() {
            return built() ? Math.max(0, 4 - decorations()) : 4;
        }

        /** Animals (1-5) that are present but not on the totem yet. */
        List<Integer> toCarve() {
            List<Integer> left = new ArrayList<>();
            for (int i = 7; i <= 9; i++) {
                if (v[i] >= 1 && v[i] <= ANIMALS.length) {
                    left.add(v[i]);
                }
            }
            for (int i = 3; i <= 5; i++) {
                left.remove(Integer.valueOf(v[i] - CARVED_OFFSET));
            }
            return left;
        }

        @Override
        public String toString() {
            return "base=" + v[0] + " sections=" + v[3] + "," + v[4] + "," + v[5] + " dec=" + v[6] + " animals=" + v[7]
                    + "," + v[8] + "," + v[9] + " visits=" + v[10] + " offerings=" + v[11];
        }
    }
}
