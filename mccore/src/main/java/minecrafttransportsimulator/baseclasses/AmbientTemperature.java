package minecrafttransportsimulator.baseclasses;

import minecrafttransportsimulator.mcinterface.AWrapperWorld;

/**
 * Keeps one positional temperature sample for 20 ticks. The first caller samples immediately.
 */
public final class AmbientTemperature {
    private static final long SAMPLE_INTERVAL = 20;

    private long nextSampleTick;
    private double value;

    public double get(AWrapperWorld world, Point3D position, long tick) {
        if (tick >= nextSampleTick) {
            value = world.getAmbientTemperature(position);
            nextSampleTick = tick + SAMPLE_INTERVAL;
        }
        return value;
    }
}
