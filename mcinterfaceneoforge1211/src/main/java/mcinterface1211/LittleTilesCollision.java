package mcinterface1211;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;

import minecrafttransportsimulator.baseclasses.Point3D;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Keep LT's individual slope faces until after the vehicle contact has been resolved. */
final class LittleTilesCollision {
    private static final String MATH = "team.creative.creativecore.common.util.math.";
    private static final String SLOPE = "team.creative.littletiles.common.math.box.TransformableABB";
    private static final double EPS = 1.0E-7;

    // Resolve the optional CreativeCore API once, only on encountering a BoxesVoxelShape.
    private static final class Bridge {
        static final Bridge INSTANCE = load();
        final MethodHandle boxes, intersects, bounds;
        final MethodHandle[] clip = new MethodHandle[3];

        static Bridge load() {
            try {
                return new Bridge();
            } catch (ReflectiveOperationException | LinkageError e) {
                System.getLogger("mts").log(System.Logger.Level.WARNING, "Unsupported CreativeCore collision API; using standard IV collisions", e);
                return null;
            }
        }

        Bridge() throws ReflectiveOperationException {
            var lookup = MethodHandles.publicLookup();
            Class<?> shape = Class.forName(MATH + "box.BoxesVoxelShape");
            Class<?> abb = Class.forName(MATH + "box.ABB");
            Class<?> axis = Class.forName(MATH + "base.Axis");
            boxes = lookup.findGetter(shape, "boxes", List.class).asType(MethodType.methodType(List.class, VoxelShape.class));
            intersects = lookup.findVirtual(abb, "intersects", MethodType.methodType(boolean.class, AABB.class))
                .asType(MethodType.methodType(boolean.class, Object.class, AABB.class));
            bounds = lookup.findVirtual(abb, "toVanilla", MethodType.methodType(AABB.class)).asType(MethodType.methodType(AABB.class, Object.class));
            MethodHandle offset = lookup.findVirtual(abb, "calculateAxisOffset", MethodType.methodType(double.class, axis, axis, axis, AABB.class, double.class));
            for (Axis a : Axis.values()) {
                Object value = axis.getField(a.name()).get(null);
                clip[a.ordinal()] = MethodHandles.insertArguments(offset, 1, value, axis.getMethod("one").invoke(value), axis.getMethod("two").invoke(value))
                    .asType(MethodType.methodType(double.class, Object.class, AABB.class, double.class));
            }
        }
    }

    static boolean supports(BlockState state, VoxelShape shape) {
        return shape.getClass().getName().equals(MATH + "box.BoxesVoxelShape")
            && state.getBlock().getClass().getName().startsWith("team.creative.littletiles.")
            && Bridge.INSTANCE != null;
    }

    // A null output is the fast yes/no query. Never include a distant piece of the same block.
    static boolean collect(VoxelShape shape, AABB vehicle, Point3D motion, List<AABB> output) {
        try {
            Bridge api = Bridge.INSTANCE;
            boolean hit = false;
            for (Object part : (List<?>) api.boxes.invokeExact(shape)) {
                if (!(boolean) api.intersects.invokeExact(part, vehicle)) {
                    continue;
                }
                AABB box = (AABB) api.bounds.invokeExact(part);
                if (part.getClass().getName().equals(SLOPE)) {
                    box = contact(part, box, vehicle, motion);
                    if (box == null) {
                        continue;
                    }
                }
                if (output == null) {
                    return true;
                }
                output.add(box);
                hit = true;
            }
            return hit;
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException("CreativeCore collision query failed", e);
        }
    }

    private static AABB contact(Object part, AABB box, AABB vehicle, Point3D motion) throws Throwable {
        // Clip both ways over the entire footprint, including inverted slopes and overhangs.
        double top = face(part, box, vehicle, Axis.Y, false);
        if (top <= vehicle.minY + EPS) {
            return null;
        }
        double bottom = face(part, box, vehicle, Axis.Y, true);
        if (bottom >= vehicle.maxY - EPS || bottom >= top - EPS) {
            return null;
        }
        if (motion == null) {
            return box;
        }
        double x1 = motion.x > 0 ? face(part, box, vehicle, Axis.X, true) : box.minX;
        double x2 = motion.x < 0 ? face(part, box, vehicle, Axis.X, false) : box.maxX;
        double z1 = motion.z > 0 ? face(part, box, vehicle, Axis.Z, true) : box.minZ;
        double z2 = motion.z < 0 ? face(part, box, vehicle, Axis.Z, false) : box.maxZ;
        if (x1 >= vehicle.maxX - EPS || x2 <= vehicle.minX + EPS || z1 >= vehicle.maxZ - EPS || z2 <= vehicle.minZ + EPS) {
            return null;
        }
        return new AABB(x1, bottom, z1, x2, top, z2);
    }

    // IV passes the already moved box. Start just outside this part, not from inside it:
    // LT clips the moving face against the slope using the other two axes of the vehicle.
    private static double face(Object part, AABB box, AABB vehicle, Axis axis, boolean positive) throws Throwable {
        double start = positive ? box.min(axis) - 0.125 : box.max(axis) + 0.125;
        double delta = start - (positive ? vehicle.max(axis) : vehicle.min(axis));
        AABB probe = vehicle.move(axis == Axis.X ? delta : 0, axis == Axis.Y ? delta : 0, axis == Axis.Z ? delta : 0);
        return start + (double) Bridge.INSTANCE.clip[axis.ordinal()].invokeExact(part, probe, -delta);
    }
}
