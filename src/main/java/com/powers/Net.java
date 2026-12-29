package com.powers;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public final class Net {
    public record Cast(int ability) implements CustomPacketPayload {
        public static final Type<Cast> TYPE = new Type<>(Identifier.fromNamespaceAndPath("powers", "cast"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Cast> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, Cast::ability, Cast::new);
        public Type<Cast> type() { return TYPE; }
    }

    /** Power name plus remaining cooldown ticks for each ability. */
    public record Sync(String power, int cd1, int cd2, int cd3) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(Identifier.fromNamespaceAndPath("powers", "sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Sync::power,
                ByteBufCodecs.VAR_INT, Sync::cd1,
                ByteBufCodecs.VAR_INT, Sync::cd2,
                ByteBufCodecs.VAR_INT, Sync::cd3,
                Sync::new);
        public Type<Sync> type() { return TYPE; }
    }
}
