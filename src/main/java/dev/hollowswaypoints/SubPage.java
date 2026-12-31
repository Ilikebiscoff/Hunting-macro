package dev.hollowswaypoints;

import java.util.List;

/** Takes the place of a page until the player goes back. It stays when the menu is closed. */
interface SubPage {
    String title();

    List<Block> blocks();

    /** Whether going back would lose something. */
    boolean isChanged();

    /** Whether there is nothing left to show. */
    boolean isOver();

    /** The button beside the title, or null. */
    String action();

    /** Presses that button. Returns whether to go back. */
    boolean act();
}
