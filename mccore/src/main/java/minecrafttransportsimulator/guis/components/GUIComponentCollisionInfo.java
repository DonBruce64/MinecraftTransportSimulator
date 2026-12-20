package minecrafttransportsimulator.guis.components;

import java.util.Locale;
import java.util.StringJoiner;

import minecrafttransportsimulator.baseclasses.BoundingBox;
import minecrafttransportsimulator.baseclasses.ColorRGB;
import minecrafttransportsimulator.jsondefs.JSONCollisionGroup;
import minecrafttransportsimulator.jsondefs.JSONCollisionGroup.CollisionType;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import minecrafttransportsimulator.rendering.CollisionDebugRenderer;
import minecrafttransportsimulator.rendering.RenderText;
import minecrafttransportsimulator.rendering.RenderText.TextAlignment;
import minecrafttransportsimulator.rendering.RenderableData;
import minecrafttransportsimulator.rendering.RenderableData.LightingMode;
import minecrafttransportsimulator.rendering.RenderableVertices;
import minecrafttransportsimulator.systems.LanguageSystem;
import minecrafttransportsimulator.systems.LanguageSystem.LanguageEntry;

/** Details for the collision under the crosshair in F3+B mode. */
public class GUIComponentCollisionInfo extends AGUIComponent {
    private static final ColorRGB LABEL_COLOR = new ColorRGB(0xC4CDCF);
    private static final int PADDING = 6;
    private static final int GAP = 12;
    private static final int HOTBAR_HEIGHT = 24;
    private static final int PANEL_Z = 380;
    private final String[] labels = new String[5];
    private final String[] values = new String[labels.length];
    private int rows;

    public GUIComponentCollisionInfo() {
        super(0, 0, 0, 0);
        renderable = new RenderableData(RenderableVertices.createSprite(1, null, null), "mts:textures/rendering/light.png");
        renderable.setColor(new ColorRGB(0x151C21));
        renderable.setAlpha(0.76F);
        renderable.setLightMode(LightingMode.IGNORE_ALL_LIGHTING);
        renderable.setDepthWriting(true);
    }

    @Override
    public void render(AGUIBase gui, int mouseX, int mouseY, boolean renderBright, boolean renderLitTexture, boolean blendingEnabled, float partialTicks) {
        if (!blendingEnabled || renderLitTexture || !InterfaceManager.renderingInterface.shouldRenderBoundingBoxes()
                || InterfaceManager.clientInterface.isGUIOpen() || CollisionDebugRenderer.getHit() == null) {
            return;
        }

        BoundingBox box = CollisionDebugRenderer.getHit().box;
        JSONCollisionGroup group = box.groupDef;
        boolean armored = CollisionDebugRenderer.hasArmor(group);
        String title = box.isOBB() ? "OBB" : "AABB";
        if (armored) {
            title = (group.volumetricArmor ? LanguageSystem.DEBUG_COLLISION_VOLUME : LanguageSystem.DEBUG_COLLISION_ARMOR).getCurrentValue() + "  ·  " + title;
        }
        int groupIndex = CollisionDebugRenderer.getGroupIndex();
        if (groupIndex > 0) {
            title += "  ·  " + String.format(LanguageSystem.DEBUG_COLLISION_GROUP.getCurrentValue(), groupIndex, group.collisions.indexOf(box.definition) + 1);
        }

        rows = 0;
        if (!armored && box.collisionTypes != null && !box.collisionTypes.isEmpty()) {
            StringJoiner types = new StringJoiner(", ");
            for (CollisionType type : box.collisionTypes) {
                types.add(type.name().toLowerCase(Locale.ROOT));
            }
            addRow(LanguageSystem.DEBUG_COLLISION_TYPES, types.toString());
        }
        if (!armored || group.volumetricArmor) {
            addRow(LanguageSystem.DEBUG_COLLISION_SIZE, String.format(Locale.ROOT, LanguageSystem.DEBUG_COLLISION_METRES.getCurrentValue(),
                    box.widthRadius * 2, box.heightRadius * 2, box.depthRadius * 2));
        } else if (group.armorThickness > 0) {
            addRow(LanguageSystem.DEBUG_COLLISION_THICKNESS, millimetres(group.armorThickness));
        }
        addRow(LanguageSystem.DEBUG_COLLISION_SLOPE, Math.round(CollisionDebugRenderer.getSlope()) + "°");
        addRow(LanguageSystem.DEBUG_COLLISION_IMPACT, Math.round(CollisionDebugRenderer.getImpactAngle()) + "°");
        if (armored) {
            if (group.volumetricArmor || group.armorThickness > 0) {
                addRow(LanguageSystem.DEBUG_COLLISION_EFFECTIVE, millimetres(CollisionDebugRenderer.getEffectiveThickness(group.armorThickness)));
            }
            if (!group.volumetricArmor && group.heatArmorThickness > 0 && group.heatArmorThickness != group.armorThickness) {
                addRow(LanguageSystem.DEBUG_COLLISION_HEAT, millimetres(CollisionDebugRenderer.getEffectiveThickness(group.heatArmorThickness)));
            }
        }
        drawPanel(gui, title);
    }

    private static String millimetres(double thickness) {
        return String.format(Locale.ROOT, LanguageSystem.DEBUG_COLLISION_MM.getCurrentValue(), thickness);
    }

    private void addRow(LanguageEntry label, String value) {
        labels[rows] = label.getCurrentValue();
        values[rows++] = value;
    }

    private void drawPanel(AGUIBase gui, String title) {
        float contentWidth = RenderText.getRenderedStringWidth(title, null);
        for (int i = 0; i < rows; ++i) {
            contentWidth = Math.max(contentWidth, RenderText.getRenderedStringWidth(labels[i], null) + GAP + RenderText.getRenderedStringWidth(values[i], null));
        }
        // Keep the crosshair clear even at large GUI scales.
        int y = gui.screenHeight / 2 + GAP;
        float lineHeight = RenderText.getHeight(1) + 1;
        float contentHeight = (rows + 1) * lineHeight + 3;
        float availableHeight = gui.screenHeight - y - HOTBAR_HEIGHT - 2 * PADDING;
        float scale = Math.min(0.9F, Math.min((gui.screenWidth - 4 * PADDING) / contentWidth, availableHeight / contentHeight));
        if (scale <= 0) {
            return;
        }
        int width = (int) Math.ceil(contentWidth * scale) + 2 * PADDING;
        int height = (int) Math.ceil(contentHeight * scale) + 2 * PADDING;
        int x = Math.min(gui.screenWidth / 2 + GAP, gui.screenWidth - width - PADDING);
        renderable.vertexObject.setSpriteProperties(0, 0, 0, width, height, 0, 0, 1, 1);
        renderable.transform.setTranslation(x, -y, PANEL_Z);
        renderable.render();

        textPosition.set(x + PADDING, -y - PADDING, PANEL_Z + 2);
        RenderText.drawText(title, null, textPosition, ColorRGB.WHITE, TextAlignment.LEFT_ALIGNED, scale, false, 0, true, gui.worldLightValue);
        double rowY = y + PADDING + (lineHeight + 3) * scale;
        for (int i = 0; i < rows; ++i) {
            textPosition.set(x + PADDING, -rowY, PANEL_Z + 2);
            RenderText.drawText(labels[i], null, textPosition, LABEL_COLOR, TextAlignment.LEFT_ALIGNED, scale, false, 0, true, gui.worldLightValue);
            textPosition.set(x + width - PADDING, -rowY, PANEL_Z + 2);
            RenderText.drawText(values[i], null, textPosition, ColorRGB.WHITE, TextAlignment.RIGHT_ALIGNED, scale, false, 0, true, gui.worldLightValue);
            rowY += lineHeight * scale;
        }
    }
}
