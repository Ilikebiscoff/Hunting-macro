package dev.hollowswaypoints;

/** Something on a page, from one side to the other. */
interface Block {
    /** Draws it if it can be seen and returns its height. */
    int draw(Ui ui, int x, int y, int w, int visibleTop, int visibleBottom);

    /** Whether the search on the Settings page finds it. */
    default boolean matches(String search) {
        return false;
    }
}
