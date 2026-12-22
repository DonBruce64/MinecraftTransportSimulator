package minecrafttransportsimulator.mcinterface;

import static minecrafttransportsimulator.mcinterface.AmbientTemperatureCompat.findMethod;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/** Optional climate queries shared by the Forge and NeoForge wrappers. */
final class EclipticSeasonsCompat {
    static final String MOD_ID = "eclipticseasons";
    private static final String API = "com.teamtea.eclipticseasons.api.EclipticSeasonsApi";
    private static final String UTIL = "com.teamtea.eclipticseasons.api.util.EclipticUtil";
    // Match the midwinter cooling of Serene Seasons in a default plains biome.
    private static final double COOLING_MULTIPLIER = 2.0;

    private final Class<?> levelType;
    private final Class<?> biomeType;
    private final Class<?> positionType;
    private final AtomicBoolean reportedWeatherFailure = new AtomicBoolean();
    private volatile boolean resolved;
    private Method getInstance;
    private Method getSolarTerm;
    private Method getTemperature;
    private Method getTemperatureChange;
    private Method getCurrentPrecipitation;
    private Method isSnowAt;
    private Method hasLocalWeather;

    EclipticSeasonsCompat(Class<?> levelType, Class<?> biomeType, Class<?> positionType) {
        this.levelType = levelType;
        this.biomeType = biomeType;
        this.positionType = positionType;
    }

    double getTemperature(Object level, Object position, Supplier<?> biome, DoubleSupplier vanilla) throws ReflectiveOperationException {
        if (!resolved) {
            resolve();
        }
        if (getTemperature == null && getTemperatureChange == null) {
            return Double.NaN;
        }
        Object term = getActiveTerm(getInstance.invoke(null), level);
        if (term == null) {
            return Double.NaN;
        }
        double baseTemperature = vanilla.getAsDouble();
        double seasonalChange;
        if (getTemperature != null) {
            double seasonalTemperature = 25 * ((Number) getTemperature.invoke(null, level, biome.get(), position)).doubleValue() + 5;
            seasonalChange = seasonalTemperature - baseTemperature;
        } else {
            // Ecliptic Seasons Legacy exposes the temperature offset on its solar term.
            seasonalChange = 25 * ((Number) getTemperatureChange.invoke(term)).doubleValue();
        }
        return baseTemperature + (seasonalChange < 0 ? COOLING_MULTIPLIER * seasonalChange : seasonalChange);
    }

    boolean hasSnowfall() {
        if (!resolved) {
            resolve();
        }
        return getCurrentPrecipitation != null || isSnowAt != null;
    }

    Boolean getSnowfall(Object level, Object position) {
        try {
            Object api = getInstance.invoke(null);
            if (getActiveTerm(api, level) == null) {
                return null;
            }
            if (getCurrentPrecipitation != null) {
                // This accessor reports the precipitation happening now, including dry weather.
                Enum<?> precipitation = (Enum<?>) getCurrentPrecipitation.invoke(api, level, position);
                return precipitation == null ? null : "SNOW".equals(precipitation.name());
            }
            if (hasLocalWeather != null && !Boolean.TRUE.equals(hasLocalWeather.invoke(null, level))) {
                return null;
            }
            return (Boolean) isSnowAt.invoke(api, level, position);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            Throwable cause = e instanceof InvocationTargetException ? e.getCause() : e;
            if (cause instanceof Error && !(cause instanceof LinkageError)) {
                throw (Error) cause;
            }
            if (reportedWeatherFailure.compareAndSet(false, true)) {
                InterfaceManager.coreInterface.logError("IV snowfall lookup failed for " + MOD_ID + ": " + cause);
            }
            return null;
        }
    }

    private Object getActiveTerm(Object api, Object level) throws ReflectiveOperationException {
        Enum<?> term = api == null ? null : (Enum<?>) getSolarTerm.invoke(api, level);
        return term == null || "NONE".equals(term.name()) ? null : term;
    }

    private synchronized void resolve() {
        if (resolved) {
            return;
        }
        try {
            if (InterfaceManager.coreInterface.isModPresent(MOD_ID)) {
                getInstance = findMethod(API, "getInstance");
                getSolarTerm = findMethod(API, "getSolarTerm", levelType);
                if (getInstance != null && getSolarTerm != null) {
                    getTemperature = findMethod(UTIL, "getTemperatureFloat", levelType, biomeType, positionType);
                    if (getTemperature == null) {
                        getTemperatureChange = findMethod(getSolarTerm.getReturnType().getName(), "getTemperatureChange");
                    }
                    getCurrentPrecipitation = findMethod(API, "getCurrentPrecipitationAt", levelType, positionType);
                    if (getCurrentPrecipitation == null) {
                        hasLocalWeather = findMethod(UTIL, "hasLocalWeather", levelType);
                        isSnowAt = findMethod(API, "isSnowAt", levelType, positionType);
                    }
                }
            }
        } catch (LinkageError | RuntimeException e) {
            InterfaceManager.coreInterface.logError("Could not load IV climate support for " + MOD_ID + ": " + e);
        } finally {
            resolved = true;
        }
    }
}
