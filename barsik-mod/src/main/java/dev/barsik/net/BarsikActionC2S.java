package dev.barsik.net;

import dev.barsik.BarsikMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Клиент -> сервер: игрок выбрал пункт меню (action) для Барсика (entityId). */
public record BarsikActionC2S(int entityId, int action) implements CustomPayload {
    public static final CustomPayload.Id<BarsikActionC2S> ID =
            new CustomPayload.Id<>(Identifier.of(BarsikMod.MOD_ID, "action"));

    public static final PacketCodec<RegistryByteBuf, BarsikActionC2S> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_INT, BarsikActionC2S::entityId,
            PacketCodecs.VAR_INT, BarsikActionC2S::action,
            BarsikActionC2S::new
    );

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
