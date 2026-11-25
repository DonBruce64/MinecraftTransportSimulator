package minecrafttransportsimulator.baseclasses;

import java.util.ArrayList;
import java.util.List;

/** Tests a positioned OBB against Minecraft's axis-aligned collision shapes. */
public final class OrientedBoxCollision {
    private static final double COLLISION_EPSILON = 1.0E-7D;
    private static final double PARALLEL_EPSILON = 1.0E-12D;
    private static final double MAX_FLOOR_OVERLAP = 1D / 16D;
    private static final Point3D[] WORLD_AXES = { new Point3D(1, 0, 0), new Point3D(0, 1, 0), new Point3D(0, 0, 1) };

    private final Point3D center;
    private final List<Projection> projections = new ArrayList<>(15);

    public OrientedBoxCollision(BoundingBox box) {
        this(box, 0, 0, 0);
    }

    public OrientedBoxCollision(BoundingBox box, double offsetX, double offsetY, double offsetZ) {
        center = box.globalCenter.copy().add(offsetX, offsetY, offsetZ);
        RotationMatrix rotation = box.orientation;
        Point3D[] boxAxes = {
            new Point3D(rotation.m00, rotation.m10, rotation.m20),
            new Point3D(rotation.m01, rotation.m11, rotation.m21),
            new Point3D(rotation.m02, rotation.m12, rotation.m22)
        };
        // Separating axes are the face normals of both boxes and the cross products of their edges.
        for (Point3D axis : WORLD_AXES) {
            addProjection(axis, boxAxes, box);
        }
        for (Point3D boxAxis : boxAxes) {
            addProjection(boxAxis, boxAxes, box);
            for (Point3D worldAxis : WORLD_AXES) {
                Point3D cross = boxAxis.crossProduct(worldAxis);
                double length = cross.length();
                if (length > PARALLEL_EPSILON) {
                    addProjection(cross.scale(1D / length), boxAxes, box);
                }
            }
        }
    }

    private void addProjection(Point3D axis, Point3D[] boxAxes, BoundingBox box) {
        double radius = Math.abs(axis.dotProduct(boxAxes[0], false)) * box.widthRadius
                      + Math.abs(axis.dotProduct(boxAxes[1], false)) * box.heightRadius
                      + Math.abs(axis.dotProduct(boxAxes[2], false)) * box.depthRadius;
        projections.add(new Projection(axis, radius));
    }

    public boolean intersects(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        return getCollisionRange(minX, minY, minZ, maxX, maxY, maxZ, null) != null;
    }

    public CollisionRange getCollisionRange(int axis, BoundingBox box) {
        return getCollisionRange(axis, box.getMinX(), box.getMinY(), box.getMinZ(), box.getMaxX(), box.getMaxY(), box.getMaxZ());
    }

    public CollisionRange getCollisionRange(int axis, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        return getCollisionRange(minX, minY, minZ, maxX, maxY, maxZ, WORLD_AXES[axis]);
    }

    /** Clips the AABB's requested movement along a world axis, including movement across a thin OBB. */
    public double clipMovement(int axis, double movement, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        if (Math.abs(movement) < COLLISION_EPSILON) {
            return movement;
        }
        CollisionRange range = getCollisionRange(axis, minX, minY, minZ, maxX, maxY, maxZ);
        if (range != null) {
            // A step height rounded to float can leave a tiny overlap at the end of a horizontal move.
            double tolerance = axis == 1 ? 0 : COLLISION_EPSILON;
            if (movement > 0 && range.min >= -COLLISION_EPSILON && range.min < movement - tolerance && range.max > COLLISION_EPSILON) {
                return Math.max(0, range.min);
            }
            if (movement < 0 && range.max <= COLLISION_EPSILON && range.max > movement + tolerance && range.min < -COLLISION_EPSILON) {
                return Math.min(0, range.max);
            }

            if (range.overlaps()) {
                CollisionRange floor = axis == 1 ? range : getCollisionRange(1, minX, minY, minZ, maxX, maxY, maxZ);
                if (isShallowFloorOverlap(floor)) {
                    // Let the vanilla step logic lift the entity if its feet are already slightly inside the slope.
                    // Movement away from the surface and movement along its contour still work.
                    Point3D floorAxis = floor.maxAxis;
                    double floorRise = -movement * WORLD_AXES[axis].dotProduct(floorAxis, false) / floorAxis.y;
                    if (floorRise > COLLISION_EPSILON) {
                        return 0;
                    }
                }
            }
        }
        return movement;
    }

    /**
     * Finds the vertical adjustment at the end of a move that started on this surface.
     * The height follows the entity's footprint and stays within its normal step height.
     */
    public double getGroundAdjustment(BoundingBox start, Point3D resolved, double requestedY, double stepHeight) {
        if (requestedY > 0 || stepHeight <= 0) {
            return Double.NEGATIVE_INFINITY;
        }
        CollisionRange before = getCollisionRange(1, start);
        if (before == null || before.max < requestedY - COLLISION_EPSILON || before.max > MAX_FLOOR_OVERLAP || before.max >= -before.min) {
            return Double.NEGATIVE_INFINITY;
        }

        CollisionRange after = getCollisionRange(1, start.getMinX() + resolved.x, start.getMinY() + resolved.y, start.getMinZ() + resolved.z,
                                                    start.getMaxX() + resolved.x, start.getMaxY() + resolved.y, start.getMaxZ() + resolved.z);
        if (after == null || after.max < -stepHeight || after.max > MAX_FLOOR_OVERLAP || after.max >= -after.min
                || Math.abs(resolved.y + after.max - before.max) > stepHeight + COLLISION_EPSILON) {
            return Double.NEGATIVE_INFINITY;
        }
        return after.max;
    }

    private static boolean isShallowFloorOverlap(CollisionRange range) {
        return range != null && range.max > 0 && range.max <= MAX_FLOOR_OVERLAP && range.max < -range.min;
    }

    /** Accumulates the distance to move the OBB back along its motion to leave an overlapping block shape. */
    public void updateCollisionDepth(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Point3D motion, Point3D depth) {
        double motionLength = motion.length();
        if (motionLength == 0) {
            return;
        }
        // Moving the AABB forward is equivalent to moving the OBB backwards.
        Point3D direction = motion.copy().scale(1D / motionLength);
        CollisionRange range = getCollisionRange(minX, minY, minZ, maxX, maxY, maxZ, direction);
        if (range != null && range.overlaps() && range.max > depth.dotProduct(direction, false)) {
            depth.set(direction).scale(range.max);
        }
    }

    /** The open interval of distances along a unit direction at which the AABB overlaps the OBB. */
    private CollisionRange getCollisionRange(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Point3D direction) {
        double xRadius = (maxX - minX) / 2D;
        double yRadius = (maxY - minY) / 2D;
        double zRadius = (maxZ - minZ) / 2D;
        double dx = minX - center.x + xRadius;
        double dy = minY - center.y + yRadius;
        double dz = minZ - center.z + zRadius;
        double min = Double.NEGATIVE_INFINITY;
        double max = Double.POSITIVE_INFINITY;
        Point3D maxAxis = null;
        for (Projection projection : projections) {
            Point3D axis = projection.axis;
            double distance = dx * axis.x + dy * axis.y + dz * axis.z;
            double radius = projection.radius + xRadius * Math.abs(axis.x) + yRadius * Math.abs(axis.y) + zRadius * Math.abs(axis.z);
            double speed = direction == null ? 0 : direction.dotProduct(axis, false);
            if (Math.abs(speed) <= PARALLEL_EPSILON) {
                if (radius - Math.abs(distance) <= COLLISION_EPSILON) {
                    return null;
                }
            } else {
                double first = (-radius - distance) / speed;
                double second = (radius - distance) / speed;
                min = Math.max(min, Math.min(first, second));
                double exit = Math.max(first, second);
                if (exit < max) {
                    max = exit;
                    maxAxis = axis;
                }
                if (min >= max) {
                    return null;
                }
            }
        }
        return new CollisionRange(min, max, maxAxis);
    }

    public static final class CollisionRange {
        public final double min;
        public final double max;
        private final Point3D maxAxis;

        private CollisionRange(double min, double max, Point3D maxAxis) {
            this.min = min;
            this.max = max;
            this.maxAxis = maxAxis;
        }

        public boolean overlaps() {
            return min < -COLLISION_EPSILON && max > COLLISION_EPSILON;
        }
    }

    private static final class Projection {
        private final Point3D axis;
        private final double radius;

        private Projection(Point3D axis, double radius) {
            this.axis = axis;
            this.radius = radius;
        }
    }
}
