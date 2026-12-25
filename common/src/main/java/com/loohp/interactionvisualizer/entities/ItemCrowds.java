package com.loohp.interactionvisualizer.entities;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Kokonut: positions of all dropped items of one world, grouped by block, so that finding the items around one item
 * looks at the 8 blocks its box can touch instead of at every item in the world. Read-only once filled.
 */
final class ItemCrowds {

    private static final double REACH = 0.5;

    private record Cell(int x, int y, int z) {
    }

    private record Point(double x, double y, double z) {
    }

    private final Map<Cell, List<Point>> cells = new HashMap<>();

    void add(double x, double y, double z) {
        cells.computeIfAbsent(new Cell(floor(x), floor(y), floor(z)), k -> new ArrayList<>(1)).add(new Point(x, y, z));
    }

    /** Whether more than {@code limit} items (the item itself included) are in the 1x1x1 box around this point. */
    boolean crowded(double x, double y, double z, int limit) {
        if (limit <= 0) {
            return false;
        }
        int found = 0;
        for (int cx = floor(x - REACH); cx <= floor(x + REACH); cx++) {
            for (int cy = floor(y - REACH); cy <= floor(y + REACH); cy++) {
                for (int cz = floor(z - REACH); cz <= floor(z + REACH); cz++) {
                    for (Point point : cells.getOrDefault(new Cell(cx, cy, cz), List.of())) {
                        if (within(point.x, x) && within(point.y, y) && within(point.z, z) && ++found > limit) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /** Lower edge inside, upper edge outside, like Bukkit's bounding box. */
    private static boolean within(double value, double center) {
        return value >= center - REACH && value < center + REACH;
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }

}
