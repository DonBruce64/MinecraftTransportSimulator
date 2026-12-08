package minecrafttransportsimulator.items.components;

import java.util.List;
import java.util.Map;

import minecrafttransportsimulator.baseclasses.Point3D;
import minecrafttransportsimulator.blocks.components.ABlockBase.Axis;
import minecrafttransportsimulator.entities.components.AEntityF_Multipart;
import minecrafttransportsimulator.entities.instances.APart;
import minecrafttransportsimulator.entities.instances.EntityPlacedPart;
import minecrafttransportsimulator.jsondefs.JSONPart;
import minecrafttransportsimulator.jsondefs.JSONPartDefinition;
import minecrafttransportsimulator.jsondefs.JSONSubDefinition;
import minecrafttransportsimulator.mcinterface.AWrapperWorld;
import minecrafttransportsimulator.mcinterface.IWrapperNBT;
import minecrafttransportsimulator.mcinterface.IWrapperPlayer;
import minecrafttransportsimulator.systems.ConfigSystem;

/**
 * Base class for part items.  Contains methods on what part to spawn from
 * the item if the part is valid for the defined pack-def, etc.
 *
 * @author don_bruce
 */
public abstract class AItemPart extends AItemSubTyped<JSONPart> implements IItemEntityProvider {

    public AItemPart(JSONPart definition, JSONSubDefinition subDefinition, String sourcePackID) {
        super(definition, subDefinition, sourcePackID);
    }

    @Override
    public boolean onBlockClicked(AWrapperWorld world, IWrapperPlayer player, Point3D position, Axis axis) {
        if (definition.generic.canBePlacedOnGround) {
            if (!world.isClient()) {
                //Check to make sure there's not a placed part in this spot before placing this one.
                position.add(0.5, 0, 0.5).add(axis.xOffset, axis.yOffset, axis.zOffset);
                for (EntityPlacedPart existingEntity : world.getEntitiesOfType(EntityPlacedPart.class)) {
                    if (existingEntity.position.equals(position)) {
                        return true;
                    }
                }
                double yRotation = Math.round((player.getYaw() + 180) / 90) * 90 % 360;
                placeOnGround(world, player, position, yRotation, player.getHeldStack().getData());

                //Decrement stack if we are not in creative.
                if (!player.isCreative()) {
                    player.getInventory().removeFromSlot(player.getHotbarIndex(), 1);
                }
            }
            return true;
        } else {
            return false;
        }
    }

    @Override
    public void populateRepairMaterials(List<String> materials, int recipeIndex) {
        super.populateRepairMaterials(materials, recipeIndex);
        if (!ConfigSystem.settings.general.defaultPartRepairMaterials.value.isEmpty()) {
            materials.addAll(ConfigSystem.settings.general.defaultPartRepairMaterials.value);
        }
    }

    @Override
    public void registerEntities(Map<String, IItemEntityFactory> entityMap) {
        entityMap.put(EntityPlacedPart.class.getSimpleName(), (world, data) -> new EntityPlacedPart(world, null, data));
    }

    /**
     * Helper method to place the part in the world when clicked by a player.
     */
    public void placeOnGround(AWrapperWorld world, IWrapperPlayer player, Point3D position, double yRotation, IWrapperNBT data) {
        //Construct the class, add ourselves as a part, and spawn.
        EntityPlacedPart entity = new EntityPlacedPart(world, player, null);
        entity.addPartFromStack(getNewStack(data), player, 0, true, false);
        entity.position.set(position);
        entity.prevPosition.set(position);
        entity.orientation.setToAngles(new Point3D(0, yRotation, 0));
        entity.prevOrientation.set(entity.orientation);
        entity.world.spawnEntity(entity);
    }

    /**
     * Checks if the part item is valid for the defined part slot.  Checked for all placement, and slot-based operations.
     * min/max may be ignored in some cases (such as holo-boxes where you want them to be red of the part is the right
     * type, but the wrong size).
     */
    public boolean isPartValidForPackDef(JSONPartDefinition placementDefinition, JSONSubDefinition subDefinition, boolean checkMinMax) {
        if (!placementDefinition.types.contains(definition.generic.type)
                || (placementDefinition.validSubNames != null && !placementDefinition.validSubNames.contains(subDefinition.subName))) {
            return false;
        }

        String customType = definition.generic.customType;
        boolean customTypeMatches = placementDefinition.customTypes == null
            ? customType == null : placementDefinition.customTypes.contains(customType == null ? "" : customType);
        return customTypeMatches && (!checkMinMax || getPartSlotFit(placementDefinition) == PartSlotFit.FITS);
    }

    /**
     * Checks the slot's value range for this part. Part types without a slot value fit any range.
     */
    public PartSlotFit getPartSlotFit(JSONPartDefinition placementDefinition) {
        return PartSlotFit.FITS;
    }

    protected static PartSlotFit compareSlotValue(JSONPartDefinition placementDefinition, float value) {
        if (placementDefinition.minValue <= value && value <= placementDefinition.maxValue) {
            return PartSlotFit.FITS;
        } else if (value < placementDefinition.minValue) {
            return PartSlotFit.TOO_SMALL;
        } else if (value > placementDefinition.maxValue) {
            return PartSlotFit.TOO_BIG;
        }
        return PartSlotFit.INVALID;
    }

    public enum PartSlotFit {
        FITS,
        TOO_SMALL,
        TOO_BIG,
        INVALID
    }

    /**
     * Creates a new part from the saved data.  This is used both in the construction of new parts, and loading
     * of saved parts from data.  In both cases, the passed-in data will be whatever is present, so ensure you
     * perform data-validation on said data so it has all properties required to create the part in the
     * part's constructor.
     */
    public abstract APart createPart(AEntityF_Multipart<?> entity, IWrapperPlayer placingPlayer, JSONPartDefinition packVehicleDef, IWrapperNBT partData);

    /**
     * Class used to create instances of part items.  One of these should be registered
     * for every item before packs are parsed so the parser knows which to create.
     *
     * @author don_bruce
     */
    public static abstract class AItemPartCreator {

        /**
         * Returns true if this creator can create the passed-in part item.  Creators are checked in the opposite order
         * they were added; a creator added later is checked first.  The reason for this is to allow other mods to
         * override the default creators if needed with part-specific creators.
         */
        public abstract boolean isCreatorValid(JSONPart definition);

        /**
         * Creates a part item from data.
         */
        public abstract AItemPart createItem(JSONPart definition, JSONSubDefinition subDefinition, String sourcePackID);
    }
}
