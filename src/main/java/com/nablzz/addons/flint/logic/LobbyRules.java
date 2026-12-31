package com.nablzz.addons.flint.logic;

/** Decides when to leave a lobby. Every rule has its own switch; "stay" only turns the minimum-flint rule off. */
public final class LobbyRules {
    public enum Reason { LOW_FLINT, PLAYERS, AVOIDED }

    public record Settings(boolean stay, boolean minFlintOn, int minFlint, boolean maxPlayersOn, int maxPlayers, boolean avoidOn) {}

    /**
     * @param flint  flint left in the lobby, or -1 while it is still being counted
     * @param listed player of the avoid list in the tab list, or null
     */
    public record Seen(int flint, int players, String listed) {}

    public record Leave(Reason reason, String text) {}

    private static final long PLAYERS_MS = 5000, FLINT_MS = 3000;

    private long crowdedSince = -1, poorSince = -1;

    public void reset() {
        crowdedSince = poorSince = -1;
    }

    /** A reason to leave now, or null. Crowds and low flint must last a moment so one odd reading does not count. */
    public Leave check(Settings s, Seen v, long now) {
        if (s.avoidOn && v.listed != null) return new Leave(Reason.AVOIDED, v.listed + " is in this lobby");

        crowdedSince = s.maxPlayersOn && v.players > s.maxPlayers ? (crowdedSince < 0 ? now : crowdedSince) : -1;
        if (crowdedSince >= 0 && now - crowdedSince >= PLAYERS_MS)
            return new Leave(Reason.PLAYERS, v.players + " players in the mines (maximum " + s.maxPlayers + ")");

        boolean poor = !s.stay && s.minFlintOn && v.flint >= 0 && v.flint < s.minFlint;
        poorSince = poor ? (poorSince < 0 ? now : poorSince) : -1;
        if (poorSince >= 0 && now - poorSince >= FLINT_MS)
            return new Leave(Reason.LOW_FLINT, "only " + v.flint + " flint left (minimum " + s.minFlint + ")");
        return null;
    }
}
