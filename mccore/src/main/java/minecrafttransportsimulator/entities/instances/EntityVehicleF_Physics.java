package minecrafttransportsimulator.entities.instances;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import minecrafttransportsimulator.baseclasses.BoundingBox;
import minecrafttransportsimulator.baseclasses.ColorRGB;
import minecrafttransportsimulator.baseclasses.ComputedVariable;
import minecrafttransportsimulator.baseclasses.Point3D;
import minecrafttransportsimulator.baseclasses.TowingConnection;
import minecrafttransportsimulator.baseclasses.TransformationMatrix;
import minecrafttransportsimulator.entities.components.AEntityB_Existing;
import minecrafttransportsimulator.entities.components.AEntityG_Towable;
import minecrafttransportsimulator.items.instances.ItemVehicle;
import minecrafttransportsimulator.mcinterface.AWrapperWorld;
import minecrafttransportsimulator.mcinterface.IWrapperNBT;
import minecrafttransportsimulator.mcinterface.IWrapperPlayer;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import minecrafttransportsimulator.systems.ConfigSystem;
import minecrafttransportsimulator.systems.FixedWingAimController;
import minecrafttransportsimulator.systems.MouseFlightController;

/**
 * This class adds the final layer of physics calculations on top of the
 * existing entity calculations.  Various control surfaces are present, as
 * well as helper functions and logic for controlling those surfaces.
 * Note that angle variables here should be divided by 10 to get actual angle.
 *
 * @author don_bruce
 */
public class EntityVehicleF_Physics extends AEntityVehicleE_Powered {
    //Aileron.
    public final ComputedVariable aileronInputVar;
    public final ComputedVariable aileronAngleVar;
    public final ComputedVariable aileronTrimVar;
    public final ComputedVariable aileronAreaVar;
    public static final double MAX_AILERON_ANGLE = 25;
    public static final double MAX_AILERON_TRIM = 10;
    public static final double AILERON_DAMPEN_RATE = 0.6;

    //Elevator.
    public final ComputedVariable elevatorInputVar;
    public final ComputedVariable elevatorAngleVar;
    public final ComputedVariable elevatorTrimVar;
    public final ComputedVariable elevatorAreaVar;
    public static final double MAX_ELEVATOR_ANGLE = 25;
    public static final double MAX_ELEVATOR_TRIM = 10;
    public static final double ELEVATOR_LIFT_OFFSET = -2.5;
    public static final double ELEVATOR_DAMPEN_RATE = 0.6;

    //Rudder.
    public final ComputedVariable rudderInputVar;
    public final ComputedVariable rudderAngleVar;
    public final ComputedVariable rudderTrimVar;
    public final ComputedVariable rudderAreaVar;
    public static final double MAX_RUDDER_ANGLE = 45;
    public static final double MAX_RUDDER_TRIM = 10;
    public static final double RUDDER_DAMPEN_RATE = 2.0;
    public static final double RUDDER_DAMPEN_RETURN_RATE = 4.0;

    //Wings/flaps.
    public static final short MAX_FLAP_ANGLE_REFERENCE = 350;
    public final ComputedVariable wingAreaVar;
    public final ComputedVariable wingSpanVar;
    public final ComputedVariable flapDesiredAngleVar;
    public final ComputedVariable flapActualAngleVar;
    
    //Autopilot.
    public final ComputedVariable autopilotValueVar;
    public final ComputedVariable autolevelEnabledVar;
    public final ComputedVariable mouseAimControlVar;
    public final ComputedVariable mouseAimYawVar;
    public final ComputedVariable mouseAimPitchVar;
    public final ComputedVariable mouseAimOverrideVar;
    private final FixedWingAimController mouseAimController = new FixedWingAimController();

    //Open top.
    public final ComputedVariable openTopVar;

    //External state control.
    public boolean turningLeft;
    public boolean turningRight;
    public byte turningCooldown;
    public double airDensity;
    public double seaLevel = ConfigSystem.settings.general.seaLevel.value;
    public int controllerCount;
    public IWrapperPlayer lastController;

    //Internal states.
    public double indicatedSpeed;
    private boolean hasRotors;
    private double trackAngle;
    private double airborneElevatorOffset;
    private final Point3D normalizedVelocityVector = new Point3D();
    private final Point3D verticalVector = new Point3D();
    private final Point3D sideVector = new Point3D();
    private final Point3D hitchPrevOffset = new Point3D();
    private final Point3D hitchCurrentOffset = new Point3D();
    private final Set<AEntityG_Towable<?>> towedEntitiesCheckedForWeights = new HashSet<>();

    //Physics properties
    public final ComputedVariable dragCoefficientVar;
    public final ComputedVariable ballastControlVar;
    public final ComputedVariable ballastVolumeVar;
    public final ComputedVariable waterBallastFactorVar;
    public final ComputedVariable arcadeFlightModeVar;
    public final ComputedVariable blimpSkidSteerVar;
    public final ComputedVariable blimpLevelFactorVar;
    public final ComputedVariable blimpLevelMaxRateVar;
    public static final double BLIMP_LEVEL_SNAP_ANGLE = 0.01;
    public final ComputedVariable gravityFactorVar;
    public final ComputedVariable axleRatioVar;

    //Coefficients.
    private double wingLiftCoeff;
    private double aileronLiftCoeff;
    private double elevatorLiftCoeff;
    private double rudderLiftCoeff;
    private double dragCoeff;

    //Forces.
    private double dragForce;//kg*m/ticks^2
    private double wingForce;//kg*m/ticks^2
    private double aileronForce;//kg*m/ticks^2
    private double elevatorForce;//kg*m/ticks^2
    private double rudderForce;//kg*m/ticks^2
    private double ballastForce;//kg*m/ticks^2
    private double gravitationalForce;//kg*m/ticks^2
    private final Point3D thrustForce = new Point3D();//kg*m/ticks^2
    private double thrustForceValue;
    private final Point3D towingThrustForce = new Point3D();//kg*m/ticks^2
    private final Point3D totalForce = new Point3D();//kg*m/ticks^2

    //Torques.
    private double momentRoll;//kg*m^2
    private double momentPitch;//kg*m^2
    private double momentYaw;//kg*m^2
    private double aileronTorque;//kg*m^2/ticks^2
    private double elevatorTorque;//kg*m^2/ticks^2
    private double rudderTorque;//kg*m^2/ticks^2
    private final Point3D thrustTorque = new Point3D();//kg*m^2/ticks^2
    private final Point3D totalTorque = new Point3D();//kg*m^2/ticks^2
    private final Point3D rotorRotation = new Point3D();//degrees
    /**World-space angular momentum for free fixed-wing flight, in kg*m^2/tick.**/
    private final Point3D angularMomentum = new Point3D();
    private final Point3D localAngularVelocity = new Point3D();
    private final Point3D rotationalDamping = new Point3D();
    private final Point3D controlAcceleration = new Point3D();
    private final Point3D flightPathForward = new Point3D();
    private final Point3D flightPathDirection = new Point3D();
    private final Point3D flightPathTangent = new Point3D();
    private static final double MIN_FLIGHT_PATH_SPEED = 8.0; //Observed blocks per second.
    private static final double MAX_TURN_RATE = 1.5; //Degrees per tick.
    private static final double TURN_REFERENCE_SPEED = 8.0; //Motion units per tick.
    private static final double MAX_TURN_SPEED_PENALTY = 0.25;
    private static final double MAX_ROLL_RATE = 2.5;
    //The pre-stall lift curve reaches its peak at 15 degrees.
    private static final double LIFT_CURVE_SLOPE = 90D / 15D;
    private static final double MAX_LIFT_RESPONSE = 0.4D;
    private static final double FLIGHT_PATH_RESPONSE = 0.25;
    private static final double FREE_FLIGHT_PATH_ANGLE = 5.0;

    public EntityVehicleF_Physics(AWrapperWorld world, IWrapperPlayer placingPlayer, ItemVehicle item, IWrapperNBT data) {
        super(world, placingPlayer, item, data);
        if (data != null) {
            angularMomentum.set(data.getPoint3d("angularMomentum"));
        }
        addVariable(this.aileronInputVar = new ComputedVariable(this, "input_aileron", data));
        addVariable(this.aileronAngleVar = new ComputedVariable(this, "aileron", data));
        addVariable(this.aileronTrimVar = new ComputedVariable(this, "trim_aileron", data));
        addVariable(this.aileronAreaVar = new ComputedVariable(this, "aileronArea"));

        addVariable(this.elevatorInputVar = new ComputedVariable(this, "input_elevator", data));
        addVariable(this.elevatorAngleVar = new ComputedVariable(this, "elevator", data));
        addVariable(this.elevatorTrimVar = new ComputedVariable(this, "trim_elevator", data));
        addVariable(this.elevatorAreaVar = new ComputedVariable(this, "elevatorArea"));

        addVariable(this.rudderInputVar = new ComputedVariable(this, "input_rudder", data));
        addVariable(this.rudderAngleVar = new ComputedVariable(this, "rudder", data));
        addVariable(this.rudderTrimVar = new ComputedVariable(this, "trim_rudder", data));
        addVariable(this.rudderAreaVar = new ComputedVariable(this, "rudderArea"));

        addVariable(this.wingAreaVar = new ComputedVariable(this, "wingArea"));
        addVariable(this.wingSpanVar = new ComputedVariable(this, "wingSpan"));
        addVariable(this.flapDesiredAngleVar = new ComputedVariable(this, "flaps_setpoint", data));
        addVariable(this.flapActualAngleVar = new ComputedVariable(this, "flaps_actual", data));

        addVariable(this.autopilotValueVar = new ComputedVariable(this, "autopilot", data));
        addVariable(this.autolevelEnabledVar = new ComputedVariable(this, "auto_level", data));
        addVariable(this.mouseAimControlVar = new ComputedVariable(this, "mouse_aim_control", data));
        addVariable(this.mouseAimYawVar = new ComputedVariable(this, "mouse_aim_yaw", data));
        addVariable(this.mouseAimPitchVar = new ComputedVariable(this, "mouse_aim_pitch", data));
        addVariable(this.mouseAimOverrideVar = new ComputedVariable(this, "mouse_aim_override", data));
        addVariable(this.openTopVar = new ComputedVariable(this, "hasOpenTop", data));

        addVariable(this.dragCoefficientVar = new ComputedVariable(this, "dragCoefficient"));
        addVariable(this.ballastControlVar = new ComputedVariable(this, "ballastControl", data));
        addVariable(this.ballastVolumeVar = new ComputedVariable(this, "ballastVolume"));
        addVariable(this.waterBallastFactorVar = new ComputedVariable(this, "waterBallastFactor"));
        addVariable(this.arcadeFlightModeVar = new ComputedVariable(this, "arcadeFlightMode"));
        addVariable(this.blimpSkidSteerVar = new ComputedVariable(this, "blimpSkidSteer"));
        addVariable(this.blimpLevelFactorVar = new ComputedVariable(this, "blimpLevelFactor"));
        addVariable(this.blimpLevelMaxRateVar = new ComputedVariable(this, "blimpLevelMaxRate"));
        addVariable(this.gravityFactorVar = new ComputedVariable(this, "gravityFactor"));
        addVariable(this.axleRatioVar = new ComputedVariable(this, "axleRatio"));
    }

    @Override
    public void update() {
        super.update();
        world.beginProfiling("VehicleF_Level", true);
        indicatedSpeed = axialVelocity * speedFactor * 20;

        //Refresh instrument readings after movement and collision corrections.
        updateAirflowVectors();
        //Ground correction and collision handling may have cancelled the physical rotation.
        if (!groundDeviceCollective.isAirborne() || rotation.angles.isZero()) {
            angularMomentum.set(0, 0, 0);
        }
        if (!world.isClient() && controllerCount == 0 && mouseAimControlVar.isActive) {
            mouseAimControlVar.setActive(false, true);
        }
        world.endProfiling();
    }

    private void updateAirflowVectors() {
        verticalVector.set(0D, 1D, 0D).rotate(orientation);
        normalizedVelocityVector.set(motion).normalize();
        sideVector.set(1D, 0D, 0D).rotate(orientation);
    }

    @Override
    public boolean requiresDeltaUpdates() {
        return true;
    }

    @Override
    public double getMass() {
        //Need to use a list here to make sure we don't end up with infinite recursion due to bad trailer linkings.
        //This could lock up a world if not detected!
        double combinedMass = super.getMass();
        if (!towingConnections.isEmpty()) {
            AEntityG_Towable<?> towedEntity;
            for (TowingConnection connection : towingConnections) {
                //Only check once per base entity.
                towedEntity = connection.towedVehicle;
                if (towedEntitiesCheckedForWeights.contains(towedEntity)) {
                    InterfaceManager.coreInterface.logError("Infinite loop detected on weight checking code!  Is a trailer towing the thing that's towing it?");
                    break;
                } else {
                    towedEntitiesCheckedForWeights.add(towedEntity);
                    combinedMass += towedEntity.getMass();
                    towedEntitiesCheckedForWeights.clear();
                }
            }
        }
        return combinedMass;
    }

    @Override
    protected double getSteeringAngle() {
        return -rudderInputVar.currentValue / (float) MAX_RUDDER_ANGLE;
    }

    @Override
    protected void addToSteeringAngle(double degrees) {
        //Invert the degrees, as rudder is inverted from normal steering.
        double delta;
        if (rudderInputVar.currentValue - degrees > MAX_RUDDER_ANGLE) {
            delta = MAX_RUDDER_ANGLE - rudderInputVar.currentValue;
        } else if (rudderInputVar.currentValue - degrees < -MAX_RUDDER_ANGLE) {
            delta = -MAX_RUDDER_ANGLE - rudderInputVar.currentValue;
        } else {
            delta = -degrees;
        }
        rudderInputVar.adjustBy(delta, true);
    }

    @Override
    public void setVariableDefaults() {
        super.setVariableDefaults();
        boolean localMouseAim = world.isClient() && MouseFlightController.isControlling(this) && !MouseFlightController.isHelicopter;
        IWrapperPlayer clientPlayer = world.isClient() && controllerCount > 0 ? InterfaceManager.clientInterface.getClientPlayer() : null;
        AEntityB_Existing ridingEntity = clientPlayer != null ? clientPlayer.getEntityRiding() : null;
        boolean localPilot = ridingEntity instanceof PartSeat && ((PartSeat) ridingEntity).vehicleOn == this
                && ((PartSeat) ridingEntity).placementDefinition.isController;
        if (localPilot) {
            //An old mode echo must not reactivate mouse steering after a local
            //switch to keyboard/joystick control or to the helicopter instructor.
            mouseAimControlVar.setTo(MouseFlightController.isControlling(this) ? (MouseFlightController.isHelicopter ? 1 : 2) : 0, false);
        }
        if (controllerCount > 0 && (localMouseAim || !localPilot && mouseAimControlVar.currentValue == 2)) {
            //Use fresh local target state for the controlling client; echoed target
            //packets must not rewind its aim.  The server closes the same loop locally.
            mouseAimController.update(this, localMouseAim ? MouseFlightController.getAimYaw() : mouseAimYawVar.currentValue,
                    localMouseAim ? MouseFlightController.getAimPitch() : mouseAimPitchVar.currentValue,
                    localMouseAim ? MouseFlightController.getOverrideAxes() : (int) mouseAimOverrideVar.currentValue);
        } else {
            mouseAimController.reset();
        }
        aileronAreaVar.setTo(definition.motorized.aileronArea, false);
        aileronAngleVar.setTo(aileronInputVar.currentValue, false);
        elevatorAngleVar.setTo(elevatorInputVar.currentValue, false);
        elevatorAreaVar.setTo(definition.motorized.elevatorArea, false);
        rudderAngleVar.setTo(rudderInputVar.currentValue, false);
        rudderAreaVar.setTo(definition.motorized.rudderArea, false);

        wingAreaVar.setTo(definition.motorized.wingArea + definition.motorized.wingArea * 0.15F * flapActualAngleVar.currentValue / MAX_FLAP_ANGLE_REFERENCE, false);
        wingSpanVar.setTo(definition.motorized.wingSpan, false);
        //Run flap defaults after wings.  This lets wings get the last-state value, which might have been modified post-default-value setting.
        if (definition.motorized.flapNotches != null && !definition.motorized.flapNotches.isEmpty()) {
            if (flapActualAngleVar.currentValue < flapDesiredAngleVar.currentValue) {
                flapActualAngleVar.setTo(flapActualAngleVar.currentValue + definition.motorized.flapSpeed, false);
            } else if (flapActualAngleVar.currentValue > flapDesiredAngleVar.currentValue) {
                flapActualAngleVar.setTo(flapActualAngleVar.currentValue - definition.motorized.flapSpeed, false);
            }
            if (Math.abs(flapActualAngleVar.currentValue - flapDesiredAngleVar.currentValue) < definition.motorized.flapSpeed) {
                flapActualAngleVar.setTo(flapDesiredAngleVar.currentValue, false);
            }
        }
        openTopVar.setActive(definition.motorized.hasOpenTop, false);

        dragCoefficientVar.setTo(definition.motorized.dragCoefficient, false);
        ballastControlVar.setTo(elevatorInputVar.currentValue, false);
        ballastVolumeVar.setTo(definition.motorized.ballastVolume, false);
        waterBallastFactorVar.setTo(definition.motorized.waterBallastFactor, false);
        arcadeFlightModeVar.setTo(definition.motorized.arcadeFlightMode, false);
        blimpSkidSteerVar.setTo(definition.motorized.blimpSkidSteer, false);
        blimpLevelFactorVar.setTo(definition.motorized.blimpLevelFactor, false);
        blimpLevelMaxRateVar.setTo(definition.motorized.blimpLevelMaxRate, false);
        if (definition.motorized.gravityFactor != 0) {
            gravityFactorVar.setTo(definition.motorized.gravityFactor,false);
        } else if (!definition.motorized.isAircraft) {
            gravityFactorVar.setTo(ConfigSystem.settings.general.gravityFactor.value,false);
        } else {
            gravityFactorVar.setTo(1,false);
        }
        axleRatioVar.setTo(definition.motorized.axleRatio, false);
    }

    @Override
    protected void getForcesAndMotions() {
        //Get engine thrust force contributions.  This happens for all vehicles, towed or not.
        //The only exception are mounted towed vehicles, which are static.
        hasRotors = false;
        thrustForce.set(0, 0, 0);
        thrustTorque.set(0, 0, 0);
        rotorRotation.set(0, 0, 0);
        thrustForceValue = 0;
        if (towedByConnection == null || !towedByConnection.hitchConnection.mounted) {
            for (APart part : allParts) {
                if (part instanceof PartEngine) {
                    thrustForceValue += ((PartEngine) part).addToForceOutput(thrustForce, thrustTorque);
                } else if (part instanceof PartPropeller) {
                    PartPropeller propeller = (PartPropeller) part;
                    thrustForceValue += propeller.addToForceOutput(thrustForce, thrustTorque);
                    if (propeller.definition.propeller.isRotor && groundDeviceCollective.isAirborne()) {
                        hasRotors = true;
                        if (controllerCount > 0 && mouseAimControlVar.isActive) {
                            //Mouse aim has its own attitude controller, so legacy auto-level
                            //and auto-hover must not reinterpret the cyclic commands.
                            rotorRotation.set(-5D * elevatorAngleVar.currentValue / MAX_ELEVATOR_ANGLE, -5D * rudderAngleVar.currentValue / MAX_RUDDER_ANGLE, 5D * aileronAngleVar.currentValue / MAX_AILERON_ANGLE);
                        } else {
                            if (!autopilotValueVar.isActive && autolevelEnabledVar.isActive) {
                                rotorRotation.set((-(elevatorAngleVar.currentValue + elevatorTrimVar.currentValue) - orientation.angles.x) / MAX_ELEVATOR_ANGLE, -5D * rudderAngleVar.currentValue / MAX_RUDDER_ANGLE, ((aileronAngleVar.currentValue + aileronTrimVar.currentValue) - orientation.angles.z) / MAX_AILERON_ANGLE);
                            } else if (!autopilotValueVar.isActive) {
                                rotorRotation.set(-5D * elevatorAngleVar.currentValue / MAX_ELEVATOR_ANGLE, -5D * rudderAngleVar.currentValue / MAX_RUDDER_ANGLE, 5D * aileronAngleVar.currentValue / MAX_AILERON_ANGLE);
                            } else {
                                if (orientation.angles.x < -1) {
                                    rotorRotation.x = 1;
                                } else if (orientation.angles.x > 1) {
                                    rotorRotation.x = -1;
                                } else {
                                    rotorRotation.x = -orientation.angles.x;
                                }
                                if (orientation.angles.z < -1) {
                                    rotorRotation.z = 1;
                                } else if (orientation.angles.z > 1) {
                                    rotorRotation.z = -1;
                                } else {
                                    rotorRotation.z = -orientation.angles.z;
                                }
                                rotorRotation.y = -5D * rudderAngleVar.currentValue / MAX_RUDDER_ANGLE;
                            }
                        }
                        //Utilize control surface areas to increase or decrease factors for helicopter behaviors.
                        rotorRotation.x *= (1 + elevatorAreaVar.currentValue);
                        rotorRotation.y *= (1 + rudderAreaVar.currentValue);
                        rotorRotation.z *= (1 + aileronAreaVar.currentValue);
                    }
                }
            }
        }

        boolean fixedWing = definition.motorized.isAircraft && !definition.motorized.isBlimp && !hasRotors;
        boolean useAngularInertia = fixedWing && towedByConnection == null && groundDeviceCollective.isAirborne();
        if (!useAngularInertia) {
            angularMomentum.set(0, 0, 0);
            rotationalDamping.set(0, 0, 0);
            controlAcceleration.set(0, 0, 0);
        }

        //If we are free, do normal updates.  But if we are towed by a vehicle, do trailer forces instead.
        //This prevents trailers from behaving badly and flinging themselves into the abyss.
        if (towedByConnection == null) {
            //Set moments and air density.
            airDensity = 1.225 * Math.pow(2, -(position.y-seaLevel) / (500D * world.getMaxHeight() / 256D));
            momentRoll = definition.motorized.emptyMass * (1.5F + fuelTank.getFluidLevel() / 10000F);
            momentPitch = 2D * currentMass;
            momentYaw = 3D * currentMass;
            if (useAngularInertia) {
                //Estimate the mass distribution from the span and fuselage length.
                //Retain the legacy lower bounds for aircraft with incomplete geometry.
                double spanInertia = currentMass * wingSpanVar.currentValue * wingSpanVar.currentValue / 12D;
                double lengthInertia = currentMass * definition.motorized.tailDistance * definition.motorized.tailDistance / 3D;
                momentRoll = Math.max(momentRoll, spanInertia);
                momentPitch = Math.max(momentPitch, lengthInertia);
                momentYaw = Math.max(momentYaw, spanInertia + lengthInertia);
            }

            //If we are towing any non-mounted vehicles, get their thrust contributions as well.
            double towedThrust = getRecursiveTowingThrust();
            if (towedThrust != 0) {
                towingThrustForce.set(0, 0, towedThrust).rotate(orientation);
                thrustForce.add(towingThrustForce);
            }

            //At spawn or after an external motion change the previous tick's
            //instrument vectors may not describe the current airflow.
            if (useAngularInertia) {
                updateAirflowVectors();
            }
            trackAngle = -Math.toDegrees(Math.asin(verticalVector.dotProduct(normalizedVelocityVector, true)));

            //Remove pitch and roll torque if we aren't supposed to use it.
            if (!definition.motorized.hasThrustVectoring) {
                thrustTorque.x = 0;
                thrustTorque.z = 0;
            }

            //Set blimp-specific states before calculating forces.
            if (definition.motorized.isBlimp) {
                //If we have the brake pressed at a slow speed, stop the blimp.
                //This is needed to prevent runaway blimps.
                if (Math.hypot(motion.x, motion.z) < 0.15 && (brakeVar.isActive || parkingBrakeVar.isActive)) {
                    motion.x = 0;
                    motion.z = 0;
                    thrustForce.set(0D, 0D, 0D);
                    thrustTorque.set(0D, 0D, 0D);
                }
            }

            //Get the lift coefficients and states for control surfaces.
            double yawAngleDelta = Math.toDegrees(Math.asin(sideVector.dotProduct(normalizedVelocityVector, true)));
            double maxWingLift = 2 + flapActualAngleVar.currentValue / MAX_FLAP_ANGLE_REFERENCE;
            double axialPressure = 0.5D * airDensity * axialVelocity * axialVelocity;
            double dynamicPressure = 0.5D * airDensity * velocity * velocity;
            double peakWingForce = axialPressure * wingAreaVar.currentValue * maxWingLift;
            gravitationalForce = !ballastVolumeVar.isActive || outOfHealth ? currentMass * 0.0245D * gravityFactorVar.currentValue : 0;
            //Prepare the airborne incidence during the takeoff roll as well.
            //The instructor needs it on the first tick after ground contact ends.
            if (fixedWing) {
                airborneElevatorOffset = getLevelFlightOffset(peakWingForce, gravitationalForce);
            }
            double elevatorOffset = useAngularInertia ? airborneElevatorOffset : ELEVATOR_LIFT_OFFSET;
            wingLiftCoeff = getLiftCoeff(trackAngle, maxWingLift);
            aileronLiftCoeff = getLiftCoeff((aileronAngleVar.currentValue + aileronTrimVar.currentValue), 2);
            elevatorLiftCoeff = getLiftCoeff(elevatorOffset + trackAngle - (elevatorAngleVar.currentValue + elevatorTrimVar.currentValue), 2);
            rudderLiftCoeff = getLiftCoeff(yawAngleDelta - (rudderAngleVar.currentValue + rudderTrimVar.currentValue), 2);

            //Get the drag coefficient and force.
            if (definition.motorized.isBlimp) {
                dragCoeff = 0.004F * Math.pow(Math.abs(yawAngleDelta), 2) + dragCoefficientVar.currentValue;
            } else if (definition.motorized.isAircraft) {
                //Aircraft are 0.03 by default, or whatever is specified.
                dragCoeff = 0.0004F * Math.pow(trackAngle, 2) + dragCoefficientVar.currentValue;
            } else {
                dragCoeff = dragCoefficientVar.currentValue;
                //If we aren't an aircraft, check for grounded ground devices.
                //If we don't have any grounded ground devices, assume we are in the air or in water.
                //This results in an increase in drag due to poor airflow.
                if (groundDeviceCollective.groundedGroundDevices.isEmpty()) {
                    dragCoeff *= 3D;
                }
            }
            if (definition.motorized.crossSectionalArea > 0) {
                dragForce = dynamicPressure * definition.motorized.crossSectionalArea * dragCoeff;
            } else if (wingSpanVar.currentValue > 0) {
                dragForce = dynamicPressure * wingAreaVar.currentValue * (dragCoeff + wingLiftCoeff * wingLiftCoeff / (Math.PI * wingSpanVar.currentValue * wingSpanVar.currentValue / wingAreaVar.currentValue * 0.8));
            } else {
                dragForce = dynamicPressure * 5.0F * dragCoeff;
            }

            if (useAngularInertia && dragForce > 0) {
                dragForce = getDragImpulse(dragForce, currentMass * velocity);
            }

            //Get ballast force.
            if (ballastVolumeVar.currentValue > 0) {
                //Ballast gets less effective at applying positive lift at higher altitudes.
                //This prevents blimps from ascending into space.
                //Also take into account motionY, as we should provide less force if we are already going in the same direction.
                if (ballastControlVar.currentValue < 0) {
                    ballastForce = airDensity * ballastVolumeVar.currentValue * -ballastControlVar.currentValue / 10D;
                } else if (ballastControlVar.currentValue > 0) {
                    ballastForce = 1.225 * ballastVolumeVar.currentValue * -ballastControlVar.currentValue / 10D;
                } else if (motion.y < -0.15 || motion.y > 0.15) {
                    ballastForce = 1.225 * ballastVolumeVar.currentValue * 10D * -motion.y;
                } else {
                    ballastForce = 0;
                    motion.y = 0;
                }
                if (motion.y * ballastForce != 0) {
                    ballastForce /= Math.pow(1 + Math.abs(motion.y), 2);
                }
            }

            //Get all other forces.
            wingForce = axialPressure * wingAreaVar.currentValue * wingLiftCoeff;
            //Helicopters have rotors and shouldn't do control surface calculations.
            if (hasRotors) {
                aileronForce = 0;
                elevatorForce = 0;
                rudderForce = 0;
            } else {
                aileronForce = axialPressure * aileronAreaVar.currentValue * aileronLiftCoeff;
                elevatorForce = axialPressure * elevatorAreaVar.currentValue * elevatorLiftCoeff;
                rudderForce = axialPressure * rudderAreaVar.currentValue * rudderLiftCoeff;
            }

            //Get torques.  Point for ailerons is 0.75% to the edge of the wing.
            aileronTorque = aileronForce * wingSpanVar.currentValue * 0.5F * 0.75F;
            elevatorTorque = elevatorForce * definition.motorized.tailDistance;
            rudderTorque = rudderForce * definition.motorized.tailDistance;

            //Keep the legacy low-torque cutoff outside free fixed-wing flight.
            //An airborne aircraft must retain small torques: discarding them makes
            //the aim controller repeatedly cross a discontinuity and jerk the nose.
            if (!useAngularInertia && Math.abs(elevatorTorque) < 2D * currentMass / 400D) {
                elevatorTorque = 0;
            }

            //Do more blimp-specific things for the forces.
            if (definition.motorized.isBlimp) {
                //Roll and pitch are applied only if we aren't level.
                //This only happens if we fall out of the sky and land on the ground and tilt.
                if (orientation.angles.z > 0) {
                    aileronTorque = -Math.min(0.5F, orientation.angles.z) * currentMass / 100;
                } else if (orientation.angles.z < 0) {
                    aileronTorque = -Math.max(-0.5F, orientation.angles.z) * currentMass / 100;
                } else {
                    aileronTorque = 0;
                }
                if (orientation.angles.x > 0) {
                    elevatorTorque = -Math.min(0.5F, orientation.angles.x) * currentMass / 100;
                } else if (orientation.angles.x < 0) {
                    elevatorTorque = -Math.max(-0.5F, orientation.angles.x) * currentMass / 100;
                } else {
                    elevatorTorque = 0;
                }

                //If we are turning with the rudder, don't let us heel out of line easily.
                //Rudder force should be minimal for blimps due to their moment of inertia.
                if (rudderTorque * rudderAngleVar.currentValue > 0) {
                    rudderTorque = 0;
                }
            }

            //As a special case, if the vehicle is a stalled plane, add a forwards pitch to allow the plane to right itself.
            //This is needed to prevent the plane from getting stuck in a vertical position and crashing.
            if (wingAreaVar.currentValue > 0 && trackAngle > 40 && orientation.angles.x < 45 && motion.y < -0.1 && groundDeviceCollective.isAirborne()) {
                elevatorTorque += 100;
            }

            //If we are dead, don't apply forces.
            if (outOfHealth) {
                wingForce = 0;
                elevatorForce = 0;
                aileronForce = 0;
                rudderForce = 0;
                elevatorTorque = 0;
                aileronTorque = 0;
                rudderTorque = 0;
                ballastForce = 0;
            }

            if (waterBallastFactorVar.isActive && world.isBlockLiquid(position)) {
                gravitationalForce -= gravitationalForce * waterBallastFactorVar.currentValue;
                elevatorTorque = -orientation.angles.x * 2;
                aileronTorque = -orientation.angles.z * 2;
            }

            //Add all forces to the main force matrix and apply them.
            boolean aboveFlightCeiling = ConfigSystem.settings.general.maxFlightHeight.value > 0 && position.y > ConfigSystem.settings.general.maxFlightHeight.value;
            if (aboveFlightCeiling) {
                wingForce = 0;
                thrustForce.y = 0;
            }
            totalForce.set(0D, wingForce - elevatorForce, 0D).rotate(orientation);
            totalForce.add(thrustForce);
            totalForce.addScaled(normalizedVelocityVector, -dragForce);
            totalForce.y += ballastForce - gravitationalForce;
            boolean liftEnabled = useAngularInertia && !aboveFlightCeiling && !outOfHealth && wingAreaVar.currentValue > 0;
            if (liftEnabled) {
                limitLiftResponse(totalForce, verticalVector, normalizedVelocityVector, peakWingForce, currentMass * velocity);
            }
            motion.addScaled(totalForce, 1 / currentMass);

            //Add all torques to the main torque matrix and apply them.
            totalTorque.set(elevatorTorque, rudderTorque, aileronTorque).add(thrustTorque).scale(180D / Math.PI);
            totalTorque.x /= momentPitch;
            totalTorque.y /= momentYaw;
            totalTorque.z /= momentRoll;

            if (useAngularInertia) {
                //Torque / inertia is angular acceleration, not a per-tick rotation.
                //Transport momentum through world space so combined pitch, yaw, and
                //roll do not silently change its axis as the aircraft rotates.
                localAngularVelocity.set(angularMomentum).reOrigin(orientation).scale(180D / Math.PI);
                localAngularVelocity.x /= momentPitch;
                localAngularVelocity.y /= momentYaw;
                localAngularVelocity.z /= momentRoll;

                //Rotation changes the airflow at each surface by rate * arm.
                //The lift-curve slope at neutral is 12 per radian, giving damping
                //proportional to airspeed rather than an artificial extra inertia.
                double controlPressure = 2D * LIFT_CURVE_SLOPE * axialPressure;
                double damping = controlPressure / Math.max(0.1D, axialVelocity);
                double tailArmSquared = definition.motorized.tailDistance * definition.motorized.tailDistance;
                double rollArm = wingSpanVar.currentValue * 0.5D * 0.75D;
                double rollDampingArea = Math.max(wingAreaVar.currentValue * wingSpanVar.currentValue * wingSpanVar.currentValue / 12D,
                        aileronAreaVar.currentValue * rollArm * rollArm);
                rotationalDamping.set(damping * Math.max(0, elevatorAreaVar.currentValue) * tailArmSquared / momentPitch,
                        damping * Math.max(0, rudderAreaVar.currentValue) * tailArmSquared / momentYaw,
                        damping * Math.max(0, rollDampingArea) / momentRoll);
                if (mouseAimControlVar.currentValue == 2 && controllerCount > 0) {
                    double settlingDamping = mouseAimController.getSettlingDamping();
                    rotationalDamping.x += settlingDamping;
                    rotationalDamping.y += settlingDamping;
                }
                double tailArm = Math.abs(definition.motorized.tailDistance);
                controlAcceleration.set(controlPressure * Math.max(0, elevatorAreaVar.currentValue) * tailArm / momentPitch,
                        controlPressure * Math.max(0, rudderAreaVar.currentValue) * tailArm / momentYaw,
                        controlPressure * Math.max(0, aileronAreaVar.currentValue) * Math.abs(rollArm) / momentRoll);
                //Treat damping and the tail's restoring moment implicitly.  The
                //latter changes as the nose rotates relative to the airflow during
                //this tick; leaving it explicit makes high-speed flight numerically stiff.
                totalTorque.x = (localAngularVelocity.x + totalTorque.x) / (1D + rotationalDamping.x + controlAcceleration.x);
                totalTorque.y = (localAngularVelocity.y + totalTorque.y) / (1D + rotationalDamping.y + controlAcceleration.y);
                totalTorque.z = (localAngularVelocity.z + totalTorque.z) / (1D + rotationalDamping.z);
            } else if (fixedWing) {
                //Grounded aircraft retain the existing force response; contact
                //correction must not become persistent airborne angular momentum.
                double rollArm = wingSpanVar.currentValue * 0.5D * 0.75D;
                totalTorque.x /= (1D + axialPressure * elevatorAreaVar.currentValue * definition.motorized.tailDistance * definition.motorized.tailDistance * 4D / momentPitch);
                totalTorque.y /= (1D + axialPressure * rudderAreaVar.currentValue * definition.motorized.tailDistance * definition.motorized.tailDistance * 4D / momentYaw);
                totalTorque.z /= (1D + axialPressure * aileronAreaVar.currentValue * rollArm * rollArm * 4D / momentRoll);
            }

            //If we have skid-steer, yaw directly off the rudder.  This doesn't depend on airspeed, so it lets us turn in place.
            if (blimpSkidSteerVar.isActive && !outOfHealth) {
                totalTorque.y -= blimpSkidSteerVar.currentValue * (rudderAngleVar.currentValue + rudderTrimVar.currentValue) / MAX_RUDDER_ANGLE;
            }

            //If we have levelling, ease pitch and roll back to level while airborne.
            //Like skid-steer, this doesn't need airflow over the control surfaces.
            //Clamp the factor to 0-1 so a pack can't make us overshoot past level.
            double levelFactor = Math.max(0, Math.min(1, blimpLevelFactorVar.currentValue));
            if (levelFactor > 0 && !outOfHealth && groundDeviceCollective.groundedGroundDevices.isEmpty()) {
                totalTorque.x -= getLevelCorrection(orientation.angles.x, levelFactor);
                totalTorque.z -= getLevelCorrection(orientation.angles.z, levelFactor);
            }
            rotation.angles.set(totalTorque).add(rotorRotation);
            if (useAngularInertia) {
                double speed = motion.length();
                double turnLimit = getFixedWingTurnRateLimit(speed);
                boolean inFlight = !outOfHealth && speed * speedFactor * 20D >= MIN_FLIGHT_PATH_SPEED;
                if (inFlight) {
                    limitFixedWingTurnRate(rotation.angles, Math.toDegrees(turnLimit));
                }
                angularMomentum.set(rotation.angles).scale(Math.PI / 180D);
                angularMomentum.x *= momentPitch;
                angularMomentum.y *= momentYaw;
                angularMomentum.z *= momentRoll;
                angularMomentum.rotate(orientation);

                //Apply the rotation vector as one axis-angle rotation.  Sequential
                //Euler rotations would introduce an extra pitch during banked yaw.
                double angle = rotation.angles.length();
                if (angle > 0) {
                    localAngularVelocity.set(rotation.angles).scale(1D / angle);
                    rotation.setToAxisAngle(localAngularVelocity, angle).convertToAngles();
                } else {
                    rotation.setToZero();
                }
                //Use total airspeed for recovery from a sideslip. Axial speed
                //can be zero even when there is enough speed to fly once aligned.
                if (inFlight && liftEnabled && dynamicPressure * wingAreaVar.currentValue * maxWingLift >= gravitationalForce) {
                    updateFixedWingFlightPath(speed, turnLimit);
                }
            }
        } else if (!lockedOnRoad) {
            towedByConnection.hookupPriorPosition.set(towedByConnection.hookupCurrentPosition);

            //If we are a trailer that is mounted, just orient the vehicle to the exact position of the trailer connection.
            //Otherwise, do is relative to the vehicle orientations.
            if (towedByConnection.hitchConnection.mounted || towedByConnection.hitchConnection.restricted) {
                rotation.set(towedByConnection.towingEntity.orientation);
                if (towedByConnection.hitchConnection.rot != null) {
                    rotation.multiply(towedByConnection.hitchConnection.rot);
                }
                if (towedByConnection.hookupConnection.rot != null) {
                    rotation.multiply(towedByConnection.hookupConnection.rot);
                }
                if (towedByConnection.hitchConnection.restricted) {
                    rotation.angles.x = orientation.angles.x;
                    rotation.angles.z = orientation.angles.z;
                    rotation.updateToAngles();
                }
                towedByConnection.hookupCurrentPosition.set(towedByConnection.hookupConnection.pos).multiply(towedByConnection.towedEntity.scale).rotate(rotation).add(towedByConnection.towedEntity.position);
            } else if (!towedByConnection.hitchPriorPosition.isZero()) {//Can't update on the first tick.
                //Need to apply both motion to move the trailer, and yaw to adjust the trailer's angle relative to the truck.
                //Yaw is applied based on the current and next position of the truck's hookup.
                //Motion is applied after yaw corrections to ensure the trailer follows the truck.
                //Start by getting the hitch offsets.  We save the current offset as we'll change it for angle calculations.
                //For these offsets, we want them to be local to our coordinates, as that is what system we will need to apply yaw in.
                if (towedByConnection.hookupConnection.pos.x != 0) {
                    //Need to offset reference point to account for offset hookup location relative to center-line.
                    hitchPrevOffset.set(-towedByConnection.hookupConnection.pos.x, 0, 0).rotate(prevOrientation);
                    hitchCurrentOffset.set(-towedByConnection.hookupConnection.pos.x, 0, 0).rotate(orientation);

                    hitchPrevOffset.add(towedByConnection.hitchPriorPosition).subtract(prevPosition);
                    hitchCurrentOffset.add(towedByConnection.hitchCurrentPosition).subtract(position);
                } else {
                    hitchPrevOffset.set(towedByConnection.hitchPriorPosition).subtract(prevPosition);
                    hitchCurrentOffset.set(towedByConnection.hitchCurrentPosition).subtract(position);
                }

                //Calculate how much yaw we need to apply to rotate ourselves to match the hitch point.
                hitchPrevOffset.y = 0;
                hitchCurrentOffset.y = 0;
                hitchPrevOffset.normalize();
                hitchCurrentOffset.normalize();
                double rotationDelta = Math.toDegrees(Math.acos(hitchPrevOffset.dotProduct(hitchCurrentOffset, true)));
                if (hitchPrevOffset.crossProduct(hitchCurrentOffset).y < 0) {
                    rotationDelta = -rotationDelta;
                }
                rotation.angles.set(0, rotationDelta, 0);
                rotation.updateToAngles();

                //Update hookup position now that rotation is current.
                towedByConnection.hookupCurrentPosition.set(towedByConnection.hookupConnection.pos).multiply(towedByConnection.towedEntity.scale).rotate(towedByConnection.towedEntity.orientation).rotate(rotation).add(towedByConnection.towedEntity.position);
            }
            //Now get positional delta.  This assumes perfectly-aligned orientation.
            motion.set(towedByConnection.hitchCurrentPosition).subtract(towedByConnection.hookupCurrentPosition).scale(1 / speedFactor);
        } else {
            //Towed vehicle on a road with towing vehicle.  Just use same deltas.
            motion.set(towedByConnection.towingVehicle.motion);
            rotation.angles.set(0, 0, 0);
        }
    }

    @Override
    protected void adjustControlSurfaces() {
        if (!definition.motorized.isAircraft && autopilotValueVar.isActive) {
            //Car, do cruise control.
            if (indicatedSpeed < autopilotValueVar.currentValue) {
                if (throttleVar.currentValue < MAX_THROTTLE) {
                	throttleVar.adjustBy(MAX_THROTTLE / 100D, true);
                }
            } else if (indicatedSpeed > autopilotValueVar.currentValue) {
                if (throttleVar.currentValue > 0) {
                	throttleVar.adjustBy(-MAX_THROTTLE / 100D, true);
                }
            }
        }

        if (hasRotors) {
            //Helicopter.  Do auto-hover code if required.
            if (autopilotValueVar.isActive) {
                //Change throttle to maintain altitude.
                //Only do this once every 1/2 second to allow for thrust changes.
                if (ticksExisted % 10 == 0) {
                    if (motion.y < 0 && throttleVar.currentValue < MAX_THROTTLE) {
                    	throttleVar.adjustBy(MAX_THROTTLE / 100D, true);
                    } else if (motion.y > 0 && throttleVar.currentValue < MAX_THROTTLE) {
                    	throttleVar.adjustBy(-MAX_THROTTLE / 100D, true);
                    }
                }
                //Change pitch/roll based on movement.
                double forwardsVelocity = motion.dotProduct(headingVector, false);
                double sidewaysVelocity = motion.dotProduct(sideVector, false);
                double forwardsDelta = forwardsVelocity - prevMotion.dotProduct(headingVector, false);
                double sidewaysDelta = sidewaysVelocity - prevMotion.dotProduct(sideVector, false);
                if (forwardsDelta > 0 && forwardsVelocity > 0 && elevatorTrimVar.currentValue < MAX_ELEVATOR_TRIM) {
                	elevatorTrimVar.adjustBy(1, true);
                } else if (forwardsDelta < 0 && forwardsVelocity < 0 && elevatorTrimVar.currentValue > -MAX_ELEVATOR_TRIM) {
                	elevatorTrimVar.adjustBy(-1, true);
                }
                if (sidewaysVelocity > 0 && sidewaysDelta > 0 && aileronTrimVar.currentValue < MAX_AILERON_TRIM) {
                	aileronTrimVar.adjustBy(1, true);
                } else if (sidewaysVelocity < 0 && sidewaysDelta < 0 && aileronTrimVar.currentValue > -MAX_AILERON_TRIM) {
                	aileronTrimVar.adjustBy(-1, true);
                }
            } else {
                //Reset trim to prevent directional surges.
                if (elevatorTrimVar.currentValue < 0) {
                	elevatorTrimVar.adjustBy(1, true);
                } else if (elevatorTrimVar.currentValue > 0) {
                	elevatorTrimVar.adjustBy(-1, true);
                }
                if (aileronTrimVar.currentValue < 0) {
                	aileronTrimVar.adjustBy(1, true);
                } else if (aileronTrimVar.currentValue > 0) {
                	aileronTrimVar.adjustBy(-1, true);
                }
            }
        } else if (definition.motorized.isAircraft && autopilotValueVar.isActive && mouseAimControlVar.currentValue != 2) {
            //Normal aircraft.  Do autopilot operations if required.
            //If we are not flying at a steady elevation, angle the elevator to compensate
            if (-motion.y * 10 > elevatorTrimVar.currentValue + 1 && elevatorTrimVar.currentValue < MAX_ELEVATOR_TRIM) {
            	elevatorTrimVar.adjustBy(0.1, true);
            } else if (-motion.y * 10 < elevatorTrimVar.currentValue - 1 && elevatorTrimVar.currentValue > -MAX_ELEVATOR_TRIM) {
            	elevatorTrimVar.adjustBy(-0.1, true);
            }
            //Keep the roll angle at 0.
            if (-orientation.angles.z > aileronTrimVar.currentValue + 0.1 && aileronTrimVar.currentValue < MAX_AILERON_TRIM) {
            	aileronTrimVar.adjustBy(0.1, true);
            } else if (-orientation.angles.z < aileronTrimVar.currentValue - 0.1 && aileronTrimVar.currentValue > -MAX_AILERON_TRIM) {
            	aileronTrimVar.adjustBy(-0.1, true);
            }
        }

        //If we don't have controllers, reset control states to 0.
        //Don't do this on roads, since those manually set our controls.
        if (!lockedOnRoad && controllerCount == 0) {
            if (aileronInputVar.currentValue > AILERON_DAMPEN_RATE) {
            	aileronInputVar.increment(-AILERON_DAMPEN_RATE, 0, MAX_AILERON_ANGLE, true);
            } else if (aileronInputVar.currentValue < -AILERON_DAMPEN_RATE) {
                aileronInputVar.increment(AILERON_DAMPEN_RATE, -MAX_AILERON_ANGLE, 0, true);
            } else if (aileronInputVar.currentValue != 0) {
                aileronInputVar.setTo(0, true);
            }

            if (elevatorInputVar.currentValue > ELEVATOR_DAMPEN_RATE) {
                elevatorInputVar.increment(-ELEVATOR_DAMPEN_RATE, 0, MAX_ELEVATOR_ANGLE, true);
            } else if (elevatorInputVar.currentValue < -ELEVATOR_DAMPEN_RATE) {
            	elevatorInputVar.increment(ELEVATOR_DAMPEN_RATE, -MAX_ELEVATOR_ANGLE, 0, true);
            } else if (elevatorInputVar.currentValue != 0) {
                elevatorInputVar.setTo(0, true);
            }

            if (rudderInputVar.currentValue > RUDDER_DAMPEN_RATE) {
                rudderInputVar.increment(-RUDDER_DAMPEN_RATE, 0, MAX_RUDDER_ANGLE, true);
            } else if (rudderInputVar.currentValue < -RUDDER_DAMPEN_RATE) {
            	rudderInputVar.increment(RUDDER_DAMPEN_RATE, -MAX_RUDDER_ANGLE, 0, true);
            } else if (rudderInputVar.currentValue != 0) {
            	rudderInputVar.setTo(0, true);
            }

        }
    }

    protected double getRecursiveTowingThrust() {
        if (!towingConnections.isEmpty()) {
            double thrust = 0;
            for (TowingConnection connection : towingConnections) {
                if (!connection.hitchConnection.mounted) {
                    thrust += connection.towedVehicle.thrustForceValue + connection.towedVehicle.getRecursiveTowingThrust();
                }
            }
            return thrust;
        } else {
            return 0;
        }
    }

    /**
     * Returns true if this aircraft should be flown with arcade (mouse) flight.
     * If arcadeFlightMode is 0, this follows the player's config.  Otherwise a positive
     * value defaults to arcade and a negative one to standard controls, unless the player
     * has saved an override for this aircraft and default with the arcade key.
     * Only valid on the client.
     */
    public boolean isArcadeFlightActive() {
        String overrideKey = getArcadeFlightOverrideKey();
        if (overrideKey == null) {
            return ConfigSystem.client.controlSettings.arcadeMode.value;
        }
        Map<String, Boolean> overrides = ConfigSystem.client.controlSettings.arcadeFlightOverrides;
        Boolean override = overrides != null ? overrides.get(overrideKey) : null;
        return override != null ? override : isArcadeFlightDefault();
    }

    /**
     * Returns true if arcadeFlightMode currently defaults this aircraft to arcade flight.
     * Only meaningful when arcadeFlightMode is non-zero.
     */
    public boolean isArcadeFlightDefault() {
        return arcadeFlightModeVar.isActive;
    }

    /**
     * Returns the key the player's arcade override for this aircraft's current default is
     * saved under, or null if arcadeFlightMode is 0 and the player's config is used instead.
     * Variants of the same aircraft share the key, so subName is left out.
     */
    public String getArcadeFlightOverrideKey() {
        if (arcadeFlightModeVar.currentValue == 0) {
            return null;
        }
        return definition.packID + ":" + definition.systemName + (isArcadeFlightDefault() ? "|arcade" : "|standard");
    }

    /**
     * Returns how many degrees to rotate back towards level this tick for the passed-in tilt.
     * Removes the passed-in fraction of the tilt, capped by blimpLevelMaxRate if set.
     * Tilts under {@link #BLIMP_LEVEL_SNAP_ANGLE} are removed entirely so we stop at exactly level.
     */
    private double getLevelCorrection(double tilt, double levelFactor) {
        if (Math.abs(tilt) < BLIMP_LEVEL_SNAP_ANGLE) {
            return tilt;
        }
        double correction = tilt * levelFactor;
        if (blimpLevelMaxRateVar.isActive) {
            double maxRate = Math.abs(blimpLevelMaxRateVar.currentValue);
            correction = Math.max(-maxRate, Math.min(maxRate, correction));
        }
        return correction;
    }

    /**Shared flight envelope for cursor, keyboard, and joystick control.**/
    private static void limitFixedWingTurnRate(Point3D rate, double limit) {
        double turnRate = Math.hypot(rate.x, rate.y);
        if (turnRate > limit) {
            rate.x *= limit / turnRate;
            rate.y *= limit / turnRate;
        }
        rate.z = Math.max(-MAX_ROLL_RATE, Math.min(MAX_ROLL_RATE, rate.z));
    }

    static double getFixedWingTurnRateLimit(double speed) {
        //Bound the speed penalty: even very fast flight adds at most 25% to
        //turn duration, rather than requiring a fixed lateral acceleration.
        double excessSpeed = Math.max(0, speed - TURN_REFERENCE_SPEED);
        double speedPenalty = MAX_TURN_SPEED_PENALTY * excessSpeed / (TURN_REFERENCE_SPEED + excessSpeed);
        return Math.toRadians(MAX_TURN_RATE) / (1D + speedPenalty);
    }

    /**Bend velocity through a turn for every input mode, preserving the speed produced by forces.**/
    private void updateFixedWingFlightPath(double speed, double turnLimit) {
        flightPathForward.set(0, 0, 1).rotate(rotation).rotate(orientation);
        flightPathDirection.set(motion).scale(1D / speed);
        double dot = flightPathDirection.dotProduct(flightPathForward, true);
        double angle = Math.acos(dot);
        boolean capturing = mouseAimControlVar.currentValue == 2 && controllerCount > 0 && mouseAimController.isFlightPathAligned();
        double correction = getFlightPathCorrection(angle, turnLimit, capturing);
        if (capturing && angle <= turnLimit) {
            motion.set(flightPathForward).scale(speed);
            return;
        }
        if (correction > 0.000001D) {
            flightPathTangent.set(flightPathForward).addScaled(flightPathDirection, -dot).normalize();
            if (flightPathTangent.length() < 0.5D) {
                flightPathTangent.set(1, 0, 0).rotate(orientation);
                flightPathTangent.addScaled(flightPathDirection, -flightPathTangent.dotProduct(flightPathDirection, false)).normalize();
            }
            motion.set(flightPathDirection).scale(Math.cos(correction)).addScaled(flightPathTangent, Math.sin(correction)).scale(speed);
        }
    }

    //The nose can reach the cursor while the aircraft still has substantial
    //sideslip. Keep the same angular limit during capture. Allow normal drift
    //during maneuvers and manual flight. All angles here are in radians.
    static double getFlightPathCorrection(double angle, double turnLimit, boolean capturing) {
        double requested = capturing ? angle : Math.max(0, angle - Math.toRadians(FREE_FLIGHT_PATH_ANGLE)) * FLIGHT_PATH_RESPONSE;
        return Math.min(requested, turnLimit);
    }

    /**
     * Both lift and pitch rotation correct the same angle of attack in one tick.
     * Limit the wing's share to leave room for rotation on the same tick.
     * Project out drag and include gravity so balanced flight stays balanced.
     */
    static void limitLiftResponse(Point3D force, Point3D up, Point3D direction, double peakWingForce, double momentum) {
        if (momentum > 0) {
            double response = LIFT_CURVE_SLOPE * peakWingForce / momentum;
            if (response > MAX_LIFT_RESPONSE) {
                double normalForce = force.dotProduct(up, false) - force.dotProduct(direction, false) * direction.dotProduct(up, false);
                force.addScaled(up, normalForce * (MAX_LIFT_RESPONSE / response - 1D));
            }
        }
    }

    //Integrate quadratic drag for one tick at a fixed drag coefficient.
    //Even at high angles of attack, drag alone must never reverse the velocity.
    static double getDragImpulse(double drag, double momentum) {
        return momentum > 0 ? drag / (1D + drag / momentum) : 0;
    }

    /**Airborne elevator incidence from the last force step, in degrees.**/
    public double getAirborneElevatorOffset() {
        return airborneElevatorOffset;
    }

    //Invert the pre-stall branch of getLiftCoeff. Keep the low-speed incidence
    //for takeoff, but avoid trimming for more than the weight at cruise speed.
    static double getLevelFlightOffset(double peakWingForce, double weight) {
        if (peakWingForce <= weight || weight < 0) {
            return ELEVATOR_LIFT_OFFSET;
        }
        return Math.max(ELEVATOR_LIFT_OFFSET, -Math.toDegrees(Math.asin(weight / peakWingForce)) / LIFT_CURVE_SLOPE);
    }

    /**Writes the actual local angular velocity in degrees per tick, independent of Euler rotation order.**/
    public void getAngularVelocity(Point3D store) {
        if (momentPitch > 0 && momentYaw > 0 && momentRoll > 0) {
            store.set(angularMomentum).reOrigin(orientation).scale(180D / Math.PI);
            store.x /= momentPitch;
            store.y /= momentYaw;
            store.z /= momentRoll;
        } else {
            store.set(rotation.angles);
        }
    }

    /**
     * Writes the rate-feedback lead (ticks), input response, precision gain and
     * fraction of angular velocity retained by the implicit torque step.
     */
    public void getControlDampingTime(Point3D store, Point3D response, Point3D precisionGain, Point3D rateRetention, double proportionalGain, double maxStiffness) {
        double gain = Math.toRadians(proportionalGain);
        rateRetention.set(1D / (1D + rotationalDamping.x + controlAcceleration.x),
                1D / (1D + rotationalDamping.y + controlAcceleration.y),
                1D / (1D + rotationalDamping.z));
        response.set(controlAcceleration.x * MAX_ELEVATOR_ANGLE * gain * rateRetention.x,
                controlAcceleration.y * MAX_RUDDER_ANGLE * gain * rateRetention.y,
                controlAcceleration.z * MAX_AILERON_ANGLE * gain * rateRetention.z);
        //Use the response after the implicit torque step. Raw acceleration
        //grows with speed squared even when the actual response is bounded.
        precisionGain.set(Math.min(1D, maxStiffness / Math.max(0.000001D, response.x)),
                Math.min(1D, maxStiffness / Math.max(0.000001D, response.y)),
                Math.min(1D, maxStiffness / Math.max(0.000001D, response.z)));
        store.set(precisionGain.x * getControlDampingTime(controlAcceleration.x, rotationalDamping.x, controlAcceleration.x, MAX_ELEVATOR_ANGLE * gain * precisionGain.x),
                precisionGain.y * getControlDampingTime(controlAcceleration.y, rotationalDamping.y, controlAcceleration.y, MAX_RUDDER_ANGLE * gain * precisionGain.y),
                precisionGain.z * getControlDampingTime(controlAcceleration.z, rotationalDamping.z, 0, MAX_AILERON_ANGLE * gain * precisionGain.z));
    }

    private static double getControlDampingTime(double authority, double damping, double restoring, double gain) {
        double stiffness = authority * gain;
        return stiffness > 0.000001D ? Math.max(0, (2D * Math.sqrt(stiffness + restoring) - damping) / stiffness) : 0;
    }

    protected static double getLiftCoeff(double angleOfAttack, double maxLiftCoeff) {
        if (angleOfAttack == 0) {
            return 0;
        } else if (Math.abs(angleOfAttack) <= 15 * 1.25) {
            return maxLiftCoeff * Math.sin(Math.PI / 2 * angleOfAttack / 15);
        } else if (Math.abs(angleOfAttack) <= 15 * 1.5) {
            if (angleOfAttack > 0) {
                return maxLiftCoeff * (0.4 + 1 / (angleOfAttack - 15));
            } else {
                return maxLiftCoeff * (-0.4 + 1 / (angleOfAttack + 15));
            }
        } else {
            return maxLiftCoeff * Math.sin(Math.PI / 6 * angleOfAttack / 15);
        }
    }

    @Override
    public ComputedVariable getOrCreateVariable(String variable) {
        //If we are a forwarded variable and are a connected trailer, do that now.
        if (definition.motorized.isTrailer && definition.motorized.hookupVariables.contains(variable)) {
            if (towedByConnection != null) {
                //We are being towed, send request to towing vehicle.
                return towedByConnection.towingVehicle.getOrCreateVariable(variable);
            } else {
                //Not towed.  Check if variable exists.  If so, use it.  Otherwise, make a 0 variable.
                ComputedVariable computedVar = computedVariables.get(variable);
                if (computedVar == null) {
                    computedVar = new ComputedVariable(false);
                    computedVariables.put(variable, computedVar);
                }
                return computedVar;
            }
        } else {
            return super.getOrCreateVariable(variable);
        }
    }

    @Override
    public ComputedVariable createComputedVariable(String variable, boolean createDefaultIfNotPresent) {

        //Not a part of a forwarded variable.  Just return new ComputedVariable(this, variable, partialTicks -> normally.
        switch (variable) {
            //Vehicle world state cases.
            case ("yaw"):
                return new ComputedVariable(this, variable, partialTicks -> orientation.angles.y, false);
            case ("heading"):
                return new ComputedVariable(this, variable, partialTicks -> {
                    double heading = -orientation.angles.y;
                    if (ConfigSystem.client.controlSettings.north360.value)
                        heading += 180;
                    while (heading < 0)
                        heading += 360;
                    while (heading > 360)
                        heading -= 360;
                    return heading;
                }, false);
            case ("pitch"):
                return new ComputedVariable(this, variable, partialTicks -> orientation.angles.x, false);
            case ("roll"):
                return new ComputedVariable(this, variable, partialTicks -> orientation.angles.z, false);
            case ("altitude"):
                return new ComputedVariable(this, variable, partialTicks -> position.y - seaLevel, false);
            case ("speed"):
                return new ComputedVariable(this, variable, partialTicks -> indicatedSpeed, false);
            case ("speed_scaled"):
                return new ComputedVariable(this, variable, partialTicks -> indicatedSpeed / speedFactor, false);
            case ("velocity"):
                return new ComputedVariable(this, variable, partialTicks -> velocity * speedFactor * 20F, false);
            case ("velocity_scaled"):
                return new ComputedVariable(this, variable, partialTicks -> velocity * 20F, false);
            case ("speed_factor"):
                return new ComputedVariable(this, variable, partialTicks -> speedFactor, false);
            case ("acceleration"):
                return new ComputedVariable(this, variable, partialTicks -> motion.length() - prevMotion.length(), false);
            case ("road_angle_front"):
                return new ComputedVariable(this, variable, partialTicks -> frontFollower != null ? frontFollower.getCurrentYaw() - orientation.angles.y : 0, false);
            case ("road_angle_rear"):
                return new ComputedVariable(this, variable, partialTicks -> rearFollower != null ? rearFollower.getCurrentYaw() - orientation.angles.y : 0, false);

            //Vehicle state cases.
            case("autopilot_present"):
                return new ComputedVariable(this, variable, partialTicks -> definition.motorized.hasAutopilot ? 1 : 0, false);
            case ("fuel"):
                return new ComputedVariable(this, variable, partialTicks -> fuelTank.getFluidLevel() / fuelTank.getMaxLevel(), false);
            case ("mass"):
                return new ComputedVariable(this, variable, partialTicks -> currentMass, false);
            case ("electric_power"):
                return new ComputedVariable(this, variable, partialTicks -> electricPower, false);
            case ("electric_usage"):
                return new ComputedVariable(this, variable, partialTicks -> electricFlow * 20D, false);
            case ("engines_on"):
                return new ComputedVariable(this, variable, partialTicks -> enginesOn ? 1 : 0, false);
            case ("engines_starting"):
                return new ComputedVariable(this, variable, partialTicks -> enginesStarting ? 1 : 0, false);
            case ("engines_running"):
                return new ComputedVariable(this, variable, partialTicks -> enginesRunning ? 1 : 0, false);
            case ("reverser"):
                return new ComputedVariable(this, variable, partialTicks -> reverseThrustVar.isActive ? 1 : 0, false);
            case ("reverser_present"):
                return new ComputedVariable(this, variable, partialTicks -> hasReverseThrust ? 1 : 0, false);
            case ("locked"):
                return new ComputedVariable(this, variable, partialTicks -> lockedVar.isActive ? 1 : 0, false);
            case ("door"):
                return new ComputedVariable(this, variable, partialTicks -> parkingBrakeVar.isActive && velocity < 0.25 ? 1 : 0, false);
            case ("fueling"):
                return new ComputedVariable(this, variable, partialTicks -> beingFueled ? 1 : 0, false);
            case ("thrust"):
                return new ComputedVariable(this, variable, partialTicks -> thrustForceValue, false);
            case ("vertical_acceleration"):
                return new ComputedVariable(this, variable, partialTicks -> -((Math.toRadians(rotation.angles.x) * 20F) * indicatedSpeed), false);
            case ("lateral_acceleration"):
                return new ComputedVariable(this, variable, partialTicks -> -((Math.toRadians(rotation.angles.y) * 20F) * indicatedSpeed), false);
            case ("vertical_acceleration_scaled"):
                return new ComputedVariable(this, variable, partialTicks -> -((Math.toRadians(rotation.angles.x) * 20F) * (indicatedSpeed / speedFactor)), false);
            case ("lateral_acceleration_scaled"):
                return new ComputedVariable(this, variable, partialTicks -> -((Math.toRadians(rotation.angles.y) * 20F) * (indicatedSpeed / speedFactor)), false);
            case ("load_factor"):
                return new ComputedVariable(this, variable, partialTicks -> (((Math.toRadians(-rotation.angles.x) * 20F) * indicatedSpeed) + 9.8) / 9.8, false);
            case ("load_factor_scaled"):
                return new ComputedVariable(this, variable, partialTicks -> (((Math.toRadians(-rotation.angles.x) * 20F) * (indicatedSpeed / speedFactor)) + 9.8) / 9.8, false);
            //State cases generally used on aircraft.
            case ("flaps_moving"):
                return new ComputedVariable(this, variable, partialTicks -> flapActualAngleVar.currentValue != flapDesiredAngleVar.currentValue ? 1 : 0, false);
            case ("flaps_increasing"):
                return new ComputedVariable(this, variable, partialTicks -> flapActualAngleVar.currentValue < flapDesiredAngleVar.currentValue ? 1 : 0, false);
            case ("flaps_decreasing"):
                return new ComputedVariable(this, variable, partialTicks -> flapActualAngleVar.currentValue > flapDesiredAngleVar.currentValue ? 1 : 0, false);
            case ("vertical_speed"):
                return new ComputedVariable(this, variable, partialTicks -> motion.y * speedFactor * 20, false);
            case ("lift_reserve"):
                return new ComputedVariable(this, variable, partialTicks -> -trackAngle, false);
            case ("turn_coordinator"):
                return new ComputedVariable(this, variable, partialTicks -> ((rotation.angles.z) / 10 + rotation.angles.y) / 0.15D * 25, false);
            case ("turn_indicator"):
                return new ComputedVariable(this, variable, partialTicks -> (rotation.angles.y) / 0.15F * 25F, false);
            case ("pitch_indicator"):
                return new ComputedVariable(this, variable, partialTicks -> (rotation.angles.x) / 0.15F * 25F, false);
            case ("slip"):
                return new ComputedVariable(this, variable, partialTicks -> 75 * sideVector.dotProduct(normalizedVelocityVector, true), false);
            case ("slip_degrees"):
                return new ComputedVariable(this, variable, partialTicks -> -Math.toDegrees(Math.asin(sideVector.dotProduct(normalizedVelocityVector, false))), false);
            case ("slip_understeer"):
                return new ComputedVariable(this, variable, partialTicks -> getSteeringAngle() * (1 - Math.max(0, Math.min(1, Math.abs(turningForce) / 10))), false);
            case ("gear_present"):
                return new ComputedVariable(this, variable, partialTicks -> definition.motorized.gearSequenceDuration != 0 ? 1 : 0, false);
            case ("gear_moving"):
                return new ComputedVariable(this, variable, partialTicks -> (retractGearVar.isActive ? gearMovementTime != definition.motorized.gearSequenceDuration : gearMovementTime != 0) ? 1 : 0, false);
            case ("beacon_connected"):
                return new ComputedVariable(this, variable, partialTicks -> selectedBeacon != null ? 1 : 0, false);
            case ("beacon_direction"):
                return new ComputedVariable(this, variable, partialTicks -> selectedBeacon != null ? orientation.angles.getClampedYDelta(Math.toDegrees(Math.atan2(selectedBeacon.position.x - position.x, selectedBeacon.position.z - position.z))) : 0, false);
            case ("beacon_direction_true"):
                return new ComputedVariable(this, variable, partialTicks -> {
                    double heading = -orientation.angles.y;
                    double direction = selectedBeacon != null ? orientation.angles.getClampedYDelta(Math.toDegrees(Math.atan2(selectedBeacon.position.x - position.x, selectedBeacon.position.z - position.z))) : 0;
                    double truedir = direction + heading;
                    if (ConfigSystem.client.controlSettings.north360.value)
                        truedir += 180;
                    while (truedir < 0)
                        truedir += 360;
                    while (truedir > 360)
                        truedir -= 360;
                    return truedir;
                }, false);
            case ("beacon_bearing_setpoint"):
                return new ComputedVariable(this, variable, partialTicks -> selectedBeacon != null ? selectedBeacon.bearing : 0, false);
            case ("beacon_bearing_delta"):
                return new ComputedVariable(this, variable, partialTicks -> selectedBeacon != null ? selectedBeacon.getBearingDelta(this) : 0, false);
            case ("beacon_glideslope_setpoint"):
                return new ComputedVariable(this, variable, partialTicks -> selectedBeacon != null ? selectedBeacon.glideSlope : 0, false);
            case ("beacon_glideslope_actual"):
                return new ComputedVariable(this, variable, partialTicks -> selectedBeacon != null ? Math.toDegrees(Math.asin((position.y - selectedBeacon.position.y) / position.distanceTo(selectedBeacon.position))) : 0, false);
            case ("beacon_glideslope_delta"):
                return new ComputedVariable(this, variable, partialTicks -> selectedBeacon != null ? selectedBeacon.glideSlope - Math.toDegrees(Math.asin((position.y - selectedBeacon.position.y) / position.distanceTo(selectedBeacon.position))) : 0, false);
            case ("beacon_distance"):
                return new ComputedVariable(this, variable, partialTicks -> selectedBeacon != null ? Math.hypot(-selectedBeacon.position.z + position.z,-selectedBeacon.position.x + position.x) : 0, false);
            case ("radar_detected"):
                return new ComputedVariable(this, variable, partialTicks -> radarsTracking.isEmpty() ? 0 : 1, false);
            case ("missile_incoming"):
                return new ComputedVariable(this, variable, partialTicks -> missilesIncoming.isEmpty() ? 0 : 1, false);
            case ("missile_lockedonto"):
                return new ComputedVariable(this, variable, partialTicks -> gunsLockedOn.isEmpty() ? 0 : 1, false);
            default: {
                //Missile incoming variables.
                //Variable is in the form of missile_X_variablename.
                if (variable.startsWith("missile_") && !variable.endsWith("incoming")) {
                    final String missileVariable = variable.substring(variable.lastIndexOf("_") + 1);
                    final int missileNumber = ComputedVariable.getVariableNumber(variable.replaceAll("\\D", ""));
                    return new ComputedVariable(this, variable, partialTicks -> {
                        if (missilesIncoming.size() > missileNumber) {
                            switch (missileVariable) {
                                case ("distance"):
                                    return missilesIncoming.get(missileNumber).targetDistance;
                                case ("direction"): {
                                    Point3D missilePos = missilesIncoming.get(missileNumber).position;
                                    return Math.toDegrees(Math.atan2(-missilePos.z + position.z, -missilePos.x + position.x)) + 90 + orientation.angles.y;
                                }
                            }
                        }
                        return 0;
                    }, false);
                }else if (variable.startsWith("radar_")) {
                    final String[] parsedVariable = variable.split("_");
            
                    //First check if we are seeing with our own radar, or being seen.
                    //Variable is in the form of radar_X_variablename for inbound, radar_T_X_variablename for outbound.
                    if(parsedVariable.length == 3) {
                      //Inbound contact from another radar.
                        final int radarNumber = Integer.parseInt(parsedVariable[1]) - 1;
                        switch (parsedVariable[2]) {
                            case ("detected"):
                                return new ComputedVariable(this, variable, partialTicks -> radarsTracking.size() > radarNumber ? 1 : 0, false);
                            case ("distance"):
                                return new ComputedVariable(this, variable, partialTicks -> radarsTracking.size() > radarNumber ? radarsTracking.get(radarNumber).position.distanceTo(position) : 0, false);
                            case ("direction"): {
                                return new ComputedVariable(this, variable, partialTicks -> {
                                    if(radarsTracking.size() > radarNumber) {
                                        Point3D entityPos = radarsTracking.get(radarNumber).position;
                                        return Math.toDegrees(Math.atan2(-entityPos.z + position.z, -entityPos.x + position.x)) + 90 + orientation.angles.y;   
                                    }else {
                                        return 0;
                                    }
                                }, false);
                            }
                        }
                    }else if(parsedVariable.length == 4) {
                        //Outbound radar found, do logic.
                        final List<EntityVehicleF_Physics> radarList;
                        switch (parsedVariable[1]) {
                            case ("aircraft"): {
                                radarList = aircraftOnRadar;
                                break;
                            }
                            case ("ground"): {
                                radarList = groundersOnRadar;
                                break;
                            }
                            default:
                                //Invalid radar type.
                                return new ComputedVariable(false);
                        }
                        
                        final int radarNumber = Integer.parseInt(parsedVariable[2]) - 1;
                        switch (parsedVariable[3]) {
                            case ("distance"):
                                return new ComputedVariable(this, variable, partialTicks -> {
                                    if (radarNumber < radarList.size()) {
                                        AEntityB_Existing contact = radarList.get(radarNumber);
                                        return contact.position.distanceTo(position);
                                    } else {
                                        return 0;
                                    }
                                }, false);
                            case ("direction"):
                                return new ComputedVariable(this, variable, partialTicks -> {
                                    if (radarNumber < radarList.size()) {
                                        AEntityB_Existing contact = radarList.get(radarNumber);
                                        double delta = Math.toDegrees(Math.atan2(-contact.position.z + position.z, -contact.position.x + position.x)) + 90 + orientation.angles.y;
                                        while (delta < -180)
                                            delta += 360;
                                        while (delta > 180)
                                            delta -= 360;
                                        return delta;
                                    } else {
                                        return 0;
                                    }
                                }, false);
                            case ("speed"):
                                return new ComputedVariable(this, variable, partialTicks -> {
                                    if (radarNumber < radarList.size()) {
                                        AEntityB_Existing contact = radarList.get(radarNumber);
                                        return contact.velocity;
                                    } else {
                                        return 0;
                                    }
                                }, false);
                            case ("altitude"):
                                return new ComputedVariable(this, variable, partialTicks -> {
                                    if (radarNumber < radarList.size()) {
                                        AEntityB_Existing contact = radarList.get(radarNumber);
                                        return contact.position.y;
                                    } else {
                                        return 0;
                                    }
                                }, false);
                            case ("angle"):
                                return new ComputedVariable(this, variable, partialTicks -> {
                                    if (radarNumber < radarList.size()) {
                                        AEntityB_Existing contact = radarList.get(radarNumber);
                                        return -Math.toDegrees(Math.atan2(-contact.position.y + position.y, Math.hypot(-contact.position.z + position.z, -contact.position.x + position.x))) + orientation.angles.x;
                                    } else {
                                        return 0;
                                    }
                                }, false);
                        }
                    }
                    
                    //Down here means bad variable format.
                    return new ComputedVariable(false);
                }else {
                    return super.createComputedVariable(variable, createDefaultIfNotPresent);
                }
            }
        }
    }

    @Override
    public IWrapperNBT save(IWrapperNBT data) {
        super.save(data);
        data.setPoint3d("angularMomentum", angularMomentum);
        return data;
    }

    @Override
    public void renderBoundingBoxes(TransformationMatrix transform) {
        super.renderBoundingBoxes(transform);
        if (towedByConnection == null || !towedByConnection.hitchConnection.mounted) {
            for (BoundingBox box : groundDeviceCollective.getGroundBounds()) {
                box.renderWireframe(this, transform, null, ColorRGB.BLUE);
            }
        }
    }
}
