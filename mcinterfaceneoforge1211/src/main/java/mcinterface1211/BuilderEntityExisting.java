package mcinterface1211;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import minecrafttransportsimulator.baseclasses.*;
import minecrafttransportsimulator.entities.components.AEntityB_Existing;
import minecrafttransportsimulator.entities.components.AEntityE_Interactable;
import minecrafttransportsimulator.entities.components.AEntityF_Multipart;
import minecrafttransportsimulator.entities.instances.EntityPlacedPart;
import minecrafttransportsimulator.entities.instances.EntityVehicleF_Physics;
import minecrafttransportsimulator.items.components.IItemEntityProvider.IItemEntityFactory;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import minecrafttransportsimulator.systems.ConfigSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * Builder for the main entity classes for MTS.  This builder allows us to create a new entity
 * class that we can control that doesn't have the wonky systems the MC entities have, such
 * as no roll axis, a single hitbox, and tons of immutable objects that get thrown away every update.
 * Constructor simply takes in a world instance per default MC standards, but doesn't create the actual
 * {@link AEntityB_Existing} until later.  This is because we can't build our entity at the same time MC creates
 * this instance as we might not yet have NBT data.  Instead, we simply hold on to the class and construct
 * it whenever we get called to do so.
 *
 * @author don_bruce
 */
@EventBusSubscriber(modid = InterfaceLoader.MODID)
public class BuilderEntityExisting extends ABuilderEntityBase {
    public static DeferredHolder<EntityType<?>, EntityType<BuilderEntityExisting>> E_TYPE2;
    private EntityDimensions mutableDims = EntityDimensions.scalable(1.0F, 1.0F);

    /**
     * Maps Entity class names to instances of the IItemEntityProvider class that creates them.
     **/
    protected static final Map<String, IItemEntityFactory> entityMap = new HashMap<>();

    /**
     * Current entity we are built around.  This MAY be null if we haven't loaded NBT from the server yet.
     **/
    protected AEntityB_Existing entity;
    /**
     * Last saved explosion position (used for damage calcs).
     **/
    private static Point3D lastExplosionPosition;
    /**
     * Collective for collision boxes.  These are used by this entity to make things collide with it.
     **/
    public WrapperAABBCollective collisionBoxes;
    /**
     * Collective for collision boxes.  These are used by this entity to make things interact and attack it.
     **/
    private WrapperAABBCollective interactAttackBoxes;

    private float replayTrackYaw;

    public BuilderEntityExisting(EntityType<? extends BuilderEntityExisting> eType, Level world) {
        super(eType, world);
    }

    @Override
    public void baseTick() {
        super.baseTick();

        if (entity != null && !entity.isValid && level().isClientSide && FlashbackCompatClient.isReplayActive()) {
            CompoundTag cached = FlashbackCompatClient.DATA.get(getUUID());
            if (cached != null) {
                entity = null;
                loadedFromSavedNBT = false;
                loadFromSavedNBT = true;
                lastLoadedNBT = cached.copy();
            }
        }

        //If our entity isn't null, update it and our position.
        if (entity != null) {
            //Check if we are still valid, or need to be set dead.
            if (!entity.isValid) {
                discard();
            } else {
                //Set the new position. 
                setPos(entity.position.x, entity.position.y, entity.position.z);

                //If we are outside valid bounds on the server, set us as dead and exit.
                //If we are outside height bounds, only remove if we are less than 0.  Don't remove for being too high.
                //If we are in height bounds, but outside spawnable bounds, remove, since we're over the world border.
                if (!level().isClientSide) {
                    BlockPos pos = blockPosition();
                    if (level().isOutsideBuildHeight(pos) ? position().y < 0 : !level().getWorldBorder().isWithinBounds(pos)) {
                        discard();
                        return;
                    }
                }

                if (entity instanceof AEntityE_Interactable) {
                    AEntityE_Interactable<?> interactable = ((AEntityE_Interactable<?>) entity);

                    //Update AABBs.
                    //We need to know if we need to increase the max world collision bounds to detect this entity.
                    //Only do this after the first tick of the entity, as we might have some states that need updating
                    //on that first tick that would cause bad maths.
                    //We also do this only every second, as it prevents excess checks.
                    entity.world.beginProfiling("CollisionOverhead", true);
                    collisionBoxes = new WrapperAABBCollective(interactable, true);
                    //Set this to make collision checks work with the multiple collision points.
                    //We use the collision boxes as a wrapper here as we need a bounding box large enough to encompass both.
                    setBoundingBox(collisionBoxes);
                    interactAttackBoxes = new WrapperAABBCollective(interactable, false);
                    if (entity instanceof EntityVehicleF_Physics && interactable.ticksExisted > 1 && interactable.ticksExisted % 20 == 0) {
                        mutableDims = EntityDimensions.scalable((float) Math.max(interactable.encompassingBox.widthRadius * 2F, interactable.encompassingBox.depthRadius * 2F), (float) interactable.encompassingBox.heightRadius * 2F);
                        //Make sure the collision bounds for MC are big enough to collide with this entity.
                        double maxEntityRadius = level().getMaxEntityRadius();
                        if (maxEntityRadius < interactable.encompassingBox.widthRadius || maxEntityRadius < interactable.encompassingBox.heightRadius || maxEntityRadius < interactable.encompassingBox.depthRadius) {
                            maxEntityRadius = Math.max(Math.max(interactable.encompassingBox.widthRadius, interactable.encompassingBox.depthRadius), interactable.encompassingBox.heightRadius);
                            if (maxEntityRadius < AEntityE_Interactable.MAX_ENTITY_RADIUS) {
                                level().increaseMaxEntityRadius(maxEntityRadius);
                            } else {
                                InterfaceManager.coreInterface.logError("Attempted to set the world entity max size to way too big of a number (" + maxEntityRadius + ") for " + entity + "  Removing entity from world as this is likely a pack error that will cause lots of TPS loss!");
                                discard();
                            }
                        }
                    }
                    entity.world.endProfiling();
                }
            }
        } else {
            //If we have NBT, and haven't loaded it, do so now.
            if (!loadedFromSavedNBT && loadFromSavedNBT) {
                WrapperWorld worldWrapper = WrapperWorld.getWrapperFor(level());
                try {
                    WrapperNBT data = new WrapperNBT(lastLoadedNBT);
                    entity = entityMap.get(lastLoadedNBT.getString("entityid")).restoreEntityFromData(worldWrapper, data);
                    entity.world.addEntity(entity);
                    if (entity instanceof AEntityF_Multipart) {
                        ((AEntityF_Multipart<?>) entity).addPartsPostAddition(null, data);
                    }
                    loadedFromSavedNBT = true;
                    lastLoadedNBT = null;
                    if (level().isClientSide && FlashbackCompatClient.isReplayActive()) {
                        FlashbackCompatClient.BUILDERS_UUID.put(entity.uniqueUUID, getUUID());
                        FlashbackCompatClient.BUILDERS_ID.put(entity.uniqueUUID, getId());
                        FlashbackCompatClient.applyCachedTransform(entity.uniqueUUID, entity);
                        FlashbackCompatClient.applyQueuedPackets(getUUID(), entity);
                        try {
                            entity.update();
                        } catch (Exception ignored) {}
                    }
                } catch (Exception e) {
                    InterfaceManager.coreInterface.logError("Failed to load entity on builder from saved NBT.  Did a pack change?");
                    InterfaceManager.coreInterface.logError(e.getMessage());
                    discard();
                }
            }
        }
    }

    private static float partialTick() {
        return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
    }

    private boolean isReplayVehicle() {
        return level().isClientSide && entity instanceof EntityVehicleF_Physics && InterfaceManager.clientInterface.isReplayPlayback();
    }

    @Override
    public EntityDimensions getDimensions(Pose pPose) {
        return mutableDims;
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        //Notify internal entity of it being invalid.
        if (entity != null) {
            entity.remove();
        }
    }

    private static float yawOf(RotationMatrix rotationMatrix) {
        Point3D heading = new Point3D(0, 0, 1).rotate(rotationMatrix);
        return (float) Math.toDegrees(Math.atan2(-heading.x, heading.z));
    }

    private static float pitchOf(RotationMatrix rotationMatrix) {
        Point3D heading = new Point3D(0, 0, 1).rotate(rotationMatrix);
        double horizontal = Math.sqrt(heading.x * heading.x + heading.z * heading.z);
        return (float) Math.toDegrees(Math.atan2(-heading.y, horizontal));
    }

    @Override
    public float getYHeadRot() {
        if (!isReplayVehicle()) {
            return super.getYHeadRot();
        }
        float prev = yawOf(entity.prevOrientation);
        float yaw = prev + partialTick() * Mth.wrapDegrees(yawOf(entity.orientation) - prev);
        replayTrackYaw += Mth.wrapDegrees(yaw - replayTrackYaw);
        return replayTrackYaw;
    }

    @Override
    public float getXRot() {
        if (!isReplayVehicle()) {
            return super.getXRot();
        }
        float prev = pitchOf(entity.prevOrientation);
        return prev + partialTick() * (pitchOf(entity.orientation) - prev);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int lerpSteps) {
        if (isReplayVehicle()) {
            return;
        }
        super.lerpTo(x, y, z, yRot, xRot, lerpSteps);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (ConfigSystem.settings.damage.allowExternalDamage.value && !level().isClientSide && entity instanceof AEntityF_Multipart) {
            AEntityF_Multipart<?> multipart = ((AEntityF_Multipart<?>) entity);
            if (multipart instanceof EntityVehicleF_Physics) {
                amount *= ConfigSystem.externalDamageOverrides.overrides.get(multipart.definition.packID).get(multipart.definition.systemName);
            }
            Entity attacker = source.getDirectEntity();
            Entity trueSource = source.getEntity();
            WrapperPlayer playerSource = trueSource instanceof Player ? WrapperPlayer.getWrapperFor((Player) trueSource) : null;
            if (lastExplosionPosition != null && source.is(DamageTypeTags.IS_EXPLOSION)) {
                //We encountered an explosion.  These may or may not have have entities linked to them.  Depends on if
                //it's a player firing a gun that had a bullet, or a random TNT lighting in the world.
                //Explosions, unlike other damage sources, can hit multiple collision boxes on an entity at once.
                BoundingBox explosiveBounds = new BoundingBox(lastExplosionPosition, amount, amount, amount);
                for (BoundingBox box : interactAttackBoxes.getBoxes()) {
                    if (box.intersects(explosiveBounds)) {
                        multipart.attack(new Damage(amount, box, null, playerSource, null).setExplosive());
                    }
                }
                lastExplosionPosition = null;
            } else if (attacker != null) {
                //Check the damage at the current position of the attacker.
                Vec3 attackerMcPos = attacker.position();
                Point3D attackerPosition = new Point3D(attackerMcPos.x, attackerMcPos.y, attackerMcPos.z);
                for (BoundingBox box : interactAttackBoxes.getBoxes()) {
                    if (box.isPointInside(attackerPosition, null)) {
                        multipart.attack(new Damage(amount, box, null, playerSource, null));
                        return true;
                    }
                }

                //No damage from direct attack, see if we have movement and are a projectile.
                Vec3 mcMovement = attacker.getDeltaMovement();
                if (mcMovement.lengthSqr() != 0) {
                    //Check the theoretical position of the entity should it have moved.
                    //Some projectiles may call their attacking code before updating their positions.
                    //We do raytracing here to catch this movement.
                    Point3D endPosition = attackerPosition.copy().add(mcMovement.x, mcMovement.y, mcMovement.z);
                    Collection<BoundingBoxHitResult> hitResults = multipart.getHitBoxes(attackerPosition, endPosition, new BoundingBox(attackerPosition, endPosition), false);
                    if (hitResults != null) {
                        multipart.attackProjectile(new Damage(amount, null, null, playerSource, null), null, hitResults);
                    }
                }
            }
        }
        return true;
    }

    @Override
    public boolean canBeCollidedWith() {
        //This need to return false as otherwise MC tries to just collide with the encompassing WrapperAABB.
        //This causes the player to constantly auto-jump.  We get around this by returning false here and overriding the collision
        //code via a mixin.  This forces MC to only collide with the sub-boxes.  1.12.2 let us split collision and interaction, but
        //this MC version only lets us use a single box for both and this confuses it since it doesn't support multi-collision entities.
        return false;
    }

    public boolean isPickable() {
        //This needs to return true when using vehicles.  Even though the returned collision boxes don't include interaction boxes like those for parts, projectiles
        //use this method with their raytracing to see if they can hit us.
        return entity instanceof EntityVehicleF_Physics || entity instanceof EntityPlacedPart;
    }

    @Override
    public CompoundTag saveWithoutId(CompoundTag tag) {
        super.saveWithoutId(tag);
        if (entity != null) {
            //Entity is valid, save it and return the modified tag.
            //Also save the class ID so we know what to construct when MC loads this Entity back up.
            entity.save(new WrapperNBT(tag));
            tag.putString("entityid", entity.getClass().getSimpleName());
        }
        return tag;
    }

    /**
     * We need to use explosion events here as we don't know where explosions occur in the world.
     * This results in them being position-less, so we can't get the collision box they hit for damage.
     * Whenever we have an explosion detonated in the world, save it's position.  We can then use it
     * in {@link #attackEntityFrom(DamageSource, float)} to tell the system which part to attack.
     */
    @SubscribeEvent
    public static void onIVExplode(ExplosionEvent.Detonate event) {
        if (!event.getLevel().isClientSide) {
            lastExplosionPosition = new Point3D(event.getExplosion().center().x, event.getExplosion().center().y, event.getExplosion().center().z);
        }
    }
}
