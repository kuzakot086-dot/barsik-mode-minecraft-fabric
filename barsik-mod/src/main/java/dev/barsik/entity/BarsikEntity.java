package dev.barsik.entity;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.FoodComponent;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.goal.FollowOwnerGoal;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.goal.WanderAroundFarGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.passive.CatEntity;
import net.minecraft.entity.passive.CatVariant;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.registry.Registries;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * Барсик: рыжий кот-помощник. Наследуем CatEntity, чтобы бесплатно получить
 * модель, анимации и текстуры кота.
 */
public class BarsikEntity extends CatEntity {
    public static final float FOOD_MAX = 20.0f;
    /** Раз в сколько тиков падает сытость (600 тиков = 30 сек). */
    private static final int HUNGER_INTERVAL = 600;
    /** Сытость падает за интервал: в покое / на работе. */
    private static final float HUNGER_IDLE = 0.5f;
    private static final float HUNGER_WORK = 1.0f;
    /** Через сколько тиков голода без еды Барсик сам идёт на охоту (600 = 30 сек). */
    private static final int AUTO_HUNT_DELAY = 600;

    private static final TrackedData<Integer> MODE =
            DataTracker.registerData(BarsikEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Float> FOOD =
            DataTracker.registerData(BarsikEntity.class, TrackedDataHandlerRegistry.FLOAT);

    private final SimpleInventory inventory = new SimpleInventory(27);
    private int hungryTicks;

    public BarsikEntity(EntityType<? extends CatEntity> type, World world) {
        super(type, world);
        this.setCustomName(Text.literal("Барсик"));
        this.setCustomNameVisible(true);
        this.setPersistent();
    }

    public static DefaultAttributeContainer.Builder createBarsikAttributes() {
        // 20 HP = 10 сердец, как у игрока
        return CatEntity.createCatAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 20.0);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(MODE, BarsikMode.FOLLOW.id);
        builder.add(FOOD, FOOD_MAX);
    }

    @Override
    protected void initGoals() {
        this.goalSelector.add(1, new SwimGoal(this));
        this.goalSelector.add(2, new HuntFoodGoal(this));
        this.goalSelector.add(2, new ChopWoodGoal(this));
        this.goalSelector.add(3, new FollowModeGoal(this, 1.2, 6.0f, 2.5f));
        this.goalSelector.add(4, new WanderModeGoal(this, 0.8));
        this.goalSelector.add(5, new LookAtEntityGoal(this, PlayerEntity.class, 8.0f));
        this.goalSelector.add(6, new LookAroundGoal(this));
    }

    @Nullable
    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason, @Nullable EntityData entityData) {
        EntityData data = super.initialize(world, difficulty, spawnReason, entityData);
        this.setVariant(Registries.CAT_VARIANT.entryOf(CatVariant.RED)); // рыжий
        this.setHealth(this.getMaxHealth());
        return data;
    }

    @Override
    public boolean canImmediatelyDespawn(double distanceSquared) {
        return false;
    }

    // ---------- геттеры / сеттеры ----------

    public BarsikMode getMode() {
        return BarsikMode.byId(this.dataTracker.get(MODE));
    }

    public void setMode(BarsikMode mode) {
        this.dataTracker.set(MODE, mode.id);
    }

    public float getFood() {
        return this.dataTracker.get(FOOD);
    }

    public void setFood(float value) {
        this.dataTracker.set(FOOD, Math.max(0.0f, Math.min(FOOD_MAX, value)));
    }

    public SimpleInventory getBarsikInventory() {
        return inventory;
    }

    /** Положить предмет в сумку; что не влезло, выпадает на землю. */
    public void giveItem(ItemStack stack) {
        if (stack.isEmpty()) return;
        ItemStack rest = inventory.addStack(stack);
        if (!rest.isEmpty()) this.dropStack(rest);
    }

    /** Сколько «питательности» еды лежит в сумке. */
    public int foodStock() {
        int sum = 0;
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack s = inventory.getStack(i);
            if (isFood(s)) sum += nutrition(s) * s.getCount();
        }
        return sum;
    }

    // ---------- речь ----------

    public void say(String message) {
        if (this.getWorld().isClient) return;
        LivingEntity owner = this.getOwner();
        if (owner instanceof ServerPlayerEntity player) {
            player.sendMessage(Text.literal("<Барсик> " + message), false);
        }
    }

    // ---------- меню ----------

    /**
     * Вызывается на сервере, когда игрок выбрал пункт колеса.
     * 1 охота, 2 за мной, 3 гуляй, 10 рубка дерева, 99 инвентарь.
     */
    public void handleAction(ServerPlayerEntity player, int action) {
        switch (action) {
            case 1 -> startHunt(false);
            case 2 -> {
                setMode(BarsikMode.FOLLOW);
                say("Иду за тобой!");
            }
            case 3 -> {
                setMode(BarsikMode.WANDER);
                say("Пойду погуляю, только не уходи далеко.");
            }
            case 10 -> {
                setMode(BarsikMode.CHOP);
                say("Иду рубить дерево!");
            }
            case 11 -> say("Урожай я пока собирать не умею, но скоро научусь!");
            case 99 -> openInventory(player);
            default -> say("Это я пока не умею, но скоро научусь!");
        }
    }

    private void startHunt(boolean auto) {
        if (foodStock() >= 12) {
            say("У меня уже есть еда в сумке!");
            return;
        }
        setMode(BarsikMode.HUNT);
        say(auto ? "Ты меня не покормил, иду охотиться сам!" : "Иду охотиться за едой!");
    }

    private void openInventory(ServerPlayerEntity player) {
        player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                (syncId, playerInv, p) -> GenericContainerScreenHandler.createGeneric9x3(syncId, playerInv, inventory),
                Text.literal("Инвентарь Барсика")));
    }

    // ---------- взаимодействие ----------

    @Override
    public ActionResult interactMob(PlayerEntity player, Hand hand) {
        if (hand != Hand.MAIN_HAND) return ActionResult.PASS;
        boolean client = this.getWorld().isClient;

        // Первый клик: Барсик выбирает хозяина
        if (this.getOwnerUuid() == null) {
            if (!client) {
                this.setTamed(true, true);
                this.setOwner(player);
                say("Привет! Я Барсик. Нажми R, чтобы открыть моё меню.");
            }
            return ActionResult.success(client);
        }

        if (!player.getUuid().equals(this.getOwnerUuid())) return ActionResult.PASS;

        ItemStack held = player.getStackInHand(hand);
        if (isFood(held)) {
            if (!client) {
                if (getFood() >= FOOD_MAX) {
                    say("Я сыт, спасибо!");
                } else {
                    setFood(getFood() + nutrition(held));
                    if (!player.getAbilities().creativeMode) held.decrement(1);
                    this.playSound(SoundEvents.ENTITY_CAT_EAT, 1.0f, 1.0f);
                    say("Спасибо, вкусно!");
                }
            }
            return ActionResult.success(client);
        }

        if (!client && player instanceof ServerPlayerEntity sp) {
            openInventory(sp);
        }
        return ActionResult.success(client);
    }

    // ---------- еда и голод ----------

    private static boolean isFood(ItemStack stack) {
        return !stack.isEmpty() && stack.contains(DataComponentTypes.FOOD);
    }

    private static int nutrition(ItemStack stack) {
        FoodComponent food = stack.get(DataComponentTypes.FOOD);
        return food == null ? 0 : food.nutrition();
    }

    private boolean hasFoodInInventory() {
        for (int i = 0; i < inventory.size(); i++) {
            if (isFood(inventory.getStack(i))) return true;
        }
        return false;
    }

    private void tryAutoEat() {
        if (getFood() > 12.0f) return;
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack stack = inventory.getStack(i);
            if (isFood(stack)) {
                setFood(getFood() + nutrition(stack));
                stack.decrement(1);
                this.playSound(SoundEvents.ENTITY_CAT_EAT, 1.0f, 1.0f);
                say("Ням-ням!");
                return;
            }
        }
    }

    @Override
    public void mobTick() {
        super.mobTick();
        if (this.getWorld().isClient) return;

        int t = this.age;
        BarsikMode mode = getMode();
        boolean working = mode == BarsikMode.CHOP || mode == BarsikMode.HUNT;

        if (t % HUNGER_INTERVAL == 0) setFood(getFood() - (working ? HUNGER_WORK : HUNGER_IDLE));
        if (t % 40 == 0) tryAutoEat();

        boolean hungry = getFood() <= 8.0f && !hasFoodInInventory();

        // просит еду (раз в минуту)
        if (t % 1200 == 0 && hungry) {
            say("Я голоден, дай поесть!");
        }

        // еду не дали -> сам идёт на охоту
        if (hungry && (mode == BarsikMode.FOLLOW || mode == BarsikMode.WANDER)) {
            if (++hungryTicks >= AUTO_HUNT_DELAY) {
                hungryTicks = 0;
                startHunt(true);
            }
        } else {
            hungryTicks = 0;
        }

        // голодание: теряет сердца, но не умирает от голода (останавливается на 1 сердце)
        if (getFood() <= 0.0f && t % 80 == 0 && getHealth() > 2.0f) {
            this.damage(this.getDamageSources().starve(), 1.0f);
        }
        // сытый Барсик медленно лечится
        if (getFood() >= 14.0f && t % 100 == 0 && getHealth() < getMaxHealth()) {
            this.heal(1.0f);
        }
    }

    // ---------- сохранение ----------

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("BarsikMode", getMode().id);
        nbt.putFloat("BarsikFood", getFood());
        nbt.put("BarsikInv", inventory.toNbtList(this.getRegistryManager()));
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.contains("BarsikMode")) setMode(BarsikMode.byId(nbt.getInt("BarsikMode")));
        if (nbt.contains("BarsikFood")) setFood(nbt.getFloat("BarsikFood"));
        if (nbt.contains("BarsikInv", NbtElement.LIST_TYPE)) {
            inventory.readNbtList(nbt.getList("BarsikInv", NbtElement.COMPOUND_TYPE), this.getRegistryManager());
        }
    }

    @Override
    protected void dropInventory() {
        super.dropInventory();
        for (int i = 0; i < inventory.size(); i++) {
            this.dropStack(inventory.getStack(i));
        }
        inventory.clear();
    }

    // ---------- цели ИИ ----------

    private static class FollowModeGoal extends FollowOwnerGoal {
        private final BarsikEntity barsik;

        FollowModeGoal(BarsikEntity barsik, double speed, float startDistance, float stopDistance) {
            super(barsik, speed, startDistance, stopDistance);
            this.barsik = barsik;
        }

        @Override
        public boolean canStart() {
            return barsik.getMode() == BarsikMode.FOLLOW && super.canStart();
        }

        @Override
        public boolean shouldContinue() {
            return barsik.getMode() == BarsikMode.FOLLOW && super.shouldContinue();
        }
    }

    private static class WanderModeGoal extends WanderAroundFarGoal {
        private final BarsikEntity barsik;

        WanderModeGoal(BarsikEntity barsik, double speed) {
            super(barsik, speed);
            this.barsik = barsik;
        }

        @Override
        public boolean canStart() {
            return barsik.getMode() == BarsikMode.WANDER && super.canStart();
        }

        @Override
        public boolean shouldContinue() {
            return barsik.getMode() == BarsikMode.WANDER && super.shouldContinue();
        }
    }
}
