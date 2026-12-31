package com.nablzz.addons.flint.logic;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SmoothTurnTest {
    /** Where the camera is after each frame on the way to a target. */
    private static List<double[]> turn(double yaw, double pitch, double fps, double max, double stiffness, double seconds) {
        SmoothTurn t = new SmoothTurn();
        List<double[]> out = new ArrayList<>();
        double y = 0, p = 0;
        for (int i = 0; i < fps * seconds; i++) {
            var s = t.frame(yaw - y, pitch - p, 1 / fps, max, stiffness);
            y += s.yaw();
            p += s.pitch();
            out.add(new double[]{y, p});
        }
        return out;
    }

    @Test
    void neverFasterThanTheLimit() {
        for (double fps : new double[]{20, 30, 60, 144, 240}) {
            double py = 0, pp = 0;
            for (double[] s : turn(150, -40, fps, 260, 1.5, 2)) {
                assertTrue(Math.hypot(s[0] - py, s[1] - pp) <= 260 / fps + 1e-6);
                py = s[0];
                pp = s[1];
            }
        }
    }

    @Test
    void arrivesAndDoesNotOvershoot() {
        for (double fps : new double[]{20, 60, 200})
            for (double stiffness : new double[]{0.7, 1, 1.5}) {
                List<double[]> path = turn(35, 20, fps, 260, stiffness, 2);
                for (double[] s : path) assertTrue(s[0] < 35.5 && s[1] < 20.5, "overshoots at " + fps + " fps");
                double[] end = path.get(path.size() - 1);
                assertEquals(35, end[0], 0.05);
                assertEquals(20, end[1], 0.05);
            }
    }

    @Test
    void speedsUpAndSlowsDown() {
        List<double[]> p = turn(60, 0, 60, 400, 1, 1.5);
        double first = p.get(0)[0], peak = 0;
        for (int i = 1; i < p.size(); i++) peak = Math.max(peak, p.get(i)[0] - p.get(i - 1)[0]);
        assertTrue(first < peak / 2, "starts at full speed");
    }
}
