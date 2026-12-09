package minecrafttransportsimulator.guis.components;

import java.nio.FloatBuffer;
import java.util.List;
import java.util.Objects;

import minecrafttransportsimulator.baseclasses.BoundingBox;
import minecrafttransportsimulator.baseclasses.ColorRGB;
import minecrafttransportsimulator.baseclasses.Point3D;
import minecrafttransportsimulator.entities.components.AEntityB_Existing;
import minecrafttransportsimulator.entities.instances.EntityVehicleF_Physics;
import minecrafttransportsimulator.entities.instances.PartGun;
import minecrafttransportsimulator.jsondefs.JSONPart.LockOnType;
import minecrafttransportsimulator.mcinterface.IWrapperEntity;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import minecrafttransportsimulator.rendering.RenderText;
import minecrafttransportsimulator.rendering.RenderText.TextAlignment;
import minecrafttransportsimulator.rendering.RenderableData;
import minecrafttransportsimulator.rendering.RenderableData.LightingMode;
import minecrafttransportsimulator.rendering.RenderableVertices;
import minecrafttransportsimulator.systems.LanguageSystem;

/**
 * Draws the active gun's acquisition cone, visible contacts, and selected target.
 * The lock animation is visual feedback for the selection already made by {@link PartGun}.
 */
public class GUIComponentTargetingHUD extends AGUIComponent {
    private static final int CIRCLE_SEGMENTS = 64;
    private static final int FLOATS_PER_VERTEX = 8;
    private static final int VERTICES_PER_QUAD = 6;
    private static final int BRACKET_QUADS = 8;
    private static final int VALID_TARGET_QUADS = 4;
    private static final float RING_THICKNESS = 0.375F;
    private static final float BRACKET_THICKNESS = 1.25F;
    private static final float VALID_TARGET_THICKNESS = 0.6F;
    private static final float VALID_TARGET_PADDING = 2.0F;
    private static final float VALID_TARGET_SCALE = 0.5F;
    private static final float BRACKET_MINIMUM_SIZE = 12.0F;
    private static final float BRACKET_CORNER_LENGTH = 8.0F;
    private static final float TRACKING_START_PADDING = 28.0F;
    private static final float LOCKED_PADDING = 3.0F;
    private static final int ACQUISITION_ANIMATION_TICKS = 10;
    private static final int TARGETING_Z = 610;
    private static final double RING_SMOOTHING_SPEED = 24.0D;
    private static final long RING_SMOOTHING_RESET_NANOS = 250000000L;

    private final RenderableData ringRenderable;
    private final RenderableData validTargetRenderable;
    private final RenderableData bracketRenderable;
    private final FloatBuffer ringVertices;
    private final FloatBuffer validTargetVertices;
    private final FloatBuffer bracketVertices;

    private final Point3D coneAxisPoint = new Point3D();
    private final Point3D adjustedTargetCenter = new Point3D();
    private final Point3D targetCorner = new Point3D();
    private final float[] projectedBounds = new float[4];

    private PartGun coneGun;
    private PartGun trackedTargetGun;
    private Object trackedTarget;
    private long acquisitionStartTick;
    private float ringRadius;
    private boolean targetOnScreen;
    private boolean targetLocked;
    private float targetMinX;
    private float targetMinY;
    private float targetMaxX;
    private float targetMaxY;
    private double smoothedRingCenterX;
    private double smoothedRingCenterY;
    private long lastRingRenderNanos;

    public GUIComponentTargetingHUD(int screenWidth, int screenHeight) {
        super(0, 0, screenWidth, screenHeight);
        visible = false;

        ringRenderable = createGeometry("TARGETING_RING", CIRCLE_SEGMENTS);
        validTargetRenderable = createGeometry("TARGETING_CONTACT", VALID_TARGET_QUADS);
        bracketRenderable = createGeometry("TARGETING_BRACKETS", BRACKET_QUADS);
        ringVertices = ringRenderable.vertexObject.vertices;
        validTargetVertices = validTargetRenderable.vertexObject.vertices;
        bracketVertices = bracketRenderable.vertexObject.vertices;
    }

    private static RenderableData createGeometry(String name, int quads) {
        FloatBuffer vertices = FloatBuffer.allocate(quads * VERTICES_PER_QUAD * FLOATS_PER_VERTEX);
        vertices.limit(0);
        RenderableData geometry = new RenderableData(new RenderableVertices(name, vertices, false));
        geometry.setLightMode(LightingMode.IGNORE_ALL_LIGHTING);
        geometry.setTransucentOverride();
        return geometry;
    }

    /** Shows the cone of the first gun with a target, or the first available cone when no gun has a target. */
    public void setGunGroup(List<PartGun> gunGroup, int soloGunIndex) {
        PartGun nextConeGun = null;
        PartGun nextTargetGun = null;
        Object nextTarget = null;
        if (gunGroup != null) {
            int startIndex = soloGunIndex < 0 ? 0 : soloGunIndex;
            int endIndex = soloGunIndex < 0 ? gunGroup.size() : Math.min(soloGunIndex + 1, gunGroup.size());
            for (int i = startIndex; i < endIndex; ++i) {
                PartGun gun = gunGroup.get(i);
                if (!gun.isValid || gun.getTrackingConeEnd() == null) {
                    continue;
                }
                if (nextConeGun == null) {
                    nextConeGun = gun;
                }
                if (gun.engineTarget != null && gun.engineTarget.isValid && gun.engineTarget.vehicleOn != null && !gun.engineTarget.vehicleOn.outOfHealth) {
                    nextTarget = gun.engineTarget.vehicleOn;
                } else if (gun.entityTarget != null && gun.entityTarget.isValid()) {
                    nextTarget = gun.entityTarget;
                }
                if (nextTarget != null) {
                    nextConeGun = gun;
                    nextTargetGun = gun;
                    break;
                }
            }
        }

        if (coneGun != nextConeGun) {
            lastRingRenderNanos = 0;
        }
        coneGun = nextConeGun;
        if (trackedTargetGun != nextTargetGun || !Objects.equals(trackedTarget, nextTarget)) {
            acquisitionStartTick = nextTargetGun != null ? nextTargetGun.ticksExisted : 0;
        }
        trackedTargetGun = nextTargetGun;
        trackedTarget = nextTarget;
        visible = coneGun != null;
    }

    private static void addRingVertex(FloatBuffer vertices, float radius, double angle) {
        addVertex(vertices, (float) (radius * Math.cos(angle)), (float) (radius * Math.sin(angle)));
    }

    private void setRingGeometry(float radius) {
        float innerRadius = Math.max(0, radius - RING_THICKNESS);
        ringVertices.clear();
        for (int segment = 0; segment < CIRCLE_SEGMENTS; ++segment) {
            double angle1 = Math.PI * 2D * segment / CIRCLE_SEGMENTS;
            double angle2 = Math.PI * 2D * (segment + 1) / CIRCLE_SEGMENTS;
            addRingVertex(ringVertices, radius, angle1);
            addRingVertex(ringVertices, radius, angle2);
            addRingVertex(ringVertices, innerRadius, angle1);
            addRingVertex(ringVertices, innerRadius, angle1);
            addRingVertex(ringVertices, radius, angle2);
            addRingVertex(ringVertices, innerRadius, angle2);
        }
        ringVertices.flip();
    }

    private static void addVertex(FloatBuffer vertices, float x, float y) {
        vertices.put(0);
        vertices.put(0);
        vertices.put(1);
        vertices.put(0);
        vertices.put(0);
        vertices.put(x);
        vertices.put(y);
        vertices.put(0);
    }

    @Override
    public int getZOffset() {
        return TARGETING_Z;
    }

    @Override
    public void render(AGUIBase gui, int mouseX, int mouseY, boolean renderBright, boolean renderLitTexture, boolean blendingEnabled, float partialTicks) {
        if (!blendingEnabled) {
            updateTargetProjection(gui, partialTicks);
            return;
        }

        renderAcquisitionRing(gui, partialTicks);
        renderValidTargets(gui, partialTicks);
        if (targetOnScreen) {
            bracketRenderable.setColor(targetLocked ? ColorRGB.RED : ColorRGB.WHITE);
            bracketRenderable.transform.setTranslation(0, 0, TARGETING_Z + 5);
            bracketRenderable.render();
        }
    }

    private void renderAcquisitionRing(AGUIBase gui, float partialTicks) {
        Point3D coneEnd = coneGun.getTrackingConeEnd();
        if (coneEnd == null) {
            return;
        }
        coneAxisPoint.set(coneEnd);
        if (coneGun.definition.gun.lockOnType == LockOnType.BORESIGHT) {
            applyPositionInterpolation(coneAxisPoint, coneGun, partialTicks);
        }
        Point3D projectedCenter = InterfaceManager.clientInterface.projectToScreen(coneAxisPoint, gui.screenWidth, gui.screenHeight);
        if (projectedCenter == null) {
            lastRingRenderNanos = 0;
            return;
        }
        double centerX = projectedCenter.x;
        double centerY = projectedCenter.y;

        //Acquisition cones update on game ticks.  Move the displayed centre toward each new
        //sample every render frame so the ring remains fluid at high client frame rates.
        long renderNanos = System.nanoTime();
        long elapsedNanos = renderNanos - lastRingRenderNanos;
        if (lastRingRenderNanos == 0 || elapsedNanos <= 0 || elapsedNanos > RING_SMOOTHING_RESET_NANOS) {
            smoothedRingCenterX = centerX;
            smoothedRingCenterY = centerY;
        } else {
            double elapsedSeconds = elapsedNanos / 1000000000.0D;
            double blend = 1.0D - Math.exp(-RING_SMOOTHING_SPEED * elapsedSeconds);
            smoothedRingCenterX += (centerX - smoothedRingCenterX) * blend;
            smoothedRingCenterY += (centerY - smoothedRingCenterY) * blend;
        }
        lastRingRenderNanos = renderNanos;

        //The interface FOV uses the vertical screen axis, matching this conversion.  The ring is
        //kept circular in screen space so it remains readable when its centre approaches an edge.
        double safeAngle = Math.min(89.0D, coneGun.definition.gun.lockMaxAngle);
        double halfFOV = Math.toRadians(Math.max(1.0D, Math.min(179.0D, InterfaceManager.clientInterface.getFOV()))) / 2D;
        double radius = gui.screenHeight / 2D * Math.tan(Math.toRadians(safeAngle)) / Math.tan(halfFOV);
        if (!Double.isFinite(radius) || radius < 1.0D) {
            return;
        }

        if (ringRadius != (float) radius) {
            ringRadius = (float) radius;
            setRingGeometry(ringRadius);
        }
        ringRenderable.transform.setTranslation(smoothedRingCenterX, -smoothedRingCenterY, TARGETING_Z);
        ringRenderable.render();
    }

    private void renderValidTargets(AGUIBase gui, float partialTicks) {
        for (EntityVehicleF_Physics vehicle : coneGun.trackingVehicleContacts) {
            if (vehicle.isValid && !vehicle.outOfHealth && vehicle != trackedTarget && projectBounds(vehicle.encompassingBox, vehicle, gui, partialTicks)) {
                renderValidTargetBox();
            }
        }
        for (IWrapperEntity entity : coneGun.trackingEntityContacts) {
            if (entity.isValid() && !entity.equals(trackedTarget) && projectBounds(entity.getBounds(), null, gui, partialTicks)) {
                renderValidTargetBox();
            }
        }
    }

    private void renderValidTargetBox() {
        float originalMinX = projectedBounds[0] - VALID_TARGET_PADDING;
        float originalMinY = projectedBounds[1] - VALID_TARGET_PADDING;
        float originalMaxX = projectedBounds[2] + VALID_TARGET_PADDING;
        float originalMaxY = projectedBounds[3] + VALID_TARGET_PADDING;
        float centerX = (originalMinX + originalMaxX) / 2F;
        float centerY = (originalMinY + originalMaxY) / 2F;
        float halfWidth = (originalMaxX - originalMinX) * VALID_TARGET_SCALE / 2F;
        float halfHeight = (originalMaxY - originalMinY) * VALID_TARGET_SCALE / 2F;
        float minX = centerX - halfWidth;
        float minY = centerY - halfHeight;
        float maxX = centerX + halfWidth;
        float maxY = centerY + halfHeight;
        float halfThickness = VALID_TARGET_THICKNESS / 2F;
        validTargetVertices.clear();
        addScreenQuad(validTargetVertices, minX, minY - halfThickness, maxX, minY + halfThickness);
        addScreenQuad(validTargetVertices, minX, maxY - halfThickness, maxX, maxY + halfThickness);
        addScreenQuad(validTargetVertices, minX - halfThickness, minY, minX + halfThickness, maxY);
        addScreenQuad(validTargetVertices, maxX - halfThickness, minY, maxX + halfThickness, maxY);
        validTargetVertices.flip();
        validTargetRenderable.transform.setTranslation(0, 0, TARGETING_Z + 2);
        validTargetRenderable.render();
    }

    private void updateTargetProjection(AGUIBase gui, float partialTicks) {
        targetOnScreen = false;
        text = null;
        if (trackedTarget == null) {
            return;
        }

        BoundingBox bounds;
        EntityVehicleF_Physics movingTarget = null;
        if (trackedTarget instanceof EntityVehicleF_Physics) {
            movingTarget = (EntityVehicleF_Physics) trackedTarget;
            if (!movingTarget.isValid || movingTarget.outOfHealth) {
                return;
            }
            bounds = movingTarget.encompassingBox;
        } else {
            IWrapperEntity entity = (IWrapperEntity) trackedTarget;
            if (!entity.isValid()) {
                return;
            }
            bounds = entity.getBounds();
        }

        if (!projectBounds(bounds, movingTarget, gui, partialTicks)) {
            return;
        }

        double minX = projectedBounds[0];
        double minY = projectedBounds[1];
        double maxX = projectedBounds[2];
        double maxY = projectedBounds[3];

        double acquisitionProgress = Math.min(1.0D, Math.max(0.0D, (trackedTargetGun.ticksExisted - acquisitionStartTick + partialTicks) / ACQUISITION_ANIMATION_TICKS));
        targetLocked = acquisitionProgress >= 1.0D;
        double padding = LOCKED_PADDING + (TRACKING_START_PADDING - LOCKED_PADDING) * (1.0D - acquisitionProgress);
        targetMinX = (float) (minX - padding);
        targetMinY = (float) (minY - padding);
        targetMaxX = (float) (maxX + padding);
        targetMaxY = (float) (maxY + padding);
        setBracketGeometry();

        text = targetLocked ? LanguageSystem.GUI_TARGET_LOCKED.getCurrentValue() : LanguageSystem.GUI_TARGET_TRACKING.getCurrentValue();
        textPosition.set(targetMaxX + 5, -targetMinY - 2, TARGETING_Z + 20);
        targetOnScreen = true;
    }

    private boolean projectBounds(BoundingBox bounds, AEntityB_Existing movingTarget, AGUIBase gui, float partialTicks) {
        adjustedTargetCenter.set(bounds.globalCenter);
        applyPositionInterpolation(adjustedTargetCenter, movingTarget, partialTicks);
        Point3D projectedCenter = InterfaceManager.clientInterface.projectToScreen(adjustedTargetCenter, gui.screenWidth, gui.screenHeight);
        if (projectedCenter == null) {
            return false;
        }

        double minX = projectedCenter.x;
        double minY = projectedCenter.y;
        double maxX = projectedCenter.x;
        double maxY = projectedCenter.y;
        for (int xSign = -1; xSign <= 1; xSign += 2) {
            for (int ySign = -1; ySign <= 1; ySign += 2) {
                for (int zSign = -1; zSign <= 1; zSign += 2) {
                    targetCorner.set(adjustedTargetCenter).add(xSign * bounds.widthRadius, ySign * bounds.heightRadius, zSign * bounds.depthRadius);
                    Point3D projectedCorner = InterfaceManager.clientInterface.projectToScreen(targetCorner, gui.screenWidth, gui.screenHeight);
                    if (projectedCorner != null) {
                        minX = Math.min(minX, projectedCorner.x);
                        minY = Math.min(minY, projectedCorner.y);
                        maxX = Math.max(maxX, projectedCorner.x);
                        maxY = Math.max(maxY, projectedCorner.y);
                    }
                }
            }
        }

        if (maxX - minX < BRACKET_MINIMUM_SIZE) {
            double extension = (BRACKET_MINIMUM_SIZE - (maxX - minX)) / 2D;
            minX -= extension;
            maxX += extension;
        }
        if (maxY - minY < BRACKET_MINIMUM_SIZE) {
            double extension = (BRACKET_MINIMUM_SIZE - (maxY - minY)) / 2D;
            minY -= extension;
            maxY += extension;
        }
        projectedBounds[0] = (float) minX;
        projectedBounds[1] = (float) minY;
        projectedBounds[2] = (float) maxX;
        projectedBounds[3] = (float) maxY;
        return true;
    }

    private void setBracketGeometry() {
        float cornerLength = Math.min(BRACKET_CORNER_LENGTH, Math.min((targetMaxX - targetMinX) / 3F, (targetMaxY - targetMinY) / 3F));
        float halfThickness = BRACKET_THICKNESS / 2F;
        bracketVertices.clear();

        addScreenQuad(bracketVertices, targetMinX, targetMinY - halfThickness, targetMinX + cornerLength, targetMinY + halfThickness);
        addScreenQuad(bracketVertices, targetMaxX - cornerLength, targetMinY - halfThickness, targetMaxX, targetMinY + halfThickness);
        addScreenQuad(bracketVertices, targetMinX, targetMaxY - halfThickness, targetMinX + cornerLength, targetMaxY + halfThickness);
        addScreenQuad(bracketVertices, targetMaxX - cornerLength, targetMaxY - halfThickness, targetMaxX, targetMaxY + halfThickness);

        addScreenQuad(bracketVertices, targetMinX - halfThickness, targetMinY, targetMinX + halfThickness, targetMinY + cornerLength);
        addScreenQuad(bracketVertices, targetMaxX - halfThickness, targetMinY, targetMaxX + halfThickness, targetMinY + cornerLength);
        addScreenQuad(bracketVertices, targetMinX - halfThickness, targetMaxY - cornerLength, targetMinX + halfThickness, targetMaxY);
        addScreenQuad(bracketVertices, targetMaxX - halfThickness, targetMaxY - cornerLength, targetMaxX + halfThickness, targetMaxY);
        bracketVertices.flip();
    }

    private static void addScreenQuad(FloatBuffer vertices, float minX, float minY, float maxX, float maxY) {
        //Screen Y grows down while GUI vertex Y grows up.
        addQuad(vertices, minX, -maxY, maxX, -minY);
    }

    private static void addQuad(FloatBuffer vertices, float minX, float minY, float maxX, float maxY) {
        addVertex(vertices, minX, minY);
        addVertex(vertices, maxX, minY);
        addVertex(vertices, maxX, maxY);
        addVertex(vertices, minX, minY);
        addVertex(vertices, maxX, maxY);
        addVertex(vertices, minX, maxY);
    }

    private static void applyPositionInterpolation(Point3D point, AEntityB_Existing vehicle, float partialTicks) {
        if (vehicle != null) {
            double priorTickOffset = 1.0D - partialTicks;
            point.x -= (vehicle.position.x - vehicle.prevPosition.x) * priorTickOffset;
            point.y -= (vehicle.position.y - vehicle.prevPosition.y) * priorTickOffset;
            point.z -= (vehicle.position.z - vehicle.prevPosition.z) * priorTickOffset;
        }
    }

    @Override
    public void renderText(boolean renderTextLit, int worldLightValue) {
        if (targetOnScreen && text != null) {
            RenderText.drawText(text, null, textPosition, targetLocked ? ColorRGB.RED : ColorRGB.WHITE, TextAlignment.LEFT_ALIGNED, 0.75F, false, 0, true, worldLightValue);
        }
    }
}
