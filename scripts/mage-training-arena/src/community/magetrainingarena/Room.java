package community.magetrainingarena;

/** The four rooms. The order is the one used for prices in {@link Goal.ShopItem}. */
enum Room {
    TELEKINETIC("Telekinetic", 23673, 198, 10),
    ALCHEMIST("Alchemist", 23675, 194, 11),
    ENCHANTMENT("Enchantment", 23674, 195, 12),
    GRAVEYARD("Graveyard", 23676, 196, 13);

    /** Points overview in the lobby. */
    static final int LOBBY_GROUP = 553;
    /** Points counter inside every room. */
    static final int ROOM_POINTS_CHILD = 6;

    /** Enchantment goes last: the spellbook stays in the enchant submenu afterwards, which hides the other spells. */
    static final Room[] PLAY_ORDER = {TELEKINETIC, ALCHEMIST, GRAVEYARD, ENCHANTMENT};

    final String label;
    final int door;
    final int group;
    final int lobbyChild;

    Room(String label, int door, int group, int lobbyChild) {
        this.label = label;
        this.door = door;
        this.group = group;
        this.lobbyChild = lobbyChild;
    }
}
