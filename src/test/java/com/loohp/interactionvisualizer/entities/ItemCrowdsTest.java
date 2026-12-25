package com.loohp.interactionvisualizer.entities;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemCrowdsTest {

    /** The rule before the grid: compare with every item of the world. */
    private static boolean compareWithAll(List<double[]> items, double[] at, int limit) {
        if (limit <= 0) return false;
        return items.stream().filter(p -> {
            for (int i = 0; i < 3; i++) if (p[i] < at[i] - 0.5 || p[i] >= at[i] + 0.5) return false;
            return true;
        }).skip(limit).findAny().isPresent();
    }

    @Test
    void givesTheSameAnswerAsComparingWithEveryItem() {
        Random random = new Random(7);
        int crowded = 0;
        for (int round = 0; round < 40; round++) {
            List<double[]> items = new ArrayList<>();
            ItemCrowds crowds = new ItemCrowds();
            for (int i = 0; i < 200; i++) {
                double[] p = {random.nextDouble() * 6 - 3, random.nextDouble() * 2 - 1, random.nextDouble() * 6 - 3};
                // Quarter steps put many items exactly on the edges of the box and of the blocks.
                if (round % 2 == 0) for (int axis = 0; axis < 3; axis++) p[axis] = Math.round(p[axis] * 4) / 4.0;
                items.add(p);
                crowds.add(p[0], p[1], p[2]);
            }
            for (int limit : new int[] {0, 1, 3, 6}) {
                for (double[] p : items) {
                    boolean expected = compareWithAll(items, p, limit);
                    assertEquals(expected, crowds.crowded(p[0], p[1], p[2], limit));
                    if (expected) crowded++;
                }
            }
        }
        assertTrue(crowded > 0);
    }

    @Test
    void theLimitItselfIsNotACrowd() {
        ItemCrowds crowds = new ItemCrowds();
        for (int i = 0; i < 6; i++) crowds.add(10.5, 64, -3.5);
        assertFalse(crowds.crowded(10.5, 64, -3.5, 6));
        crowds.add(10.5, 64, -3.5);
        assertTrue(crowds.crowded(10.5, 64, -3.5, 6));
        assertFalse(crowds.crowded(10.5, 64, -3.5, 0));
        assertFalse(crowds.crowded(12.5, 64, -3.5, 6));
    }

}
