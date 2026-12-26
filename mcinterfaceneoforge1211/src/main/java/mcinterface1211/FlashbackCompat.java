package mcinterface1211;

import minecrafttransportsimulator.entities.instances.EntityVehicleF_Physics;
import minecrafttransportsimulator.mcinterface.AWrapperWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

public class FlashbackCompat {
    private static final String REPLAY_SERVER = "com.moulberry.flashback.playback.ReplayServer";

    // It's here instead of FlashbackCompatClient because there is no way to
    // tell in WrapperAABBCollective if it's Integrated Server or not
    public static boolean pickingActive;

    public static boolean isReplayServer(MinecraftServer server) {
        return server != null && server.getClass().getName().equals(REPLAY_SERVER);
    }

    public static boolean isReplayLevel(Level level) {
        return level.isClientSide && FlashbackCompatClient.isReplayActive();
    }

    public static boolean isReplayWorld(AWrapperWorld world) {
        return world.isClient() && FlashbackCompatClient.isReplayActive();
    }

    public static boolean isVehicle(Entity entity) {
        return entity instanceof BuilderEntityExisting && ((BuilderEntityExisting) entity).entity instanceof EntityVehicleF_Physics;
    }

    public static float getPartialTick() {
        return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
    }

}
