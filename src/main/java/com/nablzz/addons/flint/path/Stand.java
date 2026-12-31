package com.nablzz.addons.flint.path;

import java.util.List;

/** A place to mine from: the way there and the gravel that can be seen and reached from it. */
public record Stand(Pos feet, List<Pos> targets, NavPath path, double score) {}
