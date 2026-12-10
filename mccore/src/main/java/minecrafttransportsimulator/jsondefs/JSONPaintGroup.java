package minecrafttransportsimulator.jsondefs;

import java.util.Collections;
import java.util.List;

import minecrafttransportsimulator.packloading.JSONParser.JSONDescription;
import minecrafttransportsimulator.packloading.JSONParser.JSONRequired;
import minecrafttransportsimulator.packloading.PackResourceLoader;
import minecrafttransportsimulator.packloading.PackResourceLoader.ResourceType;

public class JSONPaintGroup {
    @JSONRequired
    @JSONDescription("The paint group name shown above the selected option in the paint gun.")
    public String name;

    @JSONDescription("Optional stable key for saved paint selections. Defaults to name. Use a unique key if the display name may change.")
    public String id;

    @JSONDescription("The texture prefix to which subName is appended. Accepts a normal definition texture name, a pack-relative textures/... path, or a packID:textures/... path. The .png suffix is optional.")
    public String texture;

    @JSONRequired
    @JSONDescription("Paint options in selector order. The paint gun inserts a free None option before these entries.")
    public List<PaintDefinition> definitions;

    public String getKey() {
        return id != null ? id : name;
    }

    public PaintDefinition getDefinition(String subName) {
        for (PaintDefinition option : definitions) {
            if (option.subName.equals(subName)) {
                return option;
            }
        }
        return null;
    }

    public String getTextureLocation(AJSONMultiModelProvider owner, PaintDefinition option, int textureIndex) {
        if (option.textureNames != null && !option.textureNames.isEmpty()) {
            int index = textureIndex >= 0 && textureIndex < option.textureNames.size() ? textureIndex : 0;
            String textureName = option.textureNames.get(index);
            return textureName.isEmpty() ? null : resolveTexture(owner, textureName);
        }
        return texture != null ? resolveTexture(owner, stripPng(texture) + option.subName) : null;
    }

    private static String resolveTexture(AJSONMultiModelProvider owner, String name) {
        String textureName = stripPng(name);
        if (textureName.startsWith("/") || textureName.contains(":")) {
            return textureName + ".png";
        }
        if (textureName.startsWith("textures/")) {
            return "/assets/" + owner.packID + "/" + textureName + ".png";
        }
        return PackResourceLoader.getPackResource(owner, ResourceType.PNG, textureName);
    }

    private static String stripPng(String name) {
        return name.endsWith(".png") ? name.substring(0, name.length() - 4) : name;
    }

    public static class PaintDefinition extends JSONSubDefinition {
        //Paint costs are optional and have their own recipe count.
        public PaintDefinition() {
            extraMaterialLists = Collections.emptyList();
        }

        public int getRecipeCount() {
            return extraMaterialLists == null || extraMaterialLists.isEmpty() ? 1 : extraMaterialLists.size();
        }
    }
}
