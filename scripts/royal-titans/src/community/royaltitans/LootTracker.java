package community.royaltitans;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The loot of this session, measured as the difference in the inventory. */
final class LootTracker {

    /** Value is of the whole stack at the moment of the kill. */
    record Drop(String name, long quantity, long value) {
        @Override
        public String toString() {
            return quantity + "x " + name;
        }
    }

    private long total;
    private List<Drop> last = List.of();

    /** What was added, per item id. */
    static Map<Integer, Long> gained(Map<Integer, Long> before, Map<Integer, Long> now) {
        Map<Integer, Long> out = new LinkedHashMap<>();
        now.forEach((id, n) -> {
            long more = n - before.getOrDefault(id, 0L);
            if (more > 0) {
                out.put(id, more);
            }
        });
        return out;
    }

    static long value(List<Drop> drops) {
        return drops.stream().mapToLong(Drop::value).sum();
    }

    static String text(List<Drop> drops) {
        return drops.stream().map(Drop::toString).collect(Collectors.joining(", "));
    }

    /** Loot of a new kill, or something from the ground that still belongs to the previous one. */
    synchronized void add(List<Drop> drops, boolean newKill) {
        List<Drop> all = new ArrayList<>(newKill ? List.of() : last);
        all.addAll(drops);
        last = List.copyOf(all);
        total += value(drops);
    }

    synchronized long total() {
        return total;
    }

    synchronized List<Drop> last() {
        return last;
    }
}
