package minecrafttransportsimulator.mcinterface;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

import minecrafttransportsimulator.systems.ConfigSystem;

/**
 * Optional adapters for positional world temperatures. Platform wrappers supply the Minecraft types
 * so the same adapter works with the mapped classes on each supported version.
 */
public final class AmbientTemperatureCompat {
    private final Class<?> levelType;
    private final Class<?> biomeType;
    private final Class<?> positionType;
    private final EclipticSeasonsCompat eclipticSeasons;
    private volatile List<Provider> providers;

    public AmbientTemperatureCompat(Class<?> levelType, Class<?> biomeType, Class<?> positionType) {
        this(levelType, biomeType, positionType, null);
    }

    public AmbientTemperatureCompat(Class<?> levelType, Class<?> biomeType, Class<?> positionType, Class<?> rawBiomeType) {
        this.levelType = levelType;
        this.biomeType = biomeType;
        this.positionType = positionType;
        this.eclipticSeasons = rawBiomeType == null ? null : new EclipticSeasonsCompat(levelType, rawBiomeType, positionType);
    }

    public double getTemperature(Object level, Object position, Supplier<?> biome, DoubleSupplier vanilla) {
        return getTemperature(level, position, biome, biome, vanilla);
    }

    public double getTemperature(Object level, Object position, Supplier<?> biome, Supplier<?> rawBiome, DoubleSupplier vanilla) {
        if (compatEnabled()) {
            if (providers == null) {
                loadProviders();
            }
            for (Provider provider : providers) {
                double temperature = provider.getTemperature(level, position, biome, rawBiome, vanilla);
                if (Double.isFinite(temperature)) {
                    return temperature;
                }
            }
        }
        return vanilla.getAsDouble();
    }

    public boolean hasCustomSnowfall() {
        return eclipticSeasons != null && compatEnabled() && eclipticSeasons.hasSnowfall();
    }

    /** Returns null when no optional weather provider applies at this position. */
    public Boolean getCustomSnowfall(Object level, Object position) {
        return hasCustomSnowfall() ? eclipticSeasons.getSnowfall(level, position) : null;
    }

    private static boolean compatEnabled() {
        return ConfigSystem.settings != null && ConfigSystem.settings.general.performModCompatFunctions.value;
    }

    private synchronized void loadProviders() {
        if (providers != null) {
            return;
        }
        List<Provider> loaded = new ArrayList<>();
        // Prefer temperature systems that can account for shelter over seasonal biome readings.
        addProvider(loaded, "legendarysurvivaloverhaul", () -> {
            Method temperature = findMethod("sfiomn.legendarysurvivaloverhaul.api.temperature.TemperatureUtil", "getWorldTemperature", levelType, positionType);
            return temperature == null ? null : (level, pos, biome, rawBiome, vanilla) -> ((Number) temperature.invoke(null, level, pos)).doubleValue();
        });
        addProvider(loaded, "cold_sweat", () -> {
            Method modern = findMethod("com.momosoftworks.coldsweat.util.world.WorldHelper", "getTemperatureAt", levelType, positionType);
            Method temperature = modern != null ? modern
                : findMethod("com.momosoftworks.coldsweat.api.util.Temperature", "getTemperatureAt", levelType, positionType);
            // Cold Sweat's world temperature is in MC units, with 25 Celsius degrees per MC unit.
            return temperature == null ? null : (level, pos, biome, rawBiome, vanilla) ->
                25 * ((Number) temperature.invoke(null, level, pos)).doubleValue();
        });
        addProvider(loaded, "toughasnails", () -> {
            String api = "toughasnails.api.temperature.TemperatureHelper";
            Method temperature = findMethod(api, "getTemperatureAtPos", levelType, positionType);
            Method enabled = findMethod(api, "isTemperatureEnabled");
            return temperature == null || enabled == null ? null : (level, pos, biome, rawBiome, vanilla) ->
                Boolean.TRUE.equals(enabled.invoke(null)) ? toCelsius((Enum<?>) temperature.invoke(null, level, pos)) : Double.NaN;
        });
        if (eclipticSeasons != null) {
            addProvider(loaded, EclipticSeasonsCompat.MOD_ID, () -> (level, pos, biome, rawBiome, vanilla) ->
                eclipticSeasons.getTemperature(level, pos, rawBiome, vanilla));
        }
        addProvider(loaded, "sereneseasons", () -> {
            Method modern = findMethod("sereneseasons.season.SeasonHooks", "getBiomeTemperature", levelType, biomeType, positionType);
            Method temperature = modern != null ? modern
                : findMethod("sereneseasons.season.SeasonASMHelper", "getFloatTemperature", levelType, biomeType, positionType);
            return temperature == null ? null : (level, pos, biome, rawBiome, vanilla) ->
                25 * ((Number) temperature.invoke(null, level, biome.get(), pos)).floatValue() + 5;
        });
        providers = loaded;
    }

    private static double toCelsius(Enum<?> temperature) {
        // Tough As Nails provides categories. Use a representative ambient temperature for each.
        switch (temperature.name()) {
            case "ICY": return -5;
            case "COLD": return 12.5;
            case "NEUTRAL": return 21.25;
            case "WARM": return 28;
            case "HOT": return 40;
            default: return Double.NaN;
        }
    }

    static Method findMethod(String className, String method, Class<?>... parameters) {
        try {
            return Class.forName(className, false, AmbientTemperatureCompat.class.getClassLoader()).getMethod(method, parameters);
        } catch (ClassNotFoundException | NoSuchMethodException e) {
            return null;
        }
    }

    private static void addProvider(List<Provider> providers, String modId, Supplier<TemperatureReader> factory) {
        if (InterfaceManager.coreInterface.isModPresent(modId)) {
            try {
                TemperatureReader reader = factory.get();
                if (reader != null) {
                    providers.add(new Provider(modId, reader));
                }
            } catch (LinkageError | RuntimeException e) {
                InterfaceManager.coreInterface.logError("Could not load IV ambient temperature support for " + modId + ": " + e);
            }
        }
    }

    private interface TemperatureReader {
        double getTemperature(Object level, Object position, Supplier<?> biome, Supplier<?> rawBiome, DoubleSupplier vanilla) throws ReflectiveOperationException;
    }

    private static final class Provider {
        private final String modId;
        private final TemperatureReader reader;
        private boolean reportedFailure;

        private Provider(String modId, TemperatureReader reader) {
            this.modId = modId;
            this.reader = reader;
        }

        // Cold Sweat reuses a temporary entity for its world queries. Serialize IV's calls from
        // the client and the integrated server so they cannot move that entity during a reading.
        private synchronized double getTemperature(Object level, Object position, Supplier<?> biome, Supplier<?> rawBiome, DoubleSupplier vanilla) {
            try {
                return reader.getTemperature(level, position, biome, rawBiome, vanilla);
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                Throwable cause = e instanceof InvocationTargetException ? e.getCause() : e;
                if (cause instanceof Error && !(cause instanceof LinkageError)) {
                    throw (Error) cause;
                }
                if (!reportedFailure) {
                    reportedFailure = true;
                    InterfaceManager.coreInterface.logError("IV ambient temperature lookup failed for " + modId + ": " + cause);
                }
                return Double.NaN;
            }
        }
    }
}
