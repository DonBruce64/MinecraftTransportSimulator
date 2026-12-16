package mcinterface1201;

import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.mojang.authlib.GameProfile;
import minecrafttransportsimulator.entities.components.AEntityB_Existing;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import net.dries007.tfc.util.climate.Climate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.common.util.FakePlayer;
import su.terrafirmagreg.tfcambiental.api.BlockTemperatureProvider;
import su.terrafirmagreg.tfcambiental.api.EnvironmentalTemperatureProvider;
import su.terrafirmagreg.tfcambiental.modifier.TempModifierStorage;

/** One sampler per level. Ambiental's heater and enclosure queries need a player at the sample position. */
final class TerraFirmaGregTemperature {
    private static final GameProfile PROBE_PROFILE = new GameProfile(UUID.fromString("65bb2c41-eacd-43bf-8f07-719e73369d30"), "[IV Temperature]");

    private final Cache<BlockPos, Sample> samples = CacheBuilder.newBuilder().maximumSize(1024).build();
    private final WeakHashMap<AEntityB_Existing, Sample> clientReadings = new WeakHashMap<>();
    private FakePlayer probe;
    private boolean hasHeatPumpApi = true;
    private boolean hasAmbientalApi = true;
    private boolean reportedSampleFailure;
    private boolean reportedClimateFailure;

    double requestTemperature(AEntityB_Existing entity, long tick) {
        if (TerraFirmaGregTemperatureNetwork.Client.request(entity.uniqueUUID)) {
            Sample previous = clientReadings.get(entity);
            if (previous != null && tick < previous.nextTick()) {
                return previous.temperature();
            }
        }
        return Double.NaN;
    }

    void receiveTemperature(AEntityB_Existing entity, long tick, float temperature) {
        clientReadings.put(entity, new Sample(tick + 40, temperature));
    }

    double read(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) {
            return Double.NaN;
        }
        if (level instanceof ServerLevel serverLevel) {
            long tick = level.getGameTime();
            Sample sample = samples.getIfPresent(pos);
            if (sample == null || tick >= sample.nextTick()) {
                float temperature = climateAndHeatSources(serverLevel, pos);
                sample = new Sample(tick + 20, temperature);
                samples.put(pos, sample);
            }
            return sample.temperature();
        }
        return readClimate(level, pos);
    }

    private float readClimate(Level level, BlockPos pos) {
        try {
            return Climate.getTemperature(level, pos);
        } catch (RuntimeException | LinkageError e) {
            if (!reportedClimateFailure) {
                reportedClimateFailure = true;
                InterfaceManager.coreInterface.logError("Could not read TFC climate at " + pos + ": " + e);
            }
            return Float.NaN;
        }
    }

    private float climateAndHeatSources(ServerLevel level, BlockPos pos) {
        float climate = readClimate(level, pos);
        if (hasAmbientalApi) {
            try {
                if (probe == null) {
                    probe = new FakePlayer(level, PROBE_PROFILE);
                }
                // Place its feet in the sampled block. Ambiental starts its room scan above the supporting block.
                probe.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
                if (hasHeatPumpApi) {
                    try {
                        Optional<Float> target = EnvironmentalTemperatureProvider.getHeatPumpTemperature(probe);
                        if (target.isPresent()) {
                            return target.get();
                        }
                    } catch (NoSuchMethodError e) {
                        // Older releases already had Ambiental enclosures, before heat pumps were introduced.
                        hasHeatPumpApi = false;
                    }
                }
                TempModifierStorage local = new TempModifierStorage();
                if (level.dimension() != Level.NETHER) {
                    local.add(EnvironmentalTemperatureProvider.handleTimeOfDay(probe));
                    if (level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ()) > pos.getY()
                        && !level.getFluidState(pos).is(FluidTags.WATER)) {
                        // The unspawned probe stays at tick zero, so handleCozy measures this room afresh.
                        local.add(EnvironmentalTemperatureProvider.handleCozy(probe));
                    }
                }
                BlockTemperatureProvider.evaluateAll(probe, local);
                return climate + local.getTargetTemperature();
            } catch (LinkageError e) {
                hasAmbientalApi = false;
                InterfaceManager.coreInterface.logError("Could not read TFG Ambiental heat sources, using TFC climate: " + e);
            } catch (RuntimeException e) {
                if (!reportedSampleFailure) {
                    reportedSampleFailure = true;
                    InterfaceManager.coreInterface.logError("TFG Ambiental temperature lookup failed at " + pos + ": " + e);
                }
            }
        }
        return climate;
    }

    private record Sample(long nextTick, float temperature) {}
}
