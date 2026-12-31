package dev.hollowswaypoints.feature;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * What the menu needs from the structure search ({@code dev.hollows.patterns}). The menu calls everything on the client
 * thread, the getters every frame, so those are cheap. Ids mean nothing to the menu.
 *
 * <p>Nothing here may use the network.
 */
public interface PatternFeatures {
    int MIN_SEARCH_DISTANCE = 50;
    int MAX_SEARCH_DISTANCE = 1000;

    /** The bosses with a big switch on the Home page. */
    enum Boss {
        GUARDIAN,
        CORLEONE
    }

    // ---- Home ----

    /** Whether structures of this boss are searched, as far as their own switches allow. */
    boolean isBossOn(Boss boss);

    /** Switching a boss on switches the search on too. */
    void setBossOn(Boss boss, boolean on);

    /** @param color of its structures, their waypoints and numbers, as 0xRRGGBB */
    void setBossColor(Boss boss, int color);

    /** The colour of its structures, if the player has chosen one that does not come with it. */
    Optional<Integer> chosenBossColor(Boss boss);

    /** Switches on the structures that it comes with, for a boss that has none on; and the search. */
    void useShippedStructures(Boss boss);

    boolean seesThroughWalls();

    void setSeesThroughWalls(boolean on);

    /** Such as "Scanning Jungle, 2 structures found"; empty if no structure is switched on. No full stop. */
    String status();

    /**
     * A place where a structure was found.
     *
     * @param name of the structure with its group. It only means a possible spawn, so whoever shows it must say so
     */
    record Find(String id, String name, int color, double x, double y, double z) {
    }

    /** Only what is drawn: nothing of a boss or structure that is switched off. */
    List<Find> finds();

    void deleteFind(String id);

    void deleteAllFinds();

    // ---- Structures ----

    /** @param boss empty for a group that the player added, and for the group of structures without one, whose id is empty */
    record Group(String id, String name, int color, boolean on, Optional<Boss> boss, List<Structure> structures) {
    }

    /**
     * @param ready false while it has no blocks yet, so that it cannot find anything
     * @param note  one line, such as "not tested in game"; may be empty
     */
    record Structure(String id, String name, boolean on, boolean ready, String note) {
    }

    List<Group> groups();

    void setGroupOn(String groupId, boolean on);

    /** Switching a structure on switches its group and the search on too. */
    void setStructureOn(String structureId, boolean on);

    /** Closes the menu and lets the player middle-click the blocks; {@link Menu#open} follows when that is done or cancelled. */
    void recordBlocks(String structureId);

    /** With actions to record, test, duplicate and delete. */
    Form editStructure(String structureId);

    /** @param groupId empty for a structure without a group */
    Form newStructure(String groupId);

    /** Name, colour and area, and an action to delete it. */
    Form editGroup(String groupId);

    Form newGroup();

    /** The search as a whole. While it is off, nothing is scanned and no find is drawn. */
    boolean isSearchOn();

    void setSearchOn(boolean on);

    /** Reads every loaded chunk once with the structures that are on. Deleted finds may come back. */
    void searchNow();

    boolean isSearching();

    /** What the last search or test said. */
    List<String> searchReport();

    // ---- Settings ----

    int searchDistance();

    void setSearchDistance(int blocks);

    /** Numbers on the blocks of a found structure. */
    boolean showsNumbers();

    void setShowsNumbers(boolean on);

    Share share();

    BlockLibrary library();

    BlockPicker picker();

    // ---- Share ----

    interface Share {
        /** @param structures ids of what to take; blocks and settings are the other two parts */
        record Choice(Set<String> structures, boolean blocks, boolean settings) {
        }

        /** @param note one short remark, such as the area */
        record Item(String id, String name, int color, String note) {
        }

        /** Everything that can be shared. */
        List<Item> items();

        /** How many identified blocks there are. */
        int blockCount();

        Outcome copyCode(Choice choice);

        /** For reading only. */
        Outcome copyText(Choice choice);

        /** @param name the time is added */
        Outcome saveFile(Choice choice, String name);

        /** Relative to the game folder. */
        String folder();

        record SharedFile(String id, String name, String details) {
        }

        /** Newest first. Reads the disk: called only when the player opens or refreshes the list. */
        List<SharedFile> files();

        /** Reads the clipboard; changes nothing yet. */
        Preview paste();

        Preview readFile(String fileId);

        /**
         * What a share holds, before anything is imported.
         *
         * @param error   why it cannot be read, or empty
         * @param summary such as "2 patterns, 14 blocks from the clipboard"
         * @param notes   problems and other lines worth reading
         * @param details everything that the structures look for
         * @param content for the implementation
         */
        record Preview(Optional<String> error, String summary, List<String> notes, List<Item> items, boolean hasBlocks,
                       boolean hasSettings, List<String> details, Object content) {
        }

        /**
         * Imported structures always start switched off.
         *
         * @param replace false: keep the player's own and add; true: save the player's own to a file, then use only these
         */
        Outcome apply(Preview preview, Choice choice, boolean replace);
    }

    // ---- Advanced ----

    /** Every block identified so far. */
    interface BlockLibrary {
        record Entry(String id, String name, String details) {
        }

        List<Entry> entries();

        /** Such as "Count". */
        String order();

        void nextOrder();

        void delete(String entryId);

        void clear();

        Outcome export();
    }

    /** Middle-click blocks with roles (X, Y, ...) and make a structure of them. */
    interface BlockPicker {
        record Pick(String blocks, String role, int color) {
        }

        boolean isOn();

        void setOn(boolean on);

        /** Of the next pick. */
        String role();

        void nextRole();

        int roles();

        void nextRoleCount();

        List<Pick> picks();

        void nextRoleOf(int pick);

        /** Swaps it with the one above. */
        void moveUp(int pick);

        /** Makes it an alternative of the one above. */
        void mergeUp(int pick);

        void remove(int pick);

        /** Merges all picks that have the role of the next pick. */
        void mergeRole();

        void clear();

        /** Saves the picks as a new structure, switched off, and gives its form; empty if there are none. */
        Optional<Form> createStructure();

        /** Records blocks in order and ends in the form of a new structure without a group. */
        void recordNew();
    }

    /** A form that a recording has made while the menu was closed; the menu takes it when it opens. */
    Optional<Form> takeNewForm();
}
