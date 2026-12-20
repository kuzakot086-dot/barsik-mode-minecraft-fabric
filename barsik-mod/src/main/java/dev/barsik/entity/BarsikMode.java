package dev.barsik.entity;

public enum BarsikMode {
    FOLLOW(0),
    WANDER(1);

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
