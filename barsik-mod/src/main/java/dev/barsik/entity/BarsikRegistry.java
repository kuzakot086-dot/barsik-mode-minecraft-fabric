package dev.barsik.entity;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;

/** Хранит в мире, у какого игрока какой Барсик (игрок -> Барсик). Лимит: один на игрока. */
public class BarsikRegistry extends PersistentState {
    public static final PersistentState.Type<BarsikRegistry> TYPE =
            new PersistentState.Type<>(BarsikRegistry::new, BarsikRegistry::fromNbt, null);

    private final Map<UUID, UUID> owners = new HashMap<>();

    public static BarsikRegistry get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, "barsik_registry");
    }

    public boolean has(UUID owner) {
        return owners.containsKey(owner);
    }

    /** true, если у игрока уже есть другой Барсик, не этот. */
    public boolean hasOther(UUID owner, UUID barsik) {
        UUID existing = owners.get(owner);
        return existing != null && !existing.equals(barsik);
    }

    public void register(UUID owner, UUID barsik) {
        owners.put(owner, barsik);
        markDirty();
    }

    public void unregister(UUID owner, UUID barsik) {
        if (barsik.equals(owners.get(owner))) {
            owners.remove(owner);
            markDirty();
        }
    }

    public void unregisterOwner(UUID owner) {
        if (owners.remove(owner) != null) markDirty();
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        NbtList list = new NbtList();
        for (Map.Entry<UUID, UUID> e : owners.entrySet()) {
            NbtCompound c = new NbtCompound();
            c.putUuid("Owner", e.getKey());
            c.putUuid("Barsik", e.getValue());
            list.add(c);
        }
        nbt.put("Pairs", list);
        return nbt;
    }

    public static BarsikRegistry fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        BarsikRegistry reg = new BarsikRegistry();
        NbtList list = nbt.getList("Pairs", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) {
            NbtCompound c = list.getCompound(i);
            reg.owners.put(c.getUuid("Owner"), c.getUuid("Barsik"));
        }
        return reg;
    }
}
