package com.nablzz.addons.movement;

/** How a macro gets around. Every mode walks where a teleport is not possible (no item, no mana, no clear line, too close). */
public enum MoveMode {
    WALK("Walk"), ETHERWARP("Etherwarp"), INSTANT("Instant Transmission"), MIX("Mix of all");

    public final String label;

    MoveMode(String label) {
        this.label = label;
    }

    public boolean ether() {
        return this == ETHERWARP || this == MIX;
    }

    public boolean instant() {
        return this == INSTANT || this == MIX;
    }
}
