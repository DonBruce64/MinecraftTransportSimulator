package minecrafttransportsimulator.jsondefs;

import java.util.List;

import minecrafttransportsimulator.baseclasses.ColorRGB;
import minecrafttransportsimulator.baseclasses.Point3D;
import minecrafttransportsimulator.baseclasses.RotationMatrix;
import minecrafttransportsimulator.packloading.JSONParser.JSONDescription;
import minecrafttransportsimulator.packloading.JSONParser.JSONRequired;

public class JSONRendering {
    @JSONDescription("Ordered player-limb attachment definitions, supported on vehicles and parts. Seated entries use seatSlot, or omit it for the rider of a seat part itself. Exterior entries use range. The first active entry for a limb has priority. These client-side animations are controlled by the playerTweaks client config option.")
    public List<JSONPlayerAnimation> playerAnimations;

    public boolean hasActorPlayerAnimations() {
        if (playerAnimations != null) {
            for (JSONPlayerAnimation animation : playerAnimations) {
                if (animation.initiatingPlayerOnly) {
                    return true;
                }
            }
        }
        return false;
    }

    @JSONDescription("Text objects are used to render text on models.  This can be used for license plates on cars, tail numbers on planes, status information on fuel pumps, etc.  Every entry is its own text section, and therefore you can have multiple objects for different things.  For example, you may want to make a bus with light-up route signs with multiple characters, but also with two license plates that are limited to 7 characters.")
    public List<JSONText> textObjects;

    @JSONDescription("GUI text objects render in screen-space for the local player rather than on the model itself.  These use the same text parameters as textObjects, but pos is measured in screen pixels relative to the screen center, positive X moves right, positive Y moves down, scale 1 matches the standard GUI font size, and animations control when the text fades in or out on-screen.")
    public List<JSONText> guiTextObjects;

    @JSONDescription("Animated objects are the most complex part of rendering and will likely result in a few pack reloads before you get them right.  However, they are a powerful system that allows any type of rotation, including multi-axis for things like driveshafts and steering assemblies. The animated objects section is composed of a few fields, and a listing of one or more animations to apply on the object.  Objects require no special naming in the model, though some objects may require special names to work with other systems.  For example, a light would have to be named according to the light convention, but could also be specified in this section to rotate it.")
    public List<JSONAnimatedObject> animatedObjects;

    @JSONDescription("Texture overlays are transparent texture layers rendered over the model's normal texture.  Entries are composited from the bottom of the list upwards, so the first entry has the highest priority and appears on top of every later entry.  Each layer may be moved in texture space or controlled by visibility animations.")
    public List<JSONTextureOverlay> textureOverlays;

    @JSONDescription("Light objects are used to make parts of the model light.  No big surprise here.  Lights can either be as simple as a light-up texture, or more complex lighting operations like emissive textures and beams/flares.")
    public List<JSONLight> lightObjects;

    @JSONDescription("Camera objects allow you to define new camera points on entities.  These points, unlike the normal user camera, are locked to the position and rotation you specify, so they can be used for special areas, such as airplane landing gear, bus doors, and gun barrel edges.  To facilitate the last of these, camera objects may be rotated and translated via animations.")
    public List<JSONCameraObject> cameraObjects;

    @JSONDescription("A list of custom variable names. These may be assigned any name, and are used for custom animation that don't fit neatly into the pre-defined variables. The default panel will fit up to 4 of these. However, custom panels may be used to fit as many as you can put on the screen itself.")
    public List<String> customVariables;

    @JSONDescription("Sounds allow for, well, sounds.  Each sound block is keyed to variables that define if the sound is playing or not, how loud it it, etc.  While you can hook sounds to animations, they are rather limited in how they can be triggered and manipulated.  Sounds here allow for looping, pitch-shifting, volume control, etc.  This is where you'll want to define your sounds for engines, horns, and annoying carnival music.")
    public List<JSONSound> sounds;

    @JSONDescription("Particles are the little things spawned into the game to add a bit of flair to your model.  Think exhausts and burnout smoke, but also dirt from tires and water from outboard motors.")
    public List<JSONParticle> particles;

    @JSONRequired
    @JSONDescription("The type of model that this entity will render from.")
    public ModelType modelType;

    public enum ModelType {
        OBJ,
        LITTLETILES,
        NONE
    }

    //Moved from old vehicle rendering classes.
    @Deprecated
    public int displayTextMaxLength;
    @Deprecated
    public boolean textLighted;
    @Deprecated
    public String defaultDisplayText;
    @Deprecated
    public List<VehicleDisplayText> textMarkings;
    @Deprecated
    public List<VehicleRotatableModelObject> rotatableModelObjects;
    @Deprecated
    public List<VehicleTranslatableModelObject> translatableModelObjects;
    @Deprecated
    public String hudTexture;
    @Deprecated
    public String panelTexture;
    @Deprecated
    public ColorRGB panelTextColor;
    @Deprecated
    public ColorRGB panelLitTextColor;
    @Deprecated
    public List<String> constants;
    @Deprecated
    public List<String> initialVariables;

    @Deprecated
    public static class VehicleDisplayText {
        public Point3D pos;
        public RotationMatrix rot;
        public float scale;
        public ColorRGB color;
    }

    @Deprecated
    public static class VehicleRotatableModelObject {
        public String partName;
        public Point3D rotationPoint;
        public Point3D rotationAxis;
        public String rotationVariable;
        public float rotationClampMin;
        public float rotationClampMax;
        public boolean absoluteValue;
    }

    @Deprecated
    public static class VehicleTranslatableModelObject {
        public String partName;
        public Point3D translationAxis;
        public String translationVariable;
        public float translationClampMin;
        public float translationClampMax;
        public boolean absoluteValue;
    }
}
