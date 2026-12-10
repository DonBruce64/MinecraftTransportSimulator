package minecrafttransportsimulator.guis.components;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import minecrafttransportsimulator.baseclasses.RotationMatrix;
import minecrafttransportsimulator.baseclasses.TextureOverlaySwitchbox;
import minecrafttransportsimulator.baseclasses.TransformationMatrix;
import minecrafttransportsimulator.entities.components.AEntityD_Definable;
import minecrafttransportsimulator.jsondefs.JSONTextureOverlay;
import minecrafttransportsimulator.rendering.AModelParser;
import minecrafttransportsimulator.rendering.RenderableData;
import minecrafttransportsimulator.rendering.RenderableData.LightingMode;
import minecrafttransportsimulator.rendering.RenderableModelObject;
import minecrafttransportsimulator.rendering.RenderableVertices;

/**
 * Custom #D model render class.  This allows for rendering a parsed model into a GUI.
 * Mainly used to render vehicles, though can be used for other models if desired.
 * This class keeps a list of all parsed models for caching, as this allows for faster
 * switching as we don't need to parse the models each time we view them.  These lists
 * are cleared when the GUI containing this component is un-loaded.  Note that the
 * model and texture associated with this component may change while this component
 * is still active.  This is to allows us to use one component to render changing
 * models, say in a crafting bench for instance.  The same reasoning applies
 * for why the position is not static (though it is required at construction).
 *
 * @author don_bruce
 */
public class GUIComponent3DModel extends AGUIComponent {
    /**
     * Parsed vertex indexes.  Keyed by model name.
     */
    private static final Map<String, RenderableData> modelParsedObjects = new HashMap<>();
    private static final Map<String, RenderableVertices> overlayVertices = new HashMap<>();
    private static final Map<String, List<RenderableData>> modelOverlayObjects = new HashMap<>();
    private static final Map<String, Float> modelScalingFactors = new HashMap<>();
    private static final RotationMatrix ISOMETRIC_ROTATION = new RotationMatrix().setToAxisAngle(0, 1, 0, -45).multiply(new RotationMatrix().setToAxisAngle(0.70712, 0, -0.70712, 35.264));

    public final float scaleFactor;
    public final boolean isometric;
    public final boolean staticScaling;

    public boolean spin;
    public float scale = 1.0F;
    public String modelLocation;
    public String textureLocation;
    public List<String> textureOverlays = Collections.emptyList();
    public AEntityD_Definable<?> textureOverlaySource;
    private final TransformationMatrix previewTransform = new TransformationMatrix();

    public GUIComponent3DModel(int x, int y, float scaleFactor, boolean isometric, boolean spin, boolean staticScaling) {
        super(x, y, 0, 0);
        this.scaleFactor = scaleFactor;
        this.isometric = isometric;
        this.spin = spin;
        this.staticScaling = staticScaling;
    }

    @Override
    public int getZOffset() {
        return MODEL_DEFAULT_ZOFFSET;
    }

    /**
     * Renders the model that this component defines.
     */
    @Override
    public void render(AGUIBase gui, int mouseX, int mouseY, boolean renderBright, boolean renderLitTexture, boolean blendingEnabled, float partialTicks) {
        if (modelLocation == null) {
            return;
        }
        List<JSONTextureOverlay> animatedOverlays = textureOverlaySource != null ? textureOverlaySource.definition.rendering.textureOverlays : null;
        int animatedCount = animatedOverlays != null ? animatedOverlays.size() : 0;
        int layerCount = textureOverlays.size() + animatedCount;
        if (!blendingEnabled) {
            if (!modelParsedObjects.containsKey(modelLocation)) {
                List<RenderableVertices> parsedObjects = AModelParser.parseModel(modelLocation, false);
                //Remove any windows and "commented" objects from the model.  We don't want to render those.
                parsedObjects.removeIf(object -> object.name.toLowerCase(Locale.ROOT).contains("window") || object.name.startsWith("#"));

                //Get the min/max vertex values for the model so we know how much to scale it.
                //Also get how many vertices are in the model total for the final buffer.
                float minX = 999;
                float maxX = -999;
                float minY = 999;
                float maxY = -999;
                float minZ = 999;
                float maxZ = -999;
                int totalVertices = 0;
                for (RenderableVertices parsedObject : parsedObjects) {
                    totalVertices += parsedObject.vertices.capacity();
                    for (int i = 0; i < parsedObject.vertices.capacity(); i += 8) {
                        float xCoord = parsedObject.vertices.get(i + 5);
                        float yCoord = parsedObject.vertices.get(i + 6);
                        float zCoord = parsedObject.vertices.get(i + 7);
                        minX = Math.min(minX, xCoord);
                        maxX = Math.max(maxX, xCoord);
                        minY = Math.min(minY, yCoord);
                        maxY = Math.max(maxY, yCoord);
                        minZ = Math.min(minZ, zCoord);
                        maxZ = Math.max(maxZ, zCoord);
                    }
                }
                float globalMax = Math.max(Math.max(maxX - minX, maxY - minY), maxZ - minZ);
                modelScalingFactors.put(modelLocation, globalMax > 1.5 ? 1.5F / globalMax : 1.0F);

                //Cache the model now that we know how big it is.
                FloatBuffer totalModel = FloatBuffer.allocate(totalVertices);
                for (RenderableVertices parsedObject : parsedObjects) {
                    totalModel.put(parsedObject.vertices);
                    parsedObject.vertices.rewind();
                }
                totalModel.flip();
                boolean missingModel = AModelParser.isMissingModel(parsedObjects);
                RenderableVertices vertices = new RenderableVertices("GUI_3D_MODEL", totalModel, true, missingModel);
                modelParsedObjects.put(modelLocation, new RenderableData(vertices, textureLocation));

                if (RenderableData.GLOBAL_TEXTURE_NAME.equals(textureLocation)) {
                    FloatBuffer normalizedModel = FloatBuffer.allocate(totalVertices);
                    for (RenderableVertices parsedObject : parsedObjects) {
                        normalizedModel.put(parsedObject.createTextureNormalizedCopy().vertices.duplicate());
                    }
                    normalizedModel.flip();
                    overlayVertices.put(modelLocation, new RenderableVertices("GUI_3D_MODEL", normalizedModel, true, missingModel));
                }
            }
            RenderableData renderable = modelParsedObjects.get(modelLocation);
            renderable.transform.resetTransforms();
            renderable.transform.setTranslation(position);
            if (isometric) {
                renderable.transform.applyRotation(ISOMETRIC_ROTATION);
            }
            if (spin) {
                renderable.transform.applyRotation(new RotationMatrix().setToAxisAngle(0, 1, 0, (36 * System.currentTimeMillis() / 1000) % 360));
            }
            if (!staticScaling) {
                scale = modelScalingFactors.get(modelLocation);
            }
            double totalScale = scale * scaleFactor;
            renderable.setLightValue(gui.worldLightValue);
            renderable.setLightMode(renderBright ? LightingMode.IGNORE_ALL_LIGHTING : LightingMode.IGNORE_ORIENTATION_LIGHTING);
            renderable.transform.applyScaling(totalScale, totalScale, totalScale);
            renderable.setTexture(textureLocation);
            renderable.render();
            if (layerCount > 0) {
                previewTransform.set(renderable.transform);
            }
        } else if (layerCount > 0 && modelParsedObjects.containsKey(modelLocation)) {
            RenderableVertices vertices = overlayVertices.getOrDefault(modelLocation, modelParsedObjects.get(modelLocation).vertexObject);
            List<RenderableData> layers = modelOverlayObjects.computeIfAbsent(modelLocation, key -> new ArrayList<>());
            int[] baseDimensions = textureLocation != null && !RenderableData.GLOBAL_TEXTURE_NAME.equals(textureLocation)
                    ? RenderableModelObject.getTextureDimensions(textureLocation) : null;
            for (int order = 1; order <= layerCount; ++order) {
                String texture;
                double x = 0;
                double y = 0;
                float alpha = 1.0F;
                boolean bright = renderBright;
                if (order <= textureOverlays.size()) {
                    texture = textureOverlays.get(textureOverlays.size() - order);
                } else {
                    JSONTextureOverlay overlay = animatedOverlays.get(layerCount - order);
                    TextureOverlaySwitchbox switchbox = textureOverlaySource.textureOverlaySwitchboxes.get(overlay);
                    x = overlay.centerPoint.x;
                    y = overlay.centerPoint.y;
                    if (switchbox != null) {
                        if (!switchbox.runSwitchbox(partialTicks, false) && !overlay.blendedAnimations) {
                            continue;
                        }
                        x += switchbox.translation.x;
                        y += switchbox.translation.y;
                        alpha = switchbox.getVisibilityAlpha();
                        if (alpha <= 0.0F) {
                            continue;
                        }
                    }
                    texture = RenderableModelObject.resolveOverlayTexture(textureOverlaySource.definition, overlay.texture);
                    bright |= overlay.isBright;
                }
                while (order > layers.size()) {
                    RenderableData layer = new RenderableData(vertices, texture);
                    layer.setTransucentOverride();
                    layer.setTextureClampToTransparent();
                    layer.setRenderingOrder(layers.size() + 1);
                    layers.add(layer);
                }
                RenderableData layer = layers.get(order - 1);
                layer.setTexture(texture);
                int[] dimensions = RenderableModelObject.getTextureDimensions(texture);
                layer.setTextureOffset((float) (-x / dimensions[0]), (float) (-y / dimensions[1]));
                if (baseDimensions != null) {
                    layer.setTextureScale(baseDimensions[0] / (float) dimensions[0], baseDimensions[1] / (float) dimensions[1]);
                } else {
                    layer.setTextureScale(1, 1);
                }
                layer.setAlpha(alpha);
                layer.setLightValue(gui.worldLightValue);
                layer.setLightMode(bright ? LightingMode.IGNORE_ALL_LIGHTING : LightingMode.IGNORE_ORIENTATION_LIGHTING);
                layer.transform.set(previewTransform);
                layer.render();
            }
        }
    }

    /**
     * Clear the caches.  Call this when closing the GUI this component is a part of to free up RAM.
     */
    public static void clearModelCaches(AGUIBase gui) {
        modelParsedObjects.values().forEach(renderable -> renderable.destroy());
        modelParsedObjects.clear();
        overlayVertices.clear();
        modelOverlayObjects.values().forEach(layers -> layers.forEach(RenderableData::destroy));
        modelOverlayObjects.clear();
    }
}
