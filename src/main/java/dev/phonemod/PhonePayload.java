package dev.phonemod;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** One small JSON packet, used in both directions. */
public record PhonePayload(String json) implements CustomPacketPayload {
    public static final Type<PhonePayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("phonemod", "data"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PhonePayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.stringUtf8(32000), PhonePayload::json, PhonePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
