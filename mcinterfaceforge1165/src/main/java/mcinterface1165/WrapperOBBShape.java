package mcinterface1165;

import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import minecrafttransportsimulator.baseclasses.BoundingBox;
import minecrafttransportsimulator.baseclasses.OrientedBoxCollision;
import net.minecraft.util.Direction;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.shapes.SplitVoxelShape;
import net.minecraft.util.math.shapes.VoxelShapes;

/** Lets vanilla resolve movement against the oriented faces of a vehicle collision box. */
public final class WrapperOBBShape extends SplitVoxelShape {
    private final OrientedBoxCollision collision;
    private final DoubleList xCoords;
    private final DoubleList yCoords;
    private final DoubleList zCoords;

    public WrapperOBBShape(BoundingBox box, AxisAlignedBB bounds) {
        // VoxelShape's constructor is package-private in 1.16.5. Use a filled voxel slice as the shape's grid.
        super(VoxelShapes.block(), Direction.Axis.X, 0);
        collision = new OrientedBoxCollision(box);
        xCoords = DoubleArrayList.wrap(new double[] { bounds.minX, bounds.maxX });
        yCoords = DoubleArrayList.wrap(new double[] { bounds.minY, bounds.maxY });
        zCoords = DoubleArrayList.wrap(new double[] { bounds.minZ, bounds.maxZ });
    }

    @Override
    protected DoubleList getCoords(Direction.Axis axis) {
        switch (axis) {
            case X:
                return xCoords;
            case Y:
                return yCoords;
            default:
                return zCoords;
        }
    }

    public OrientedBoxCollision getCollision() {
        return collision;
    }

    @Override
    public double collide(Direction.Axis axis, AxisAlignedBB movingBox, double movement) {
        return collision.clipMovement(axis.ordinal(), movement, movingBox.minX, movingBox.minY, movingBox.minZ, movingBox.maxX, movingBox.maxY, movingBox.maxZ);
    }
}
