package dev.barsik.entity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.LeavesBlock;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/** Барсик находит ближайшее настоящее дерево, подходит и срубает брёвна (скорость зависит от уровня инструмента). */
public class ChopWoodGoal extends Goal {
    private static final int TARGET_LOGS = 32;
    private static final int SEARCH_RADIUS = 16;

    private final BarsikEntity barsik;
    private final ArrayDeque<BlockPos> logs = new ArrayDeque<>();
    private final Set<BlockPos> rejected = new HashSet<>();
    private BlockPos base;
    private BlockPos breaking;
    private long breakStart;
    private int breakNeeded;
    private long lastSwing;
    private int chopped;
    private int repath;
    private int pathFails;

    public ChopWoodGoal(BarsikEntity barsik) {
        this.barsik = barsik;
        this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override
    public boolean canStart() {
        return barsik.getMode() == BarsikMode.CHOP;
    }

    @Override
    public boolean shouldContinue() {
        return barsik.getMode() == BarsikMode.CHOP;
    }

    @Override
    public void start() {
        logs.clear();
        rejected.clear();
        base = null;
        breaking = null;
        chopped = 0;
        repath = 0;
        pathFails = 0;
    }

    @Override
    public void stop() {
        barsik.getNavigation().stop();
        clearCrack();
    }

    private void clearCrack() {
        if (breaking != null) {
            barsik.getWorld().setBlockBreakingInfo(barsik.getId(), breaking, -1);
            breaking = null;
        }
    }

    private void finish(String message) {
        barsik.getNavigation().stop();
        clearCrack();
        barsik.setMode(BarsikMode.FOLLOW);
        barsik.say(message);
    }

    @Override
    public void tick() {
        if (!(barsik.getWorld() instanceof ServerWorld world)) return;

        if (logs.isEmpty()) {
            clearCrack();
            if (chopped >= TARGET_LOGS) {
                finish("Готово! Нарубил брёвен: " + chopped + ". Лежат в моей сумке.");
                return;
            }
            if (!findTree(world)) {
                finish(chopped > 0
                        ? "Деревьев рядом больше нет. Нарубил брёвен: " + chopped + "."
                        : "Не вижу тут деревьев, куда мне идти?");
                return;
            }
            pathFails = 0;
        }

        double dx = barsik.getX() - (base.getX() + 0.5);
        double dz = barsik.getZ() - (base.getZ() + 0.5);
        boolean close = Math.sqrt(dx * dx + dz * dz) <= 3.0 && Math.abs(barsik.getY() - base.getY()) <= 4.0;

        if (close) {
            barsik.getNavigation().stop();
            BlockPos first = logs.peekFirst();
            barsik.getLookControl().lookAt(Vec3d.ofCenter(first));
            long now = world.getTime();

            if (breaking == null || !breaking.equals(first)) {
                clearCrack();
                breaking = first;
                breakStart = now;
                breakNeeded = BarsikTools.breakTicks(world, first, world.getBlockState(first), barsik.getToolTier());
            }
            if (now - lastSwing >= 6) {
                barsik.swingHand(Hand.MAIN_HAND);
                lastSwing = now;
            }
            long elapsed = now - breakStart;
            if (elapsed >= breakNeeded) {
                world.setBlockBreakingInfo(barsik.getId(), first, -1);
                breaking = null;
                chopOne(world);
            } else {
                world.setBlockBreakingInfo(barsik.getId(), first, (int) Math.min(9, elapsed * 10 / breakNeeded));
            }
        } else {
            clearCrack();
            if (--repath <= 0) {
                repath = 10;
                Path path = barsik.getNavigation().findPathTo(base, 1);
                if (path == null) {
                    if (++pathFails >= 4) {
                        // до этого дерева не добраться, пробуем другое
                        logs.clear();
                        pathFails = 0;
                    }
                } else {
                    pathFails = 0;
                    barsik.getNavigation().startMovingAlong(path, 1.1);
                }
            }
        }
    }

    private void chopOne(ServerWorld world) {
        BlockPos pos = logs.pollFirst();
        if (pos == null) return;
        BlockState state = world.getBlockState(pos);
        if (state.isIn(BlockTags.LOGS)) {
            List<ItemStack> drops = Block.getDroppedStacks(state, world, pos, world.getBlockEntity(pos), barsik, ItemStack.EMPTY);
            world.breakBlock(pos, false, barsik);
            for (ItemStack drop : drops) {
                barsik.giveItem(drop);
            }
            chopped++;
            barsik.addXp(1);
        }
        if (!logs.isEmpty()) base = logs.peekFirst();
    }

    private boolean findTree(ServerWorld world) {
        BlockPos origin = barsik.getBlockPos();
        List<BlockPos> candidates = new ArrayList<>();
        for (BlockPos p : BlockPos.iterate(
                origin.add(-SEARCH_RADIUS, -4, -SEARCH_RADIUS),
                origin.add(SEARCH_RADIUS, 12, SEARCH_RADIUS))) {
            if (world.getBlockState(p).isIn(BlockTags.LOGS) && !rejected.contains(p)) {
                candidates.add(p.toImmutable());
            }
        }
        candidates.sort(Comparator.comparingDouble(p -> p.getSquaredDistance(origin)));

        LivingEntity owner = barsik.getOwner();
        int tries = 0;
        for (BlockPos candidate : candidates) {
            if (rejected.contains(candidate)) continue;
            if (++tries > 40) break;

            List<BlockPos> group = floodLogs(world, candidate);
            rejected.addAll(group);

            if (!isNaturalTree(world, group)) continue;
            double limit = barsik.getIndependenceRadius();
            if (owner != null && candidate.getSquaredDistance(owner.getBlockPos()) > limit * limit) continue;

            group.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY)
                    .thenComparingDouble(p -> p.getSquaredDistance(origin)));
            logs.clear();
            logs.addAll(group);
            base = logs.peekFirst();
            return true;
        }
        return false;
    }

    private List<BlockPos> floodLogs(ServerWorld world, BlockPos start) {
        List<BlockPos> out = new ArrayList<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty() && out.size() < 128) {
            BlockPos p = queue.poll();
            out.add(p);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        BlockPos n = p.add(dx, dy, dz);
                        if (seen.contains(n)) continue;
                        if (world.getBlockState(n).isIn(BlockTags.LOGS)) {
                            seen.add(n);
                            queue.add(n);
                        }
                    }
                }
            }
        }
        return out;
    }

    /** Настоящее дерево = рядом с брёвнами есть естественная (не поставленная игроком) листва. */
    private boolean isNaturalTree(ServerWorld world, List<BlockPos> group) {
        for (BlockPos p : group) {
            for (Direction d : Direction.values()) {
                BlockState s = world.getBlockState(p.offset(d));
                if (s.getBlock() instanceof LeavesBlock && !s.get(LeavesBlock.PERSISTENT)) {
                    return true;
                }
            }
        }
        return false;
    }
}
