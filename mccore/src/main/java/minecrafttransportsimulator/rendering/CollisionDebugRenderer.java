package minecrafttransportsimulator.rendering;

import java.util.Collections;
import java.util.List;

import minecrafttransportsimulator.baseclasses.BlockHitResult;
import minecrafttransportsimulator.baseclasses.BoundingBox;
import minecrafttransportsimulator.baseclasses.BoundingBoxHitResult;
import minecrafttransportsimulator.baseclasses.ColorRGB;
import minecrafttransportsimulator.baseclasses.Point3D;
import minecrafttransportsimulator.baseclasses.TransformationMatrix;
import minecrafttransportsimulator.entities.components.AEntityE_Interactable;
import minecrafttransportsimulator.entities.components.AEntityF_Multipart;
import minecrafttransportsimulator.entities.instances.APart;
import minecrafttransportsimulator.jsondefs.JSONCollisionGroup;
import minecrafttransportsimulator.jsondefs.JSONCollisionGroup.CollisionType;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import minecrafttransportsimulator.rendering.RenderableData.LightingMode;

/** Client-side F3+B outlines, picking and translucent selection for vehicle and part collisions. */
public final class CollisionDebugRenderer {
    private static final double INSPECTION_DISTANCE = 64;
    private static final Tint INTERACTION = new Tint(new ColorRGB(0x56FFEF));
    private static final Tint SOLID = new Tint(new ColorRGB(0x32FF95));
    private static final Tint DAMAGE = new Tint(new ColorRGB(0x60FF4A));
    private static final Tint[] ARMOR_COLORS = new Tint[181];
    private static final RenderableData selection = new RenderableData(new RenderableVertices(true), "mts:textures/rendering/light.png");
    private static final RenderableData selectionLines = new RenderableData(new RenderableVertices(false));
    private static final Point3D selectionOffset = new Point3D();
    private static List<BoundingBox> selectedGroup;
    private static final Point3D camera = new Point3D();
    private static final Point3D direction = new Point3D();
    private static final Point3D start = new Point3D();
    private static final Point3D end = new Point3D();
    private static double distance;
    private static BoundingBoxHitResult hit;
    private static int groupIndex;
    private static double slope;

    static {
        // Nominal millimetres, from turquoise through green and yellow to red.
        for (int mm = 0; mm < ARMOR_COLORS.length; ++mm) {
            float[] rgb = ColorRGB.HSVtoRGB(168F - 168F * mm / (ARMOR_COLORS.length - 1), 0.90F, 1F);
            ARMOR_COLORS[mm] = new Tint(new ColorRGB(rgb[0], rgb[1], rgb[2], false));
        }
        selection.setLightMode(LightingMode.IGNORE_ALL_LIGHTING);
        selection.setAlpha(0.48F);
    }

    private CollisionDebugRenderer() {
    }

    /** The column-major model-view includes the offset from the render origin to the actual camera. */
    public static void beginFrame(Point3D origin, float[] view) {
        hit = null;
        selectedGroup = null;
        distance = 0;
        if (InterfaceManager.clientInterface.isGUIOpen()) {
            return;
        }

        // Invert the rigid view transform. The camera looks along negative view Z.
        camera.set(origin.x - (view[0] * view[12] + view[1] * view[13] + view[2] * view[14]),
                   origin.y - (view[4] * view[12] + view[5] * view[13] + view[6] * view[14]),
                   origin.z - (view[8] * view[12] + view[9] * view[13] + view[10] * view[14]));
        direction.set(-view[2], -view[6], -view[10]).normalize();
        BlockHitResult block = InterfaceManager.clientInterface.getClientWorld().getBlockHit(camera, end.set(direction).scale(INSPECTION_DISTANCE));
        distance = block == null ? INSPECTION_DISTANCE : camera.distanceTo(block.hitPosition);
    }

    /** Only boxes submitted by the solid pass participate in selection, including non-clickable groups. */
    public static void renderOutlines(AEntityE_Interactable<?> entity, TransformationMatrix transform) {
        // Test in the current tick's coordinates, undoing the interpolated translation used for drawing.
        start.set(camera).add(-transform.m03, -transform.m13, -transform.m23);
        end.set(start).addScaled(direction, distance);
        boolean clickable = !(entity instanceof APart) || ((APart) entity).canBeClicked();
        for (BoundingBox box : entity.collisionBoxes) {
            // Locked parts still have physical collision groups, even when their interaction boxes are hidden.
            if (!clickable && (box.groupDef == null || (box.collisionTypes.size() == 1 && box.collisionTypes.contains(CollisionType.CLICK)))) {
                continue;
            }
            box.renderWireframe(entity, transform, null, colorFor(box).outline);
            if (distance <= 0 || box.getMaxX() < Math.min(start.x, end.x) || box.getMinX() > Math.max(start.x, end.x)
                    || box.getMaxY() < Math.min(start.y, end.y) || box.getMinY() > Math.max(start.y, end.y)
                    || box.getMaxZ() < Math.min(start.z, end.z) || box.getMinZ() > Math.max(start.z, end.z)) {
                continue;
            }

            BoundingBoxHitResult candidate = box.getIntersection(start, end);
            if (candidate != null) {
                double candidateDistance = start.distanceTo(candidate.position);
                if (candidateDistance < distance) {
                    hit = candidate;
                    distance = candidateDistance;
                    end.set(candidate.position);
                    groupIndex = box.groupDef != null && entity.definition.collisionGroups != null ? entity.definition.collisionGroups.indexOf(box.groupDef) + 1 : 0;
                    // Groups are activated as a unit. Use the owning instance's boxes, since definitions are shared.
                    selectedGroup = groupIndex > 0 ? entity.definitionCollisionBoxes.get(groupIndex - 1) : Collections.singletonList(box);
                    selectionOffset.set(transform.m03, transform.m13, transform.m23);
                    Point3D normal = candidate.normal.copy().normalize();
                    normal.reOrigin(entity instanceof APart ? ((APart) entity).masterEntity.orientation : entity.orientation);
                    slope = Math.toDegrees(Math.asin(Math.min(1, Math.abs(normal.y))));
                }
            }
        }
    }

    public static boolean hasArmor(JSONCollisionGroup group) {
        return group != null && (group.volumetricArmor || group.armorThickness > 0 || group.heatArmorThickness > 0);
    }

    private static class Tint {
        final ColorRGB outline;
        final ColorRGB highlight;

        Tint(ColorRGB highlight) {
            this.highlight = highlight;
            this.outline = new ColorRGB(highlight.red * 0.68F, highlight.green * 0.68F, highlight.blue * 0.68F, false);
        }
    }

    private static Tint colorFor(BoundingBox box) {
        JSONCollisionGroup group = box.groupDef;
        if (hasArmor(group)) {
            double thickness = group.volumetricArmor ? 2000 * Math.min(box.widthRadius, Math.min(box.heightRadius, box.depthRadius))
                    : group.armorThickness > 0 ? group.armorThickness : group.heatArmorThickness;
            return ARMOR_COLORS[(int) Math.round(Math.max(0, Math.min(ARMOR_COLORS.length - 1, thickness)))];
        }
        if (group == null || box.definition.action != null) {
            return INTERACTION;
        }
        if (box.collisionTypes.contains(CollisionType.BULLET) || box.collisionTypes.contains(CollisionType.ATTACK)) {
            return DAMAGE;
        }
        return box.collisionTypes.contains(CollisionType.CLICK) ? INTERACTION : SOLID;
    }

    public static boolean hasSelection() {
        return selectedGroup != null && InterfaceManager.renderingInterface.shouldRenderBoundingBoxes();
    }

    /** The two overlay buffers use separate depth-free render states from ordinary collision outlines. */
    public static boolean isOverlay(RenderableData data) {
        return data == selection || data == selectionLines;
    }

    /** Called once after the world buffers have been drawn, with coordinates relative to the final pass origin. */
    public static void renderSelection(Point3D renderOrigin) {
        renderGroup(renderOrigin, selection);
        renderGroup(renderOrigin, selectionLines);
        selectedGroup = null;
    }

    private static void renderGroup(Point3D renderOrigin, RenderableData data) {
        for (BoundingBox box : selectedGroup) {
            data.transform.resetTransforms();
            data.transform.setTranslation(box.globalCenter.x - renderOrigin.x + selectionOffset.x,
                                          box.globalCenter.y - renderOrigin.y + selectionOffset.y,
                                          box.globalCenter.z - renderOrigin.z + selectionOffset.z);
            if (box.isOBB()) {
                data.transform.applyRotation(box.orientation);
            }
            data.setBoxBounds(box, data.vertexObject.isLines);
            data.setColor(colorFor(box).highlight);
            data.render();
        }
    }

    public static BoundingBoxHitResult getHit() {
        return hit;
    }

    public static int getGroupIndex() {
        return groupIndex;
    }

    public static double getSlope() {
        return slope;
    }

    public static double getImpactAngle() {
        return Math.toDegrees(Math.acos(Math.abs(hit.normal.dotProduct(direction, true))));
    }

    public static double getEffectiveThickness(double nominalThickness) {
        if (hit.box.groupDef.volumetricArmor) {
            return AEntityF_Multipart.getPhysicalArmorThickness(hit, direction);
        }
        return AEntityF_Multipart.getEffectiveArmorThickness(hit, direction, nominalThickness);
    }
}
