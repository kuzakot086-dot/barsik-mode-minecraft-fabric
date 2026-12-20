package dev.barsik.entity;

public enum BarsikMode {
    FOLLOW(0),
    WANDER(1),
    CHOP(2),
    HUNT(3),
    HARVEST(4);

    public final int id;

    BarsikMode(int id) {
        this.id = id;
    }

    public static BarsikMode byId(int id) {
        for (BarsikMode m : values()) {
            if (m.id == id) return m;
        }
        return FOLLOW;
    }
}
