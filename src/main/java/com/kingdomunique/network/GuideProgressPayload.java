package com.kingdomunique.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Read-only, server-confirmed guide data. Existing HUD/status codecs stay unchanged. */
public record GuideProgressPayload(int population, int populationCap, int bread, int emeralds,
                                   int newHouses, boolean villageReady,
                                   boolean diamondTriggered, boolean populationTriggered,
                                   boolean netherTriggered, boolean ancientCityTriggered,
                                   int abilitiesRemaining, int relicsRemaining, int cursesRemaining,
                                   boolean raidActive) implements CustomPayload {
    public static final Id<GuideProgressPayload> ID =
            new Id<>(Identifier.of("kingdomunique", "guide_progress"));

    public static final PacketCodec<RegistryByteBuf, GuideProgressPayload> CODEC = CustomPayload.codecOf(
            (value, buf) -> {
                buf.writeVarInt(value.population());
                buf.writeVarInt(value.populationCap());
                buf.writeVarInt(value.bread());
                buf.writeVarInt(value.emeralds());
                buf.writeVarInt(value.newHouses());
                buf.writeBoolean(value.villageReady());
                buf.writeBoolean(value.diamondTriggered());
                buf.writeBoolean(value.populationTriggered());
                buf.writeBoolean(value.netherTriggered());
                buf.writeBoolean(value.ancientCityTriggered());
                buf.writeVarInt(value.abilitiesRemaining());
                buf.writeVarInt(value.relicsRemaining());
                buf.writeVarInt(value.cursesRemaining());
                buf.writeBoolean(value.raidActive());
            }, buf -> new GuideProgressPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(),
                    buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean()));

    public static final Type<? super RegistryByteBuf, GuideProgressPayload> TYPE =
            PayloadTypeRegistry.playS2C().register(ID, CODEC);

    public static void initialize() {}

    @Override
    public Id<? extends CustomPayload> getId() { return ID; }
}
