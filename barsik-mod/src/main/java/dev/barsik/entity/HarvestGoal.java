package dev.barsik.entity;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import java.util.List;

/**
 * Барсик собирает созревший урожай (пшеница, морковь, картофель, свёкла) на грядках,
 * сразу сажает заново, а пустую грядку засеивает, если в сумке есть семена.
 */
public class HarvestGoal extends Goal {

    private final BarsikEntity barsik;
    private final Set<BlockPos> skip = new HashSet<>();

    private BlockPos target;
    private boolean plantTask;
    private Item plantItem;
    private long workStart;
    private int repath;
    private int pathFails;
    private int harvested;
    private int planted;

    public HarvestGoal(BarsikEntity barsik) {
        this.barsik = barsik;
        this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override
    public boolean canStart() {
        return barsik.getMode() == BarsikMode.HARVEST;
    }

    @Override
    public boolean shouldContinue() {
        return barsik.getMode() == BarsikMode.HARVEST;
    }

    @Override
    public void start() {
        skip.clear();
        target = null;
        workStart = -1;
        repath = 0;
        pathFails = 0;
        harvested = 0;
        planted = 0;
    }

    @Override
    public void stop() {
        barsik.getNavigation().stop();
    }

    private void finish(String message) {
        barsik.getNavigation().stop();
        barsik.setMode(BarsikMode.FOLLOW);
        barsik.say(message);
    }

    private static Block cropFor(Item item) {
        if (item == Items.WHEAT_SEEDS) return Blocks.WHEAT;
        if (item == Items.CARROT) return Blocks.CARROTS;
        if (item == Items.POTATO) return Blocks.POTATOES;
        if (item == Items.BEETROOT_SEEDS) return Blocks.BEETROOTS;
        return null;
    }

    /** Любой посадочный материал из сумки (null, если ничего нет). */
    private Item findSeedItem() {
        SimpleInventory inv = barsik.getBarsikInventory();
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (!s.isEmpty() && cropFor(s.getItem()) != null) return s.getItem();
        }
        return null;
    }

    private boolean findWork(ServerWorld world) {
        BlockPos origin = barsik.getBlockPos();
        LivingEntity owner = barsik.getOwner();
        Item seed = findSeedItem();
        int radius = barsik.getHarvestRadius();
        double limit = barsik.getIndependenceRadius();

        double best = Double.MAX_VALUE;
        BlockPos bestPos = null;
        boolean bestPlant = false;

        for (BlockPos p : BlockPos.iterate(origin.add(-radius, -3, -radius), origin.add(radius, 3, radius))) {
            if (skip.contains(p)) continue;
            if (!world.getBlockState(p.down()).isOf(Blocks.FARMLAND)) continue;

            BlockState s = world.getBlockState(p);
            boolean harvest = s.getBlock() instanceof CropBlock crop && crop.isMature(s);
            boolean plant = !harvest && seed != null && s.isAir();
            if (!harvest && !plant) continue;

            if (owner != null && p.getSquaredDistance(owner.getBlockPos()) > limit * limit) continue;

            double d = p.getSquaredDistance(origin);
            if (d < best) {
                best = d;
                bestPos = p.toImmutable();
                bestPlant = plant;
            }
        }
        if (bestPos == null) return false;
        target = bestPos;
        plantTask = bestPlant;
        plantItem = bestPlant ? seed : null;
        workStart = -1;
        pathFails = 0;
        return true;
    }

    @Override
    public void tick() {
        if (!(barsik.getWorld() instanceof ServerWorld world)) return;

        if (target == null) {
            if (!findWork(world)) {
                finish(harvested + planted > 0
                        ? "Готово! Собрал грядок: " + harvested + ", посадил: " + planted + "."
                        : "Не вижу тут грядок с урожаем.");
                return;
            }
        }

        double dx = barsik.getX() - (target.getX() + 0.5);
        double dz = barsik.getZ() - (target.getZ() + 0.5);
        boolean close = Math.sqrt(dx * dx + dz * dz) <= 2.5 && Math.abs(barsik.getY() - target.getY()) <= 2.5;

        if (close) {
            barsik.getNavigation().stop();
            barsik.getLookControl().lookAt(Vec3d.ofCenter(target));
            long now = world.getTime();
            if (workStart < 0) {
                workStart = now;
                barsik.swingHand(Hand.MAIN_HAND);
            }
            if (now - workStart >= 5) {
                doWork(world);
                target = null;
                workStart = -1;
            }
        } else if (--repath <= 0) {
            repath = 10;
            Path path = barsik.getNavigation().findPathTo(target, 1);
            if (path == null) {
                if (++pathFails >= 4) {
                    skip.add(target);
                    target = null;
                    pathFails = 0;
                }
            } else {
                pathFails = 0;
                barsik.getNavigation().startMovingAlong(path, 1.1);
            }
        }
    }

    private void doWork(ServerWorld world) {
        BlockState state = world.getBlockState(target);

        if (plantTask) {
            Block crop = cropFor(plantItem);
            if (crop != null && state.isAir() && world.getBlockState(target.down()).isOf(Blocks.FARMLAND)
                    && barsik.takeOne(plantItem)) {
                world.setBlockState(target, crop.getDefaultState());
                world.playSound(null, target, SoundEvents.ITEM_CROP_PLANT, SoundCategory.BLOCKS, 1.0f, 1.0f);
                planted++;
            } else {
                skip.add(target);
            }
            return;
        }

        if (state.getBlock() instanceof CropBlock cropBlock && cropBlock.isMature(state)) {
            Item seedItem = cropBlock.getPickStack(world, target, state).getItem();
            List<ItemStack> drops = Block.getDroppedStacks(state, world, target, null, barsik, ItemStack.EMPTY);
            world.breakBlock(target, false, barsik);
            for (ItemStack drop : drops) {
                barsik.giveItem(drop);
            }
            harvested++;
            if (harvested % 2 == 0) barsik.addXp(1);
            // сразу сажаем заново
            if (barsik.takeOne(seedItem)) {
                world.setBlockState(target, cropBlock.getDefaultState());
                world.playSound(null, target, SoundEvents.ITEM_CROP_PLANT, SoundCategory.BLOCKS, 1.0f, 1.0f);
            }
        } else {
            skip.add(target);
        }
    }
}
