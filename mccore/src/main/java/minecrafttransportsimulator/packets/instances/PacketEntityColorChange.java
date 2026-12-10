package minecrafttransportsimulator.packets.instances;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.netty.buffer.ByteBuf;
import minecrafttransportsimulator.entities.components.AEntityA_Base;
import minecrafttransportsimulator.entities.components.AEntityD_Definable;
import minecrafttransportsimulator.entities.components.AEntityF_Multipart;
import minecrafttransportsimulator.entities.instances.APart;
import minecrafttransportsimulator.entities.instances.EntityVehicleF_Physics;
import minecrafttransportsimulator.items.components.AItemBase;
import minecrafttransportsimulator.items.components.AItemPack;
import minecrafttransportsimulator.items.components.AItemSubTyped;
import minecrafttransportsimulator.items.instances.ItemItem;
import minecrafttransportsimulator.jsondefs.JSONItem.ItemComponentType;
import minecrafttransportsimulator.jsondefs.JSONPaintGroup;
import minecrafttransportsimulator.jsondefs.JSONPaintGroup.PaintDefinition;
import minecrafttransportsimulator.jsondefs.JSONSubDefinition;
import minecrafttransportsimulator.mcinterface.AWrapperWorld;
import minecrafttransportsimulator.mcinterface.IWrapperInventory;
import minecrafttransportsimulator.mcinterface.IWrapperPlayer;
import minecrafttransportsimulator.packets.components.APacketEntity;
import minecrafttransportsimulator.packloading.PackMaterialComponent;
import minecrafttransportsimulator.packloading.PackParser;

/**Applies the pending base paint and group choices as one repaint.**/
public class PacketEntityColorChange extends APacketEntity<AEntityA_Base> {
    private final List<PaintChange> changes;

    public PacketEntityColorChange(AEntityD_Definable<?> entity, List<PaintChange> changes) {
        super(entity);
        this.changes = new ArrayList<>(changes);
    }

    public PacketEntityColorChange(ByteBuf buf) {
        super(buf);
        int count = buf.readUnsignedShort();
        changes = new ArrayList<>(count);
        for (int index = 0; index < count; ++index) {
            changes.add(new PaintChange(readStringFromBuffer(buf), readStringFromBuffer(buf), buf.readInt()));
        }
    }

    @Override
    public void writeToBuffer(ByteBuf buf) {
        super.writeToBuffer(buf);
        buf.writeShort(changes.size());
        for (PaintChange change : changes) {
            writeStringToBuffer(change.groupKey, buf);
            writeStringToBuffer(change.subName, buf);
            buf.writeInt(change.recipeIndex);
        }
    }

    @Override
    public void handleFromClient(AWrapperWorld world, IWrapperPlayer sendingPlayer) {
        if (sendingPlayer != null) {
            handleEntity(world, target -> applyPaint(world, target, sendingPlayer));
        }
    }

    @Override
    protected boolean handle(AWrapperWorld world, AEntityA_Base target) {
        return world.isClient() && applyPaint(world, target, null);
    }

    private boolean applyPaint(AWrapperWorld world, AEntityA_Base target, IWrapperPlayer player) {
        if (!(target instanceof AEntityD_Definable<?>)) {
            return false;
        }
        AEntityD_Definable<?> entity = (AEntityD_Definable<?>) target;
        if (changes.size() > entity.definition.getPaintGroups().size() + 1) {
            return false;
        }
        boolean server = !world.isClient();
        if (server) {
            AItemBase heldItem = player.getHeldItem();
            EntityVehicleF_Physics vehicle = entity instanceof EntityVehicleF_Physics ? (EntityVehicleF_Physics) entity
                    : entity instanceof APart ? ((APart) entity).vehicleOn : null;
            if (entity.definition.general == null || entity.definition.general.disableRepaint || player.isSpectator()
                    || !(heldItem instanceof ItemItem) || ((ItemItem) heldItem).definition.item.type != ItemComponentType.PAINT_GUN
                    || (vehicle != null && vehicle.lockedVar.isActive)) {
                return false;
            }
        }

        boolean chargeMaterials = server && !player.isCreative();
        JSONSubDefinition basePaint = null;
        Map<JSONPaintGroup, PaintDefinition> groupPaints = new LinkedHashMap<>();
        Set<String> seenGroups = new HashSet<>();
        List<PackMaterialComponent> materials = new ArrayList<>();
        for (PaintChange change : changes) {
            if (!seenGroups.add(change.groupKey) || change.recipeIndex < 0) {
                return false;
            }

            List<PackMaterialComponent> paintMaterials;
            if (change.groupKey.isEmpty()) {
                AItemPack<?> item = PackParser.getItem(entity.definition.packID, entity.definition.systemName, change.subName);
                if (!(item instanceof AItemSubTyped) || item.definition != entity.definition) {
                    return false;
                }
                AItemSubTyped<?> paint = (AItemSubTyped<?>) item;
                if (change.recipeIndex >= Math.max(1, paint.subDefinition.extraMaterialLists.size())) {
                    return false;
                }
                if (paint.subDefinition == entity.subDefinition) {
                    continue;
                }
                basePaint = paint.subDefinition;
                paintMaterials = chargeMaterials ? PackMaterialComponent.parseFromJSON(paint, change.recipeIndex, false, true, false, false) : null;
            } else {
                JSONPaintGroup group = entity.definition.getPaintGroup(change.groupKey);
                if (group == null) {
                    return false;
                }
                PaintDefinition option = group.getDefinition(change.subName);
                if ((!change.subName.isEmpty() && option == null) || change.recipeIndex >= (option != null ? option.getRecipeCount() : 1)) {
                    return false;
                }
                if (option == entity.getPaintOption(group)) {
                    continue;
                }
                groupPaints.put(group, option);
                paintMaterials = chargeMaterials ? PackMaterialComponent.parsePaintMaterials(entity.definition, group, option, change.recipeIndex) : null;
            }

            if (chargeMaterials) {
                if (paintMaterials == null) {
                    return false;
                }
                materials.addAll(paintMaterials);
            }
        }

        if (basePaint == null && groupPaints.isEmpty()) {
            return false;
        }
        if (chargeMaterials && !materials.isEmpty()) {
            IWrapperInventory inventory = player.getInventory();
            int[] payment = PackMaterialComponent.planPaintPayment(inventory, materials);
            if (payment == null) {
                return false;
            }
            for (int slot = 0; slot < payment.length; ++slot) {
                if (payment[slot] > 0) {
                    inventory.removeFromSlot(slot, payment[slot]);
                }
            }
        }

        if (basePaint != null) {
            entity.updateSubDefinition(basePaint.subName);
        }
        groupPaints.forEach(entity::setPaintOption);
        entity.repaintedVar.setActive(true, false);
        if (entity instanceof AEntityF_Multipart) {
            ((AEntityF_Multipart<?>) entity).parts.forEach(part -> part.updateTone(true));
        }
        return true;
    }

    public static class PaintChange {
        private final String groupKey;
        private final String subName;
        private final int recipeIndex;

        public PaintChange(String groupKey, String subName, int recipeIndex) {
            this.groupKey = groupKey;
            this.subName = subName;
            this.recipeIndex = recipeIndex;
        }
    }
}
