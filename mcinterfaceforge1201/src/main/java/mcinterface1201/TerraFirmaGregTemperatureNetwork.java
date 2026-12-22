package mcinterface1201;

import java.util.UUID;

import minecrafttransportsimulator.entities.components.AEntityA_Base;
import minecrafttransportsimulator.entities.components.AEntityD_Definable;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Ambiental's enclosure and block temperatures are server-side, including for animations read only on a client. */
final class TerraFirmaGregTemperatureNetwork {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(new ResourceLocation(InterfaceLoader.MODID, "tfg_temperature"),
        () -> "1", NetworkRegistry.acceptMissingOr("1"), NetworkRegistry.acceptMissingOr("1"));

    static void init() {
        CHANNEL.messageBuilder(UUID.class, 0, NetworkDirection.PLAY_TO_SERVER)
            .encoder((id, buf) -> buf.writeUUID(id)).decoder(FriendlyByteBuf::readUUID)
            .consumerMainThread((id, ctx) -> reply(id, ctx.get().getSender())).add();
        CHANNEL.messageBuilder(Reading.class, 1, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((reading, buf) -> {
                buf.writeUUID(reading.id());
                buf.writeResourceLocation(reading.dimension());
                buf.writeFloat(reading.temperature());
            })
            .decoder(buf -> new Reading(buf.readUUID(), buf.readResourceLocation(), buf.readFloat()))
            .consumerMainThread((reading, ctx) -> receive(reading)).add();
    }

    private static void reply(UUID id, ServerPlayer player) {
        if (player == null) {
            return;
        }
        AEntityA_Base candidate = WrapperWorld.getWrapperFor(player.serverLevel()).getEntity(id);
        if (candidate instanceof AEntityD_Definable<?> entity) {
            // Only sample a loaded entity within this player's view distance.
            int distance = (player.serverLevel().getServer().getPlayerList().getViewDistance() + 1) * 16;
            if (Math.abs(player.getX() - entity.position.x) <= distance && Math.abs(player.getZ() - entity.position.z) <= distance) {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Reading(id, player.level().dimension().location(), (float) entity.getAmbientTemperature()));
            }
        }
    }

    private static void receive(Reading reading) {
        WrapperWorld world = (WrapperWorld) InterfaceManager.clientInterface.getClientWorld();
        if (world != null && world.tfgTemperature != null && world.world.dimension().location().equals(reading.dimension()) && Float.isFinite(reading.temperature())) {
            AEntityA_Base entity = world.getEntity(reading.id());
            if (entity instanceof AEntityD_Definable<?> definable) {
                world.tfgTemperature.receiveTemperature(definable, world.world.getGameTime(), reading.temperature());
            }
        }
    }

    static final class Client {
        static boolean request(UUID id) {
            var connection = Minecraft.getInstance().getConnection();
            if (connection == null || !CHANNEL.isRemotePresent(connection.getConnection())) {
                return false;
            }
            CHANNEL.sendToServer(id);
            return true;
        }
    }

    private record Reading(UUID id, ResourceLocation dimension, float temperature) {}
}
