package mcinterface1192;

import minecrafttransportsimulator.baseclasses.BoundingBox;
import minecrafttransportsimulator.baseclasses.OrientedBoxCollision;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;

/** Lets vanilla resolve movement against the oriented faces of a vehicle collision box. */
public final class WrapperOBBShape extends ArrayVoxelShape {
    private static final BitSetDiscreteVoxelShape UNIT_VOXEL = BitSetDiscreteVoxelShape.withFilledBounds(1, 1, 1, 0, 0, 0, 1, 1, 1);
    private final OrientedBoxCollision collision;

    public WrapperOBBShape(BoundingBox box, AABB bounds) {
        super(UNIT_VOXEL, new double[] { bounds.minX, bounds.maxX }, new double[] { bounds.minY, bounds.maxY }, new double[] { bounds.minZ, bounds.maxZ });
        collision = new OrientedBoxCollision(box);
    }

    public OrientedBoxCollision getCollision() {
        return collision;
    }

    @Override
    public double collide(Direction.Axis axis, AABB movingBox, double movement) {
        return collision.clipMovement(axis.ordinal(), movement, movingBox.minX, movingBox.minY, movingBox.minZ, movingBox.maxX, movingBox.maxY, movingBox.maxZ);
    }
}
