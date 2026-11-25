package mcinterface1165.mixin.common;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import mcinterface1165.BuilderEntityExisting;
import mcinterface1165.BuilderEntityLinkedSeat;
import mcinterface1165.WrapperOBBShape;
import mcinterface1165.WrapperWorld;
import minecrafttransportsimulator.baseclasses.BoundingBox;
import minecrafttransportsimulator.baseclasses.Point3D;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MoverType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ReuseableStream;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.shapes.ISelectionContext;
import net.minecraft.util.math.shapes.VoxelShape;
import net.minecraft.util.math.shapes.VoxelShapes;
import net.minecraft.util.math.vector.Vector3d;

@Mixin(Entity.class)
public abstract class EntityMixin {
    private Vector3d pVec;
    @Unique
    private List<VoxelShape> mts$vehicleCollisions;
    @Unique
    private boolean mts$standingOnOBB;

    /**
     * Need this to force eye position while in vehicles.
     * Otherwise, MC uses standard position, which will be wrong.
     */
    @Inject(method = "getEyePosition(F)Lnet/minecraft/util/math/vector/Vector3d;", at = @At(value = "HEAD"), cancellable = true)
    private void inject_getEyePosition(float pPartialTicks, CallbackInfoReturnable<Vector3d> ci) {
        Entity entity = (Entity) ((Object) this);
        Entity riding = entity.getVehicle();
        if (riding instanceof BuilderEntityLinkedSeat) {
            BuilderEntityLinkedSeat builder = (BuilderEntityLinkedSeat) riding;
            if(builder.entity != null) {
                ci.setReturnValue(new Vector3d(builder.entity.riderHeadPosition.x, builder.entity.riderHeadPosition.y, builder.entity.riderHeadPosition.z));
            }
        }
    }

    /**
     * Need this to force collision with vehicles.  First we get variables when function is called, then
     * we overwrite the collided boxes.
     */
    @Inject(method = "collide", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;getEntityCollisions(Lnet/minecraft/entity/Entity;Lnet/minecraft/util/math/AxisAlignedBB;Ljava/util/function/Predicate;)Ljava/util/stream/Stream;"))
    private void inject_collide(Vector3d pVec, CallbackInfoReturnable<Vector3d> ci) {
        this.pVec = pVec;
    }

    @ModifyVariable(method = "collide", at = @At(value = "STORE"), name = "stream1")
    private Stream<VoxelShape> modify_collidelist(Stream<VoxelShape> existingCollisions) {
        Entity entity = (Entity) ((Object) this);
        AxisAlignedBB movementBounds = entity.getBoundingBox().expandTowards(pVec);
        AxisAlignedBB stepBounds = movementBounds.expandTowards(0, entity.maxUpStep, 0);
        List<VoxelShape> vehicleCollisions = mts$collectVehicleCollisions(entity, movementBounds, stepBounds);
        mts$vehicleCollisions = vehicleCollisions;
        return vehicleCollisions == null ? existingCollisions : Stream.concat(vehicleCollisions.stream(), existingCollisions);
    }

    @Unique
    private List<VoxelShape> mts$collectVehicleCollisions(Entity entity, AxisAlignedBB movementBounds, AxisAlignedBB stepBounds) {
        List<VoxelShape> vehicleCollisions = null;
        for (BuilderEntityExisting builder : entity.level.getEntitiesOfClass(BuilderEntityExisting.class, stepBounds)) {
            if (builder.collisionBoxes != null) {
                for (BoundingBox box : builder.collisionBoxes.getBoxes()) {
                    boolean oriented = box.isOBB();
                    AxisAlignedBB bounds = WrapperWorld.convert(box);
                    if (oriented ? box.intersects(stepBounds.minX, stepBounds.minY, stepBounds.minZ, stepBounds.maxX, stepBounds.maxY, stepBounds.maxZ) : bounds.intersects(movementBounds)) {
                        if (vehicleCollisions == null) {
                            vehicleCollisions = new ArrayList<>();
                        }
                        vehicleCollisions.add(oriented ? new WrapperOBBShape(box, bounds) : VoxelShapes.create(bounds));
                    }
                }
            }
        }
        return vehicleCollisions;
    }

    @Inject(method = "collide", at = @At("RETURN"), cancellable = true)
    private void mts$followOrientedSurface(Vector3d requested, CallbackInfoReturnable<Vector3d> ci) {
        List<VoxelShape> vehicleCollisions = mts$vehicleCollisions;
        mts$vehicleCollisions = null;
        mts$standingOnOBB = false;
        if (vehicleCollisions == null || requested.y > 0) {
            return;
        }
        Entity entity = (Entity) ((Object) this);
        double stepHeight = entity.maxUpStep;
        if (stepHeight <= 0 || entity.isNoGravity() || (entity instanceof PlayerEntity && ((PlayerEntity) entity).abilities.flying)) {
            return;
        }

        AxisAlignedBB start = entity.getBoundingBox();
        Vector3d resolved = ci.getReturnValue();
        BoundingBox startBounds = null;
        Point3D movement = new Point3D(resolved.x, resolved.y, resolved.z);
        double adjustment = Double.NEGATIVE_INFINITY;
        for (VoxelShape shape : vehicleCollisions) {
            if (shape instanceof WrapperOBBShape) {
                if (startBounds == null) {
                    startBounds = new BoundingBox(new Point3D(start.minX, start.minY, start.minZ), new Point3D(start.maxX, start.maxY, start.maxZ));
                }
                adjustment = Math.max(adjustment, ((WrapperOBBShape) shape).getCollision().getGroundAdjustment(startBounds, movement, requested.y, stepHeight));
            }
        }
        if (adjustment == Double.NEGATIVE_INFINITY) {
            return;
        }

        // Vanilla has resolved the horizontal move. Recheck vertical clearance at the new footprint.
        double applied = adjustment;
        if (Math.abs(adjustment) > 1.0E-7D) {
            AxisAlignedBB destination = start.move(resolved.x, resolved.y, resolved.z);
            AxisAlignedBB sweep = destination.expandTowards(0, adjustment, 0);
            List<VoxelShape> vehicles = mts$collectVehicleCollisions(entity, sweep, sweep);
            Stream<VoxelShape> collisions = entity.level.getEntityCollisions(entity, sweep, other -> true);
            if (vehicles != null) {
                collisions = Stream.concat(collisions, vehicles.stream());
            }
            applied = Entity.collideBoundingBox(new Vector3d(0, adjustment, 0), destination, entity.level,
                                               ISelectionContext.of(entity), new ReuseableStream<>(collisions)).y;
            if (adjustment > 0 && applied < adjustment - 1.0E-7D) {
                return;
            }
        }
        mts$standingOnOBB = true;
        ci.setReturnValue(resolved.add(0, applied, 0));
    }

    @Inject(method = "move", at = @At("RETURN"))
    private void mts$keepOrientedGroundContact(MoverType type, Vector3d movement, CallbackInfo ci) {
        if (mts$standingOnOBB) {
            mts$standingOnOBB = false;
            Entity entity = (Entity) ((Object) this);
            if (!entity.isOnGround()) {
                entity.setOnGround(true);
            }
        }
    }
}
