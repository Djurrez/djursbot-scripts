package community.valetotems;

/** Log types with the Fletching levels for the short and long version of their decoration. */
enum Wood {
    OAK("Oak", 1521, 20, 25),
    WILLOW("Willow", 1519, 35, 40),
    MAPLE("Maple", 1517, 50, 55),
    YEW("Yew", 1515, 65, 70),
    MAGIC("Magic", 1513, 80, 85),
    REDWOOD("Redwood", 19669, 90, 90);

    final String label;
    final int logId;
    final int level;
    final int longbowLevel;

    Wood(String label, int logId, int level, int longbowLevel) {
        this.label = label;
        this.logId = logId;
        this.level = level;
        this.longbowLevel = longbowLevel;
    }

    /** Part of the product name in the make menu. */
    String product(int fletching) {
        if (this == REDWOOD) {
            return "hiking staff";
        }
        return fletching >= longbowLevel ? "longbow" : "shortbow";
    }

    /** Anything a totem of this wood accepts: bows (strung or not), stocks, shields, redwood staves. */
    boolean isDecoration(String item) {
        if (item == null) {
            return false;
        }
        String n = item.toLowerCase();
        return n.startsWith(label.toLowerCase() + " ")
                && (n.contains("longbow") || n.contains("shortbow") || n.contains("stock") || n.contains("shield")
                || n.contains("hiking staff"));
    }

    @Override
    public String toString() {
        return label;
    }
}
