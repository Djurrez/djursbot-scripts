package community.royaltitans;

import djurs.coords.WorldPoint;

/**
 * Game ids for the Royal Titans (Branda and Eldric, Asgarnian Ice Dungeon).
 * (V) = verified in RuneLite gameval or the wiki, (?) = not confirmed.
 */
final class Ids {
    private Ids() {}

    // --- NPCs ---
    static final int BRANDA = 12596;          // (V) fire titan, phases 1 and 2
    static final int ELDRIC = 14147;          // (V) ice titan, phases 1 and 2
    static final int BRANDA_DEAD = 14148;     // (V) defeated, can be looted (Loot / Sacrifice / Take pages)
    static final int ELDRIC_DEAD = 14149;     // (V)
    static final int FIRE_ELEMENTAL = 14150;  // (V) killed with water spells
    static final int ICE_ELEMENTAL = 14151;   // (V) killed with fire spells
    static final int FIRE_WALL = 14152;       // (V) a wall tile is an NPC, option "Douse"
    static final int ICE_WALL = 14153;        // (V) option "Melt"
    static final int BLAST_TIMER = 14154;     // (?) invisible timer of the Elemental Blast

    static final int[] TITANS = {BRANDA, ELDRIC};
    static final int[] DEAD_TITANS = {BRANDA_DEAD, ELDRIC_DEAD};
    static final int[] ELEMENTALS = {FIRE_ELEMENTAL, ICE_ELEMENTAL};
    static final int[] WALLS = {FIRE_WALL, ICE_WALL};
    static final int[] ARENA_NPCS = {BRANDA, ELDRIC, BRANDA_DEAD, ELDRIC_DEAD,
            FIRE_ELEMENTAL, ICE_ELEMENTAL, FIRE_WALL, ICE_WALL, BLAST_TIMER};

    static final int TITAN_SIZE = 3;          // (V) wiki: 3x3

    // --- Objects ---
    static final int ENTRANCE_TUNNEL = 55986; // (V) "Enter" -> chat dialogue
    static final int EXIT_TUNNEL = 55987;     // (V) "Quick-escape"
    static final int BLAST_SAFESPOT = 56003;  // (V) ground object: the only safe tile during a blast

    // --- Graphics (warning: a wall is about to appear here) ---
    static final int GFX_FIRE_WALL_WARN = 3218; // (V)
    static final int GFX_ICE_WALL_WARN = 3221;  // (V)

    // --- Animations (attack derived from the name, (?)) ---
    static final int ANIM_ICE_STOMP = 11973, ANIM_FIRE_STOMP = 11974;
    static final int ANIM_ICE_SUMMON1 = 11975, ANIM_FIRE_SUMMON1 = 11976;
    static final int ANIM_ICE_SUMMON2 = 11977, ANIM_FIRE_SUMMON2 = 11978;
    static final int ANIM_ICE_BLAST1 = 11979, ANIM_ICE_BLAST2 = 11980;
    static final int ANIM_FIRE_BLAST1 = 11981, ANIM_FIRE_BLAST2 = 11982;
    static final int ANIM_ICE_TELEPORT = 11983, ANIM_FIRE_TELEPORT = 11984;
    static final int ANIM_ICE_DEATH = 11987, ANIM_FIRE_DEATH = 11992;
    static final int ANIM_ICE_ELEM_EXPLODE = 11959, ANIM_FIRE_ELEM_EXPLODE = 11961;

    // --- Places (real world coordinates, outside the instance) ---
    static final WorldPoint OUTSIDE_ENTRANCE = new WorldPoint(2951, 9574, 0); // (V)

    static boolean isTitan(int id) { return id == BRANDA || id == ELDRIC; }

    static String titanName(int id) {
        return switch (id) {
            case BRANDA, BRANDA_DEAD -> "Branda";
            case ELDRIC, ELDRIC_DEAD -> "Eldric";
            default -> "npc " + id;
        };
    }

    static String animName(int anim) {
        return switch (anim) {
            case ANIM_ICE_STOMP, ANIM_FIRE_STOMP -> "stomp";
            case ANIM_ICE_SUMMON1, ANIM_FIRE_SUMMON1 -> "summon1";
            case ANIM_ICE_SUMMON2, ANIM_FIRE_SUMMON2 -> "summon2";
            case ANIM_ICE_BLAST1, ANIM_FIRE_BLAST1 -> "blast charge";
            case ANIM_ICE_BLAST2, ANIM_FIRE_BLAST2 -> "blast";
            case ANIM_ICE_TELEPORT, ANIM_FIRE_TELEPORT -> "teleport (phase 2)";
            case ANIM_ICE_DEATH, ANIM_FIRE_DEATH -> "death";
            case -1 -> "none";
            default -> "?";
        };
    }
}
