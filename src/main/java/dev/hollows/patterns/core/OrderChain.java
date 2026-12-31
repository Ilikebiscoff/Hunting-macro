package dev.hollows.patterns.core;

import dev.hollows.patterns.core.Succession.Spot;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The blocks of one match that satisfy its pattern's order, first step first. */
public record OrderChain(int color, List<Spot> spots) {
    private double distanceSquared(double x, double y, double z) {
        return spots.stream().mapToDouble(spot -> {
            double dx = spot.x() + 0.5 - x;
            double dy = spot.y() + 0.5 - y;
            double dz = spot.z() + 0.5 - z;
            return dx * dx + dy * dy + dz * dz;
        }).min().orElse(Double.MAX_VALUE);
    }

    /** The nearest chains with a block in range, whole ones only, with at most {@code maxBlocks} blocks together. */
    public static List<OrderChain> nearest(List<OrderChain> chains, double x, double y, double z, int distance, int maxBlocks) {
        record Near(OrderChain chain, double squared) {
        }
        List<OrderChain> chosen = new ArrayList<>();
        int blocks = 0;
        for (Near near : chains.stream().map(chain -> new Near(chain, chain.distanceSquared(x, y, z)))
                .filter(near -> near.squared <= (double) distance * distance).sorted(Comparator.comparingDouble(Near::squared)).toList()) {
            blocks += near.chain.spots.size();
            if (blocks > maxBlocks) {
                break;
            }
            chosen.add(near.chain);
        }
        return List.copyOf(chosen);
    }
}
