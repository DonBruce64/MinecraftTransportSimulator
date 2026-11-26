package minecrafttransportsimulator.baseclasses;

import java.util.ArrayList;
import java.util.List;

/** Tests a positioned OBB against Minecraft's axis-aligned collision shapes. */
public final class OrientedBoxCollision {
    private static final double COLLISION_EPSILON = 1.0E-7D;
    private static final double PARALLEL_EPSILON = 1.0E-12D;
    private static final double MAX_CONTACT_OVERLAP = 1D / 16D;
    private static final Point3D[] WORLD_AXES = { new Point3D(1, 0, 0), new Point3D(0, 1, 0), new Point3D(0, 0, 1) };

    private final Point3D center;
    private final Point3D[] boxAxes;
    private final double widthRadius;
    private final double heightRadius;
    private final double depthRadius;
    private final List<Projection> projections = new ArrayList<>(15);

    public OrientedBoxCollision(BoundingBox box) {
        this(box, 0, 0, 0);
    }

    public OrientedBoxCollision(BoundingBox box, double offsetX, double offsetY, double offsetZ) {
        center = box.globalCenter.copy().add(offsetX, offsetY, offsetZ);
        widthRadius = box.widthRadius;
        heightRadius = box.heightRadius;
        depthRadius = box.depthRadius;
        RotationMatrix rotation = box.orientation;
        boxAxes = new Point3D[] {
            new Point3D(rotation.m00, rotation.m10, rotation.m20),
            new Point3D(rotation.m01, rotation.m11, rotation.m21),
            new Point3D(rotation.m02, rotation.m12, rotation.m22)
        };
        // Separating axes are the face normals of both boxes and the cross products of their edges.
        for (Point3D axis : WORLD_AXES) {
            addProjection(axis);
        }
        for (Point3D boxAxis : boxAxes) {
            addProjection(boxAxis);
            for (Point3D worldAxis : WORLD_AXES) {
                Point3D cross = boxAxis.crossProduct(worldAxis);
                double length = cross.length();
                if (length > PARALLEL_EPSILON) {
                    addProjection(cross.scale(1D / length));
                }
            }
        }
    }

    private void addProjection(Point3D axis) {
        double radius = Math.abs(axis.dotProduct(boxAxes[0], false)) * widthRadius
                      + Math.abs(axis.dotProduct(boxAxes[1], false)) * heightRadius
                      + Math.abs(axis.dotProduct(boxAxes[2], false)) * depthRadius;
        projections.add(new Projection(axis, radius));
    }

    /** Whether the live box still has the transform and dimensions of this snapshot. */
    public boolean matchesPose(BoundingBox box) {
        RotationMatrix rotation = box.orientation;
        return center.isDistanceToCloserThan(box.globalCenter, COLLISION_EPSILON)
            && Math.abs(widthRadius - box.widthRadius) <= COLLISION_EPSILON
            && Math.abs(heightRadius - box.heightRadius) <= COLLISION_EPSILON
            && Math.abs(depthRadius - box.depthRadius) <= COLLISION_EPSILON
            && matchesAxis(boxAxes[0], rotation.m00, rotation.m10, rotation.m20)
            && matchesAxis(boxAxes[1], rotation.m01, rotation.m11, rotation.m21)
            && matchesAxis(boxAxes[2], rotation.m02, rotation.m12, rotation.m22);
    }

    private static boolean matchesAxis(Point3D axis, double x, double y, double z) {
        return Math.abs(axis.x - x) <= PARALLEL_EPSILON && Math.abs(axis.y - y) <= PARALLEL_EPSILON && Math.abs(axis.z - z) <= PARALLEL_EPSILON;
    }

    /** Moves a world point with the box from this pose to the destination pose. */
    public Point3D movePointTo(Point3D point, OrientedBoxCollision destination) {
        return rotateTo(point.copy().subtract(center), destination).add(destination.center);
    }

    public double getYawDeltaTo(OrientedBoxCollision destination) {
        Point3D forward = rotateTo(WORLD_AXES[2], destination);
        return Math.toDegrees(Math.atan2(forward.x, forward.z));
    }

    private Point3D rotateTo(Point3D direction, OrientedBoxCollision destination) {
        Point3D rotated = new Point3D();
        for (int i = 0; i < 3; ++i) {
            rotated.addScaled(destination.boxAxes[i], direction.dotProduct(boxAxes[i], false));
        }
        return rotated;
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
            boolean positive = movement > 0;
            double entry = positive ? range.min : -range.max;
            double exit = positive ? range.max : -range.min;
            // Measure initial overlap along the contact normal. The same contact can span
            // different distances along X and Z when vanilla resolves them in succession.
            double entryOverlap = -entry * (positive ? range.minProjection : range.maxProjection);
            // Allow for rounding of the step height at the end of a horizontal move.
            double tolerance = axis == 1 ? 0 : COLLISION_EPSILON;
            if (entryOverlap <= COLLISION_EPSILON && entry < Math.abs(movement) - tolerance && exit > COLLISION_EPSILON) {
                return entry > 0 ? Math.copySign(entry, movement) : 0;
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
                } else if (axis != 1) {
                    // Resist motion into a shallow side overlap and allow motion back out.
                    double exitOverlap = exit * (positive ? range.maxProjection : range.minProjection);
                    if (entryOverlap <= MAX_CONTACT_OVERLAP && entryOverlap < exitOverlap) {
                        return 0;
                    }
                }
            }
        }
        return movement;
    }

    /** Returns the surface under the entity's feet if it can support the entity's current motion. */
    public double getSupportHeight(BoundingBox bounds, double verticalMotion) {
        if (verticalMotion > 0) {
            return Double.NEGATIVE_INFINITY;
        }
        CollisionRange range = getCollisionRange(1, bounds);
        return hasGroundContact(range, verticalMotion) ? bounds.getMinY() + range.max : Double.NEGATIVE_INFINITY;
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
        if (!hasGroundContact(before, requestedY)) {
            return Double.NEGATIVE_INFINITY;
        }

        CollisionRange after = getCollisionRange(1, start.getMinX() + resolved.x, start.getMinY() + resolved.y, start.getMinZ() + resolved.z,
                                                    start.getMaxX() + resolved.x, start.getMaxY() + resolved.y, start.getMaxZ() + resolved.z);
        if (after == null || after.max < -stepHeight || after.max > MAX_CONTACT_OVERLAP || after.max >= -after.min
                || Math.abs(resolved.y + after.max - before.max) > stepHeight + COLLISION_EPSILON) {
            return Double.NEGATIVE_INFINITY;
        }
        return after.max;
    }

    private static boolean hasGroundContact(CollisionRange range, double verticalMotion) {
        return range != null && range.max >= verticalMotion - COLLISION_EPSILON && range.max <= MAX_CONTACT_OVERLAP && range.max < -range.min;
    }

    private static boolean isShallowFloorOverlap(CollisionRange range) {
        return range != null && range.max > 0 && range.max <= MAX_CONTACT_OVERLAP && range.max < -range.min;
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
        double minProjection = 0;
        double maxProjection = 0;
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
                double entry = Math.min(first, second);
                if (entry > min) {
                    min = entry;
                    minProjection = Math.abs(speed);
                }
                double exit = Math.max(first, second);
                if (exit < max) {
                    max = exit;
                    maxProjection = Math.abs(speed);
                    maxAxis = axis;
                }
                if (min >= max) {
                    return null;
                }
            }
        }
        return new CollisionRange(min, max, minProjection, maxProjection, maxAxis);
    }

    public static final class CollisionRange {
        public final double min;
        public final double max;
        private final double minProjection;
        private final double maxProjection;
        private final Point3D maxAxis;

        private CollisionRange(double min, double max, double minProjection, double maxProjection, Point3D maxAxis) {
            this.min = min;
            this.max = max;
            this.minProjection = minProjection;
            this.maxProjection = maxProjection;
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
