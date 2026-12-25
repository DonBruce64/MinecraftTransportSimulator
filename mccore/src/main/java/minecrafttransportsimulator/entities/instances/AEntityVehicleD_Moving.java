package minecrafttransportsimulator.entities.instances;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import minecrafttransportsimulator.baseclasses.BezierCurve;
import minecrafttransportsimulator.baseclasses.BoundingBox;
import minecrafttransportsimulator.baseclasses.ComputedVariable;
import minecrafttransportsimulator.baseclasses.Damage;
import minecrafttransportsimulator.baseclasses.Point3D;
import minecrafttransportsimulator.baseclasses.RotationMatrix;
import minecrafttransportsimulator.baseclasses.TowingConnection;
import minecrafttransportsimulator.baseclasses.VehicleGroundDeviceCollection;
import minecrafttransportsimulator.blocks.components.ABlockBase;
import minecrafttransportsimulator.blocks.instances.BlockCollision;
import minecrafttransportsimulator.blocks.tileentities.components.RoadFollowingState;
import minecrafttransportsimulator.blocks.tileentities.components.RoadLane;
import minecrafttransportsimulator.blocks.tileentities.components.RoadLane.LaneSelectionRequest;
import minecrafttransportsimulator.blocks.tileentities.instances.TileEntityRoad;
import minecrafttransportsimulator.entities.components.AEntityE_Interactable;
import minecrafttransportsimulator.items.instances.ItemItem;
import minecrafttransportsimulator.items.instances.ItemVehicle;
import minecrafttransportsimulator.jsondefs.JSONCollisionBox;
import minecrafttransportsimulator.jsondefs.JSONCollisionGroup;
import minecrafttransportsimulator.jsondefs.JSONCollisionGroup.CollisionType;
import minecrafttransportsimulator.mcinterface.AWrapperWorld;
import minecrafttransportsimulator.mcinterface.IWrapperEntity;
import minecrafttransportsimulator.mcinterface.IWrapperItemStack;
import minecrafttransportsimulator.mcinterface.IWrapperNBT;
import minecrafttransportsimulator.mcinterface.IWrapperPlayer;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import minecrafttransportsimulator.packets.instances.PacketPlayerChatMessage;
import minecrafttransportsimulator.packets.instances.PacketVehicleServerMovement;
import minecrafttransportsimulator.systems.ConfigSystem;
import minecrafttransportsimulator.systems.LanguageSystem;

/**
 * At the final basic vehicle level we add in the functionality for state-based movement.
 * Here is where the functions for moving permissions, such as collision detection
 * routines and ground device effects come in.  We also add functionality to keep
 * servers and clients from de-syncing.  At this point we now have a basic vehicle
 * that can be manipulated for movement in the world.
 *
 * @author don_bruce
 */
abstract class AEntityVehicleD_Moving extends AEntityVehicleC_Colliding {
	//Variables
	public final ComputedVariable leftTurnLightVar;
	public final ComputedVariable rightTurnLightVar;
	public final ComputedVariable brakeVar;
	public final ComputedVariable parkingBrakeVar;
    public final ComputedVariable lockedVar;
    public static final double MAX_BRAKE = 1D;
    private static final double LOW_SPEED_GRIP_THRESHOLD = 0.01D;
    private static final double STEP_CLEARANCE = 1.0E-5D;
    private static final Point3D ZERO_OFFSET = new Point3D();
    private static final double STOPPED_POSITION_TOLERANCE = 0.25D; // Blocks
    public UUID keyUUID;

    //Internal states.
    public boolean goingInReverse;
    public boolean slipping;
    public boolean skidSteerActive;
    public boolean lockedOnRoad;
    private boolean updateGroundDevicesRequest;
    private int lastBlockCollisionBoxesCount;
    private int crashDebounce;
    private int blockBreakDelay;
    public double groundVelocity;
    public double turningForce;
    public double weightTransfer = 0;
    public final RotationMatrix rotation = new RotationMatrix();
    private final IWrapperPlayer placingPlayer;
    private IWrapperItemStack placementStackToReturn;

    //Properties
    public final ComputedVariable steeringForceIgnoresSpeedVar;
    public final ComputedVariable steeringForceFactorVar;
    public final ComputedVariable brakingFactorVar;
    public final ComputedVariable climbSpeedVar;
    public final ComputedVariable overSteerVar;
    public final ComputedVariable underSteerVar;
    public final ComputedVariable maxTiltAngleVar;
    public final ComputedVariable hasSkidSteerVar;

    //Road-following data.
    protected RoadFollowingState frontFollower;
    protected RoadFollowingState rearFollower;
    private LaneSelectionRequest selectedSegment = LaneSelectionRequest.NONE;
    private double totalPathDelta;
    private double prevTotalPathDelta;
    private boolean invertedRoadOrientation;

    //Internal movement variables.
    private final Point3D serverDeltaM;
    private final Point3D serverDeltaR;
    private double serverDeltaP;

    private final Point3D clientDeltaM;
    private final Point3D clientDeltaR;
    private double clientDeltaP;
    private final Point3D clientDeltaMApplied = new Point3D();
    private final Point3D clientDeltaRApplied = new Point3D();

    private final Point3D roadMotion = new Point3D();
    private final Point3D roadRotation = new Point3D();
    private final Point3D vehicleCollisionMotion = new Point3D();
    private final RotationMatrix vehicleCollisionRotation = new RotationMatrix();
    private final Point3D groundMotion = new Point3D();
    private final BoundingBox climbSweepBox = new BoundingBox(new Point3D(), 0, 0, 0);
    private final Point3D motionApplied = new Point3D();
    private final RotationMatrix rotationApplied = new RotationMatrix();
    private double pathingApplied;

    private final Point3D tempBoxPosition = new Point3D();
    private final Point3D normalizedGroundVelocityVector = new Point3D();
    private final Point3D normalizedGroundHeadingVector = new Point3D();
    public final List<BoundingBox> allBlockCollisionBoxes = new ArrayList<>(); //Public so we can add ground device boxes to this set.
    private AEntityE_Interactable<?> lastCollidedEntity;
    public VehicleGroundDeviceCollection groundDeviceCollective;

    //Grapple data.
    public final List<PartGrapple> grapples = new ArrayList<>();
    /**True if a grapple line is holding our pitch this tick, so ground pitch correction shouldn't level us.**/
    public boolean pitchHeldByGrapple;
    /**True if a grapple line is holding our roll this tick, so ground roll correction shouldn't level us.**/
    public boolean rollHeldByGrapple;
    /**True if a grapple is carrying us up a wall this tick.  It sets our whole move from the wall's shape, so the ground and collision checks are skipped, the same as on a road.**/
    public boolean climbingWithGrapple;
    /**Pulls from grapple lines on us or a vehicle we tow, applied in our next update.**/
    public final List<PartGrapple.LinePull> grapplePulls = new ArrayList<>();
    /**Motion a grapple line added this tick to keep the point it turned us about still.  It's a move for this tick only, so it's taken back off our motion next tick.**/
    public final Point3D grappleTurnMotion = new Point3D();
    /**Pitch past which clients don't correct their rotation towards the server.  See moveVehicle.**/
    private static final double NEAR_UPRIGHT_PITCH = 70;
    /**Push out of a wall to apply after moving this tick, if a grapple line has dragged us into one.**/
    private Point3D grapplePushOut;

    //Wall checks for motion that doesn't come from our own wheels, such as a grapple line.
    /**How far we are pushed out of a wall each tick, in blocks.**/
    private static final double WALL_PUSH_STEP = 1D / 16D;
    /**How many steps out we search for free space before giving up.  8 steps is half a block.**/
    private static final int WALL_PUSH_MAX_STEPS = 8;
    /**Directions we push out in.  Not down, as that's into the ground.**/
    private static final Point3D[] WALL_PUSH_DIRECTIONS = {new Point3D(1, 0, 0), new Point3D(-1, 0, 0), new Point3D(0, 0, 1), new Point3D(0, 0, -1), new Point3D(0, 1, 0)};
    /**How many times a blocked move or tilt is halved before it's dropped: full, half, then quarter.**/
    private static final int WALL_CUT_TRIES = 3;
    /**Turns smaller than this, in degrees, aren't checked against walls.  Too small to swing anything into one, and any that creeps in is pushed back out.**/
    private static final double MIN_WALL_TURN = 0.05;
    private static final Point3D NO_OFFSET = new Point3D();
    /**Our boxes for the wall checks, and those of them not already inside a block.  See {@link #getFreeWallBoxes()}.**/
    private List<BoundingBox> wallBoxes;
    private List<BoundingBox> freeWallBoxes;
    private long wallBoxesTick = -1;

    public AEntityVehicleD_Moving(AWrapperWorld world, IWrapperPlayer placingPlayer, ItemVehicle item, IWrapperNBT data) {
        super(world, placingPlayer, item, data);
        if (data != null) {
            this.keyUUID = data.getUUID(ItemItem.KEY_UUID_TAG);
            this.totalPathDelta = data.getDouble("totalPathDelta");
            this.prevTotalPathDelta = totalPathDelta;
            this.serverDeltaM = data.getPoint3d("serverDeltaM");
            this.serverDeltaR = data.getPoint3d("serverDeltaR");
            this.serverDeltaP = data.getDouble("serverDeltaP");
        } else {
            this.serverDeltaM = new Point3D();
            this.serverDeltaR = new Point3D();
        }

        this.clientDeltaM = serverDeltaM.copy();
        this.clientDeltaR = serverDeltaR.copy();
        this.clientDeltaP = serverDeltaP;
        this.groundDeviceCollective = new VehicleGroundDeviceCollection((EntityVehicleF_Physics) this);
        this.placingPlayer = placingPlayer;
        this.blockBreakDelay = 500;
        
        addVariable(this.leftTurnLightVar = new ComputedVariable(this, "left_turn_signal", data));
        addVariable(this.rightTurnLightVar = new ComputedVariable(this, "right_turn_signal", data));
        addVariable(this.brakeVar = new ComputedVariable(this, "brake", data));
        addVariable(this.parkingBrakeVar = new ComputedVariable(this, "p_brake", data));
        addVariable(this.lockedVar = new ComputedVariable(this, "locked", data));

        addVariable(this.steeringForceIgnoresSpeedVar = new ComputedVariable(this, "steeringForceIgnoresSpeed"));
        addVariable(this.steeringForceFactorVar = new ComputedVariable(this, "steeringForceFactor"));
        addVariable(this.brakingFactorVar = new ComputedVariable(this, "brakingFactor"));
        addVariable(this.climbSpeedVar = new ComputedVariable(this, "climbSpeed"));
        addVariable(this.overSteerVar = new ComputedVariable(this, "overSteer"));
        addVariable(this.underSteerVar = new ComputedVariable(this, "underSteer"));
        addVariable(this.maxTiltAngleVar = new ComputedVariable(this, "maxTiltAngle"));
        addVariable(this.hasSkidSteerVar = new ComputedVariable(this, "hasSkidSteer"));
    }

    /**Records the original item to return if the first-tick placement check fails.*/
    public void setPlacementStack(IWrapperItemStack deploymentStack) {
        placementStackToReturn = deploymentStack.copy().split(1);
    }

    @Override
    public void update() {
        super.update();
        world.beginProfiling("VehicleD_Level", true);
        //Update block collision box list with current boxes.
        if (blockBreakDelay > 0) {
            --blockBreakDelay;
        }
        allBlockCollisionBoxes.clear();
        for (BoundingBox box : allCollisionBoxes) {
            if (box.collisionTypes.contains(CollisionType.BLOCK)) {
                allBlockCollisionBoxes.add(box);
            }
        }

        //If we were placed down, and this is our first tick, check our collision boxes to make sure we are't in the ground.
        if (ticksExisted == 1 && placingPlayer != null && !world.isClient()) {
            //Get how far above the ground the vehicle needs to be, and move it to that position.
            //First boost Y based on collision boxes.
            double furthestDownPoint = 0;
            for (JSONCollisionGroup collisionGroup : definition.collisionGroups) {
                for (JSONCollisionBox collisionBox : collisionGroup.collisions) {
                    furthestDownPoint = Math.min(collisionBox.pos.y - collisionBox.height / 2F, furthestDownPoint);
                }
            }

            //Next, boost based on parts.
            for (APart part : allParts) {
                furthestDownPoint = Math.min(part.placementDefinition.pos.y - part.getHeight() / 2F, furthestDownPoint);
            }

            //Add on -0.1 blocks for the default collision clamping.
            //This prevents the clamping of the collision boxes from hitting the ground if they were clamped.
            furthestDownPoint -= 0.1;

            //Apply the boost, and check collisions.
            //If the core collisions are colliding, set the vehicle as dead and abort.
            //We need to update the boxes first, however, as they haven't been updated yet.
            motionApplied.set(0, -furthestDownPoint, 0);
            rotationApplied.angles.set(0, 0, 0);
            position.add(motionApplied);
            for (BoundingBox coreBox : allBlockCollisionBoxes) {
                coreBox.updateToEntity(this, null);
                if (coreBox.updateCollisions(world, new Point3D(0D, -furthestDownPoint, 0D), false)) {
                    //New vehicle shouldn't have been spawned.  Bail out.
                    if (placingPlayer != null && placingPlayer.isValid()) {
                        placingPlayer.sendPacket(new PacketPlayerChatMessage(placingPlayer, LanguageSystem.INTERACT_VEHICLE_NOSPACE));
                    }
                    //Return the original stack without overwriting whichever slot is currently selected.
                    if (placementStackToReturn != null && !placementStackToReturn.isEmpty()) {
                        if (placingPlayer != null && placingPlayer.isValid()) {
                            placingPlayer.getInventory().addStack(placementStackToReturn);
                        }
                        if (!placementStackToReturn.isEmpty()) {
                            world.spawnItemStack(placementStackToReturn, position, null);
                        }
                        placementStackToReturn = null;
                    }
                    remove();
                    world.endProfiling();
                    return;
                } else {
                    addToServerDeltas(null, null, 0);
                }
            }
            placementStackToReturn = null;
        }

        //Now do update calculations and logic.
        if (!ConfigSystem.settings.general.noclipVehicles.value || groundDeviceCollective.isReady()) {
            world.beginProfiling("GroundForces", true);
            getForcesAndMotions();
            world.beginProfiling("GroundOperations", false);
            if (towedByConnection == null || !towedByConnection.hitchConnection.mounted) {
                performGroundOperations();
            } else {
                skidSteerActive = false;
                slipping = false;
            }
            //Grapples go after our own forces, so their lines can override tyre grip and steering.
            world.beginProfiling("Grapples", false);
            updateGrapples();
            world.beginProfiling("TotalMovement", false);
            moveVehicle();
            if (!world.isClient()) {
                adjustControlSurfaces();
            }
            world.endProfiling();
        } else {
            skidSteerActive = false;
        }
        world.endProfiling();
    }

    @Override
    public void doPostUpdateLogic() {
        super.doPostUpdateLogic();

        //Keep entities supported even when only ground corrections or animations move the collision boxes.
        if (!allCollisionBoxes.isEmpty()) {
            world.beginProfiling("MoveAlongEntities", true);
            encompassingBox.heightRadius += 1.0;
            List<IWrapperEntity> nearbyEntities = world.getEntitiesWithin(encompassingBox);
            encompassingBox.heightRadius -= 1.0;
            for (IWrapperEntity entity : nearbyEntities) {
                //Only move Vanilla entities not riding things.  We don't want to move other things as we handle our inter-entity movement in each class.
                if (entity.getEntityRiding() == null && (!(entity instanceof IWrapperPlayer) || !((IWrapperPlayer) entity).isSpectator())) {
                    //Choose the highest support so stepping across boxes cannot snap us back to a lower one.
                    BoundingBox entityBounds = entity.getBounds();
                    entityBounds.heightRadius += 0.25;
                    BoundingBox supportingBox = null;
                    Point3D entityVelocity = entity.getVelocity();
                    for (BoundingBox box : allCollisionBoxes) {
                        if (box.collisionTypes.contains(CollisionType.ENTITY) && entityBounds.intersects(box)) {
                            //If the entity is within 0.5 units of the top of the box, we can move them.
                            //If not, they are just colliding and not on top of the entity and we should leave them be.
                            double entityBottomDelta = box.globalCenter.y + box.heightRadius - entity.getPosition().y;
                            if (entityBottomDelta >= -0.5 && entityBottomDelta <= 0.5) {
                                //Only move the entity if it's going slow or in the delta.  Don't move if it's going fast as they might have jumped.
                                double entityTopDelta = entity.getPosition().y + (entityBounds.heightRadius - 0.25) * 2 - (box.globalCenter.y - box.heightRadius);
                                //An upward-moving entity near the underside must not be lifted onto the box.
                                if (entityVelocity.y <= 0 || (entityVelocity.y < entityBottomDelta && entityBottomDelta <= entityTopDelta)) {
                                    if (supportingBox == null || box.globalCenter.y + box.heightRadius > supportingBox.globalCenter.y + supportingBox.heightRadius) {
                                        supportingBox = box;
                                    }
                                }
                            }
                        }
                    }
                    if (supportingBox != null) {
                        //Get how much the entity moved the collision box the entity collided with so we know how much to move the entity.
                        //This lets entities "move along" with entities when touching a collision box.
                        Point3D entityPositionVector = entity.getPosition().copy().subtract(position);
                        Point3D startingAngles = entityPositionVector.copy().getAngles(true);
                        Point3D entityPositionDelta = entityPositionVector.copy();
                        entityPositionDelta.rotate(orientation).reOrigin(prevOrientation);
                        Point3D entityAngleDelta = entityPositionDelta.copy().getAngles(true).subtract(startingAngles);

                        entityPositionDelta.add(position).subtract(prevPosition);
                        entityPositionDelta.subtract(entityPositionVector).add(entity.getPosition());
                        //The box is already at its new height, so do not add vertical vehicle motion again.
                        entityPositionDelta.y = supportingBox.globalCenter.y + supportingBox.heightRadius;
                        //Keep downward motion so vanilla detects floor contact and preserves its grounded camera state.
                        entity.setPosition(entityPositionDelta, true);
                        entity.setYaw(entity.getYaw() + entityAngleDelta.y);
                        entity.setBodyYaw(entity.getBodyYaw() + entityAngleDelta.y);
                    }

                    //Use the actual bounds after carrying, so a floor contact does not skip adjacent walls or ceilings.
                    entityBounds = entity.getBounds();
                    boolean movingUp = entity.getVelocity().y > 0;
                    for (BoundingBox box : allCollisionBoxes) {
                        if (box.collisionTypes.contains(CollisionType.ENTITY) && entityBounds.intersects(box)) {
                            Point3D entityPosition = entity.getPosition();
                            double topDepth = box.globalCenter.y + box.heightRadius - entityPosition.y;
                            double bottomDepth = entityPosition.y + entityBounds.heightRadius * 2 - (box.globalCenter.y - box.heightRadius);
                            //Upward underside contacts also apply to short poses within the top support band.
                            if (topDepth > 0.5 || movingUp) {
                                double correctedX = entityPosition.x < box.globalCenter.x ? box.globalCenter.x - box.widthRadius - entityBounds.widthRadius : box.globalCenter.x + box.widthRadius + entityBounds.widthRadius;
                                double correctedZ = entityPosition.z < box.globalCenter.z ? box.globalCenter.z - box.depthRadius - entityBounds.depthRadius : box.globalCenter.z + box.depthRadius + entityBounds.depthRadius;
                                double depthX = Math.abs(correctedX - entityPosition.x);
                                double depthZ = Math.abs(correctedZ - entityPosition.z);
                                double horizontalDepth = Math.min(depthX, depthZ);
                                //Recover underside contacts only during upward travel, preserving horizontal motion.
                                if (movingUp && bottomDepth > 0 && bottomDepth <= 0.5 && bottomDepth < topDepth && bottomDepth <= horizontalDepth) {
                                    entity.correctCeilingPosition(Math.nextDown(box.globalCenter.y - box.heightRadius - entityBounds.heightRadius * 2));
                                    entityBounds = entity.getBounds();
                                } else if (topDepth > 0.5 && horizontalDepth <= 0.5 && horizontalDepth < bottomDepth) {
                                    //Recover small side overlaps before vanilla collision checks treat us as inside the box.
                                    if (depthX <= depthZ) {
                                        entityPosition.x = correctedX < entityPosition.x ? Math.nextDown(correctedX) : Math.nextUp(correctedX);
                                    } else {
                                        entityPosition.z = correctedZ < entityPosition.z ? Math.nextDown(correctedZ) : Math.nextUp(correctedZ);
                                    }
                                    entity.correctHorizontalPosition(entityPosition);
                                    entityBounds = entity.getBounds();
                                }
                            }
                        }
                    }
                }
            }
            world.endProfiling();
        }
    }

    @Override
    public void setVariableDefaults() {
        super.setVariableDefaults();
        steeringForceIgnoresSpeedVar.setTo(definition.motorized.steeringForceIgnoresSpeed ? 1 : 0, false);
        steeringForceFactorVar.setTo(definition.motorized.steeringForceFactor, false);
        brakingFactorVar.setTo(definition.motorized.brakingFactor, false);
        if (definition.motorized.climbSpeed != 0) {
            climbSpeedVar.setTo(definition.motorized.climbSpeed, false);
        } else {
            climbSpeedVar.setTo(ConfigSystem.settings.general.climbSpeed.value, false);
        }
        overSteerVar.setTo(definition.motorized.overSteer, false);
        underSteerVar.setTo(definition.motorized.underSteer, false);
        maxTiltAngleVar.setTo(definition.motorized.maxTiltAngle, false);
        hasSkidSteerVar.setTo(definition.motorized.hasSkidSteer ? 1 : 0, false);
    }

    @Override
    public void updatePartList() {
        super.updatePartList();
        if (ticksExisted > 1) {
            updateGroundDevicesRequest = true;
        }
        grapples.clear();
        for (APart part : allParts) {
            if (part instanceof PartGrapple) {
                grapples.add((PartGrapple) part);
            }
        }
    }

    /**
     * Returns true if a grapple on us is winching its line in.
     */
    public boolean isReelingGrapple() {
        for (PartGrapple grapple : grapples) {
            if (grapple.isReeling()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Updates all grapple lines on this vehicle, applying their forces to our motion.
     * If a line has dragged us into a wall, this also works out how to step us back out.
     */
    private void updateGrapples() {
        pitchHeldByGrapple = false;
        rollHeldByGrapple = false;
        climbingWithGrapple = false;
        grapplePushOut = null;
        //Left in our motion, last tick's turn shift would carry on as speed, and in the air nothing slows it.
        //Each turn would then fling us further, so a vehicle hanging off a short line swung itself over the hook.
        //Collisions and drag may have taken some of it off already, so don't take off more than is left.
        if (!grappleTurnMotion.isZero()) {
            motion.x -= getRemaining(motion.x, grappleTurnMotion.x);
            motion.y -= getRemaining(motion.y, grappleTurnMotion.y);
            motion.z -= getRemaining(motion.z, grappleTurnMotion.z);
            grappleTurnMotion.set(0, 0, 0);
        }
        if (!grapples.isEmpty()) {
            boolean attached = false;
            for (PartGrapple grapple : grapples) {
                if (grapple.isValid) {
                    grapple.updateLine();
                    attached |= grapple.isAttached();
                }
            }
            //Only while attached, so we don't change how collisions are handled the rest of the time.
            //Not while a grapple holds our pose, as that's already clear of the wall.
            if (attached && towedByConnection == null && !climbingWithGrapple) {
                grapplePushOut = findWallPushOut();
            }
        }
        if (!grapplePulls.isEmpty()) {
            for (PartGrapple.LinePull pull : grapplePulls) {
                PartGrapple.applyPull((EntityVehicleF_Physics) this, pull);
            }
            grapplePulls.clear();
        }
    }

    /**
     * Returns how much of a past addition to one axis of our motion is still in it, without going past stopping.
     */
    private static double getRemaining(double motion, double added) {
        return motion * added > 0 ? Math.signum(added) * Math.min(Math.abs(motion), Math.abs(added)) : 0;
    }

    @Override
    protected void updateEncompassingBox() {
        super.updateEncompassingBox();
        if (ticksExisted == 1 || updateGroundDevicesRequest || lastBlockCollisionBoxesCount != allBlockCollisionBoxes.size()) {
            groundDeviceCollective.updateMembers();
            groundDeviceCollective.updateBounds();
            groundDeviceCollective.updateCollisions(true);
            updateGroundDevicesRequest = false;
            //Bit of a hack here to know if someone disables a block collision box, which might be a water box.
            //Really, we should just do a state-change check since we could enable/disable these at the same time
            //which would still skip this check.
            lastBlockCollisionBoxesCount = allBlockCollisionBoxes.size();
        }
    }

    @Override
    public void removePart(APart part, boolean doFinalTick, boolean notifyClients) {
        super.removePart(part, doFinalTick, notifyClients);
        boolean foundGroundDevice = false;
        for (APart testPart : allParts) {
            if (testPart instanceof PartGroundDevice) {
                foundGroundDevice = true;
                break;
            }
        }
        if (!foundGroundDevice) {
            blockBreakDelay = 500;
        }
    }

    @Override
    public void connectTrailer(TowingConnection connection, boolean notifyClient) {
        super.connectTrailer(connection, notifyClient);
        AEntityVehicleD_Moving towedVehicle = connection.towedVehicle;
        if (towedVehicle.parkingBrakeVar.isActive) {
            towedVehicle.parkingBrakeVar.toggle(false);
        }
        towedVehicle.brakeVar.setTo(0, false);
        towedVehicle.frontFollower = null;
        towedVehicle.rearFollower = null;

        //Stop all ground devices from turning on a mounted connection.
        towedVehicle.groundDeviceCollective.groundedGroundDevices.clear();
        if (connection.hitchConnection.mounted) {
            towedVehicle.lastCollidedEntity = null;
            for (APart part : towedVehicle.allParts) {
                if (part instanceof PartGroundDevice) {
                    PartGroundDevice ground = (PartGroundDevice) part;
                    ground.angularVelocity = 0;
                    ground.skipAngularCalcs = false;
                    ground.animateAsOnGround = false;
                }
            }
        }
    }

    @Override
    public void disconnectTrailer(int connectionIndex) {
        TowingConnection connection = towingConnections.get(connectionIndex);
        AEntityVehicleD_Moving towedVehicle = connection.towedVehicle;
        if (connection.hitchConnection.mounted) {
            towedVehicle.resetMovementDeltas();
        }
        if (towedVehicle.definition.motorized.isTrailer) {
            towedVehicle.parkingBrakeVar.setTo(1, false);
        }
        super.disconnectTrailer(connectionIndex);
    }

    private void resetMovementDeltas() {
        //Start independent movement from the pose at which the mounted vehicle was released.
        serverDeltaM.set(0, 0, 0);
        serverDeltaR.set(0, 0, 0);
        serverDeltaP = 0;
        clientDeltaM.set(0, 0, 0);
        clientDeltaR.set(0, 0, 0);
        clientDeltaP = 0;
        prevTotalPathDelta = totalPathDelta;
    }

    /**
     * Applies the server's pose and motion before the client removes the mounted connection.
     */
    public void applyMountedDisconnectState(Point3D position, Point3D angles, Point3D motion) {
        this.position.set(position);
        prevPosition.set(position);
        orientation.setToAngles(angles);
        prevOrientation.set(orientation);
        this.motion.set(motion);
        prevMotion.set(motion);
    }

    /**
     * Returns the follower for the rear of the vehicle.  Front follower should
     * be obtained by getting the point from this follower the distance away from the
     * front and the rear position.  This may be the same curve, this may not.
     */
    private RoadFollowingState getFollower() {
        Point3D contactPoint = groundDeviceCollective.getContactPoint(false);
        if (contactPoint != null) {
            contactPoint.rotate(orientation).add(position);
            ABlockBase block = world.getBlock(contactPoint);
            if (block instanceof BlockCollision) {
                TileEntityRoad road = ((BlockCollision) block).getMasterRoad(world, contactPoint);
                if (road != null) {
                    //Check to see which lane we are on, if any.
                    Point3D testPoint = new Point3D();
                    Point3D testRotation;
                    for (RoadLane lane : road.lanes) {
                        //Check path-points on the curve.  If our angles and position are close, set this as the curve.
                        for (BezierCurve curve : lane.curves) {
                            for (float f = 0; f < curve.pathLength; ++f) {
                                curve.setPointToPositionAt(testPoint, f);
                                if (testPoint.isDistanceToCloserThan(contactPoint, 1)) {
                                    testRotation = curve.getRotationAt(f).angles;
                                    boolean sameDirection = Math.abs(testRotation.getClampedYDelta(orientation.angles.y)) < 10;
                                    boolean oppositeDirection = Math.abs(testRotation.getClampedYDelta(orientation.angles.y)) > 170;
                                    if (sameDirection || oppositeDirection) {
                                        return new RoadFollowingState(lane, curve, sameDirection, f);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return null;
    }

    /**
     * Method block for ground operations.  This does braking force
     * and turning for applications independent of vehicle-specific
     * movement.  Must come AFTER force calculations as it depends on motions.
     */
    private void performGroundOperations() {
        //Get braking force and apply it to the motions.
        double brakingFactor = towedByConnection == null ? getBrakingForce() * brakingFactorVar.currentValue : 0;
        if (brakingFactor > 0) {
            double brakingForce = 20F * brakingFactor / currentMass;
            double horizontalSpeed = Math.hypot(motion.x, motion.z);
            if (brakingForce >= horizontalSpeed) {
                motion.x = 0;
                motion.z = 0;
                rotation.angles.y = 0;
            } else {
                double brakingScale = 1D - brakingForce / horizontalSpeed;
                motion.x *= brakingScale;
                motion.z *= brakingScale;
            }
        }

        normalizedGroundHeadingVector.set(headingVector.x, 0D, headingVector.z).normalize();
        normalizedGroundVelocityVector.set(motion.x, 0D, motion.z);
        groundVelocity = normalizedGroundVelocityVector.length();
        float skiddingFactor = getSkiddingForce();
        //At a crawl, keep only the rolling motion so residual sideways speed cannot persist.
        if (groundVelocity > 0 && groundVelocity <= LOW_SPEED_GRIP_THRESHOLD && skiddingFactor > 0
                && towedByConnection == null && groundDeviceCollective.hasGroundedWheelsOrTreads()) {
            double rollingSpeed = motion.dotProduct(normalizedGroundHeadingVector, false);
            if (Math.abs(rollingSpeed) < 1.0E-8D) {
                rollingSpeed = 0;
            }
            motion.x = rollingSpeed * normalizedGroundHeadingVector.x;
            motion.z = rollingSpeed * normalizedGroundHeadingVector.z;
            normalizedGroundVelocityVector.set(motion.x, 0D, motion.z);
            groundVelocity = normalizedGroundVelocityVector.length();
        }

        //Add rotation based on our turning factor, and then re-set ground states.
        //For turning, we keep turning momentum if the wheels are turned.
        normalizedGroundVelocityVector.normalize();
        double turningForce = getTurningForce();
        double dotProduct = normalizedGroundVelocityVector.dotProduct(normalizedGroundHeadingVector, true);
        //TODO having velocity in the formula here has the potential to lead to hang-ups. Use packets perhaps?
        if (skidSteerActive) {
            goingInReverse = false;
        } else {
            if (!goingInReverse && dotProduct < -0.75 && (turningForce == 0 || velocity < 0.1)) {
                goingInReverse = true;
            } else if (goingInReverse && dotProduct > 0.75 && (turningForce == 0 || velocity < 0.1)) {
                goingInReverse = false;
            }
        }
        if (turningForce != 0) {
            rotation.angles.y += goingInReverse ? -turningForce : turningForce;
        }
        if (skiddingFactor > 0 && groundVelocity > LOW_SPEED_GRIP_THRESHOLD) {
            //Have enough grip, get angle delta between heading and motion.
            Point3D crossProduct = normalizedGroundVelocityVector.crossProduct(normalizedGroundHeadingVector);
            double vectorDelta = Math.toDegrees(Math.atan2(crossProduct.y, dotProduct));
            //Check if we are backwards and adjust our delta angle if so.
            if (goingInReverse && dotProduct < 0) {
                if (vectorDelta >= 90) {
                    vectorDelta = -(180 - vectorDelta);
                } else if (vectorDelta <= -90) {
                    vectorDelta = 180 + vectorDelta;
                }
            }
            if (this.towedByConnection == null) {
                double overSteerForce = Math.max(velocity / 4, 1);
                if (definition.motorized.overSteerAccel != 0) {
                    weightTransfer += ((motion.dotProduct(motion, false) - prevMotion.dotProduct(prevMotion, false)) * weightTransfer) * overSteerVar.currentValue;
                    if (Math.abs(weightTransfer) > Math.abs(definition.motorized.overSteerAccel) && Math.abs(weightTransfer) > Math.abs(definition.motorized.overSteerDecel)) {
                        weightTransfer = definition.motorized.overSteerAccel;
                    } else if (Math.abs(weightTransfer) < Math.abs(definition.motorized.overSteerDecel) && weightTransfer < Math.abs(definition.motorized.overSteerAccel)) {
                        weightTransfer = definition.motorized.overSteerDecel;
                    }
                } else {
                    weightTransfer = overSteerVar.currentValue;
                }
                rotation.angles.y += crossProduct.y * weightTransfer + (Math.abs(crossProduct.y) * -underSteerVar.currentValue * turningForce) * overSteerForce;
            }

            //If we are offset, adjust our angle.
            if (Math.abs(vectorDelta) > 0.001) {
                //Get factor of how much we can correct our turning.
                double motionFactor;
                if (vectorDelta > skiddingFactor) {
                    motionFactor = skiddingFactor / vectorDelta;
                } else if (vectorDelta < -skiddingFactor) {
                    motionFactor = -skiddingFactor / vectorDelta;
                } else {
                    motionFactor = 1;
                }

                //Apply motive changes to the vehicle based on how much we can turn it.
                //We basically take the two components of the motion, and apply one or the other depending on
                //how much delta the vector says we can change.
                Point3D idealMotion = goingInReverse ? normalizedGroundHeadingVector.copy().scale(-groundVelocity) : normalizedGroundHeadingVector.copy().scale(groundVelocity);
                idealMotion.scale(motionFactor).add(motion.x * (1 - motionFactor), 0D, motion.z * (1 - motionFactor));
                motion.x = idealMotion.x;
                motion.z = idealMotion.z;

                //If we are slipping while turning, set the slipping variable to let other systems know.
                //Only do this as a main vehicle.  If we are a trailer, we don't do this unless the vehicle towing us is slipping.
                slipping = towedByConnection == null ? (world.isClient() && motionFactor != 1 && velocity > 0.75) : towedByConnection.towingVehicle.slipping;
            }
        }
    }

    /**
     * Returns force for braking.
     * Depends on number of grounded core collision sections and braking ground devices.
     */
    private float getBrakingForce() {
        double brakingPower = parkingBrakeVar.isActive ? MAX_BRAKE : brakeVar.currentValue;
        float brakingFactor = 0;
        //First get the ground device braking contributions.
        //This is both grounded ground devices, and liquid collision boxes that are set as such.
        if (brakingPower > 0) {
            for (PartGroundDevice groundDevice : groundDeviceCollective.groundedGroundDevices) {
                brakingFactor += groundDevice.motiveFrictionVar.currentValue;
            }
            if (brakingPower > 0) {
                brakingFactor += 0.15D * brakingPower * groundDeviceCollective.getNumberBoxesInLiquid();
            }
        }
        return brakingFactor;
    }

    /**
     * Returns how hard our brakes hold the passed-in grounded wheel against rolling, in kg*m/ticks^2, or 0 if
     * the brakes are off.  This is that wheel's share of the braking in {@link #performGroundOperations()}.
     * Trailers don't brake.
     */
    public double getWheelBrakingForce(PartGroundDevice groundDevice) {
        if (towedByConnection != null || (!parkingBrakeVar.isActive && brakeVar.currentValue <= 0)) {
            return 0;
        }
        return 20D * groundDevice.motiveFrictionVar.currentValue * brakingFactorVar.currentValue;
    }

    /**
     * Returns force for skidding based on lateral friction and velocity.
     * If the value is non-zero, it indicates that yaw changes from ground
     * device calculations should be applied due to said devices being in
     * contact with the ground.
     */
    private float getSkiddingForce() {
        float skiddingFactor = 0;
        //First check grounded ground devices.
        for (PartGroundDevice groundDevice : groundDeviceCollective.groundedGroundDevices) {
            skiddingFactor += groundDevice.lateralFrictionVar.currentValue;
        }

        //Now check if any collision boxes are in liquid.  Needed for maritime vehicles.
        skiddingFactor += 0.5D * groundDeviceCollective.getNumberBoxesInLiquid();
        return skiddingFactor > 0 ? skiddingFactor : 0;
    }

    /**
     * Returns force for turning based on lateral friction, velocity, and wheel distance.
     * Sign of returned value indicates which direction entity should yaw.
     * A 0 value indicates no yaw change.
     */
    private double getTurningForce() {
        skidSteerActive = false;
        double steeringAngle = getSteeringAngle() * 45;
        if (steeringAngle != 0) {
            boolean permanentSkidSteer = definition.motorized.hasPermanentSkidSteer;
            double turningDistance = permanentSkidSteer ? 1 : groundDeviceCollective.getTurningWheelbase();
            if (turningDistance > 0) {
                //If we are vehicle that can do skid-steer, and that's active, do so now.
                if (!parkingBrakeVar.isActive && (permanentSkidSteer || (hasSkidSteerVar.isActive && groundDeviceCollective.isReady() && groundVelocity < 0.05))) {
                    boolean foundSkidSteerEngine = false;
                    boolean leftWheelGrounded = permanentSkidSteer;
                    boolean rightWheelGrounded = permanentSkidSteer;
                    for (APart part : parts) {
                        if (part instanceof PartGroundDevice) {
                            if (groundDeviceCollective.groundedGroundDevices.contains(part)) {
                                if (part.placementDefinition.pos.x > 0) {
                                    leftWheelGrounded = true;
                                } else {
                                    rightWheelGrounded = true;
                                }
                            }
                        } else if (part instanceof PartEngine) {
                            PartEngine engine = (PartEngine) part;
                            double currentGear = engine.currentGearVar.currentValue;
                            if (engine.running && (permanentSkidSteer ? currentGear == 0 : currentGear != 0)) {
                                foundSkidSteerEngine = true;
                            }
                        }
                    }
                    skidSteerActive = foundSkidSteerEngine && leftWheelGrounded && rightWheelGrounded;

                    //If skidSteer is active, do it now.
                    if (skidSteerActive) {
                        return steeringAngle / 20D;
                    }
                }

                //Steering force is initially is the value of the angle, divided by the distance to the wheels.
                //This means tighter turning for shorter-wheelbase vehicles and more input.
                //This is opposite of the torque-based forces for control surfaces.
                turningForce = steeringAngle / turningDistance;
                //Decrease force by the speed of the vehicle.  If we are going fast, we can't turn as quickly.
                if (groundVelocity > 0.35D && !steeringForceIgnoresSpeedVar.isActive) {
                    turningForce *= Math.pow(0.3F, (groundVelocity * (1 - steeringForceFactorVar.currentValue) - 0.35D));
                } else if (steeringForceIgnoresSpeedVar.isActive) {
                    turningForce *= steeringForceFactorVar.currentValue;
                }
                //Calculate the force the steering produces.  Start with adjusting the steering factor by the ground velocity.
                //This is because the faster we go the quicker we need to turn to keep pace with the vehicle's movement.
                //We need to take speed-factor into account here, as that will make us move different lengths per tick.
                //Finally, we need to reduce this by a constant to get "proper" force..
                return turningForce * groundVelocity * (speedFactor / 0.35D) / 2D;
            }
        }
        return 0;
    }

    /**
     * Call this when moving vehicle to ensure they move correctly.
     * Failure to do this will result in things going badly!
     */
    private void moveVehicle() {
        if (towedByConnection == null || !towedByConnection.hitchConnection.mounted) {
            boolean canClimbStep = towedByConnection == null && motion.y <= 0 && groundDeviceCollective.hasGroundedWheelsOrTreads();
            //First, update the vehicle ground device boxes.
            world.beginProfiling("GDBInit", true);
            collidedEntities.clear();
            groundDeviceCollective.updateCollisions(true);

            if (!definition.motorized.isAircraft) {
                //If we aren't on a road, try to find one.
                //Don't check for aircraft though.
                world.beginProfiling("RoadChecks", false);
                if ((frontFollower == null || rearFollower == null) && ticksExisted % 20 == 0) {
                    Point3D frontContact = groundDeviceCollective.getContactPoint(true);
                    Point3D rearContact = groundDeviceCollective.getContactPoint(false);
                    if (frontContact != null && rearContact != null) {
                        rearFollower = getFollower();
                        //If we are being towed, and we got followers, adjust them to our actual position.
                        //This is because we might have connected to the vehicle this tick, but won't be aligned
                        //to our towed position as connections are exact.
                        if (rearFollower != null) {
                            float pointDelta = (float) rearContact.distanceTo(frontContact);
                            if (towedByConnection == null) {
                                frontFollower = new RoadFollowingState(rearFollower, false).updateCurvePoints(pointDelta, LaneSelectionRequest.NONE);
                            } else if (towedByConnection.towingVehicle.lockedOnRoad) {
                                //Get delta between vehicle center and hitch, and vehicle center and hookup.  This gets total distance between vehicle centers.
                                //We need to use the GDB position for the towed, to the hitch, and same for ourselves.  Otherwise the value will be wrong.

                                //Get length between contact and hitch, in XZ plane.
                                //This has to be done in local coords to remove the Y-component.
                                //If the hitch is on the front, the towing vehicle is pushing us so we need to use front offsets.
                                boolean frontHitch = towedByConnection.towingEntity instanceof APart ? ((APart) towedByConnection.towingEntity).localOffset.z > 0 : towedByConnection.hitchConnection.pos.z > 0;
                                Point3D towingContact = towedByConnection.towingVehicle.groundDeviceCollective.getContactPoint(frontHitch);
                                Point3D towingHitchDelta = towedByConnection.hitchConnection.pos.copy().multiply(towedByConnection.towingEntity.scale);
                                if (towedByConnection.towingEntity instanceof APart) {
                                    APart part = (APart) towedByConnection.towingEntity;
                                    towingHitchDelta.rotate(part.localOrientation);
                                    towingHitchDelta.add(part.localOffset);
                                }
                                towingHitchDelta.subtract(towingContact);
                                towingHitchDelta.y = 0;

                                //Now get delta for ourselves, so we know how far to offset from this point.
                                //The same logic applies to us.
                                boolean frontHookup = towedByConnection.towedEntity instanceof APart ? ((APart) towedByConnection.towedEntity).localOffset.z > 0 : towedByConnection.hookupConnection.pos.z > 0;
                                Point3D towedContact = towedByConnection.towedVehicle.groundDeviceCollective.getContactPoint(frontHookup);
                                Point3D towedHitchDelta = towedByConnection.hookupConnection.pos.copy().multiply(towedByConnection.towedEntity.scale);
                                if (towedByConnection.towedEntity instanceof APart) {
                                    APart part = (APart) towedByConnection.towedEntity;
                                    towedHitchDelta.rotate(part.localOrientation);
                                    towedHitchDelta.add(part.localOffset);
                                }
                                towedHitchDelta.subtract(towedContact);
                                towedHitchDelta.y = 0;

                                //Now that we have both points, get the delta between them and set followers.
                                float segmentDelta = (float) (towingHitchDelta.length() + towedHitchDelta.length());
                                selectedSegment = ((AEntityVehicleD_Moving) towedByConnection.towingVehicle).selectedSegment;
                                if (frontHitch) {
                                    if (frontHookup) {
                                        invertedRoadOrientation = true;
                                        frontFollower = new RoadFollowingState(((AEntityVehicleD_Moving) towedByConnection.towingVehicle).frontFollower, invertedRoadOrientation);
                                        frontFollower.updateCurvePoints(-segmentDelta, selectedSegment);
                                        rearFollower = new RoadFollowingState(frontFollower, false);
                                        rearFollower.updateCurvePoints(-pointDelta, selectedSegment);
                                    } else {
                                        invertedRoadOrientation = false;
                                        rearFollower = new RoadFollowingState(((AEntityVehicleD_Moving) towedByConnection.towingVehicle).frontFollower, invertedRoadOrientation);
                                        rearFollower.updateCurvePoints(segmentDelta, selectedSegment);
                                        frontFollower = new RoadFollowingState(rearFollower, false);
                                        frontFollower.updateCurvePoints(pointDelta, selectedSegment);
                                    }
                                } else {
                                    if (frontHookup) {
                                        invertedRoadOrientation = false;
                                        frontFollower = new RoadFollowingState(((AEntityVehicleD_Moving) towedByConnection.towingVehicle).rearFollower, invertedRoadOrientation);
                                        frontFollower.updateCurvePoints(-segmentDelta, selectedSegment);
                                        rearFollower = new RoadFollowingState(frontFollower, false);
                                        rearFollower.updateCurvePoints(-pointDelta, selectedSegment);
                                    } else {
                                        invertedRoadOrientation = true;
                                        rearFollower = new RoadFollowingState(((AEntityVehicleD_Moving) towedByConnection.towingVehicle).rearFollower, invertedRoadOrientation);
                                        rearFollower.updateCurvePoints(segmentDelta, selectedSegment);
                                        frontFollower = new RoadFollowingState(rearFollower, false);
                                        frontFollower.updateCurvePoints(pointDelta, selectedSegment);
                                    }
                                }
                            }
                        }
                    }
                }
            }

            //If we are on a road, we need to bypass the logic for pitch/yaw/roll checks, and GDB checks.
            //This is because if we are on a road we need to follow the road's curve.
            //If we have both followers, do road-following logic.
            //If we don't, or we're turning off the road, do normal vehicle logic.
            if (frontFollower != null && rearFollower != null) {
                world.beginProfiling("RoadOperations", false);

                //Check for the potential to change the requested segment.
                //We can only do this if both our followers are on the same segment.
                LaneSelectionRequest requestedSegment;
                if (leftTurnLightVar.isActive == rightTurnLightVar.isActive) {
                    requestedSegment = LaneSelectionRequest.NONE;
                } else if (leftTurnLightVar.isActive) {
                    requestedSegment = goingInReverse ? LaneSelectionRequest.RIGHT : LaneSelectionRequest.LEFT;
                } else {
                    requestedSegment = goingInReverse ? LaneSelectionRequest.LEFT : LaneSelectionRequest.RIGHT;
                }
                if (frontFollower.equals(rearFollower)) {
                    selectedSegment = requestedSegment;
                }

                float segmentDelta = (float) (totalPathDelta - prevTotalPathDelta);
                prevTotalPathDelta = totalPathDelta;
                frontFollower = frontFollower.updateCurvePoints(segmentDelta, selectedSegment);
                rearFollower = rearFollower.updateCurvePoints(segmentDelta, selectedSegment);
                Point3D rearPoint = groundDeviceCollective.getContactPoint(false);

                //Check to make sure followers are still valid, and do logic.
                if (frontFollower != null && rearFollower != null && rearPoint != null) {
                    //Set our position so we're aligned with the road.
                    //To do this, we get the distance between our contact points for front and rear, and then interpolate between them.
                    //First get the rear point.  This defines the delta for the movement of the vehicle.
                    rearPoint.rotate(orientation).add(position);
                    Point3D rearDesiredPoint = rearFollower.getCurrentPoint();

                    //Apply the motion based on the delta between the actual and desired.
                    //Also set motion Y to 0 in case we were doing ground device things.
                    roadMotion.set(rearDesiredPoint);
                    roadMotion.subtract(rearPoint);
                    if (roadMotion.length() > 1) {
                        roadMotion.set(0, 0, 0);
                        frontFollower = null;
                        rearFollower = null;
                    } else {
                        motion.y = 0;

                        //Now get the front desired point.  We don't care about actual point here, as we set angle based on the point delta.
                        //Desired angle is the one that gives us the vector between the front and rear points.
                        Point3D desiredVector = frontFollower.getCurrentPoint().subtract(rearDesiredPoint);
                        double yawDelta = Math.toDegrees(Math.atan2(desiredVector.x, desiredVector.z));
                        double pitchDelta = -Math.toDegrees(Math.atan2(desiredVector.y, Math.hypot(desiredVector.x, desiredVector.z)));
                        double rollDelta = rearFollower.getCurrentRoll();
                        if (maxTiltAngleVar.currentValue != 0) {
                            rollDelta -= maxTiltAngleVar.currentValue * 2.0 * Math.min(0.5, velocity / 2D) * getSteeringAngle();
                        }
                        roadRotation.set(pitchDelta - orientation.angles.x, yawDelta, rollDelta - orientation.angles.z);
                        roadRotation.y = roadRotation.getClampedYDelta(orientation.angles.y);
                        if (!world.isClient()) {
                            if (towedByConnection != null) {
                                addToSteeringAngle(towedByConnection.towingVehicle.getSteeringAngle() - getSteeringAngle());
                            } else {
                                addToSteeringAngle((goingInReverse ? -roadRotation.y : roadRotation.y) * 1.5D);
                            }
                        }
                    }
                } else {
                    //Set followers to null, as something is invalid.
                    frontFollower = null;
                    rearFollower = null;
                }
            }

            groundMotion.set(0, 0, 0);
            boolean fallingDown = motion.y < 0;
            lockedOnRoad = frontFollower != null && rearFollower != null;
            //If followers aren't valid, do normal logic.
            //A grapple carrying us up a wall has already put our wheels on it, so skip this then too.
            //Otherwise the ground boost lifts wheels that sit on the wall, and the grapple pulls them back each tick.
            if (!lockedOnRoad && !climbingWithGrapple) {
                //If any ground devices are collided after our movement, apply corrections to prevent this.
                //The first correction we apply is +y motion.  This counteracts gravity, and any GDBs that may
                //have been moved into the ground by the application of our motion and rotation.  We do this before collision
                //boxes, as we don't want gravity to cause us to move into something when we really shouldn't move down because
                //all the GDBs prevent this.  In either case, apply +y motion to get all the GDBs out of the ground.
                //Limit ordinary ground alignment to the configured climb speed.  At higher speeds, test for a clear
                //step before resolving the block collision.  Update the contacts whenever we apply a boost.
                world.beginProfiling("GroundBoostCheck", false);
                double groundCollisionDepth = groundDeviceCollective.getMaxCollisionDepth();
                groundMotion.y = groundCollisionDepth / speedFactor;
                if (groundMotion.y > 0) {
                    world.beginProfiling("GroundBoostApply", false);
                    //Make sure boost doesn't exceed the config value.
                    groundMotion.y = Math.min(groundMotion.y, climbSpeedVar.currentValue / speedFactor);

                    //If adding our boost would make motion.y positive, set motion.y to zero and apply the remaining boost.
                    //This is done as it's clear motion.y is just moving the vehicle into the ground.
                    //Having negative motion.y is okay if we don't boost above, as this just means we are falling to the ground via gravity.
                    //In this case, we use our boost, but set it to 0 as we want to just attenuate the negative motion, not remove it.
                    if (motion.y <= 0 && motion.y + groundMotion.y > 0) {
                        groundMotion.y = (groundMotion.y + motion.y) * speedFactor;
                        motion.y = 0;
                    } else {
                        motion.y += groundMotion.y;
                        groundMotion.y = 0;
                    }
                    groundDeviceCollective.updateCollisions(false, groundMotion.y);
                }

                //After checking the ground devices to ensure we aren't shoving ourselves into the ground, we try to move the vehicle.
                //If the vehicle can move without a collision box colliding with something, then we can move to the re-positioning of the vehicle.
                //If we hit something, however, we need to inhibit the movement so we don't do that.
                //This prevents vehicles from phasing through walls even though they are driving on the ground.
                //If we are being towed, apply this movement to the towing vehicle, not ourselves, as this can lead to the vehicle getting stuck.
                world.beginProfiling("CollisionCheck_" + lastBlockCollisionBoxesCount, false);
                if (crashDebounce > 0) {
                    --crashDebounce;
                }
                boolean bodyCollision = isCollisionBoxCollided();
                boolean climbedStep = canClimbStep && (bodyCollision || groundCollisionDepth > climbSpeedVar.currentValue)
                        && tryClimbStep(bodyCollision);
                if (bodyCollision && !climbedStep) {
                    world.beginProfiling("CollisionHandling", false);
                    if (towedByConnection != null) {
                        Point3D initalMotion = motion.copy();
                        if (correctCollidingMovement()) {
                            world.endProfiling();
                            return;
                        }
                        towedByConnection.towingVehicle.motion.add(motion).subtract(initalMotion);
                    } else if (correctCollidingMovement()) {
                        world.endProfiling();
                        return;
                    }
                    groundDeviceCollective.updateCollisions(false, groundMotion.y);
                }
                //Keep the collision-checked pose for this tick when we took a step up.
                if (!climbedStep && !groundDeviceCollective.isBlockedVertically() && (fallingDown || towedByConnection != null)) {
                    world.beginProfiling("GroundHandlingPitch", false);
                    //Don't level us if a grapple line is holding one end up, or the lifted end drops straight back down.
                    if (!pitchHeldByGrapple) {
                        groundDeviceCollective.performPitchCorrection(groundMotion);
                    }
                    //Don't do roll correction if we don't have roll, or a grapple line is holding it.
                    if (!rollHeldByGrapple && groundDeviceCollective.canDoRollChecks()) {
                        world.beginProfiling("GroundHandlingRoll", false);
                        groundDeviceCollective.performRollCorrection(groundMotion);
                    }

                    //If we are flagged as a tilting vehicle try to keep us upright, unless we are turning, in which case turn into the turn.
                    if (maxTiltAngleVar.currentValue != 0) {
                        rotation.angles.z = -orientation.angles.z - maxTiltAngleVar.currentValue * 2.0 * Math.min(0.5, velocity / 2D) * getSteeringAngle();
                    }
                }
            }

            //If we collided with any entities, move us with them.
            //This allows for transports without mounting.
            if (!collidedEntities.isEmpty()) {
                world.beginProfiling("EntityMoveAlong", false);
                for (AEntityE_Interactable<?> interactable : collidedEntities) {
                    //Set angluar movement delta.
                    if (interactable instanceof AEntityVehicleD_Moving) {
                        vehicleCollisionRotation.set(interactable.orientation).multiplyTranspose(interactable.prevOrientation);
                        vehicleCollisionRotation.convertToAngles();
                    }

                    //Get vector from collided box to this entity.
                    Point3D centerOffset = position.copy().subtract(interactable.prevPosition);

                    //Add rotation contribution to offset.
                    vehicleCollisionMotion.set(centerOffset);
                    vehicleCollisionMotion.rotate(vehicleCollisionRotation);
                    vehicleCollisionMotion.subtract(centerOffset);

                    //Add linear contribution to offset.
                    vehicleCollisionMotion.add(interactable.position).subtract(interactable.prevPosition);

                    //If we just contacted an entity, adjust our motion to match that entity's motion.
                    //We take our motion, and then remove it so it's the delta to that entity.
                    //This ensures that if we're moving and land on an entity, we don't run off.
                    if (lastCollidedEntity == null) {
                        lastCollidedEntity = interactable;
                        motion.subtract(lastCollidedEntity.motion);
                    }

                    //Only check one for now.  We could do multiple, but then we'd have to do maths.
                    break;
                }
            } else {
                if (lastCollidedEntity != null) {
                    //Add-back to our motion by adding the entity's motion.
                    motion.add(lastCollidedEntity.motion);
                    lastCollidedEntity = null;
                }
            }

            //Now that that the movement has been checked, move the vehicle.
            world.beginProfiling("ApplyMotions", false);
            motionApplied.set(motion).scale(speedFactor).add(groundMotion);
            rotationApplied.angles.set(rotation.angles);

            //Add road contributions.
            if (lockedOnRoad) {
                motionApplied.add(roadMotion);
                rotationApplied.angles.add(roadRotation);
                if (towedByConnection != null) {
                    pathingApplied = ((AEntityVehicleD_Moving) towedByConnection.towingVehicle).pathingApplied;
                    if (invertedRoadOrientation) {
                        pathingApplied = -pathingApplied;
                    }
                } else {
                    pathingApplied = goingInReverse ? -velocity * speedFactor : velocity * speedFactor;
                }
            } else {
                pathingApplied = 0;
            }

            //Add colliding vehicle contributions.
            if (lastCollidedEntity != null) {
                motionApplied.add(vehicleCollisionMotion);
                rotationApplied.angles.add(vehicleCollisionRotation.angles);
            }

            //Add grapple push-out.  Moves made by a box already inside a block are cancelled, so this can't go
            //through motion.  It goes in motionApplied so clients count it towards what they've moved.
            if (grapplePushOut != null) {
                motionApplied.add(grapplePushOut);
            }

            //All contributions done, add calculated motions.
            position.add(motionApplied);
            if (!rotationApplied.angles.isZero()) {
                rotationApplied.updateToAngles();
                orientation.multiply(rotationApplied).convertToAngles();
            }
            totalPathDelta += pathingApplied;

            //Now adjust our movement to sync with the server.
            if (world.isClient()) {
                //Ease the difference between client and server movement, preserving the sign of the correction.
                clientDeltaM.add(motionApplied);
                clientDeltaMApplied.set(serverDeltaM).subtract(clientDeltaM);
                if (!clientDeltaMApplied.isZero()) {
                    double horizontalError = Math.hypot(clientDeltaMApplied.x, clientDeltaMApplied.z);
                    double horizontalSpeed = Math.hypot(motion.x, motion.z);
                    if (horizontalError > 0 && towedByConnection == null && !lockedOnRoad && lastCollidedEntity == null
                            && (brakeVar.isActive || parkingBrakeVar.isActive || horizontalSpeed <= LOW_SPEED_GRIP_THRESHOLD)
                            && groundDeviceCollective.hasGroundedWheelsOrTreads()) {
                        //Absorb small errors during travel and carry any remainder into the next movement.
                        double movingCorrection = Math.min(horizontalSpeed * speedFactor, horizontalError) / 4D;
                        double excessError = Math.max(0, horizontalError - STOPPED_POSITION_TOLERANCE);
                        double excessCorrection = Math.min(excessError, horizontalError * horizontalError / 25D);
                        double correctionScale = Math.max(movingCorrection, excessCorrection) / horizontalError;
                        clientDeltaMApplied.x *= correctionScale;
                        clientDeltaMApplied.z *= correctionScale;
                    } else {
                        clientDeltaMApplied.x *= Math.abs(clientDeltaMApplied.x) / 25D;
                        clientDeltaMApplied.z *= Math.abs(clientDeltaMApplied.z) / 25D;
                    }
                    clientDeltaMApplied.y *= Math.abs(clientDeltaMApplied.y) / 25D;
                    clientDeltaMApplied.clamp(5);
                    clientDeltaM.add(clientDeltaMApplied);
                    position.add(clientDeltaMApplied);
                }

                //Note that orientation wasn't a direct angle-addition, as the rotation is applied relative to the current
                //orientation.  This means that if we yaw 5 degrees, but are rolling 10 degrees, then we need to not do the
                //yaw rotation in the XZ plane, but instead in that relative-rotated plane.
                //To account for this, we get the angle delta between the prior and current orientation, and use that for the delta. 
                //Though before we do this we check if those angles were non-zero, as no need to do math if they are.
                //A grapple climb sets our orientation from the wall on both sides, so it doesn't sync by these deltas.
                //It passes through pitching straight up, where the angles' yaw and roll can flip by 180 from one tick
                //to the next, and the server and client wouldn't flip on the same ticks.  The server leaves it out too.
                if (!rotationApplied.angles.isZero() && !climbingWithGrapple) {
                    rotationApplied.angles.set(orientation.angles).subtract(prevOrientation.angles).clamp180();
                    clientDeltaR.add(rotationApplied.angles);
                }
                if (climbingWithGrapple) {
                    //Drop any correction still pending from before the climb, or it turns us off the server once the climb ends.
                    clientDeltaR.set(serverDeltaR);
                    clientDeltaRApplied.set(0, 0, 0);
                } else {
                    //Each side adds up its own angle changes, each wrapped to +/-180.  Pitched near straight up or down,
                    //yaw and roll can swing over 180 in one tick, so the totals can drift whole turns apart with no real
                    //difference in our orientation.  Drop those whole turns, or we'd spin through them on the ground.
                    clientDeltaRApplied.set(serverDeltaR).subtract(clientDeltaR);
                    clientDeltaR.add(clientDeltaRApplied);
                    clientDeltaRApplied.clamp180();
                    clientDeltaR.subtract(clientDeltaRApplied);
                    if (Math.abs(orientation.angles.x) > NEAR_UPRIGHT_PITCH) {
                        //Pitched near straight up or down, yaw and roll swing about from tick to tick and the
                        //difference between them is mostly noise, so correcting it would wiggle us.  Hold off until
                        //we're back away from upright.  Both sides keep adding up their angle changes meanwhile, so
                        //the difference is still right by then, give or take whole turns.
                        clientDeltaRApplied.set(0, 0, 0);
                    }
                }
                if (!clientDeltaRApplied.isZero()) {
                    clientDeltaRApplied.x *= Math.abs(clientDeltaRApplied.x);
                    clientDeltaRApplied.y *= Math.abs(clientDeltaRApplied.y);
                    clientDeltaRApplied.z *= Math.abs(clientDeltaRApplied.z);
                    clientDeltaRApplied.scale(1D / 25D).clamp(5);
                    clientDeltaR.add(clientDeltaRApplied);
                    orientation.angles.add(clientDeltaRApplied);
                    orientation.updateToAngles();
                }

                clientDeltaP += pathingApplied;
                double clientDeltaPApplied = serverDeltaP - clientDeltaP;
                if (clientDeltaPApplied != 0) {
                    clientDeltaPApplied *= Math.abs(clientDeltaPApplied);
                    clientDeltaPApplied *= 1D / 25D;
                    if (clientDeltaPApplied > 5) {
                        clientDeltaPApplied = 5;
                    } else if (clientDeltaPApplied < -5) {
                        clientDeltaPApplied = -5;
                    }
                    clientDeltaP += clientDeltaPApplied;
                    totalPathDelta += clientDeltaPApplied;
                }
            } else {
                addToServerDeltas(null, null, 0);
            }
        } else {
            //Mounted vehicles follow the hitch without recording independent movement deltas.
            world.beginProfiling("ApplyMotions", true);
            motionApplied.set(motion).scale(speedFactor);
            position.add(motionApplied);

            //Rotation for mounted connections aligns using orientation, not angle-deltas.
            orientation.set(rotation).convertToAngles();
        }
        world.endProfiling();
    }

    private boolean tryClimbStep(boolean bodyCollision) {
        double climbSpeed = climbSpeedVar.currentValue;
        Point3D travel = new Point3D(motion.x * speedFactor, 0, motion.z * speedFactor);
        double distance = travel.length();
        if (climbSpeed <= 0 || distance <= climbSpeed || ConfigSystem.settings.general.noclipVehicles.value) {
            return false;
        }

        if (tryClimbStep(travel, bodyCollision ? Math.min(distance, 1D) : 0)) {
            return true;
        }

        //If this tick reaches a second obstacle, allow a shorter move onto the first reachable step.
        Point3D shorterTravel = new Point3D();
        int attempts = (int) Math.ceil(Math.min(distance, 4D) * 2);
        for (int step = attempts - 1; step > 0; --step) {
            if (tryClimbStep(shorterTravel.set(travel).scale((double) step / attempts), 0)) {
                return true;
            }
        }
        return false;
    }

    private boolean tryClimbStep(Point3D travel, double lookAhead) {
        double stepHeight = groundDeviceCollective.getClimbStepHeight(travel);
        if (!Double.isFinite(stepHeight)) {
            return false;
        }
        if (applyClimbStep(travel, stepHeight)) {
            return true;
        }

        //A bumper may reach the next step while the wheels are still climbing the previous one.
        if (lookAhead > 0) {
            double nextStepHeight = groundDeviceCollective.getClimbStepHeight(travel.copy().scale(1 + lookAhead / travel.length()));
            return nextStepHeight > stepHeight + STEP_CLEARANCE && applyClimbStep(travel, nextStepHeight);
        }
        return false;
    }

    private boolean applyClimbStep(Point3D travel, double stepHeight) {
        double currentRise = Math.max(0, motion.y * speedFactor + groundMotion.y);
        if (!Double.isFinite(stepHeight) || stepHeight <= currentRise + STEP_CLEARANCE) {
            return false;
        }

        stepHeight += STEP_CLEARANCE;
        List<BoundingBox> groundBoxes = groundDeviceCollective.getGroundBounds();
        for (BoundingBox box : groundBoxes) {
            if (!box.collidesWithLiquids && box.heightRadius > 0) {
                Point3D center = box.localCenter.copy().rotate(orientation).add(position);
                if (isClimbPathBlocked(box, center, travel, stepHeight, true)) {
                    return false;
                }
            }
        }
        for (BoundingBox box : allBlockCollisionBoxes) {
            if (!box.collidesWithLiquids && !groundBoxes.contains(box) && isClimbPathBlocked(box, box.globalCenter, travel, stepHeight, false)) {
                return false;
            }
        }

        motion.set(travel.x / speedFactor, 0, travel.z / speedFactor);
        groundMotion.y = stepHeight;
        groundDeviceCollective.updateCollisions(false, stepHeight);
        return true;
    }

    private boolean isClimbPathBlocked(BoundingBox box, Point3D center, Point3D travel, double stepHeight, boolean groundDevice) {
        double startLift = STEP_CLEARANCE;
        if (groundDevice) {
            //A wheel may already touch the riser. Start the upward clearance check just above that surface.
            BoundingBox probe = new BoundingBox(center.copy(), box.widthRadius, box.heightRadius, box.depthRadius);
            world.updateBoundingBoxCollisions(probe, new Point3D(0, -1, 0), false);
            startLift -= probe.currentCollisionDepth.y;
            if (startLift > stepHeight) {
                return true;
            }
        }

        Point3D raisedCenter = center.copy().add(0, stepHeight, 0);
        Point3D endCenter = center.copy().subtract(position).reOrigin(orientation).rotate(rotation).rotate(orientation)
                .add(position).add(travel).add(0, stepHeight, 0);
        //Check headroom over the starting pose, then sweep the raised box to its destination.
        return isClimbSweepBlocked(box, center.copy().add(0, startLift, 0), raisedCenter)
                || isClimbSweepBlocked(box, raisedCenter, endCenter);
    }

    private boolean isClimbSweepBlocked(BoundingBox box, Point3D start, Point3D end) {
        climbSweepBox.globalCenter.set(start).add(end).scale(0.5D);
        climbSweepBox.widthRadius = box.widthRadius + Math.abs(end.x - start.x) / 2D;
        climbSweepBox.heightRadius = box.heightRadius + Math.abs(end.y - start.y) / 2D;
        climbSweepBox.depthRadius = box.depthRadius + Math.abs(end.z - start.z) / 2D;
        return world.checkForCollisions(climbSweepBox, ZERO_OFFSET, true, false);
    }

    /**
     * Checks if we have a collided collision box.  If so, true is returned.
     */
    private boolean isCollisionBoxCollided() {
        if (!ConfigSystem.settings.general.noclipVehicles.value && (motion.length() > 0.001 || Math.abs(groundMotion.y) > 0.001)) {
            boolean clearedCache = false;
            for (BoundingBox box : allBlockCollisionBoxes) {
                tempBoxPosition.set(box.globalCenter).subtract(position).reOrigin(orientation).rotate(rotation).rotate(orientation)
                        .add(position).subtract(box.globalCenter).addScaled(motion, speedFactor).add(groundMotion);
                if (!box.collidesWithLiquids && world.checkForCollisions(box, tempBoxPosition, !clearedCache, !world.isClient() && ConfigSystem.settings.damage.vehicleBlockBreaking.value)) {
                    return true;
                }
                clearedCache = true;
            }
        }
        return false;
    }

    /*
     * Wall checks for motion that doesn't come from our own wheels, such as a grapple line pulling us sideways.
     *
     * Our collision boxes are checked against blocks as we move, but wheels only against the ground
     * under them.  A sideways pull drags the wheels into a wall, and once any box is inside a block
     * every move and turn is blocked, so we stick.
     * -clampMotionToWalls: cuts motion on any horizontal axis that would put a wheel or box into a
     * block, so we slide along the wall instead.
     * -limitTurnToWalls: shrinks a turn that would swing a wheel or collision box into a block.
     * -findWallPushOut: steps us out a little each tick if we're already stuck, towards the nearest free spot.
     *
     * Wheels are checked by their top half only, so the ground they sit on (or a slab they're climbing) doesn't count.
     */

    /**
     * Returns our boxes for the wall checks that aren't already inside a block.  Testing every box against the world
     * is the costly part, so it's only done on the first call each tick, and every grapple pull and the push out of
     * walls share the result.  Our boxes don't move until we do, so it holds for the whole of the grapple updates.
     * Only call it from them, before we move.
     */
    public List<BoundingBox> getFreeWallBoxes() {
        if (wallBoxesTick != ticksExisted) {
            wallBoxesTick = ticksExisted;
            wallBoxes = getBoxesForWallChecks();
            freeWallBoxes = getBoxesOutsideBlocks(wallBoxes);
        }
        return freeWallBoxes;
    }

    /**
     * Returns the boxes the wall checks use: the top half of each wheel at its current position,
     * plus our block collision boxes.  Call this before we move, while the collision list only holds our own boxes.
     */
    private List<BoundingBox> getBoxesForWallChecks() {
        List<BoundingBox> boxes = new ArrayList<>();
        for (APart part : allParts) {
            if (part instanceof PartGroundDevice && !part.placementDefinition.isSpare) {
                BoundingBox wheel = part.boundingBox;
                double halfHeight = wheel.heightRadius / 2D;
                boxes.add(new BoundingBox(wheel.globalCenter.copy().add(0, halfHeight, 0), wheel.widthRadius, halfHeight, wheel.depthRadius));
            }
        }
        boxes.addAll(allBlockCollisionBoxes);
        return boxes;
    }

    /**
     * Returns the boxes that aren't already inside a block.  Stuck boxes block every move, so
     * checks that should still let us move use only these, and {@link #findWallPushOut} frees the rest.
     */
    private List<BoundingBox> getBoxesOutsideBlocks(List<BoundingBox> boxes) {
        List<BoundingBox> free = new ArrayList<>();
        for (BoundingBox box : boxes) {
            if (!wallCollides(box, NO_OFFSET)) {
                free.add(box);
            }
        }
        return free;
    }

    /**
     * Cuts our X and Z motion where it would put a wheel or collision box into a block.
     * The rest of the motion is kept, so we slide along the wall.  Vertical motion is left alone,
     * as wheels are meant to touch the ground.
     *
     * @return the horizontal movement that was cut, in blocks.
     */
    public Point3D clampMotionToWalls(List<BoundingBox> freeBoxes) {
        Point3D before = new Point3D(motion.x, 0, motion.z);
        //In open ground, the one check around all of it says no box can hit anything, so none need checking.
        if (blocksNear(freeBoxes, null, null, before.copy().scale(speedFactor))) {
            motion.x = clampAxisToWalls(freeBoxes, new Point3D(1, 0, 0), motion.x);
            motion.z = clampAxisToWalls(freeBoxes, new Point3D(0, 0, 1), motion.z);
        }
        return before.subtract(new Point3D(motion.x, 0, motion.z)).scale(speedFactor);
    }

    private double clampAxisToWalls(List<BoundingBox> boxes, Point3D axis, double axisMotion) {
        for (int i = 0; i < WALL_CUT_TRIES && axisMotion != 0; ++i, axisMotion /= 2) {
            if (!wallCollidesAny(boxes, axis.copy().scale(axisMotion * speedFactor))) {
                return axisMotion;
            }
        }
        return 0;
    }

    /**
     * Returns the largest of the turn, half of it or a quarter of it that doesn't swing a wheel or collision box
     * into a block, or 0 if none fit.  For turns the grapple line puts on us.
     *
     * @param pivot the point we turn about, in our own frame.
     * @param axis the axis we turn about, in our own frame.  Must be normalized.
     * @param angle the turn to apply, in degrees, right-handed about the axis.
     */
    public double limitTurnToWalls(List<BoundingBox> freeBoxes, Point3D pivot, Point3D axis, double angle) {
        if (Math.abs(angle) < MIN_WALL_TURN) {
            return angle;
        }
        //In open ground, the one check around all of it says no box can hit anything, so the full turn fits.
        if (!blocksNear(freeBoxes, pivot, new RotationMatrix().setToAxisAngle(axis, angle), null)) {
            return angle;
        }
        for (int i = 0; i < WALL_CUT_TRIES && angle != 0; ++i, angle /= 2) {
            if (!turnCollidesWithWalls(freeBoxes, pivot, new RotationMatrix().setToAxisAngle(axis, angle))) {
                return angle;
            }
        }
        return 0;
    }

    private boolean turnCollidesWithWalls(List<BoundingBox> boxes, Point3D pivot, RotationMatrix turn) {
        for (BoundingBox box : boxes) {
            if (wallCollides(box, getTurnOffset(box, pivot, turn))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns how far the box's centre moves when we turn about the pivot, in world coordinates.
     *
     * @param pivot the point we turn about, in our own frame.
     */
    private Point3D getTurnOffset(BoundingBox box, Point3D pivot, RotationMatrix turn) {
        //Turn the box centre about the pivot in our frame, then take it back to the world.
        Point3D turned = box.globalCenter.copy().subtract(position).reOrigin(orientation).subtract(pivot).rotate(turn).add(pivot);
        return turned.rotate(orientation).add(position).subtract(box.globalCenter);
    }

    /**
     * Returns true if any block touches one box around all the passed-in boxes, turned about the pivot or moved by
     * each horizontal axis of the move.  That takes in everywhere the per-box checks test the boxes, so if this is
     * false they'd all pass, and this one check stands in for all of them.  If it's true, they still have to be done,
     * as the block may only be in a gap between the boxes.
     *
     * @param pivot the point we turn about, in our own frame, or null if we don't turn.
     * @param turn the turn about it, or null if we don't turn.
     * @param move how far we move, in blocks, or null if we don't.  Each axis is checked on its own, so each only stretches the box its own way.
     */
    private boolean blocksNear(List<BoundingBox> boxes, Point3D pivot, RotationMatrix turn, Point3D move) {
        if (boxes.isEmpty()) {
            return false;
        }
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (BoundingBox box : boxes) {
            Point3D center = box.globalCenter.copy();
            if (turn != null) {
                center.add(getTurnOffset(box, pivot, turn));
            }
            minX = Math.min(minX, center.x - box.widthRadius);
            maxX = Math.max(maxX, center.x + box.widthRadius);
            minY = Math.min(minY, center.y - box.heightRadius);
            maxY = Math.max(maxY, center.y + box.heightRadius);
            minZ = Math.min(minZ, center.z - box.depthRadius);
            maxZ = Math.max(maxZ, center.z + box.depthRadius);
        }
        if (move != null) {
            minX += Math.min(0, move.x);
            maxX += Math.max(0, move.x);
            minZ += Math.min(0, move.z);
            maxZ += Math.max(0, move.z);
        }
        BoundingBox around = new BoundingBox(new Point3D((minX + maxX) / 2D, (minY + maxY) / 2D, (minZ + maxZ) / 2D), (maxX - minX) / 2D, (maxY - minY) / 2D, (maxZ - minZ) / 2D);
        return wallCollides(around, NO_OFFSET);
    }

    /**
     * If any box is inside a block, returns one push step towards the nearest position where every
     * box is free.  Returns null if nothing is stuck, or if there's no free spot within reach.
     */
    private Point3D findWallPushOut() {
        List<BoundingBox> free = getFreeWallBoxes();
        List<BoundingBox> boxes = wallBoxes;
        if (free.size() == boxes.size()) {
            return null;
        }
        for (int step = 1; step <= WALL_PUSH_MAX_STEPS; ++step) {
            for (Point3D direction : WALL_PUSH_DIRECTIONS) {
                if (!wallCollidesAny(boxes, direction.copy().scale(step * WALL_PUSH_STEP))) {
                    return direction.copy().scale(WALL_PUSH_STEP);
                }
            }
        }
        return null;
    }

    private boolean wallCollidesAny(List<BoundingBox> boxes, Point3D offset) {
        for (BoundingBox box : boxes) {
            if (wallCollides(box, offset)) {
                return true;
            }
        }
        return false;
    }

    private boolean wallCollides(BoundingBox box, Point3D offset) {
        //Clear the air cache each time, as it lives across ticks and blocks may have been placed since.
        return world.checkForCollisions(box, offset, true, false);
    }

    /**
     * If a collision box collided, we need to restrict our proposed movement.
     * Do this by removing motions that cause collisions.
     * If the motion has a value of 0, skip it as it couldn't have caused the collision.
     * Note that even though motionY may have been adjusted for ground device operation prior to this call,
     * we shouldn't have an issue with the change as this logic takes priority over that logic to ensure
     * no collision box collides with another block, even if it requires all the ground devices to be collided.
     * If true is returned here, it means this vehicle was destroyed in a collision, and no further processing should
     * be done on it as states may be un-defined.
     */
    private boolean correctCollidingMovement() {
        double hardnessHitThisTick = 0;
        Point3D collisionMotion = motion.copy().scale(speedFactor).add(groundMotion);
        for (BoundingBox box : allBlockCollisionBoxes) {
            //If we collided, so check to see if we can break some blocks or if we need to explode.
            //Don't bother with this logic if it's impossible for us to break anything.
            if (box.updateCollisions(world, collisionMotion, true)) {
                float hardnessHitThisBox = 0;
                boolean inhibitMovement = false;
                boolean hitBlock = false;
                for (Point3D blockPosition : box.collidingBlockPositions) {
                    float blockHardness = world.getBlockHardness(blockPosition);
                    if (!world.isBlockLiquid(blockPosition)) {
                        if (blockBreakDelay == 0 && blockHardness >= 0) {
                            hitBlock = true;
                            if (blockHardness <= velocity * currentMass / 250F) {
                                hardnessHitThisBox += blockHardness;
                                hardnessHitThisTick += blockHardness;
                                //If we are supposed to break the block, do so now.
                                if (ConfigSystem.settings.damage.vehicleBlockBreaking.value) {
                                    //Scale motion back for broken block, and break block and damage vehicle.
                                    motion.scale(Math.max(1.0F - blockHardness * 0.5F / ((1000F + currentMass) / 1000F), 0.0F));
                                    if (!world.isClient()) {
                                        world.destroyBlock(blockPosition, true);
                                        if (box.groupDef != null && blockHardness > 0) {
                                            damageCollisionBox(box, blockHardness >= 20 ? blockHardness * 2 : blockHardness * 4);
                                        }
                                    }
                                    continue;
                                }
                            }
                        }
                        //Didn't break this block, flag us to stop moving.
                        inhibitMovement = true;
                    }
                }

                //If we hit too many blocks.  Either remove part this is a box on, or destroy us.
                //If we didn't, reduce health if applicable.
                //Use crash speed if defined, otherwise use default auto-hardness logic.
                if (!world.isClient()) {
                    if (ConfigSystem.settings.damage.vehicleDestruction.value) {
                        boolean destroyThisHit = false;
                        if (definition.motorized.crashSpeedMax > 0) {
                            if (hitBlock) {
                                double scaledVelocity = velocity * 20;
                                if (crashDebounce == 0 && scaledVelocity > definition.motorized.crashSpeedMin) {
                                    double damage = definition.general.health * (scaledVelocity - definition.motorized.crashSpeedMin) / (definition.motorized.crashSpeedMax - definition.motorized.crashSpeedMin) * ConfigSystem.settings.damage.blockCrashDamageFactor.value;
                                    if (damage >= definition.general.health) {
                                        if (scaledVelocity > definition.motorized.crashSpeedDestroyed) {
                                            destroyThisHit = true;
                                        } else {
                                            attack(new Damage(definition.general.health, null, null, null, null));
                                        }
                                    } else {
                                        attack(new Damage(damage, null, null, null, null));
                                    }
                                    //Need the debounce so we don't continously apply crash damage during a crash.
                                    crashDebounce = 60;
                                }
                            }
                        } else if (hardnessHitThisTick > currentMass / (0.75 + velocity) / 250F) {
                            destroyThisHit = true;
                        }
                        if (destroyThisHit) {
                            APart partHit = getPartWithBox(box);
                            if (partHit != null) {
                                hardnessHitThisTick -= hardnessHitThisBox;
                                partHit.remove();
                            } else {
                                destroy(box);
                                return false;
                            }
                        }
                    }
                }

                //If we didn't break all our blocks, we need to inhibit our movement to prevent us from going inside them.
                if (inhibitMovement) {
                    if (groundMotion.y > 0 && box.currentCollisionDepth.y > 0) {
                        double blockedLift = Math.min(groundMotion.y, box.currentCollisionDepth.y);
                        groundMotion.y -= blockedLift;
                        box.currentCollisionDepth.y -= blockedLift;
                    }
                    motion.subtract(box.currentCollisionDepth.scale(1 / speedFactor));
                    collisionMotion.set(motion).scale(speedFactor).add(groundMotion);
                }
            }
        }

        //Check the rotation.
        if (!rotation.angles.isZero()) {
            for (BoundingBox box : allBlockCollisionBoxes) {
                tempBoxPosition.set(box.globalCenter).subtract(position).reOrigin(orientation).rotate(rotation).rotate(orientation)
                        .add(position).addScaled(motion, speedFactor).add(groundMotion);
                if (box.updateCollisions(world, tempBoxPosition.subtract(box.globalCenter), false)) {
                    rotation.setToZero();
                    rotation.angles.set(0, 0, 0);
                    break;
                }
            }
        }
        return false;
    }

    public void addToServerDeltas(Point3D motionAdded, Point3D rotationAdded, double pathingAdded) {
        if (rotationAdded != null) {
            //Packet call from server, add directly.
            serverDeltaM.add(motionAdded);
            serverDeltaR.add(rotationAdded);
            serverDeltaP += pathingAdded;
        } else {
            //Internal call, add normally and send packet if needed.
            //Send on rotation-only ticks too, otherwise clients never get rotation done in place
            //(like levelling while hovering) and rubber-band back towards the old angle.
            //A grapple climb sets our orientation on clients too, so leave it out.  See the client side in moveVehicle.
            boolean rotated = !climbingWithGrapple && !orientation.angles.equals(prevOrientation.angles);
            if (climbingWithGrapple) {
                //Trailers add this to their own deltas, so don't leave a stale one for them.
                serverDeltaRApplied.set(0, 0, 0);
            }
            if (!motionApplied.isZero() || rotated) {
                serverDeltaM.add(motionApplied);
                if (rotated) {
                    rotationApplied.angles.set(orientation.angles).subtract(prevOrientation.angles).clamp180();
                    serverDeltaR.add(rotationApplied.angles);
                } else {
                    //Don't send a stale rotation the client would add but we didn't.
                    rotationApplied.angles.set(0, 0, 0);
                }
                serverDeltaP += pathingApplied;
                InterfaceManager.packetInterface.sendToAllClients(new PacketVehicleServerMovement((EntityVehicleF_Physics) this, motionApplied, rotationApplied.angles, pathingApplied));
            }
        }
    }

    /**
     * Locks or unlocks this entity.  Allows for supplemental logic.
     * Call this ONLY on the server.
     */
    public void toggleLock() {
        lockedVar.toggle(true);

        //Check for doors to close on locking.
        if (lockedVar.isActive) {
            closeDoors();
        }
    }

    /**
     * Method block for getting the steering angle of this vehicle.
     * This returns the normalized steering angle, from -1.0 to 1.0;
     */
    protected abstract double getSteeringAngle();

    /**
     * Adds to the steering angle.  Passed-in value is the number
     * of degrees to add.  Clamping may be applied if required.
     * Note: this will only be called on the server from internal
     * methods.  Clients should be sent a packet based on the
     * actual state changes.
     */
    protected abstract void addToSteeringAngle(double degrees);

    /**
     * Method block for force and motion calculations.
     */
    protected abstract void getForcesAndMotions();

    /**
     * Method block for dampening control surfaces.
     * Used to move control surfaces back to neutral position.
     */
    protected abstract void adjustControlSurfaces();

    @Override
    public IWrapperNBT save(IWrapperNBT data) {
        super.save(data);
        if (keyUUID != null) {
            data.setUUID(ItemItem.KEY_UUID_TAG, keyUUID);
        }
        data.setPoint3d("serverDeltaM", serverDeltaM);
        data.setPoint3d("serverDeltaR", serverDeltaR);
        data.setDouble("serverDeltaP", serverDeltaP);
        return data;
    }
}
