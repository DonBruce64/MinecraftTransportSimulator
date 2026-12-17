package minecrafttransportsimulator.systems;

import minecrafttransportsimulator.baseclasses.Point3D;
import minecrafttransportsimulator.baseclasses.RotationMatrix;
import minecrafttransportsimulator.entities.instances.EntityVehicleF_Physics;

/** Client-side fixed-wing mouse aim. Only the three pilot inputs are generated here. */
final class FixedWingInstructor {
    private static final double MAX_BANK = 115;
    private static final double MAX_HEADING_STEP = 55;
    private static final double MAX_ATTACK = 14;
    private static final double TURN_RUDDER = 1;
    private static final double CAPTURE_RUDDER = 5;
    private static final double CAPTURE_ANGLE = 10;
    private static final double LEAD_TICKS = 1;
    // The existing surface lift curve peaks at 15 degrees of incidence.
    private static final double PEAK_INCIDENCE = 15;
    private static final double ELEVATOR_OFFSET = 2.5;
    private static final double PITCH_RESPONSE = 0.18;
    private static final double YAW_RESPONSE = 0.20;
    private static final double ROLL_RESPONSE = 0.18;

    // The limit for a horizontal turn must not hide a cursor in the rear cone.
    private static final double REAR_CONE = -Math.cos(Math.toRadians(25));
    private static final double SWEEP_REAR_LIMIT = -0.6;
    private static final double RETARGET_COS = Math.cos(Math.toRadians(30));
    private static final double SWEEP_COS = Math.cos(Math.toRadians(6));
    private static final double CAPTURE_NOSE_COS = Math.cos(Math.toRadians(4));
    private static final double CAPTURE_PATH_COS = Math.cos(Math.toRadians(10));
    private static final int MAX_STALLED_TICKS = 40;
    private static final double PEAK_RESPONSE = 2 * PEAK_INCIDENCE / Math.PI;

    enum LoopCapability { UNAVAILABLE, CONTINUE, READY }
    private enum Maneuver { TURN, PULL_UP, ROLL_OUT }

    private Maneuver maneuver = Maneuver.TURN;
    private final Point3D loopAim = new Point3D();
    private final Point3D previousAim = new Point3D();
    private final Point3D sweepHeading = new Point3D();
    private boolean loopArmed = true;
    private double rollDirection;
    private double bestAlignment;
    private int stalledTicks;
    private final Point3D gains = new Point3D();
    private final Point3D localAim = new Point3D();
    private final Point3D localFlow = new Point3D();
    private final Point3D previousFlow = new Point3D();
    private double previousHeading;
    private double previousElevation;
    private double previousPitchRate;
    private double turnSide;
    private boolean diving;
    private boolean hasSample;

    void reset() {
        loopArmed = true;
        maneuver = Maneuver.TURN;
        resetFeedback();
    }

    private void resetFeedback() {
        hasSample = false;
        turnSide = 0;
        diving = false;
    }

    /** Returns elevator, rudder and aileron inputs in degrees, in that order. */
    void update(EntityVehicleF_Physics aircraft, Point3D aim, boolean manual, Point3D controls) {
        // On the runway the rudder input doubles as wheel steering. Retain its full
        // travel and the normal takeoff inputs before there is useful airflow.
        if (!aircraft.groundDeviceCollective.groundedGroundDevices.isEmpty() || aircraft.axialVelocity < 0.25) {
            reset();
            localAim.set(aim).reOrigin(aircraft.orientation);
            controls.set(2 * localAim.y * EntityVehicleF_Physics.MAX_ELEVATOR_ANGLE,
                    -2 * localAim.x * EntityVehicleF_Physics.MAX_RUDDER_ANGLE,
                    -2 * aircraft.orientation.m10 * EntityVehicleF_Physics.MAX_AILERON_ANGLE);
            return;
        }

        double pressure = 0.5 * aircraft.airDensity * aircraft.axialVelocity * aircraft.axialVelocity;
        double tail = aircraft.definition.motorized.tailDistance;
        double rollArm = 0.375 * aircraft.wingSpanVar.currentValue;
        double rollInertia = aircraft.definition.motorized.emptyMass * (1.5 + aircraft.fuelTank.getFluidLevel() / 10000D);
        double pitchAuthority = authority(pressure * aircraft.elevatorAreaVar.currentValue, tail, 2 * aircraft.currentMass);
        double rollLoad = pressure * aircraft.aileronAreaVar.currentValue;
        double rollAuthority = authority(rollLoad, rollArm, rollInertia);
        gains.x = gain(pitchAuthority, PITCH_RESPONSE);
        gains.y = gain(authority(pressure * aircraft.rudderAreaVar.currentValue, tail, 3 * aircraft.currentMass), YAW_RESPONSE);
        gains.z = rollArm > 0 && aircraft.aileronAreaVar.currentValue > 0 ? gain(rollAuthority, ROLL_RESPONSE) : 0;

        // Estimate how far the velocity vector will turn while leveling the wings.
        // Allow half of the current bank-induced acceleration over that interval.
        double ticksPerDegree = gains.z / (ROLL_RESPONSE * PEAK_RESPONSE);
        double gravity = 0.0245 * aircraft.gravityFactorVar.currentValue;
        double driftPerDegree = Math.toDegrees(0.5 * gravity / aircraft.axialVelocity) * ticksPerDegree;
        double ceiling = ConfigSystem.settings.general.maxFlightHeight.value;
        // Budget for half the entry speed at the crest. A slow half-roll can lose the target to gravity.
        double crestRollRate = authority(0.25 * rollLoad, rollArm, rollInertia) * PEAK_RESPONSE;
        LoopCapability capability = manual || gains.z == 0 ? LoopCapability.UNAVAILABLE : loopCapability(
                aircraft.axialVelocity, gravity, 2 * pressure * aircraft.wingAreaVar.currentValue / aircraft.currentMass,
                pitchAuthority * PEAK_RESPONSE, crestRollRate,
                ceiling > 0 ? (ceiling - aircraft.position.y) / aircraft.speedFactor : Double.POSITIVE_INFINITY);
        steer(aircraft.orientation, aircraft.motion, aircraft.rotation.angles, aim, gains, driftPerDegree, capability, controls);
        controls.x -= aircraft.elevatorTrimVar.currentValue;
        controls.y -= aircraft.rudderTrimVar.currentValue;
        controls.z -= aircraft.aileronTrimVar.currentValue;
    }

    // Small-angle slope of EntityVehicleF_Physics's surface response, in degrees/tick
    // per degree of deflection. Reduce feedback on fast or very responsive planes.
    private static double authority(double load, double arm, double inertia) {
        return 12 * load * arm / (inertia + 4 * load * arm * arm);
    }

    private static double gain(double authority, double response) {
        return authority > 0 ? Math.min(3, response / authority) : 3;
    }

    // Estimate a loop diameter in motion units. Leave room for drag, thinning air and loss of speed
    // at the top. An established climb needs much less reserve than entry from level flight.
    static LoopCapability loopCapability(double speed, double gravity, double lift, double pitchRate, double crestRollRate, double headroom) {
        if (!(lift > 3 * gravity && pitchRate > 0.25 && crestRollRate > 0 && headroom > 0)) {
            return LoopCapability.UNAVAILABLE;
        }
        // Use the slower of nose and flight-path rotation. Require a half-roll within about
        // three seconds at the estimated crest speed and a 30% margin on the climb diameter.
        double turnRate = Math.min(Math.toRadians(pitchRate), (lift - gravity) / speed);
        if (pitchRate >= 1.5 && crestRollRate >= 3 && lift >= 30 * gravity && headroom > 2.6 * speed / turnRate) {
            return LoopCapability.READY;
        }
        return LoopCapability.CONTINUE;
    }

    void steer(RotationMatrix orientation, Point3D motion, Point3D rates, Point3D aim,
               Point3D gain, double driftPerDegree, LoopCapability capability, Point3D controls) {
        localAim.set(aim).reOrigin(orientation);
        localFlow.set(motion).normalize().reOrigin(orientation);
        updateManeuver(orientation, aim, capability);

        // Average consecutive samples to reject alternating pitch/airflow readings at high speed.
        double pitchRate = hasSample ? (rates.x + previousPitchRate) * 0.5 : rates.x;
        double flowX = hasSample ? (localFlow.x + previousFlow.x) * 0.5 : localFlow.x;
        double flowY = hasSample ? (localFlow.y + previousFlow.y) * 0.5 : localFlow.y;
        previousPitchRate = rates.x;
        previousFlow.set(localFlow);

        // Both paths produce local angular errors. Share the same feedback, surface limits and trims.
        double turn = maneuver == Maneuver.TURN
                ? guideTurn(orientation, aim, gain, driftPerDegree, flowX, flowY, controls)
                : guideReversal(orientation, controls);
        hasSample = true;

        // Project the remaining error one tick ahead. Positive local pitch rate lowers the nose.
        double pitch = gain.x * (controls.x + LEAD_TICKS * pitchRate);
        double yaw = gain.y * (controls.y - LEAD_TICKS * rates.y);
        double roll = gain.z * (controls.z - LEAD_TICKS * rates.z);

        // At capture, balance the tail against angle of attack and sideslip.
        // Centering both controls instead would turn the nose away again.
        double attack = -angle(flowY);
        double slip = angle(flowX);
        double elevator = limit(attack + limit(pitch, PEAK_INCIDENCE), MAX_ATTACK) - ELEVATOR_OFFSET;
        // Use pedals for precision and limit skidding in a banked turn. With no
        // functioning ailerons, retain rudder authority even for large corrections.
        // During the half-roll the wings cannot correct lateral drift. Allow full slip compensation.
        double rudderLimit = gain.z == 0 || maneuver == Maneuver.ROLL_OUT
                ? PEAK_INCIDENCE : CAPTURE_RUDDER + turn * (TURN_RUDDER - CAPTURE_RUDDER);
        double rudder = limit(slip - limit(yaw, PEAK_INCIDENCE), rudderLimit);
        controls.set(elevator, rudder, limit(roll, PEAK_INCIDENCE));
    }

    private double guideTurn(RotationMatrix orientation, Point3D aim, Point3D gain,
                             double driftPerDegree, double flowX, double flowY, Point3D errors) {
        double bank = Math.atan2(orientation.m10, orientation.m11);
        double sin = Math.sin(bank);
        double cos = Math.cos(bank);

        // Use the shortest horizontal turn for distant targets. At the antipode,
        // keep the chosen side until the heading is unambiguous again.
        double cross = orientation.m22 * aim.x - orientation.m02 * aim.z;
        double dot = orientation.m02 * aim.x + orientation.m22 * aim.z;
        double heading = Math.toDegrees(Math.atan2(cross, dot));
        if (Math.abs(heading) > 178 && turnSide != 0) {
            heading = turnSide * 180;
        } else if (Math.abs(heading) > 1) {
            turnSide = Math.signum(heading);
        }
        heading = limit(heading, MAX_HEADING_STEP) * Math.hypot(aim.x, aim.z);
        double elevation = angle(aim.y) - angle(orientation.m12);

        // Blend into the local tangent plane for fine aim, including over the poles.
        double near = Math.max(0, localAim.z);
        double rawHeading = heading + near * (angle(localAim.x * cos - localAim.y * sin) - heading);
        double rawElevation = elevation + near * (angle(localAim.y * cos + localAim.x * sin) - elevation);

        heading = hasSample ? (rawHeading + previousHeading) * 0.5 : rawHeading;
        elevation = hasSample ? (rawElevation + previousElevation) * 0.5 : rawElevation;
        previousHeading = rawHeading;
        previousElevation = rawElevation;

        // The wing changes the direction of travel. Keep some bank for residual
        // drift even after the nose reaches the cursor, then roll out in advance.
        double pathYaw = heading - angle(flowX * cos - flowY * sin);
        double pathPitch = elevation - angle(flowY * cos + flowX * sin);
        double rollout = Math.abs(Math.toDegrees(bank)) * driftPerDegree;
        pathYaw += sin * rollout;
        pathPitch += (1 - cos) * rollout;
        double targetBank = gain.z > 0 ? getTargetBank(pathYaw, pathPitch, heading) : 0;
        double bankError = Math.IEEEremainder(targetBank - Math.toDegrees(bank), 360);
        // The horizon is undefined at vertical pitch.
        bankError *= Math.min(1, Math.hypot(orientation.m02, orientation.m22) / 0.15);

        // Normally wait for the wing to face the turn. When retargeting after crossing vertical,
        // waiting for upright flight before lowering the nose can exhaust the remaining airspeed.
        double turn = gain.z == 0 ? 0 : Math.min(1, Math.hypot(heading, elevation) / CAPTURE_ANGLE);
        boolean recoverClimb = orientation.m11 < 0 && orientation.m12 > 0.45 && elevation < -20;
        double alignment = recoverClimb ? 1 : Math.max(0, Math.cos(Math.toRadians(bankError)));
        double pitchError = (elevation * cos - heading * sin) * (1 - turn + turn * Math.pow(alignment, 8));
        double yawError = heading * cos + elevation * sin;
        errors.set(pitchError, yawError, bankError);
        return turn;
    }

    private void updateManeuver(RotationMatrix orientation, Point3D aim, LoopCapability capability) {
        if (maneuver == Maneuver.TURN) {
            // Require a new rearward command after a cancellation, including keyboard overrides.
            if (localAim.z > SWEEP_REAR_LIMIT) {
                loopArmed = true;
            } else if (capability == LoopCapability.UNAVAILABLE) {
                loopArmed = false;
            }
            // The nose can already have turned by the time a fast mouse sweep reaches the rear.
            if (!hasSample || previousAim.dotProduct(aim, true) >= SWEEP_COS) {
                sweepHeading.set(orientation.m02, orientation.m12, orientation.m22);
            }
            previousAim.set(aim);
            boolean rearward = localAim.z < REAR_CONE
                    || (localAim.z < SWEEP_REAR_LIMIT && sweepHeading.dotProduct(aim, true) < REAR_CONE);
            if (loopArmed && capability == LoopCapability.READY && rearward
                    && aim.y >= -0.1 && orientation.m12 > -0.35 && orientation.m11 > 0 && localFlow.z > 0.95) {
                maneuver = Maneuver.PULL_UP;
                loopAim.set(aim);
                loopArmed = false;
                bestAlignment = localAim.z;
                stalledTicks = 0;
                resetFeedback();
            }
            return;
        }

        // A new target or lost control authority immediately hands the axes back to ordinary guidance.
        if (capability == LoopCapability.UNAVAILABLE || localFlow.z < 0.85
                || loopAim.dotProduct(aim, true) < RETARGET_COS || aim.y < -0.2) {
            maneuver = Maneuver.TURN;
            resetFeedback();
            return;
        }

        // Also give up if damaged or overridden surfaces do not produce the requested motion.
        double progress = maneuver == Maneuver.PULL_UP ? localAim.z : orientation.m11;
        if (progress > bestAlignment + 0.001) {
            bestAlignment = progress;
            stalledTicks = 0;
        } else if (++stalledTicks > MAX_STALLED_TICKS) {
            maneuver = Maneuver.TURN;
            resetFeedback();
            return;
        }

        if (maneuver == Maneuver.PULL_UP) {
            if (localAim.z < REAR_CONE) {
                loopAim.set(aim);
            }
            // Capture the nose before leveling. Choose the shorter half-roll once, even at +/-180.
            if (localAim.z > CAPTURE_NOSE_COS && localFlow.dotProduct(localAim, true) > CAPTURE_PATH_COS) {
                maneuver = Maneuver.ROLL_OUT;
                bestAlignment = orientation.m11;
                stalledTicks = 0;
                rollDirection = orientation.m10 > 0 ? -1 : 1;
            }
        } else if (orientation.m11 > 0 && Math.abs(orientation.m10) < 0.2) {
            maneuver = Maneuver.TURN;
            resetFeedback();
        }
    }

    private double guideReversal(RotationMatrix orientation, Point3D errors) {
        // At the antipode the target has no preferred turn plane. Bias lift toward world up,
        // then follow the target in body axes through vertical, where heading flips by 180 degrees.
        double pitchError = angle(localAim.y);
        double bankError;
        if (maneuver == Maneuver.PULL_UP) {
            double up = 3 * Math.max(0, -localAim.z);
            double across = localAim.x + up * orientation.m10;
            double above = localAim.y + up * orientation.m11;
            bankError = -Math.toDegrees(Math.atan2(across, Math.max(0.25, above)));
            double alignment = Math.max(0, Math.cos(Math.toRadians(bankError)));
            pitchError = localAim.z < 0 ? 90 : Math.toDegrees(Math.atan2(localAim.y, localAim.z));
            pitchError *= Math.pow(alignment, 8);
        } else {
            double bank = Math.toDegrees(Math.atan2(orientation.m10, orientation.m11));
            bankError = Math.abs(bank) > 150 ? rollDirection * Math.abs(bank) : -bank;
        }
        double yawError = angle(localAim.x);
        errors.set(pitchError, yawError, bankError);
        return Math.min(1, Math.hypot(pitchError, yawError) / CAPTURE_ANGLE);
    }

    private double getTargetBank(double pathYaw, double pathPitch, double heading) {
        // Push over for a dive instead of rolling inverted. Hysteresis prevents
        // repeated reversals when the cursor moves along the transition.
        diving = pathPitch < -Math.abs(pathYaw) * (diving ? 0.5 : 1.5) - 2;
        double bank = diving ? Math.toDegrees(Math.atan2(pathYaw, 2 - pathPitch))
                : -Math.toDegrees(Math.atan2(pathYaw, pathPitch + 1));
        double bankLimit = Math.abs(pathYaw) * (4 + Math.min(24, 4 * Math.abs(heading)));
        return limit(bank, Math.min(MAX_BANK, bankLimit));
    }

    private static double angle(double component) {
        return Math.toDegrees(Math.asin(limit(component, 1)));
    }

    private static double limit(double value, double max) {
        return Math.max(-max, Math.min(max, value));
    }
}
