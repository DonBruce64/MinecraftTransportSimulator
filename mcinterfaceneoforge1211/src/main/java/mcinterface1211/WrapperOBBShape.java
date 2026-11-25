package mcinterface1211;

import minecrafttransportsimulator.baseclasses.BoundingBox;
import minecrafttransportsimulator.baseclasses.OrientedBoxCollision;
import minecrafttransportsimulator.baseclasses.OrientedBoxCollision.CollisionRange;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;

/** Lets vanilla resolve movement against the oriented faces of a vehicle collision box. */
public final class WrapperOBBShape extends ArrayVoxelShape {
    private static final BitSetDiscreteVoxelShape UNIT_VOXEL = BitSetDiscreteVoxelShape.withFilledBounds(1, 1, 1, 0, 0, 0, 1, 1, 1);
    private final OrientedBoxCollision collision;

    public WrapperOBBShape(BoundingBox box, AABB bounds, AABB movementBounds) {
        this(new OrientedBoxCollision(box), bounds, movementBounds);
    }

    private WrapperOBBShape(OrientedBoxCollision collision, AABB bounds, AABB movementBounds) {
        super(UNIT_VOXEL, new double[] { bounds.minX, bounds.maxX },
              new double[] { bounds.minY, getStepSurface(collision, bounds, movementBounds) },
              new double[] { bounds.minZ, bounds.maxZ });
        this.collision = collision;
    }

    private static double getStepSurface(OrientedBoxCollision collision, AABB bounds, AABB movementBounds) {
        // Minecraft 1.21 uses the voxel's Y coordinates to decide which heights to try stepping to.
        CollisionRange range = collision.getCollisionRange(1, movementBounds.minX, movementBounds.minY, movementBounds.minZ,
                                                              movementBounds.maxX, movementBounds.maxY, movementBounds.maxZ);
        return range != null ? Math.min(bounds.maxY, movementBounds.minY + range.max) : bounds.maxY;
    }

    public OrientedBoxCollision getCollision() {
        return collision;
    }

    @Override
    public double collide(Direction.Axis axis, AABB movingBox, double movement) {
        return collision.clipMovement(axis.ordinal(), movement, movingBox.minX, movingBox.minY, movingBox.minZ, movingBox.maxX, movingBox.maxY, movingBox.maxZ);
    }
}
