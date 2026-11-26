package mcinterface1211.mixin.common;

import java.util.ArrayList;
import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableList.Builder;

import mcinterface1211.BuilderEntityExisting;
import mcinterface1211.BuilderEntityLinkedSeat;
import mcinterface1211.WrapperOBBShape;
import mcinterface1211.WrapperWorld;
import minecrafttransportsimulator.baseclasses.BoundingBox;
import minecrafttransportsimulator.baseclasses.Point3D;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

@Mixin(Entity.class)
public abstract class EntityMixin {
    private Vec3 pVec;
    @Unique
    private List<VoxelShape> mts$vehicleCollisions;
    @Unique
    private boolean mts$standingOnOBB;

    /**
     * Need this to force eye position while in vehicles.
     * Otherwise, MC uses standard position, which will be wrong.
     */
    @Inject(method = "getEyePosition(F)Lnet/minecraft/world/phys/Vec3;", at = @At(value = "HEAD"), cancellable = true)
    private void inject_getEyePosition(float pPartialTicks, CallbackInfoReturnable<Vec3> ci) {
        Entity entity = (Entity) ((Object) this);
        Entity riding = entity.getVehicle();
        if (riding instanceof BuilderEntityLinkedSeat) {
            BuilderEntityLinkedSeat builder = (BuilderEntityLinkedSeat) riding;
            if(builder.entity != null) {
                ci.setReturnValue(new Vec3(builder.entity.riderHeadPosition.x, builder.entity.riderHeadPosition.y, builder.entity.riderHeadPosition.z));
            }
        }
    }

    /**
     * Need this to force collision with vehicles.  First we get variables when function is called, then
     * we overwrite the collided boxes.
     */
    @Inject(method = "collide", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntityCollisions(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private void inject_collide(Vec3 pVec, CallbackInfoReturnable<Vec3> ci) {
        this.pVec = pVec;
    }

    @ModifyVariable(method = "collide", at = @At(value = "STORE"), name = "list")
    private List<VoxelShape> modify_collidelist(List<VoxelShape> existingCollisions) {
        Entity entity = (Entity) ((Object) this);
        AABB movementBounds = entity.getBoundingBox().expandTowards(pVec);
        AABB stepBounds = movementBounds.expandTowards(0, entity.maxUpStep(), 0);
        List<VoxelShape> vehicleCollisions = mts$collectVehicleCollisions(entity, movementBounds, stepBounds);
        mts$vehicleCollisions = vehicleCollisions;
        if (vehicleCollisions == null) {
            return existingCollisions;
        }
        Builder<VoxelShape> builder = ImmutableList.builderWithExpectedSize(existingCollisions.size() + vehicleCollisions.size());
        builder.addAll(existingCollisions);
        builder.addAll(vehicleCollisions);
        return builder.build();
    }

    @Unique
    private List<VoxelShape> mts$collectVehicleCollisions(Entity entity, AABB movementBounds, AABB stepBounds) {
        List<VoxelShape> vehicleCollisions = null;
        // Minecraft stores each builder in the section containing its origin.
        AABB searchBounds = stepBounds.inflate(entity.level().getMaxEntityRadius());
        for (BuilderEntityExisting builder : entity.level().getEntitiesOfClass(BuilderEntityExisting.class, searchBounds)) {
            if (builder.collisionBoxes != null) {
                for (BoundingBox box : builder.collisionBoxes.getBoxes()) {
                    boolean oriented = box.isOBB();
                    AABB bounds = WrapperWorld.convert(box);
                    if (oriented ? box.intersects(stepBounds.minX, stepBounds.minY, stepBounds.minZ, stepBounds.maxX, stepBounds.maxY, stepBounds.maxZ) : bounds.intersects(movementBounds)) {
                        if (vehicleCollisions == null) {
                            vehicleCollisions = new ArrayList<>();
                        }
                        vehicleCollisions.add(oriented ? new WrapperOBBShape(box, bounds, movementBounds) : Shapes.create(bounds));
                    }
                }
            }
        }
        return vehicleCollisions;
    }

    @Inject(method = "collide", at = @At("RETURN"), cancellable = true)
    private void mts$followOrientedSurface(Vec3 requested, CallbackInfoReturnable<Vec3> ci) {
        List<VoxelShape> vehicleCollisions = mts$vehicleCollisions;
        mts$vehicleCollisions = null;
        mts$standingOnOBB = false;
        if (vehicleCollisions == null || requested.y > 0) {
            return;
        }
        Entity entity = (Entity) ((Object) this);
        double stepHeight = entity.maxUpStep();
        if (stepHeight <= 0 || entity.isNoGravity() || (entity instanceof Player && ((Player) entity).getAbilities().flying)) {
            return;
        }

        AABB start = entity.getBoundingBox();
        Vec3 resolved = ci.getReturnValue();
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
            AABB destination = start.move(resolved);
            AABB sweep = destination.expandTowards(0, adjustment, 0);
            List<VoxelShape> vehicles = mts$collectVehicleCollisions(entity, sweep, sweep);
            List<VoxelShape> collisions = new ArrayList<>(entity.level().getEntityCollisions(entity, sweep));
            if (vehicles != null) {
                collisions.addAll(vehicles);
            }
            applied = Entity.collideBoundingBox(entity, new Vec3(0, adjustment, 0), destination, entity.level(), collisions).y;
            if (adjustment > 0 && applied < adjustment - 1.0E-7D) {
                return;
            }
        }
        mts$standingOnOBB = true;
        ci.setReturnValue(resolved.add(0, applied, 0));
    }

    @Inject(method = "move", at = @At("RETURN"))
    private void mts$keepOrientedGroundContact(MoverType type, Vec3 movement, CallbackInfo ci) {
        if (mts$standingOnOBB) {
            mts$standingOnOBB = false;
            Entity entity = (Entity) ((Object) this);
            if (!entity.onGround()) {
                entity.setOnGround(true);
            }
        }
    }
}
