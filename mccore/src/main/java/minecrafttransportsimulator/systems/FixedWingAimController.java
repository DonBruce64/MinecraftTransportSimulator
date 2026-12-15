package minecrafttransportsimulator.systems;

import minecrafttransportsimulator.baseclasses.Point3D;
import minecrafttransportsimulator.baseclasses.RotationMatrix;
import minecrafttransportsimulator.entities.instances.EntityVehicleF_Physics;

/**
 * Per-aircraft mouse-aim feedback, executed before the control surfaces enter
 * the force solver.  Network latency delays the target rather than the feedback.
 */
public final class FixedWingAimController {
    private static final double AUTOPILOT_GAIN = 2.0;
    private static final double AUTOPILOT_INTEGRAL_GAIN = 0.05;
    private static final double MAX_INTEGRAL_INPUT = 0.4;
    private static final double AGGRESSIVE_TURN_ANGLE = 10.0;
    private static final double MAX_PRECISION_STIFFNESS = 0.1;
    private static final double MAX_TURN_STIFFNESS = 0.6;
    //Ask for a small margin over the physical turn limit so that pitch and
    //yaw share the same command vector before the solver applies its limit.
    private static final double MAX_TURN_COMMAND = Math.toRadians(2D);
    private static final double MAX_AIRFLOW_COMPENSATION = 10D;
    private static final double SETTLING_ANGLE = 3.0;
    private static final double FLIGHT_PATH_CAPTURE_ANGLE = 1.5;
    private static final int FLIGHT_PATH_CAPTURE_TICKS = 3;
    private static final double CAPTURE_TARGET_STEP = 0.15;
    private static final double RELEASE_TARGET_STEP = 0.5;
    private static final double MIN_CAPTURE_SPEED = 8.0; //Observed blocks per second.
    private static final double SETTLING_DAMPING = 0.8;
    private static final double MAX_GUIDANCE_YAW = 45.0;
    private static final double MAX_GUIDANCE_PITCH = 30.0;
    private final Point3D integralInputs = new Point3D();
    private final Point3D dampingTimes = new Point3D();
    private final Point3D controlResponses = new Point3D();
    private final Point3D rateRetention = new Point3D();
    private final Point3D precisionGains = new Point3D();
    private final Point3D angularRate = new Point3D();
    private final Point3D tempLocal = new Point3D();
    private final Point3D tempRight = new Point3D();
    private final Point3D localAirflow = new Point3D();
    private final Point3D mouseAimForward = new Point3D();
    private final RotationMatrix aimOrientation = new RotationMatrix();
    private double previousAimYaw;
    private double previousAimPitch;
    private boolean hasPreviousAim;
    private int settledTicks;
    private boolean flightPathAligned;
    private double settlingDamping;
    private double lastTurnDirection = 1;

    public void reset() {
        integralInputs.set(0, 0, 0);
        hasPreviousAim = false;
        settledTicks = 0;
        flightPathAligned = false;
        settlingDamping = 0;
        lastTurnDirection = 1;
    }

    public double getSettlingDamping() {
        return settlingDamping;
    }

    public boolean isFlightPathAligned() {
        return flightPathAligned;
    }

    private void updateAssistance(EntityVehicleF_Physics aircraft, double aimYaw, double aimPitch, int overrides, double angleOffTarget) {
        double yawChange = hasPreviousAim ? (aimYaw - previousAimYaw) % 360D : 0;
        if (yawChange > 180D) yawChange -= 360D;
        if (yawChange < -180D) yawChange += 360D;
        double aimChange = Math.hypot(yawChange, hasPreviousAim ? aimPitch - previousAimPitch : 0);
        previousAimYaw = aimYaw;
        previousAimPitch = aimPitch;
        hasPreviousAim = true;
        boolean flying = overrides == 0 && aircraft.groundDeviceCollective.isAirborne()
                && aircraft.motion.length() * aircraft.speedFactor * 20D >= MIN_CAPTURE_SPEED;
        double settleBlend = clamp((SETTLING_ANGLE - angleOffTarget) / (SETTLING_ANGLE - 1D), 0, 1);
        settlingDamping = flying && aimChange <= CAPTURE_TARGET_STEP ? SETTLING_DAMPING * settleBlend : 0;
        if (!flying || angleOffTarget > SETTLING_ANGLE || aimChange > RELEASE_TARGET_STEP) {
            settledTicks = 0;
            flightPathAligned = false;
        } else if (!flightPathAligned) {
            settledTicks = angleOffTarget <= FLIGHT_PATH_CAPTURE_ANGLE && aimChange <= CAPTURE_TARGET_STEP ? settledTicks + 1 : 0;
            if (settledTicks >= FLIGHT_PATH_CAPTURE_TICKS) {
                flightPathAligned = true;
                integralInputs.x = 0;
                integralInputs.y = 0;
            }
        }
    }

    public void update(EntityVehicleF_Physics aircraft, double aimYaw, double aimPitch, int overrides) {
        boolean keyboardYaw = (overrides & 1) != 0;
        boolean keyboardPitch = (overrides & 2) != 0;
        boolean keyboardRoll = (overrides & 4) != 0;
        aimOrientation.angles.set(aimPitch, aimYaw, 0);
        aimOrientation.updateToAngles();
        mouseAimForward.set(0, 0, 1).rotate(aimOrientation);
        // Transform aim direction into aircraft local space.
        tempLocal.set(mouseAimForward);
        aircraft.orientation.reOrigin(tempLocal);

        //Use the actual target for capture, but steer through a forward waypoint
        //on large turns.  A target directly behind has no lateral component and
        //must not turn a tiny pitch error into an unintended vertical reversal.
        double angleOffTarget = Math.toDegrees(Math.acos(clamp(tempLocal.z, -1.0, 1.0)));
        updateAssistance(aircraft, aimYaw, aimPitch, overrides, angleOffTarget);
        tempRight.set(0, 0, 1).rotate(aircraft.orientation);
        double headingYaw = Math.toDegrees(Math.atan2(tempRight.x, tempRight.z));
        double headingPitch = -Math.toDegrees(Math.asin(clamp(tempRight.y, -1, 1)));
        double yawError = (aimYaw - headingYaw) % 360D;
        if (yawError > 180D) yawError -= 360D;
        if (yawError < -180D) yawError += 360D;
        if (Math.abs(yawError) > 179.999D) {
            yawError = Math.abs(yawError) * lastTurnDirection;
        } else if (Math.abs(yawError) > 1D) {
            lastTurnDirection = Math.signum(yawError);
        }
        if (Math.abs(yawError) > MAX_GUIDANCE_YAW || Math.abs(aimPitch - headingPitch) > MAX_GUIDANCE_PITCH) {
            aimOrientation.angles.set(headingPitch + clamp(aimPitch - headingPitch, -MAX_GUIDANCE_PITCH, MAX_GUIDANCE_PITCH),
                    headingYaw + clamp(yawError, -MAX_GUIDANCE_YAW, MAX_GUIDANCE_YAW), 0);
            aimOrientation.updateToAngles();
            tempLocal.set(0, 0, 1).rotate(aimOrientation).reOrigin(aircraft.orientation);
        }

        // Rudder: positive rudder = yaw right. Aim right = negative local X.
        double yawInput = -tempLocal.x * AUTOPILOT_GAIN;

        // Elevator: positive elevator = pitch up. Aim above = positive local Y.
        double pitchInput = tempLocal.y * AUTOPILOT_GAIN;

        // Roll: bank into the target direction.
        double aggressiveRoll = -tempLocal.x * AUTOPILOT_GAIN;

        // Wings level: counter current bank using aircraft's right vector world Y.
        // Negative because positive tempRight.y (banked right) needs negative aileron (roll left).
        tempRight.set(1, 0, 0).rotate(aircraft.orientation);
        double wingsLevelRoll = -tempRight.y * AUTOPILOT_GAIN;

        //Counter bank throughout a large turn instead of holding full aileron
        //until capture.  The bounded turn command keeps the wings below knife-edge.
        aggressiveRoll = clamp(aggressiveRoll, -1.5D, 1.5D);
        double blend = Math.min(1D, angleOffTarget / AGGRESSIVE_TURN_ANGLE);
        double rollInput = wingsLevelRoll + aggressiveRoll * blend;

        if (aircraft.groundDeviceCollective.isAirborne() && aircraft.axialVelocity > 0.25D) {
            aircraft.getControlDampingTime(dampingTimes, controlResponses, precisionGains, rateRetention, AUTOPILOT_GAIN, MAX_PRECISION_STIFFNESS);
            aircraft.getAngularVelocity(angularRate);

            //Learn residual trim after the turn slows. Fade it out at the
            //precision boundary and clear it for axes taken over by the pilot.
            boolean canIntegrate = angleOffTarget < AGGRESSIVE_TURN_ANGLE;
            double pitchTrimError = Math.abs(angularRate.x) < 0.2D || pitchInput * integralInputs.x < 0 ? pitchInput : 0;
            double yawTrimError = Math.abs(angularRate.y) < 0.2D || yawInput * integralInputs.y < 0 ? yawInput : 0;
            double trimLearning = flightPathAligned ? 0.1D : 1D;
            integralInputs.set(updateIntegral(integralInputs.x, pitchTrimError * trimLearning, canIntegrate && !keyboardPitch),
                    updateIntegral(integralInputs.y, yawTrimError * trimLearning, canIntegrate && !keyboardYaw),
                    updateIntegral(integralInputs.z, rollInput * precisionGains.z, canIntegrate && !keyboardRoll));
            double precisionBlend = clamp(2D * (1D - blend), 0D, 1D);

            //Limit response throughout the turn. Interpolating directly in
            //angle would give a quadratic command and a sharp change near capture.
            double gainBlend = SETTLING_ANGLE / Math.max(SETTLING_ANGLE, angleOffTarget);
            double maxStiffness = MAX_TURN_STIFFNESS + (MAX_PRECISION_STIFFNESS - MAX_TURN_STIFFNESS) * gainBlend;
            double turnStiffness = Math.min(maxStiffness, MAX_TURN_COMMAND / Math.max(0.000001D, Math.hypot(tempLocal.x, tempLocal.y)));
            pitchInput *= getCommandGain(controlResponses.x, turnStiffness);
            yawInput *= getCommandGain(controlResponses.y, turnStiffness);
            rollInput *= getCommandGain(controlResponses.z, maxStiffness);

            pitchInput += integralInputs.x * precisionBlend;
            yawInput += integralInputs.y * precisionBlend;
            rollInput += integralInputs.z * precisionBlend;

            //Heavy aircraft need to start braking before the precision window.
            pitchInput = dampApproach(pitchInput, -Math.toRadians(angularRate.x) * AUTOPILOT_GAIN, dampingTimes.x, rateRetention.x, controlResponses.x);
            yawInput = dampApproach(yawInput, -Math.toRadians(angularRate.y) * AUTOPILOT_GAIN, dampingTimes.y, rateRetention.y, controlResponses.y);
            rollInput = dampApproach(rollInput, Math.toRadians(angularRate.z) * AUTOPILOT_GAIN, dampingTimes.z, rateRetention.z, controlResponses.z);

            //Balance the tail after rate feedback so a change in airflow does not
            //get damped as a steering command. Leave severe slips free to recover.
            localAirflow.set(aircraft.motion).normalize().reOrigin(aircraft.orientation);
            pitchInput += (aircraft.getAirborneElevatorOffset() - airflowAngle(localAirflow.y)) / EntityVehicleF_Physics.MAX_ELEVATOR_ANGLE;
            yawInput += airflowAngle(localAirflow.x) / EntityVehicleF_Physics.MAX_RUDDER_ANGLE;
        } else {
            integralInputs.set(0, 0, 0);
        }

        // Clamp to control surface limits.
        double maxAil = EntityVehicleF_Physics.MAX_AILERON_ANGLE;
        double maxElev = EntityVehicleF_Physics.MAX_ELEVATOR_ANGLE;
        double maxRud = EntityVehicleF_Physics.MAX_RUDDER_ANGLE;

        //The solver adds the pilot's trim to each surface. Compensate it
        //directly on assisted axes so even full trim cannot exhaust the integrator.
        //Leave axes under manual control untouched.
        if (!keyboardRoll) {
            double aileronValue = clamp(rollInput * maxAil - aircraft.aileronTrimVar.currentValue, -maxAil, maxAil);
            aircraft.aileronInputVar.setTo(aileronValue, false);
        }
        if (!keyboardPitch) {
            double elevatorValue = clamp(pitchInput * maxElev - aircraft.elevatorTrimVar.currentValue, -maxElev, maxElev);
            aircraft.elevatorInputVar.setTo(elevatorValue, false);
        }
        if (!keyboardYaw) {
            double rudderValue = clamp(yawInput * maxRud - aircraft.rudderTrimVar.currentValue, -maxRud, maxRud);
            aircraft.rudderInputVar.setTo(rudderValue, false);
        }
    }

    private static double airflowAngle(double component) {
        return clamp(Math.toDegrees(Math.asin(clamp(component, -1D, 1D))), -MAX_AIRFLOW_COMPENSATION, MAX_AIRFLOW_COMPENSATION);
    }

    private static double getCommandGain(double response, double maxStiffness) {
        return response > maxStiffness ? maxStiffness / response : 1D;
    }

    private static double dampApproach(double input, double closingRate, double lead, double retention, double response) {
        //Predict the next rate using the same implicit step as the force solver.
        //The current angular velocity already includes the previous command.
        double feedback = lead * response;
        return Double.isFinite(closingRate) ? (input - closingRate * lead * retention) / (1D + feedback) : input;
    }

    private static double updateIntegral(double correction, double input, boolean enabled) {
        if (!enabled) {
            return 0;
        }
        double updated = clamp(correction + input * AUTOPILOT_INTEGRAL_GAIN, -MAX_INTEGRAL_INPUT, MAX_INTEGRAL_INPUT);
        double output = input + updated;
        //Allow unwinding, but do not build up correction while the surface is saturated.
        return Math.abs(output) <= 1D || output * input < 0 ? updated : correction;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
