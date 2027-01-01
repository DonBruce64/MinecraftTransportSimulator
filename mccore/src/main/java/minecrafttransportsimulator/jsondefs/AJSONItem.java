package minecrafttransportsimulator.jsondefs;

import java.io.IOException;
import java.util.List;

import com.google.gson.TypeAdapter;
import com.google.gson.annotations.JsonAdapter;
import com.google.gson.annotations.SerializedName;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;

import minecrafttransportsimulator.baseclasses.ColorRGB;
import minecrafttransportsimulator.packloading.JSONParser.JSONDescription;
import minecrafttransportsimulator.packloading.JSONParser.JSONRequired;

/**
 * Base JSON class for all pack-loaded item JSONs.
 *
 * @author don_bruce
 */
public abstract class AJSONItem extends AJSONBase {
    /**
     * Generic variable used to represent the general properties of this pack item.  Extend this and
     * reference it in the generic for all sub-classes.
     */
    @JSONRequired
    @JSONDescription("Common and core content to all JSONs.")
    public General general;

    public static class General {
        @JSONDescription("Set to true to hide this item on creative tabs.")
        public boolean hideOnCreativeTab;

        @JSONDescription("Optional custom creative-inventory side-tab assignment.  May be one exact tab name or a list of names to show this item in multiple tabs.  Add 'default' to the list to also show it in the normal pack tab.  Missing, blank, duplicate, or unknown-only assignments place the item in the default tab.  A customTabGroups value on a specific definition overrides this general value.")
        public Object customTabGroups;

        @JSONDescription("If true, using a paint gun on this object will not open the repainting GUI and its definition cannot be changed by a repaint request.")
        public boolean disableRepaint;

        @JSONDescription("The name of this content.  Will be displayed in item form.  Note that if the content is a type that has a set of definitions, then this name is ignored and the appropriate definition name is used instead.")
        public String name;

        @JSONDescription("An optional description.  Will be rendered as an item tooltip.  Unlike the name parameter, descriptions on definitions are appended to this description, and do not overwrite it.  The idea behind this is that some variants need extra text to tell why they are different from one another, but shouldn't require re-writing the main description.")
        public String description;

        @JSONDescription("The optional stack size for this item.  Items with this set will stack to the size specified, up to the standard stack size of 64.  This of course won't work if the item has NBT on it, such as used engines.")
        public int stackSize;

        @JSONDescription("How much health the entity that this item spawns has.  When the damage reaches the health amount, the entity will execute its 'death' logic.  What exactly this entails depends on what the entity is.  Some entities do not have any logic for death, and items that don't spawn entities don't use this parameter at all.  Leaving this out will make the entity have infinite health.")
        public int health;

        @JSONDescription("If true, a vehicle explodes when it runs out of health or is destroyed outright. The despawn timer only controls wreck removal. Parts explode only when destroyed, never when disabled. Set to false to suppress the explosion or omit to keep the original behavior.")
        @JsonAdapter(OptionalBooleanAdapter.class)
        public Boolean canExplode;

        @JSONDescription("Damage to entities at the center of the explosion. Falls off to zero at the blast radius. Requires canExplode and a positive blastRadiusXZ.")
        public float blastDamage;

        @JSONDescription("Knockback strength for players and mobs at the center of the explosion. Decreases with distance and cover. Works even with zero blastDamage. Defaults to 0.")
        public float knockback;

        @JSONDescription("Horizontal radius of explosion damage and knockback, in blocks.")
        public float blastRadiusXZ;

        @JSONDescription("Vertical radius of explosion damage and knockback, in blocks. Defaults to blastRadiusXZ.")
        public float blastRadiusY;

        @JSONDescription("Block-breaking strength at the center of the explosion. Requires canExplode and vehicleBlockBreaking on the server.")
        public float blastStrength;

        @JSONDescription("Horizontal block-breaking radius, in blocks. Defaults to twice blastStrength.")
        public float blastStrengthRadiusXZ;

        @JSONDescription("Vertical block-breaking radius, in blocks. Defaults to the horizontal block-breaking radius.")
        @SerializedName(value = "blastStrengthY", alternate = "blastStrengthRadiusY")
        public float blastStrengthY;

        @JSONRequired
        @JSONDescription("A set of lists of material lists that are required to create this component.  Normally, items have just one list, but can have multiple for multiple ways to craft the item.  This allows for incorperation of modded items, as well as different Minecraft versions.  The format for each material entry in each list is <GiveString:Metadata:Qty> on 1.12.2, and <GiveString:Qty> on higher versions.  Where GiveString is the name of the item that's found in the /give command, Metadata is the metadata of the item, and Qty is the quantity needed.  Should a component have no materials (and no extraMaterialLists, if it uses definitions) it will not be available for crafting in any benches.  If you wish to use OreDict, simply replace the GiveString with the OreDict name, and omit the Metadata parameter if on 1.12.2.")
        public List<List<String>> materialLists;

        @JSONDescription("Like materialLists, but these materials, in combination with an existing instance of this item, can be used to craft a fresh copy.")
        public List<List<String>> repairMaterialLists;

        @JSONDescription("Like materialLists, but these materials are dropped after crafting.  Think returning a bucket after needing a bucket of water.")
        public List<List<String>> returnedMaterialLists;

        @JSONDescription("An optional oreDict name for this item.  This will make the item be part of the specified oreDict.  Note that you may use custom oreDict names if you want multiple items to be the same ingredient.")
        public String oreDict;

        @JSONDescription("Radius of scan for the radar in degrees. A value of 60 here means a total coverage of 120 degrees.")
        public double radarWidth;

        @JSONDescription("How far away this radar can detect things, in blocks.")
        public double radarRange;

        @JSONDescription("If true, this item is sharp enough to cut grapple lines.  Players holding it can attack a grapple's line to snap it.")
        public boolean canCutGrappleLines;

        //Moved from multiple locations.
        //Vehicle was deprecated for vehicle type.
        //Part was for part type, and went to generic.
        //Decor was for decor type, and went to decor
        //Pole was for pole type, and went to pole.
        //Item was for item type, and went in item.
        @Deprecated
        public String type;

        //Moved from MultiModelProvider during common JSON overhauling.
        @Deprecated
        public String modelName;

        //Moved from Vehicle during common JSON overhauling.
        @Deprecated
        public boolean isAircraft;
        @Deprecated
        public boolean isBlimp;
        @Deprecated
        public boolean openTop;
        @Deprecated
        public int emptyMass;

        //Moved from Part during common JSON overhauling.
        @Deprecated
        public String customType;
        @Deprecated
        public boolean useVehicleTexture;

        //Moved from Decor during common JSON overhauling.
        @Deprecated
        public float width;
        @Deprecated
        public float height;
        @Deprecated
        public float depth;
        @Deprecated
        public List<String> itemTypes;
        @Deprecated
        public List<String> partTypes;
        @Deprecated
        public List<String> items;

        //Moved from Pole during common JSON overhauling.
        @Deprecated
        public float radius;

        //Moved from Skin during common JSON overhauling.
        @Deprecated
        public String packID;
        @Deprecated
        public String systemName;

        //These came from both Decor and Pole.
        @Deprecated
        public TextLine[] textLines;
        @Deprecated
        public List<JSONText> textObjects;

        @Deprecated
        public static class TextLine {
            public int characters;
            public float xPos;
            public float yPos;
            public float zPos;
            public float scale;
            public ColorRGB color;
        }

        @Deprecated
        public List<String> materials;

        @Deprecated
        public List<String> repairMaterials;
    }

    /** The standard pack adapter omits false, which would restore legacy explosions on export. */
    private static final class OptionalBooleanAdapter extends TypeAdapter<Boolean> {
        @Override
        public Boolean read(JsonReader reader) throws IOException {
            return reader.nextBoolean();
        }

        @Override
        public void write(JsonWriter writer, Boolean value) throws IOException {
            writer.value(value);
        }
    }
}
