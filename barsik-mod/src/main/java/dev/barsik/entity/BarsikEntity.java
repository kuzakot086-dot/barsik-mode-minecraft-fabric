package dev.barsik.entity;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.FoodComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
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
 * Барсик: кот-помощник в облике игрока (скин). Наследуем CatEntity ради готового ИИ приручения.
 * Растёт с уровнем: чем выше уровень, тем он больше, меньше боится темноты и самостоятельнее.
 */
public class BarsikEntity extends CatEntity {
    public static final float FOOD_MAX = 20.0f;
    public static final int MAX_LEVEL = 30;

    /** Раз в сколько тиков падает сытость (600 тиков = 30 сек). */
    private static final int HUNGER_INTERVAL = 600;
    private static final float HUNGER_IDLE = 0.5f;
    private static final float HUNGER_WORK = 1.0f;

    private static final Item[] AXES = {null, Items.WOODEN_AXE, Items.STONE_AXE, Items.IRON_AXE, Items.DIAMOND_AXE, Items.NETHERITE_AXE};
    private static final Item[] SWORDS = {null, Items.WOODEN_SWORD, Items.STONE_SWORD, Items.IRON_SWORD, Items.DIAMOND_SWORD, Items.NETHERITE_SWORD};
    private static final Item[] HOES = {null, Items.WOODEN_HOE, Items.STONE_HOE, Items.IRON_HOE, Items.DIAMOND_HOE, Items.NETHERITE_HOE};

    private static final TrackedData<Integer> MODE =
            DataTracker.registerData(BarsikEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Float> FOOD =
            DataTracker.registerData(BarsikEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private static final TrackedData<Integer> TOOL_TIER =
            DataTracker.registerData(BarsikEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> LEVEL =
            DataTracker.registerData(BarsikEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> XP =
            DataTracker.registerData(BarsikEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> POINTS =
            DataTracker.registerData(BarsikEntity.class, TrackedDataHandlerRegistry.INTEGER);
    /** Уровни навыков (BarsikSkills), упакованные по 4 бита: хранится (уровень - 1). */
    private static final TrackedData<Integer> SKILLS =
            DataTracker.registerData(BarsikEntity.class, TrackedDataHandlerRegistry.INTEGER);

    private final SimpleInventory inventory = new SimpleInventory(54);
    private int hungryTicks;
    private int lastBlockLearn = -100;
    private int scaredCooldown;

    public BarsikEntity(EntityType<? extends CatEntity> type, World world) {
        super(type, world);
        this.setCustomName(Text.literal("Барсик"));
        this.setCustomNameVisible(true);
        this.setPersistent();
        this.setEquipmentDropChance(EquipmentSlot.MAINHAND, 0.0f);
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
        builder.add(LEVEL, 1);
        builder.add(XP, 0);
        builder.add(POINTS, 0);
        builder.add(SKILLS, 0);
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
        this.setVariant(Registries.CAT_VARIANT.entryOf(CatVariant.RED));
        applySkillEffects(false);
        this.setHealth(this.getMaxHealth());
        applyScale();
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

    public int getLevel() {
        return this.dataTracker.get(LEVEL);
    }

    public int getXp() {
        return this.dataTracker.get(XP);
    }

    public int getPoints() {
        return this.dataTracker.get(POINTS);
    }

    /** Уровень навыка (1 и выше). */
    public int getSkill(BarsikSkills skill) {
        return ((this.dataTracker.get(SKILLS) >> (4 * skill.slot)) & 15) + 1;
    }

    private void setSkill(BarsikSkills skill, int level) {
        int shift = 4 * skill.slot;
        int packed = this.dataTracker.get(SKILLS);
        packed = (packed & ~(15 << shift)) | (((level - 1) & 15) << shift);
        this.dataTracker.set(SKILLS, packed);
    }

    /** Сколько опыта нужно, чтобы перейти с уровня level на следующий. */
    public static int xpNeeded(int level) {
        return 60 + 3 * (level - 1);
    }

    /** Размер Барсика: от 0.45 на первом уровне до 1.0 на двадцатом (дальше не растёт). */
    public static double scaleForLevel(int level) {
        int l = Math.max(1, Math.min(20, level));
        return 0.45 + (l - 1) * (0.55 / 19.0);
    }

    private void applyScale() {
        EntityAttributeInstance scale = this.getAttributeInstance(EntityAttributes.GENERIC_SCALE);
        double target = scaleForLevel(getLevel());
        if (scale != null && Math.abs(scale.getBaseValue() - target) > 0.001) {
            scale.setBaseValue(target);
            this.calculateDimensions();
        }
    }

    /** Порог света: ниже него Барсик боится. Чем выше уровень, тем он храбрее (с 12 уровня не боится). */
    public int getFearThreshold() {
        return Math.max(0, 8 - (getLevel() * 2) / 3);
    }

    public boolean isScared() {
        return this.getWorld().getLightLevel(this.getBlockPos()) < getFearThreshold();
    }

    /** На сколько блоков от хозяина Барсик отходит по делам. Растёт с уровнем. */
    public int getIndependenceRadius() {
        return Math.min(80, 12 + 2 * getLevel());
    }

    /** Радиус сбора урожая зависит от навыка «Урожай». */
    public int getHarvestRadius() {
        return BarsikSkills.harvestRadius(getSkill(BarsikSkills.HARVEST));
    }

    /** Сколько брёвен срубает за одну просьбу (навык «Дровосек»). */
    public int getChopTarget() {
        return BarsikSkills.chopTarget(getSkill(BarsikSkills.CHOP));
    }

    /** Радиус поиска дичи (навык «Охота»). */
    public int getHuntRadius() {
        return BarsikSkills.huntRadius(getSkill(BarsikSkills.HUNT));
    }

    /** Сколько рядов в сумке открыто (навык «Сумка»). */
    public int getBagRows() {
        return BarsikSkills.bagRows(getSkill(BarsikSkills.BAG));
    }

    /** Через сколько тиков голода без еды Барсик сам идёт охотиться. Чем выше уровень, тем быстрее. */
    public int getAutoHuntDelay() {
        return Math.max(200, 700 - 20 * getLevel());
    }

    public SimpleInventory getBarsikInventory() {
        return inventory;
    }

    /** Положить предмет в сумку; что не влезло, выпадает на землю. */
    public void giveItem(ItemStack stack) {
        if (stack.isEmpty()) return;
        int capacity = Math.min(inventory.size(), getBagRows() * 9);
        // сначала доукладываем в уже начатые стаки
        for (int i = 0; i < capacity && !stack.isEmpty(); i++) {
            ItemStack s = inventory.getStack(i);
            if (!s.isEmpty() && ItemStack.areItemsAndComponentsEqual(s, stack) && s.getCount() < s.getMaxCount()) {
                int move = Math.min(stack.getCount(), s.getMaxCount() - s.getCount());
                s.increment(move);
                stack.decrement(move);
            }
        }
        // потом в пустые слоты
        for (int i = 0; i < capacity && !stack.isEmpty(); i++) {
            if (inventory.getStack(i).isEmpty()) {
                inventory.setStack(i, stack.copyAndEmpty());
            }
        }
        if (!stack.isEmpty()) this.dropStack(stack);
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

    // ---------- опыт, уровни, очки навыков ----------

    /** Барсик «запоминает» то, что вы делаете рядом: добыча блоков (не чаще раза в секунду). */
    public void learnFromBlock() {
        if (this.age - lastBlockLearn < 60) return;
        lastBlockLearn = this.age;
        addXp(1);
    }

    /** Барсик запоминает, как вы побеждаете мобов рядом. */
    public void learnFromKill() {
        addXp(3);
    }

    public void addXp(int amount) {
        if (this.getWorld().isClient || amount <= 0) return;
        int level = getLevel();
        if (level >= MAX_LEVEL) return;

        int xp = getXp() + amount;
        boolean leveledUp = false;
        while (level < MAX_LEVEL && xp >= xpNeeded(level)) {
            xp -= xpNeeded(level);
            level++;
            this.dataTracker.set(POINTS, getPoints() + 1);
            leveledUp = true;
        }
        if (level >= MAX_LEVEL) xp = 0;
        this.dataTracker.set(XP, xp);

        if (leveledUp) {
            this.dataTracker.set(LEVEL, level);
            applyScale();
            this.playSound(SoundEvents.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
            say("Я вырос! Теперь у меня уровень " + level + " и новое очко навыков. Загляни в «Навыки»!");
        }
    }

    // ---------- улучшение навыков (кнопки в меню навыков) ----------

    public void upgradeTool() {
        int next = getToolTier() + 1;
        if (next > BarsikTools.MAX_TIER) {
            say("У меня уже незеритовые инструменты, лучше не бывает!");
            return;
        }
        int needLevel = BarsikTools.toolMinLevel(next);
        if (getLevel() < needLevel) {
            say("Чтобы работать " + BarsikTools.name(next).toLowerCase() + " инструментом, мне нужен уровень " + needLevel + ".");
            return;
        }
        int cost = BarsikTools.toolCost(next);
        if (getPoints() < cost) {
            say("Не хватает очков навыков: нужно " + cost + ", у меня " + getPoints() + ".");
            return;
        }
        this.dataTracker.set(POINTS, getPoints() - cost);
        this.dataTracker.set(TOOL_TIER, next);
        this.playSound(SoundEvents.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
        say("Теперь я работаю инструментом: " + BarsikTools.name(next).toLowerCase() + "!");
    }

    /** Улучшение любого навыка за очки (кроме инструментов). */
    public void upgradeSkill(BarsikSkills skill) {
        int level = getSkill(skill);
        if (level >= skill.maxLevel()) {
            say("Навык «" + skill.title + "» у меня уже на максимуме!");
            return;
        }
        int needLevel = skill.minLevel(level);
        if (getLevel() < needLevel) {
            say("Чтобы улучшить «" + skill.title + "», мне нужен уровень " + needLevel + ".");
            return;
        }
        int cost = skill.cost(level);
        if (getPoints() < cost) {
            say("Не хватает очков навыков: нужно " + cost + ", у меня " + getPoints() + ".");
            return;
        }
        this.dataTracker.set(POINTS, getPoints() - cost);
        setSkill(skill, level + 1);
        applySkillEffects(true);
        this.playSound(SoundEvents.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
        say("Улучшил навык «" + skill.title + "»! " + skill.valueText(level + 1) + ".");
    }

    /** Применяет навыки к характеристикам: здоровье, скорость, сила удара. */
    private void applySkillEffects(boolean healOnIncrease) {
        EntityAttributeInstance hp = this.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
        double wantHp = BarsikSkills.maxHealth(getSkill(BarsikSkills.HEALTH));
        if (hp != null && Math.abs(hp.getBaseValue() - wantHp) > 0.001) {
            double diff = wantHp - hp.getBaseValue();
            hp.setBaseValue(wantHp);
            if (healOnIncrease && diff > 0) this.setHealth(this.getHealth() + (float) diff);
        }

        EntityAttributeInstance speed = this.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
        double wantSpeed = BarsikSkills.speed(getSkill(BarsikSkills.SPEED));
        if (speed != null && Math.abs(speed.getBaseValue() - wantSpeed) > 0.0001) speed.setBaseValue(wantSpeed);

        EntityAttributeInstance dmg = this.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE);
        double wantDmg = 3.0 + BarsikSkills.huntDamageBonus(getSkill(BarsikSkills.HUNT));
        if (dmg != null && Math.abs(dmg.getBaseValue() - wantDmg) > 0.001) dmg.setBaseValue(wantDmg);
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
     * Вызывается на сервере, когда игрок выбрал пункт меню.
     * 1 охота, 2 за мной, 3 гуляй, 10 рубка дерева, 11 урожай,
     * 30 улучшить инструменты, 31-37 улучшить навык (BarsikSkills), 99 инвентарь.
     */
    public void handleAction(ServerPlayerEntity player, int action) {
        boolean startsWork = action == 1 || action == 3 || action == 10 || action == 11;
        if (startsWork && isScared()) {
            say("Мне страшно, тут слишком темно! Давай найдём место посветлее.");
            return;
        }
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
            case 30 -> upgradeTool();
            case 99 -> openInventory(player);
            default -> {
                BarsikSkills skill = BarsikSkills.byAction(action);
                if (skill != null) upgradeSkill(skill);
                else say("Это я пока не умею, но скоро научусь!");
            }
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
        int rows = getBagRows();
        player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                (syncId, playerInv, p) -> switch (rows) {
                    case 4 -> GenericContainerScreenHandler.createGeneric9x4(syncId, playerInv, inventory);
                    case 5 -> GenericContainerScreenHandler.createGeneric9x5(syncId, playerInv, inventory);
                    case 6 -> GenericContainerScreenHandler.createGeneric9x6(syncId, playerInv, inventory);
                    default -> GenericContainerScreenHandler.createGeneric9x3(syncId, playerInv, inventory);
                },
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

    /** В руке Барсика виден инструмент для текущей работы (если у него уже есть инструменты). */
    private void updateHeldTool() {
        int tier = getToolTier();
        BarsikMode mode = getMode();
        Item item = null;
        if (tier > 0) {
            if (mode == BarsikMode.CHOP) item = AXES[tier];
            else if (mode == BarsikMode.HUNT) item = SWORDS[tier];
            else if (mode == BarsikMode.HARVEST) item = HOES[tier];
        }
        ItemStack want = item == null ? ItemStack.EMPTY : new ItemStack(item);
        ItemStack have = this.getEquippedStack(EquipmentSlot.MAINHAND);
        if (!ItemStack.areItemsEqual(have, want)) {
            this.equipStack(EquipmentSlot.MAINHAND, want);
        }
    }

    /** Страх темноты: маленький Барсик боится, подросший нет. */
    private void fearCheck(BarsikMode mode) {
        if (scaredCooldown > 0) scaredCooldown -= 20;
        if (!isScared()) return;

        boolean busy = mode == BarsikMode.CHOP || mode == BarsikMode.HUNT
                || mode == BarsikMode.HARVEST || mode == BarsikMode.WANDER;
        if (busy) {
            setMode(BarsikMode.FOLLOW);
            this.getNavigation().stop();
            say("Тут слишком темно, мне страшно! Пойдём к свету.");
            scaredCooldown = 600;
        } else if (scaredCooldown <= 0) {
            say("Мне страшно в темноте... Не уходи далеко!");
            scaredCooldown = 1200;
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

        if (t % 10 == 0) updateHeldTool();
        if (t % 100 == 3) {
            applyScale();
            applySkillEffects(false);
        }
        if (t % 20 == 5) fearCheck(mode);

        // время рядом с хозяином тоже запоминается
        if (t % 1200 == 11) {
            LivingEntity owner = this.getOwner();
            if (owner != null && this.squaredDistanceTo(owner) < 12.0 * 12.0) addXp(2);
        }

        if (t % HUNGER_INTERVAL == 0) {
            float factor = (float) BarsikSkills.hungerFactor(getSkill(BarsikSkills.SATIETY));
            setFood(getFood() - (working ? HUNGER_WORK : HUNGER_IDLE) * factor);
        }
        if (t % 40 == 0) tryAutoEat();

        boolean hungry = getFood() <= 8.0f && !hasFoodInInventory();

        // просит еду (раз в минуту)
        if (t % 1200 == 0 && hungry) {
            say("Я голоден, дай поесть!");
        }

        // еду не дали -> сам идёт на охоту (чем выше уровень, тем самостоятельнее и быстрее)
        if (hungry && (mode == BarsikMode.FOLLOW || mode == BarsikMode.WANDER)) {
            if (++hungryTicks >= getAutoHuntDelay() && !isScared()) {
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
        nbt.putInt("BarsikLevel", getLevel());
        nbt.putInt("BarsikXp", getXp());
        nbt.putInt("BarsikPoints", getPoints());
        nbt.putInt("BarsikSkills", this.dataTracker.get(SKILLS));
        nbt.put("BarsikInv", inventory.toNbtList(this.getRegistryManager()));
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.contains("BarsikMode")) setMode(BarsikMode.byId(nbt.getInt("BarsikMode")));
        if (nbt.contains("BarsikFood")) setFood(nbt.getFloat("BarsikFood"));
        if (nbt.contains("BarsikTool")) this.dataTracker.set(TOOL_TIER, Math.max(0, Math.min(BarsikTools.MAX_TIER, nbt.getInt("BarsikTool"))));
        if (nbt.contains("BarsikLevel")) this.dataTracker.set(LEVEL, Math.max(1, Math.min(MAX_LEVEL, nbt.getInt("BarsikLevel"))));
        if (nbt.contains("BarsikXp")) this.dataTracker.set(XP, Math.max(0, nbt.getInt("BarsikXp")));
        if (nbt.contains("BarsikPoints")) this.dataTracker.set(POINTS, Math.max(0, nbt.getInt("BarsikPoints")));
        if (nbt.contains("BarsikSkills")) {
            this.dataTracker.set(SKILLS, Math.max(0, nbt.getInt("BarsikSkills")));
        } else if (nbt.contains("BarsikHarvest")) {
            // Барсик из прошлой версии: переносим старый уровень «Урожая»
            setSkill(BarsikSkills.HARVEST, Math.max(1, Math.min(BarsikSkills.HARVEST.maxLevel(), nbt.getInt("BarsikHarvest"))));
        }
        if (nbt.contains("BarsikInv", NbtElement.LIST_TYPE)) {
            inventory.readNbtList(nbt.getList("BarsikInv", NbtElement.COMPOUND_TYPE), this.getRegistryManager());
        }
        applyScale();
        applySkillEffects(false);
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
