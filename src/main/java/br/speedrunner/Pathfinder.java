package br.speedrunner;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Direction;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.*;

/** A* sobre blocos: andar, subir 1, descer até 3, cavar, fazer ponte e pilar. */
public class Pathfinder {
    private static class Node {
        final BlockPos pos; final Node parent; final double g, h;
        Node(BlockPos p, Node parent, double g, double h) { pos = p; this.parent = parent; this.g = g; this.h = h; }
    }

    static boolean open(World w, BlockPos p) {
        return w.getBlockState(p).getCollisionShape(w, p).isEmpty() && !w.getFluidState(p).is(FluidTags.LAVA);
    }

    static boolean floor(World w, BlockPos p) {
        return !w.getBlockState(p).getCollisionShape(w, p).isEmpty() || w.getFluidState(p).is(FluidTags.WATER);
    }

    /** Custo para liberar um bloco; negativo = não pode passar. */
    private static double clearCost(World w, BlockPos p) {
        if (w.getFluidState(p).is(FluidTags.LAVA)) return -1;
        if (open(w, p)) return 0;
        BlockState s = w.getBlockState(p);
        float hard = s.getDestroySpeed(w, p);
        // nunca cava obsidiana: protege a moldura do portal
        if (hard < 0 || s.getBlock() == Blocks.END_PORTAL_FRAME || s.getBlock() == Blocks.OBSIDIAN) return -1;
        for (Direction d : Direction.values())
            if (d != Direction.DOWN && w.getFluidState(p.relative(d)).is(FluidTags.LAVA)) return -1;
        return 2 + Math.min(hard, 50) * 2;
    }

    static List<BlockPos> find(World w, BlockPos start, BlockPos goal, double radius, boolean canPlace, Set<BlockPos> avoid) {
        PriorityQueue<Node> queue = new PriorityQueue<>(Comparator.comparingDouble((Node n) -> n.g + n.h * 1.3));
        Map<BlockPos, Double> cost = new HashMap<>();
        Node first = new Node(start, null, 0, dist(start, goal)), best = first;
        queue.add(first);
        cost.put(start, 0.0);
        for (int count = 0; !queue.isEmpty() && count < 2500; count++) {
            Node n = queue.poll();
            if (n.h < best.h) best = n;
            if (n.h <= radius) { best = n; break; }
            BlockPos p = n.pos;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos side = p.relative(d);
                // mesmo nível (com ponte) ou queda
                if (floor(w, side.below())) add(w, queue, cost, n, side, goal, 1, avoid, side, side.above());
                else {
                    for (int drop = 2; drop <= 4; drop++) {
                        BlockPos land = side.below(drop - 1);
                        if (!open(w, land)) break;
                        if (floor(w, land.below())) {
                            add(w, queue, cost, n, land, goal, drop, avoid, side, side.above(), land);
                            break;
                        }
                    }
                    if (canPlace) add(w, queue, cost, n, side, goal, 7, avoid, side, side.above());
                }
                // subir um degrau
                BlockPos up = side.above();
                if (floor(w, side) || canPlace)
                    add(w, queue, cost, n, up, goal, floor(w, side) ? 2 : 8, avoid, p.above(2), up, up.above());
                // descer cavando em escada
                BlockPos down = side.below();
                if (!open(w, down) && floor(w, down.below()))
                    add(w, queue, cost, n, down, goal, 2, avoid, side.above(), side, down);
            }
            if (canPlace) add(w, queue, cost, n, p.above(), goal, 8, avoid, p.above(2)); // pilar
            if (floor(w, p.below(2))) add(w, queue, cost, n, p.below(), goal, 3, avoid, p.below()); // cavar para baixo
        }
        LinkedList<BlockPos> path = new LinkedList<>();
        for (Node n = best; n.parent != null; n = n.parent) path.addFirst(n.pos);
        return new ArrayList<>(path);
    }

    private static void add(World w, PriorityQueue<Node> queue, Map<BlockPos, Double> cost, Node from, BlockPos to,
                            BlockPos goal, double base, Set<BlockPos> avoid, BlockPos... clear) {
        if (to.getY() < 1 || to.getY() > 250 || w.getFluidState(to.below()).is(FluidTags.LAVA)) return;
        double g = from.g + base + (avoid.contains(to) ? 25 : 0);
        for (BlockPos c : clear) {
            double extra = clearCost(w, c);
            if (extra < 0) return;
            g += extra;
        }
        Double old = cost.get(to);
        if (old != null && old <= g) return;
        cost.put(to, g);
        queue.add(new Node(to, from, g, dist(to, goal)));
    }

    private static double dist(BlockPos a, BlockPos b) {
        return Math.sqrt(a.distSqr(b));
    }
}
