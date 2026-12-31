package dev.hollowswaypoints.feature;

/** The full menu of Hollows Waypoints, for features that have to leave it for a while, such as recording blocks in the world. */
public interface Menu {
    /** Opens it on the next tick, on the page and form where the player left it. */
    void open();

    void close();

    /** False while the player hides all waypoints with the show/hide key. Whatever is drawn in the world must follow this. */
    boolean waypointsShown();
}
