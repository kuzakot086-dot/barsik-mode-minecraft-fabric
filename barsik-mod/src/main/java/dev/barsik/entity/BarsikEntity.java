package dev.barsik.entity;

import java.util.function.Predicate;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.FoodComponent;
import net.minecraft.entity.Entity;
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
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.passive.CatEntity;
import net.minecraft.entity.passive.CatVariant;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.server.MinecraftServer;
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
    private static final float HUNGER_IDLE = 0.5f;
    private static final float HUNGER_WORK = 1.0f;
    /** Через сколько тиков голода без еды Барсик сам идёт на охоту (600 = 30 сек). */
    private static final int AUTO_HUNT_DELAY = 600;

    private static final TrackedData<Integer> MODE =
            DataTracker.registerData(BarsikEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Float> FOOD =
            DataTracker.registerData(BarsikEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private static final TrackedData<Integer> TOOL_TIER =
            DataTracker.registerData(BarsikEntity.class, TrackedDataHandlerRegistry.INTEGER);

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
        builder.add(TOOL_TIER, 0);
    }

    @Override
    protected void initGoals() {
        this.goalSelector.add(1, new SwimGoal(this));
        this.goalSelector.add(2, new HuntFoodGoal(this));
        this.goalSelector.add(2, new ChopWoodGoal(this));
        this.goalSelector.add(2, new HarvestGoal(this));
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

    public int getToolTier() {
        return this.dataTracker.get(TOOL_TIER);
    }

    public void setToolTier(int tier) {
        int t = Math.max(0, Math.min(BarsikTools.MAX_TIER, tier));
        this.dataTracker.set(TOOL_TIER, t);
        // чем лучше инструмент, тем сильнее удар
        EntityAttributeInstance dmg = this.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE);
        if (dmg != null) dmg.setBaseValue(3.0 + t * 1.5);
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

    /** Забрать один предмет такого типа из сумки (например, семя для посадки). */
    public boolean takeOne(Item item) {
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack s = inventory.getStack(i);
            if (!s.isEmpty() && s.isOf(item)) {
                s.decrement(1);
                return true;
            }
        }
        return false;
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

    private int countItems(Predicate<ItemStack> predicate) {
        int c = 0;
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack s = inventory.getStack(i);
            if (!s.isEmpty() && predicate.test(s)) c += s.getCount();
        }
        return c;
    }

    private void removeItems(Predicate<ItemStack> predicate, int amount) {
        for (int i = 0; i < inventory.size() && amount > 0; i++) {
            ItemStack s = inventory.getStack(i);
            if (!s.isEmpty() && predicate.test(s)) {
                int take = Math.min(amount, s.getCount());
                s.decrement(take);
                amount -= take;
            }
        }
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
     * 1 охота, 2 за мной, 3 гуляй, 10 рубка дерева, 11 урожай, 20 улучшить инструмент, 99 инвентарь.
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
                say("Иду рубить дерево! Инструмент: " + BarsikTools.name(getToolTier()).toLowerCase() + ".");
            }
            case 11 -> {
                setMode(BarsikMode.HARVEST);
                say("Иду собирать урожай!");
            }
            case 20 -> upgradeTool();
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

    /** Улучшение инструмента: рука -> дерево -> камень -> железо -> алмаз. Материалы берутся из сумки Барсика. */
    private void upgradeTool() {
        int next = getToolTier() + 1;
        if (next > BarsikTools.MAX_TIER) {
            say("У меня уже алмазный инструмент, лучше не бывает!");
            return;
        }

        Predicate<ItemStack> material;
        int need;
        String what;
        if (next == 1) {
            material = s -> s.isIn(ItemTags.LOGS);
            need = 8;
            what = "8 брёвен";
        } else if (next == 2) {
            material = s -> s.isIn(ItemTags.STONE_TOOL_MATERIALS);
            need = 16;
            what = "16 булыжника";
        } else if (next == 3) {
            material = s -> s.isOf(Items.IRON_INGOT);
            need = 8;
            what = "8 железных слитков";
        } else {
            material = s -> s.isOf(Items.DIAMOND);
            need = 3;
            what = "3 алмаза";
        }

        int have = countItems(material);
        if (have < need) {
            say("Чтобы работать «" + BarsikTools.name(next).toLowerCase() + "» инструментом, мне нужно "
                    + what + " в сумке (сейчас " + have + "). Положи их мне: правый клик по мне.");
            return;
        }
        removeItems(material, need);
        setToolTier(next);
        this.playSound(SoundEvents.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
        say("Спасибо! Теперь мой инструмент: " + BarsikTools.name(next).toLowerCase() + ".");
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

        // Первый клик: Барсик выбирает хозяина (но только один Барсик на игрока)
        if (this.getOwnerUuid() == null) {
            if (!client && player instanceof ServerPlayerEntity sp) {
                MinecraftServer server = sp.getServer();
                if (server != null) {
                    BarsikRegistry registry = BarsikRegistry.get(server);
                    if (registry.hasOther(sp.getUuid(), this.getUuid())) {
                        sp.sendMessage(Text.literal("У тебя уже есть Барсик! Можно иметь только одного."), true);
                        return ActionResult.success(false);
                    }
                    registry.register(sp.getUuid(), this.getUuid());
                }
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
        boolean working = mode == BarsikMode.CHOP || mode == BarsikMode.HUNT || mode == BarsikMode.HARVEST;

        // запись в реестре «один Барсик на игрока» (для Барсиков из старых версий мода)
        if (t % 200 == 7 && this.getOwnerUuid() != null) {
            MinecraftServer server = this.getWorld().getServer();
            if (server != null) {
                BarsikRegistry registry = BarsikRegistry.get(server);
                if (!registry.has(this.getOwnerUuid())) registry.register(this.getOwnerUuid(), this.getUuid());
            }
        }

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

    // ---------- удаление из мира ----------

    @Override
    public void remove(Entity.RemovalReason reason) {
        if (!this.getWorld().isClient && reason.shouldDestroy() && this.getOwnerUuid() != null) {
            MinecraftServer server = this.getWorld().getServer();
            if (server != null) {
                BarsikRegistry.get(server).unregister(this.getOwnerUuid(), this.getUuid());
            }
        }
        super.remove(reason);
    }

    // ---------- сохранение ----------

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("BarsikMode", getMode().id);
        nbt.putFloat("BarsikFood", getFood());
        nbt.putInt("BarsikTool", getToolTier());
        nbt.put("BarsikInv", inventory.toNbtList(this.getRegistryManager()));
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.contains("BarsikMode")) setMode(BarsikMode.byId(nbt.getInt("BarsikMode")));
        if (nbt.contains("BarsikFood")) setFood(nbt.getFloat("BarsikFood"));
        if (nbt.contains("BarsikTool")) setToolTier(nbt.getInt("BarsikTool"));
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
