package minecrafttransportsimulator.baseclasses;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import minecrafttransportsimulator.entities.instances.APart;
import minecrafttransportsimulator.entities.instances.EntityVehicleF_Physics;
import minecrafttransportsimulator.entities.instances.PartGroundDevice;
import minecrafttransportsimulator.entities.instances.PartPropeller;
import minecrafttransportsimulator.jsondefs.JSONCollisionGroup.CollisionType;
import minecrafttransportsimulator.systems.ConfigSystem;

/**
 * This class is a collection for a set of four vehicle ground device points.  This allows for less
 * boilerplate code when we need to do operations on all four points in a vehicle.
 *
 * @author don_bruce
 */
public class VehicleGroundDeviceCollection {
    private static final double GROUND_CONTACT_TOLERANCE = 0.001D;
    private final EntityVehicleF_Physics vehicle;
    private final VehicleGroundDeviceBox frontLeftGDB;
    private final VehicleGroundDeviceBox frontRightGDB;
    private final VehicleGroundDeviceBox rearLeftGDB;
    private final VehicleGroundDeviceBox rearRightGDB;
    private final Point3D hookupRelativePosition = new Point3D();
    private final Point3D translationApplied = new Point3D();
    private final RotationMatrix rotationApplied = new RotationMatrix();
    private final Point3D rotatedPivot = new Point3D();
    private final Point3D proposedPosition = new Point3D();
    private final Point3D proposedBoxOffset = new Point3D();
    public final Set<PartGroundDevice> groundedGroundDevices = new HashSet<>();

    public VehicleGroundDeviceCollection(EntityVehicleF_Physics vehicle) {
        this.vehicle = vehicle;
        this.frontLeftGDB = new VehicleGroundDeviceBox(vehicle, true, true);
        this.frontRightGDB = new VehicleGroundDeviceBox(vehicle, true, false);
        this.rearLeftGDB = new VehicleGroundDeviceBox(vehicle, false, true);
        this.rearRightGDB = new VehicleGroundDeviceBox(vehicle, false, false);
    }

    /**
     * Updates the members of all GDBs.
     */
    public void updateMembers() {
        frontLeftGDB.updateMembers();
        frontRightGDB.updateMembers();
        rearLeftGDB.updateMembers();
        rearRightGDB.updateMembers();
    }

    /**
     * Updates the bounding boxes for all GDBs.
     */
    public void updateBounds() {
        frontLeftGDB.updateBounds();
        frontRightGDB.updateBounds();
        rearLeftGDB.updateBounds();
        rearRightGDB.updateBounds();
    }

    /**
     * Updates all the boxes collision properties to take into account their new positions.
     * Also re-calculates which ground devices are on the ground.
     */
    public void updateCollisions(boolean updateGroundDeviceTreadPosition) {
        updateCollisions(updateGroundDeviceTreadPosition, 0);
    }

    /**
     * Updates ground contacts at the predicted position, including the ground boost in blocks.
     */
    public void updateCollisions(boolean updateGroundDeviceTreadPosition, double groundBoost) {
        groundedGroundDevices.clear();
        frontLeftGDB.updateCollisionStatuses(groundedGroundDevices, updateGroundDeviceTreadPosition, groundBoost);
        frontRightGDB.updateCollisionStatuses(groundedGroundDevices, updateGroundDeviceTreadPosition, groundBoost);
        rearLeftGDB.updateCollisionStatuses(groundedGroundDevices, updateGroundDeviceTreadPosition, groundBoost);
        rearRightGDB.updateCollisionStatuses(groundedGroundDevices, updateGroundDeviceTreadPosition, groundBoost);
    }

    /**
     * Gets the max collision depth for all boxes.  This method ignores any boxes that are blocked vertically.
     * This is designed to prevent collision depth checks from always returning true on walls.
     */
    public double getMaxCollisionDepth() {
        double maxDepth = 0;
        if (!frontLeftGDB.isBlockedVertically && frontLeftGDB.collisionDepth > maxDepth) {
            maxDepth = frontLeftGDB.collisionDepth;
        }
        if (!frontRightGDB.isBlockedVertically && frontRightGDB.collisionDepth > maxDepth) {
            maxDepth = frontRightGDB.collisionDepth;
        }
        if (!rearLeftGDB.isBlockedVertically && rearLeftGDB.collisionDepth > maxDepth) {
            maxDepth = rearLeftGDB.collisionDepth;
        }
        if (!rearRightGDB.isBlockedVertically && rearRightGDB.collisionDepth > maxDepth) {
            maxDepth = rearRightGDB.collisionDepth;
        }
        return maxDepth;
    }

    /**
     * Returns the lift needed to clear solid terrain at the proposed wheel positions.
     * An obstacle beyond a ground device's climb height yields positive infinity.
     */
    public double getClimbStepHeight(Point3D horizontalMotion) {
        return Math.max(Math.max(frontLeftGDB.getClimbStepHeight(horizontalMotion), frontRightGDB.getClimbStepHeight(horizontalMotion)),
                Math.max(rearLeftGDB.getClimbStepHeight(horizontalMotion), rearRightGDB.getClimbStepHeight(horizontalMotion)));
    }

    /**
     * Gets the number of boxes in liquid.  Only valid if the box is allowed
     * to collide with liquids.
     */
    public int getNumberBoxesInLiquid() {
        int count = 0;
        if (frontLeftGDB.isUsingLiquidBoxes && (frontLeftGDB.isCollided || frontLeftGDB.isGrounded)) {
            ++count;
        }
        if (frontRightGDB.isUsingLiquidBoxes && (frontRightGDB.isCollided || frontRightGDB.isGrounded)) {
            ++count;
        }
        if (rearLeftGDB.isUsingLiquidBoxes && (rearLeftGDB.isCollided || rearLeftGDB.isGrounded)) {
            ++count;
        }
        if (rearRightGDB.isUsingLiquidBoxes && (rearRightGDB.isCollided || rearRightGDB.isGrounded)) {
            ++count;
        }
        return count;
    }

    /**
     * Gets the wheelbase of the collective for turning operations.
     */
    public double getTurningWheelbase() {
        double furthestFrontPoint = 0;
        double furthestRearPoint = 0;
        double turningDistance = 0;
        boolean foundTurningDevice = false;
        //Check grounded ground devices for turn contributions.
        //Their distance from the center of the vehicle defines our turn arc.
        //Don't use fake ground devices here as it'll mess up math for vehicles.
        for (PartGroundDevice groundDevice : groundedGroundDevices) {
            if (groundDevice.wheelbasePoint.z > furthestFrontPoint) {
                furthestFrontPoint = groundDevice.wheelbasePoint.z;
            }
            if (groundDevice.wheelbasePoint.z < furthestRearPoint) {
                furthestRearPoint = groundDevice.wheelbasePoint.z;
            }
            if (groundDevice.placementDefinition.turnsWithSteer) {
                foundTurningDevice = true;
            }
        }
        turningDistance = furthestFrontPoint - furthestRearPoint;

        //If we didn't find any ground devices to make us turn, check propellers in the water.
        //If there is a propeller, we know we are a boat that can turn.
        if (turningDistance == 0) {
            for (APart part : vehicle.allParts) {
                if (part instanceof PartPropeller && part.isActiveVar.isActive) {
                    if (part.isInLiquid()) {
                        foundTurningDevice = true;
                        if (part.localOffset.z > furthestFrontPoint) {
                            furthestFrontPoint = part.localOffset.z;
                        }
                        if (part.localOffset.z < furthestRearPoint) {
                            furthestRearPoint = part.localOffset.z;
                        }
                    }
                } else if (part instanceof PartGroundDevice) {
                    PartGroundDevice groundDevice = (PartGroundDevice) part;
                    if (groundDevice.wheelbasePoint.z > furthestFrontPoint) {
                        furthestFrontPoint = groundDevice.wheelbasePoint.z;
                    }
                    if (groundDevice.wheelbasePoint.z < furthestRearPoint) {
                        furthestRearPoint = groundDevice.wheelbasePoint.z;
                    }
                }
            }
        }

        return foundTurningDevice ? furthestFrontPoint - furthestRearPoint : 0;
    }

    /**
     * Gets the bounding boxes that make up this ground collective.
     * This will be the four ground points, or less if we don't have them.
     */
    public List<BoundingBox> getGroundBounds() {
        List<BoundingBox> groundBoxes = new ArrayList<>();
        groundBoxes.add(frontLeftGDB.getBoundingBox());
        groundBoxes.add(frontRightGDB.getBoundingBox());
        groundBoxes.add(rearLeftGDB.getBoundingBox());
        groundBoxes.add(rearRightGDB.getBoundingBox());
        return groundBoxes;
    }

    /**
     * Return the following point for this collective for either the front or rear vehicle points.
     * This is based on the average of the contact points for the ground devices.
     * If there are no ground devices for the contact point, null is returned.
     * Note that this point is in the vehicle's local coordinates.
     */
    public Point3D getContactPoint(boolean front) {
        if (front) {
            if (frontLeftGDB.contactPoint.isZero()) {
                if (frontRightGDB.contactPoint.isZero()) {
                    return null;
                } else {
                    return frontRightGDB.contactPoint.copy();
                }
            } else {
                if (frontRightGDB.contactPoint.isZero()) {
                    return frontLeftGDB.contactPoint.copy();
                } else {
                    return frontRightGDB.contactPoint.copy().subtract(frontLeftGDB.contactPoint).scale(0.5).add(frontLeftGDB.contactPoint);
                }
            }
        } else {
            if (rearLeftGDB.contactPoint.isZero()) {
                if (rearRightGDB.contactPoint.isZero()) {
                    return null;
                } else {
                    return rearRightGDB.contactPoint.copy().add(PartGroundDevice.groundDetectionOffset);
                }
            } else {
                if (rearRightGDB.contactPoint.isZero()) {
                    return rearLeftGDB.contactPoint.copy();
                } else {
                    return rearRightGDB.contactPoint.copy().subtract(rearLeftGDB.contactPoint).scale(0.5).add(rearLeftGDB.contactPoint);
                }
            }
        }
    }

    /**
     * Returns true if the boxes are ready for ground calculations.  In essence, this checks for a front and back box,
     * plus a left or right box if one of those boxes aren't centered.
     */
    public boolean isReady() {
        boolean haveLeftPoint = false;
        boolean haveRightPoint = false;
        boolean haveCenterPoint = false;
        boolean haveFrontPoint = false;
        boolean haveRearPoint = false;
        if (frontLeftGDB.isReady()) {
            haveLeftPoint = true;
            haveFrontPoint = true;
            haveCenterPoint = frontLeftGDB.contactPoint.x == 0;
        }
        if (frontRightGDB.isReady()) {
            haveRightPoint = true;
            haveFrontPoint = true;
            if (!haveCenterPoint) {
                haveCenterPoint = frontRightGDB.contactPoint.x == 0;
            }
        }
        if (rearLeftGDB.isReady()) {
            haveLeftPoint = true;
            haveRearPoint = true;
            if (!haveCenterPoint) {
                haveCenterPoint = rearLeftGDB.contactPoint.x == 0;
            }
        }
        if (rearRightGDB.isReady()) {
            haveRightPoint = true;
            haveRearPoint = true;
            if (!haveCenterPoint) {
                haveCenterPoint = rearRightGDB.contactPoint.x == 0;
            }
        }
        //Ready only if left/right wheels are present, or if we are a center-lined vehicle with front and rear wheels.
        return (haveLeftPoint && haveRightPoint) || (haveFrontPoint && haveRearPoint && haveCenterPoint);
    }

    /**
     * Returns true if any devices are blocked vertically.  This implies they are in a wall, and we shouldn't do operations
     * since the result will be incorrect.
     */
    public boolean isBlockedVertically() {
        return frontLeftGDB.isBlockedVertically || frontRightGDB.isBlockedVertically || rearLeftGDB.isBlockedVertically || rearRightGDB.isBlockedVertically;
    }

    /**
     * Returns true if any devices are on the ground.
     */
    public boolean isAnythingOnGround() {
        return !frontLeftGDB.isGrounded && !frontRightGDB.isGrounded && !rearLeftGDB.isGrounded && !rearRightGDB.isGrounded;
    }

    /**
     * Returns true if the passed-in device is actually on the ground.
     * This is different than the {@link #groundedGroundDevices}, as
     * this is the actual on-ground state rather than the state where physics
     * calculations can be performed.
     */
    public boolean isActuallyOnGround(PartGroundDevice groundDevice) {
        if (frontLeftGDB.isPartofBox(groundDevice))
            return frontLeftGDB.isGrounded;
        if (frontRightGDB.isPartofBox(groundDevice))
            return frontRightGDB.isGrounded;
        if (rearLeftGDB.isPartofBox(groundDevice))
            return rearLeftGDB.isGrounded;
        if (rearRightGDB.isPartofBox(groundDevice))
            return rearRightGDB.isGrounded;
        return false;
    }

    /**
     * Returns true if wheels or treads are supporting the vehicle on a solid surface.
     */
    public boolean hasGroundedWheelsOrTreads() {
        if (getNumberBoxesInLiquid() != 0) {
            return false;
        }
        for (PartGroundDevice groundDevice : groundedGroundDevices) {
            if ((groundDevice.definition.ground.isWheel || groundDevice.definition.ground.isTread)
                    && isActuallyOnGround(groundDevice)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if the boxes in this collective can do roll operations.
     * More formally, it checks that they aren't all aligned on the Z-axis.
     */
    public boolean canDoRollChecks() {
        double xAxisPoint = 0;
        if (frontLeftGDB != null) {
            xAxisPoint = frontLeftGDB.contactPoint.x;
        }
        if (frontRightGDB != null && xAxisPoint == 0) {
            xAxisPoint = frontRightGDB.contactPoint.x;
        }
        if (rearLeftGDB != null && xAxisPoint == 0) {
            xAxisPoint = rearLeftGDB.contactPoint.x;
        }
        if (rearRightGDB != null && xAxisPoint == 0) {
            xAxisPoint = rearRightGDB.contactPoint.x;
        }
        return xAxisPoint != 0;
    }

    /**
     * Corrects pitch for the GDBs.
     * This amount is determined by checking which GDBs are on the ground, and which are free.
     * Rotation angles are adjusted internally and then groundMotion is modified to level everything out.
     * Actual motion and position are not changed, despite rotation being.
     */
    public void performPitchCorrection(Point3D groundMotion) {
        if (vehicle.towedByConnection == null) {
            boolean frontLeftGrounded = hasGroundContact(frontLeftGDB);
            boolean frontRightGrounded = hasGroundContact(frontRightGDB);
            boolean rearLeftGrounded = hasGroundContact(rearLeftGDB);
            boolean rearRightGrounded = hasGroundContact(rearRightGDB);

            //Counter-clockwise rotation if both rear wheels are airborne
            if (!rearLeftGrounded && rearLeftGDB.isReady() && !rearRightGrounded && rearRightGDB.isReady()) {
                //Make sure front is not airborne on at least one wheel before rotating.
                if (frontLeftGrounded) {
                    if (frontRightGrounded) {
                        adjustAnglesMatrix(frontLeftGDB.contactPoint.z > frontRightGDB.contactPoint.z ? frontLeftGDB.contactPoint : frontRightGDB.contactPoint, rearLeftGDB, rearRightGDB, false, true, true, groundMotion);
                    } else {
                        adjustAnglesMatrix(frontLeftGDB.contactPoint, rearLeftGDB, rearRightGDB, false, true, true, groundMotion);
                    }
                    return;
                } else if (frontRightGrounded) {
                    adjustAnglesMatrix(frontRightGDB.contactPoint, rearLeftGDB, rearRightGDB, false, true, true, groundMotion);
                    return;
                }
            }

            //Clockwise rotation if both front wheels are airborne
            if (!frontLeftGrounded && frontLeftGDB.isReady() && !frontRightGrounded && frontRightGDB.isReady()) {
                //Make sure rear is not airborne on at least one wheel before rotating.
                if (rearLeftGrounded) {
                    if (rearRightGrounded) {
                        adjustAnglesMatrix(rearLeftGDB.contactPoint.z < rearRightGDB.contactPoint.z ? rearLeftGDB.contactPoint : rearRightGDB.contactPoint, frontLeftGDB, frontRightGDB, true, true, true, groundMotion);
                    } else {
                        adjustAnglesMatrix(rearLeftGDB.contactPoint, frontLeftGDB, frontRightGDB, true, true, true, groundMotion);
                    }
                    return;
                } else if (rearRightGrounded) {
                    adjustAnglesMatrix(rearRightGDB.contactPoint, frontLeftGDB, frontRightGDB, true, true, true, groundMotion);
                    return;
                }
            }

            //Counter-clockwise rotation if a front wheel is collided.
            //Make sure rear is grounded and not collided on both wheels before continuing.
            //This allows roll to take over if required.
            if (frontLeftGDB.isCollided || frontRightGDB.isCollided) {
                if (!vehicle.world.isClient() || (frontLeftGDB.collisionDepth > 0.1 || frontRightGDB.collisionDepth > 0.1)) {
                    if (rearLeftGDB.isGrounded && !rearLeftGDB.isCollided && rearRightGDB.isGrounded && !rearRightGDB.isCollided) {
                        adjustAnglesMatrix(rearLeftGDB.contactPoint.z < rearRightGDB.contactPoint.z ? rearLeftGDB.contactPoint : rearRightGDB.contactPoint, frontLeftGDB, frontRightGDB, false, true, true, groundMotion);
                        return;
                    }
                }
            }

            //Clockwise rotation if a rear wheel is collided.
            //Make sure front is grounded and not collided on both wheels before continuing.
            //Also make sure that we are on the server, or on a client with a significant enough collision to matter.
            //This allows roll to take over if required.
            if (rearLeftGDB.isCollided || rearRightGDB.isCollided) {
                if (!vehicle.world.isClient() || rearLeftGDB.collisionDepth > 0.1) {
                    if (frontLeftGDB.isGrounded && !frontLeftGDB.isCollided && frontRightGDB.isGrounded && !frontRightGDB.isCollided) {
                        adjustAnglesMatrix(frontLeftGDB.contactPoint.z > frontRightGDB.contactPoint.z ? frontLeftGDB.contactPoint : frontRightGDB.contactPoint, rearLeftGDB, rearRightGDB, true, true, true, groundMotion);
                    }
                }
            }
        } else {
            //Check if we are connected on the front or back.
            hookupRelativePosition.set(vehicle.towedByConnection.hookupCurrentPosition).subtract(vehicle.position).reOrigin(vehicle.orientation);
            if (hookupRelativePosition.z > 0) {
                //Hookup is in front of the vehicle, need to rotate clockwise if wheels are collided, counter-clockwise if free.
                if ((rearLeftGDB.isAirborne || !rearLeftGDB.isReady()) && (rearRightGDB.isAirborne || !rearRightGDB.isReady()) && (rearLeftGDB.isAirborne || !rearLeftGDB.isReady()) && (rearRightGDB.isAirborne || !rearRightGDB.isReady())) {
                    //Ground devices are all free (or just don't exist).  Do rotation to put them on the ground.
                    if (rearLeftGDB.isReady() && rearRightGDB.isReady()) {
                        adjustAnglesMatrix(hookupRelativePosition, rearLeftGDB, rearRightGDB, false, true, true, groundMotion);
                    } else if (frontLeftGDB.isReady() && frontRightGDB.isReady()) {
                        adjustAnglesMatrix(hookupRelativePosition, frontLeftGDB, frontRightGDB, false, true, true, groundMotion);
                    }
                } else {
                    //Ground devices are either collided, or just don't exist.  Do rotation to un-collide them.
                    if ((rearLeftGDB.isCollided || rearRightGDB.isCollided) && rearLeftGDB.isReady() && rearRightGDB.isReady()) {
                        adjustAnglesMatrix(hookupRelativePosition, rearLeftGDB, rearRightGDB, true, true, false, groundMotion);
                    } else if ((frontLeftGDB.isCollided || frontRightGDB.isCollided) && frontLeftGDB.isReady() && frontRightGDB.isReady()) {
                        adjustAnglesMatrix(hookupRelativePosition, frontLeftGDB, frontRightGDB, true, true, false, groundMotion);
                    }
                }
            } else {
                //Hookup is in rear of the vehicle, need to rotate counter-clockwise if wheels are collided, clockwise if free.
                if ((rearLeftGDB.isAirborne || !rearLeftGDB.isReady()) && (rearRightGDB.isAirborne || !rearRightGDB.isReady()) && (rearLeftGDB.isAirborne || !rearLeftGDB.isReady()) && (rearRightGDB.isAirborne || !rearRightGDB.isReady())) {
                    //Ground devices are all free (or just don't exist).  Do rotation to put them on the ground.
                    if (frontLeftGDB.isReady() && frontRightGDB.isReady()) {
                        adjustAnglesMatrix(hookupRelativePosition, frontLeftGDB, frontRightGDB, true, true, true, groundMotion);
                    } else if (rearLeftGDB.isReady() && rearRightGDB.isReady()) {
                        adjustAnglesMatrix(hookupRelativePosition, rearLeftGDB, rearRightGDB, true, true, true, groundMotion);
                    }
                } else {
                    //Ground devices are either collided, or just don't exist.  Do rotation to un-collide them.
                    if ((frontLeftGDB.isCollided || frontRightGDB.isCollided) && frontLeftGDB.isReady() && frontRightGDB.isReady()) {
                        adjustAnglesMatrix(hookupRelativePosition, frontLeftGDB, frontRightGDB, false, true, false, groundMotion);
                    } else if ((rearLeftGDB.isCollided || rearRightGDB.isCollided) && rearLeftGDB.isReady() && rearRightGDB.isReady()) {
                        adjustAnglesMatrix(hookupRelativePosition, rearLeftGDB, rearRightGDB, false, true, false, groundMotion);
                    }
                }
            }
        }
    }

    /**
     * Corrects roll for the GDBs.
     * This amount is determined by checking which GDBs are on the ground, and which are free.
     * Rotation angles are adjusted internally and then groundMotion is modified to level everything out.
     * Actual motion and position are not changed, despite rotation being.
     */
    public void performRollCorrection(Point3D groundMotion) {
        boolean frontLeftGrounded = hasGroundContact(frontLeftGDB);
        boolean frontRightGrounded = hasGroundContact(frontRightGDB);
        boolean rearLeftGrounded = hasGroundContact(rearLeftGDB);
        boolean rearRightGrounded = hasGroundContact(rearRightGDB);

        //Counter-clockwise rotation if both left wheels are free 
        if (!frontLeftGrounded && frontLeftGDB.isReady() && !rearLeftGrounded && rearLeftGDB.isReady()) {
            //Make sure right is grounded or collided on at least one wheel before rotating.
            //This prevents us from doing rotation in the air.
            if (frontRightGrounded) {
                if (rearRightGrounded) {
                    adjustAnglesMatrix(frontRightGDB.contactPoint.x < rearRightGDB.contactPoint.x ? frontRightGDB.contactPoint : rearRightGDB.contactPoint, frontLeftGDB, rearLeftGDB, false, false, true, groundMotion);
                } else {
                    adjustAnglesMatrix(frontRightGDB.contactPoint, frontLeftGDB, rearLeftGDB, false, false, true, groundMotion);
                }
            } else if (rearRightGrounded) {
                adjustAnglesMatrix(rearRightGDB.contactPoint, frontLeftGDB, rearLeftGDB, false, false, true, groundMotion);
            }
        }

        //Clockwise rotation if both right wheels are free
        if (!frontRightGrounded && frontRightGDB.isReady() && !rearRightGrounded && rearRightGDB.isReady()) {
            //Make sure left is grounded or collided on at least one wheel before rotating.
            //This prevents us from doing rotation in the air.
            if (frontLeftGrounded) {
                if (rearLeftGrounded) {
                    adjustAnglesMatrix(frontLeftGDB.contactPoint.x < rearLeftGDB.contactPoint.x ? frontLeftGDB.contactPoint : rearLeftGDB.contactPoint, frontRightGDB, rearRightGDB, true, false, true, groundMotion);
                } else {
                    adjustAnglesMatrix(frontLeftGDB.contactPoint, frontRightGDB, rearRightGDB, true, false, true, groundMotion);
                }
            } else if (rearLeftGrounded) {
                adjustAnglesMatrix(rearLeftGDB.contactPoint, frontRightGDB, rearRightGDB, true, false, true, groundMotion);
            }
        }

        //The above cases handle normal 4-point vehicles.  For those, we need to use opposite corners to ensure we don't over-correct.
        //However, this does not work for vehicles with a mid-wheel layout, or those without mid-wheels entierly.  We check those now.
        if (frontLeftGDB.contactPoint.x == 0 && frontRightGDB.contactPoint.x == 0 && rearLeftGDB.isReady() && rearRightGDB.isReady()) {
            //Only use rear wheels for roll on this vehicle.
            //Counter-clockwise rotation if left wheel is free and right is touching.  Clockwise otherwise.
            if (!rearLeftGrounded && (rearRightGrounded)) {
                adjustAnglesMatrix(rearRightGDB.contactPoint, rearLeftGDB, rearLeftGDB, false, false, true, groundMotion);
            } else if (!rearRightGrounded && (rearLeftGrounded)) {
                adjustAnglesMatrix(rearLeftGDB.contactPoint, rearRightGDB, rearRightGDB, true, false, true, groundMotion);
            }
        } else if (rearLeftGDB.contactPoint.x == 0 && rearRightGDB.contactPoint.x == 0 && frontLeftGDB.isReady() && frontRightGDB.isReady()) {
            //Only use front wheels for roll on this vehicle.
            //Counter-clockwise rotation if left wheel is free and right is touching.  Clockwise otherwise.
            if (!frontLeftGrounded && (frontRightGrounded)) {
                adjustAnglesMatrix(frontRightGDB.contactPoint, frontLeftGDB, frontLeftGDB, false, false, true, groundMotion);
            } else if (!frontRightGrounded && (frontLeftGrounded)) {
                adjustAnglesMatrix(frontLeftGDB.contactPoint, frontRightGDB, frontRightGDB, true, false, true, groundMotion);
            }
        }
    }

    private boolean hasGroundContact(VehicleGroundDeviceBox box) {
        //The ground detection probe also reaches boxes that are still above the surface.
        return box.isGrounded && (vehicle.towedByConnection != null || box.isUsingLiquidBoxes || box.groundClearance <= GROUND_CONTACT_TOLERANCE);
    }

    /**
     * Helper function to adjust angles in a common manner for pitch and roll calculations.
     */
    private void adjustAnglesMatrix(Point3D originPoint, VehicleGroundDeviceBox testBox1, VehicleGroundDeviceBox testBox2, boolean clockwiseRotation, boolean pitch, boolean checkCollisions, Point3D groundMotion) {
        //Get the two box deltas.
        double box1Delta;
        double box2Delta;
        if (pitch) {
            box1Delta = Math.hypot(originPoint.z - testBox1.contactPoint.z, originPoint.y - testBox1.contactPoint.y);
            box2Delta = Math.hypot(originPoint.z - testBox2.contactPoint.z, originPoint.y - testBox2.contactPoint.y);
        } else {
            box1Delta = Math.hypot(originPoint.x - testBox1.contactPoint.x, originPoint.y - testBox1.contactPoint.y);
            box2Delta = Math.hypot(originPoint.x - testBox2.contactPoint.x, originPoint.y - testBox2.contactPoint.y);
        }

        double furthestDelta = Math.max(box1Delta, box2Delta);
        double heightDelta = vehicle.climbSpeedVar.currentValue;
        if (vehicle.towedByConnection == null) {
            double clearance = Math.min(testBox1.groundClearance, testBox2.groundClearance);
            if (clearance > GROUND_CONTACT_TOLERANCE) {
                //Lower to the detected surface without requesting the full climb step.
                heightDelta = Math.min(heightDelta, clearance);
            }
        }
        if (heightDelta <= 0 || furthestDelta < heightDelta) {
            return;
        }

        //Keep the pivot fixed while moving, and keep grounded vehicles in place when stopped.
        boolean holdHorizontalPosition = vehicle.towedByConnection == null
                && vehicle.motion.x == 0 && vehicle.motion.z == 0 && hasGroundedWheelsOrTreads();
        rotatedPivot.set(originPoint).rotate(vehicle.rotation);
        for (int step = 4; step > 0; --step) {
            double angle = Math.toDegrees(Math.asin(heightDelta * (step / 4D) / furthestDelta));
            if (!clockwiseRotation) {
                angle = -angle;
            }

            rotationApplied.angles.set(vehicle.rotation.angles);
            if (pitch) {
                rotationApplied.angles.x += angle;
            } else {
                rotationApplied.angles.z += angle;
            }

            translationApplied.set(originPoint).rotate(rotationApplied).subtract(rotatedPivot).invert().rotate(vehicle.orientation);
            if (holdHorizontalPosition) {
                translationApplied.x = 0;
                translationApplied.z = 0;
            }
            proposedPosition.set(vehicle.position).addScaled(vehicle.motion, vehicle.speedFactor).add(groundMotion).add(translationApplied);
            if (checkCollisions && (!testBox1.canApplyGroundRotation(rotationApplied, proposedPosition)
                    || !testBox2.canApplyGroundRotation(rotationApplied, proposedPosition) || !canApplyBodyRotation())) {
                continue;
            }

            vehicle.rotation.angles.set(rotationApplied.angles);
            groundMotion.add(translationApplied);
            return;
        }
    }

    private boolean canApplyBodyRotation() {
        //On a fast approach, alignment can push the chassis into a riser after the movement check.
        double horizontalTravel = Math.hypot(vehicle.motion.x, vehicle.motion.z) * vehicle.speedFactor;
        if (vehicle.towedByConnection != null || horizontalTravel <= vehicle.climbSpeedVar.currentValue
                || ConfigSystem.settings.general.noclipVehicles.value) {
            return true;
        }

        for (BoundingBox box : vehicle.allCollisionBoxes) {
            if (!box.collidesWithLiquids && box.collisionTypes.contains(CollisionType.BLOCK)) {
                proposedBoxOffset.set(box.globalCenter).subtract(vehicle.position).reOrigin(vehicle.orientation)
                        .rotate(rotationApplied).rotate(vehicle.orientation).add(proposedPosition).subtract(box.globalCenter);
                if (vehicle.world.checkForCollisions(box, proposedBoxOffset, true, false)) {
                    return false;
                }
            }
        }
        return true;
    }
}
