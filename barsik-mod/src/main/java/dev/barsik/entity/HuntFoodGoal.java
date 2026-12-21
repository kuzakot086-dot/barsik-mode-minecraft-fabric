package dev.barsik.entity;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.ChickenEntity;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.passive.RabbitEntity;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

/** Барсик охотится на коров, свиней, овец, кур и кроликов, пока не соберёт достаточно еды. */
public class HuntFoodGoal extends Goal {
    /** Сколько «питательности» еды в сумке считается достаточным. */
    private static final int ENOUGH_FOOD = 12;

    private final BarsikEntity barsik;
    private AnimalEntity target;
    private BlockPos lastPos;
    private int attackCooldown;
    private int repath;
    private int killed;

    public HuntFoodGoal(BarsikEntity barsik) {
        this.barsik = barsik;
        this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override
    public boolean canStart() {
        return barsik.getMode() == BarsikMode.HUNT;
    }

    @Override
    public boolean shouldContinue() {
        return barsik.getMode() == BarsikMode.HUNT;
    }

    @Override
    public void start() {
        target = null;
        lastPos = null;
        attackCooldown = 0;
        repath = 0;
        killed = 0;
    }

    @Override
    public void stop() {
        barsik.getNavigation().stop();
        target = null;
    }

    private void finish(String message) {
        barsik.getNavigation().stop();
        barsik.setMode(BarsikMode.FOLLOW);
        barsik.say(message);
    }

    private AnimalEntity findTarget() {
        double radius = barsik.getHuntRadius();
        Box box = barsik.getBoundingBox().expand(radius, 8.0, radius);
        List<AnimalEntity> list = barsik.getWorld().getEntitiesByClass(AnimalEntity.class, box,
                a -> a.isAlive() && (a instanceof CowEntity || a instanceof PigEntity
                        || a instanceof SheepEntity || a instanceof ChickenEntity || a instanceof RabbitEntity));
        list.sort(Comparator.comparingDouble(a -> a.squaredDistanceTo(barsik)));
        return list.isEmpty() ? null : list.get(0);
    }

    private void collectLoot() {
        if (lastPos == null) return;
        Box box = new Box(lastPos).expand(5.0);
        for (ItemEntity item : barsik.getWorld().getEntitiesByClass(ItemEntity.class, box, i -> true)) {
            barsik.giveItem(item.getStack().copy());
            item.discard();
        }
    }

    @Override
    public void tick() {
        if (target == null || !target.isAlive()) {
            if (target != null) {
                killed++;
                barsik.addXp(3);
                collectLoot();
                target = null;
            }
            if (barsik.foodStock() >= ENOUGH_FOOD) {
                finish("Поохотился! Еды в сумке хватит надолго.");
                return;
            }
            target = findTarget();
            if (target == null) {
                finish(killed > 0
                        ? "Больше дичи рядом нет, но кое-что добыл."
                        : "Не вижу тут дичи, пойду с тобой.");
                return;
            }
        }

        lastPos = target.getBlockPos();
        barsik.getLookControl().lookAt(target, 30.0f, 30.0f);

        if (barsik.squaredDistanceTo(target) > 4.0) {
            if (--repath <= 0) {
                repath = 8;
                barsik.getNavigation().startMovingTo(target, 1.3);
            }
        } else {
            barsik.getNavigation().stop();
            if (--attackCooldown <= 0) {
                barsik.tryAttack(target);
                attackCooldown = 10;
            }
        }
    }
}
