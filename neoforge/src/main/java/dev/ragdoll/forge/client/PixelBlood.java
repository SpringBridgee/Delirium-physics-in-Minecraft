package dev.ragdoll.forge.client;

import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

final class PixelBlood {
    record Cell(int u, int v, int delay, boolean core) {
        Cell(int u, int v, int delay) {
            this(u, v, delay, false);
        }

        int u(long seed) {
            return switch ((int) seed & 3) {
                case 1 -> -v;
                case 2 -> -u;
                case 3 -> v;
                default -> u;
            };
        }

        int v(long seed) {
            return switch ((int) seed & 3) {
                case 1 -> u;
                case 2 -> -v;
                case 3 -> -u;
                default -> v;
            };
        }
    }

    static final List<Cell> SPLASH = List.of(
            new Cell(0, 0, 0), new Cell(1, 0, 0), new Cell(-1, 0, 0), new Cell(0, 1, 0), new Cell(1, 1, 0));
    private static final List<Cell> PUNCTURE = List.of(
            new Cell(0, 0, 0, true), new Cell(0, 1, 3), new Cell(1, 0, 7), new Cell(-1, 0, 12),
            new Cell(1, 1, 18), new Cell(0, 2, 26), new Cell(-1, -1, 36), new Cell(0, -1, 48));
    private static final List<Cell> SLASH = List.of(
            new Cell(-1, 0, 0, true), new Cell(0, 0, 0, true), new Cell(1, 1, 0, true),
            new Cell(0, 1, 3), new Cell(-1, 1, 7), new Cell(1, 0, 12), new Cell(0, 2, 19),
            new Cell(1, 2, 27), new Cell(-2, 0, 37), new Cell(0, -1, 48));
    // Keep punctures and the existing 12/13-texel budget for slashes. A blade
    // paints the whole line on contact, then a few isolated pixels wick out.
    private static final List<Cell> SKIN_PUNCTURE = extend(PUNCTURE, new Cell(-1, 1, 31), new Cell(2, 0, 44));
    private static final List<Cell> SKIN_SLASH = List.of(
            new Cell(-3, 0, 0, true), new Cell(-2, 0, 0, true), new Cell(-1, 0, 0, true),
            new Cell(0, 0, 0, true), new Cell(1, 0, 0, true), new Cell(2, 0, 0, true), new Cell(3, 0, 0, true),
            new Cell(-2, -1, 3), new Cell(1, 1, 7), new Cell(-1, -1, 15), new Cell(2, 1, 28), new Cell(1, 2, 46));
    private static final List<Cell> SKIN_SLASH_EXTRA = extend(SKIN_SLASH, new Cell(0, 1, 39));

    // First octant (U+V). The four quarter turns of the straight and diagonal templates
    // cover all eight directions without allocating a list for every visible wound each frame.
    private static final List<Cell> DIAGONAL = diagonal(SKIN_SLASH);
    private static final List<Cell> DIAGONAL_EXTRA = diagonal(SKIN_SLASH_EXTRA);

    private static List<Cell> diagonal(List<Cell> cells) {
        return cells.stream().map(cell -> new Cell(cell.u, cell.v + cell.u, cell.delay, cell.core)).toList();
    }

    static List<Cell> diagonalSlash(long seed) {
        return (seed & 4) == 0 ? DIAGONAL : DIAGONAL_EXTRA;
    }

    static final int FLOW_START = 60;
    private static final int[][] NEIGHBORS = {{0, 1}, {1, 0}, {0, -1}, {-1, 0}};

    private PixelBlood() {}

    static List<Cell> cells(String kind) {
        return switch (kind) {
            case "arrow", "gun" -> PUNCTURE;
            case "slash" -> SLASH;
            default -> SPLASH;
        };
    }

    private static List<Cell> extend(List<Cell> base, Cell... extra) {
        var cells = new ArrayList<>(base);
        cells.addAll(List.of(extra));
        return List.copyOf(cells);
    }

    static List<Cell> skinCells(String kind, long seed) {
        return switch (kind) {
            case "arrow", "gun" -> SKIN_PUNCTURE;
            case "slash" -> (seed & 4) == 0 ? SKIN_SLASH : SKIN_SLASH_EXTRA;
            default -> SPLASH;
        };
    }

    /** Snap to the containing model texel, also when the contact lands exactly on the far edge. */
    static double texel(double coordinate, double min, double max) {
        return min + Mth.clamp(Mth.floor(coordinate - min), 0, Mth.ceil(max - min) - 1);
    }

    record Point(int u, int v) {}

    @FunctionalInterface
    interface Height {
        double worldY(int u, int v);

        default boolean connects(Point from, Point to) { return true; }
        default void deposited(Point point) {}
        default int stepTicks(int count) { return 13 + count * 8; }
        default int retryUntil() { return FLOW_START + 30; }
    }

    static int flowLength(long seed) {
        int bucket = Math.floorMod((int) (seed ^ (seed >>> 32)), 100);
        int variation = (int) (seed >>> 16) & 0xff;
        if (bucket < 30) return 0;
        if (bucket < 88) return 2 + variation % 3;
        if (bucket < 98) return 5 + variation % 3;
        return 8 + variation % 4;
    }

    static class Flow {
        final List<Point> trail = new ArrayList<>();
        private final int limit;
        private int nextTick;

        Flow(int limit) {
            this(limit, FLOW_START);
        }

        Flow(int limit, int firstTick) {
            this.limit = limit;
            nextTick = firstTick;
        }

        void advance(List<Cell> spread, long seed, long age, Height height) {
            while (trail.size() < limit && age >= nextTick) {
                Point next = null;
                if (trail.isEmpty()) {
                    double lowest = Double.POSITIVE_INFINITY;
                    for (Cell cell : spread) {
                        Point candidate = lowerNeighbor(new Point(cell.u(seed), cell.v(seed)), spread, seed, height);
                        if (candidate == null) continue;
                        double y = height.worldY(candidate.u, candidate.v);
                        if (y < lowest) {
                            next = candidate;
                            lowest = y;
                        }
                    }
                } else {
                    next = lowerNeighbor(trail.get(trail.size() - 1), spread, seed, height);
                }
                if (next == null) {
                    // On a horizontal or clipped face, retry at most once per ten ticks during the fresh stage.
                    nextTick = age < height.retryUntil() ? (int) age + 10 : Integer.MAX_VALUE;
                    return;
                }
                trail.add(next);
                height.deposited(next);
                nextTick += height.stepTicks(trail.size());
            }
        }

        private Point lowerNeighbor(Point from, List<Cell> spread, long seed, Height height) {
            double sourceY = height.worldY(from.u, from.v);
            if (!Double.isFinite(sourceY)) return null;
            double lowest = sourceY - .008;
            Point next = null;
            for (int[] offset : NEIGHBORS) {
                Point point = new Point(from.u + offset[0], from.v + offset[1]);
                if (trail.contains(point) || !height.connects(from, point)) continue;
                double y = height.worldY(point.u, point.v);
                if (y >= lowest) continue;
                boolean painted = false;
                for (Cell cell : spread) {
                    if (cell.u(seed) == point.u && cell.v(seed) == point.v) {
                        painted = true;
                        break;
                    }
                }
                if (painted) continue;
                next = point;
                lowest = y;
            }
            return next;
        }

        boolean due(long age) {
            return trail.size() < limit && age >= nextTick && nextTick != Integer.MAX_VALUE;
        }
    }
}
