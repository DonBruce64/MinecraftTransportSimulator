package minecrafttransportsimulator.items.instances;

import java.util.Collections;
import java.util.List;
import java.util.Map.Entry;
import java.util.UUID;
import java.util.regex.Pattern;

import minecrafttransportsimulator.baseclasses.BoundingBox;
import minecrafttransportsimulator.baseclasses.Point3D;
import minecrafttransportsimulator.blocks.components.ABlockBase.Axis;
import minecrafttransportsimulator.blocks.tileentities.components.ATileEntityBase;
import minecrafttransportsimulator.blocks.tileentities.instances.TileEntityDecor;
import minecrafttransportsimulator.blocks.tileentities.instances.TileEntityPole;
import minecrafttransportsimulator.entities.components.AEntityE_Interactable;
import minecrafttransportsimulator.entities.components.AEntityF_Multipart;
import minecrafttransportsimulator.entities.instances.AEntityVehicleE_Powered;
import minecrafttransportsimulator.entities.instances.APart;
import minecrafttransportsimulator.entities.instances.EntityVehicleF_Physics;
import minecrafttransportsimulator.entities.instances.PartEngine;
import minecrafttransportsimulator.entities.instances.PartInteractable;
import minecrafttransportsimulator.entities.instances.PartSeat;
import minecrafttransportsimulator.items.components.AItemPack;
import minecrafttransportsimulator.items.components.IItemEntityInteractable;
import minecrafttransportsimulator.items.components.IItemFood;
import minecrafttransportsimulator.jsondefs.JSONItem;
import minecrafttransportsimulator.jsondefs.JSONItem.ItemComponentType;
import minecrafttransportsimulator.jsondefs.JSONPotionEffect;
import minecrafttransportsimulator.jsondefs.JSONText;
import minecrafttransportsimulator.mcinterface.AWrapperWorld;
import minecrafttransportsimulator.mcinterface.IWrapperItemStack;
import minecrafttransportsimulator.mcinterface.IWrapperNBT;
import minecrafttransportsimulator.mcinterface.IWrapperPlayer;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import minecrafttransportsimulator.packets.instances.PacketEntityGUIRequest;
import minecrafttransportsimulator.packets.instances.PacketEntityKeyChange;
import minecrafttransportsimulator.packets.instances.PacketGUIRequest;
import minecrafttransportsimulator.packets.instances.PacketPartEngine;
import minecrafttransportsimulator.packets.instances.PacketPartInteractable;
import minecrafttransportsimulator.packets.instances.PacketPlayerChatMessage;
import minecrafttransportsimulator.systems.ConfigSystem;
import minecrafttransportsimulator.systems.LanguageSystem;
import minecrafttransportsimulator.systems.LanguageSystem.LanguageEntry;

public class ItemItem extends AItemPack<JSONItem> implements IItemEntityInteractable, IItemFood {
    /**Current page of this item, if it's a booklet.  Kept here locally as only one item class is constructed for each booklet definition.**/
    public int pageNumber;
    public List<LanguageEntry> languageTitle;
    public List<LanguageEntry> languagePageTitle;
    public List<List<LanguageEntry>> languagePageText;

    /**First engine clicked for jumper cable items.  Kept here locally as only one item class is constructed for each jumper cable definition.**/
    private static PartEngine firstEngineClicked;
    /**First part clicked for fuel hose items.  Kept here locally as only one item class is constructed for each jumper cable definition.**/
    private static PartInteractable firstPartClicked;

    public static final String KEY_UUID_TAG = "keyUUID";
    private static final String KEY_VEHICLE_LABEL_TAG = "keyVehicleLabel";
    private static final String KEY_OWNER_NAME_TAG = "keyOwnerName";
    private static final Pattern KEY_LABEL_FORMATTING = Pattern.compile("(?i)\u00a7[0-9A-FK-OR]");

    public ItemItem(JSONItem definition) {
        super(definition, null);
    }

    /** Returns the stack-specific name of a bound key, or null for other stacks. */
    public String getBoundKeyName(IWrapperNBT data) {
        return isBoundKey(data) ? LanguageSystem.ITEMNAME_BOUND_KEY.getCurrentValue() : null;
    }

    private boolean isBoundKey(IWrapperNBT data) {
        return definition.item.type == ItemComponentType.KEY && data != null && !data.getString(KEY_UUID_TAG).isEmpty();
    }

    private static boolean updateKeyDetails(IWrapperNBT data, EntityVehicleF_Physics vehicle) {
        String label = getKeyVehicleLabel(vehicle);
        String owner = vehicle.getKeyOwnerName();
        if (label.equals(data.getString(KEY_VEHICLE_LABEL_TAG)) && owner.equals(data.getString(KEY_OWNER_NAME_TAG))) {
            return false;
        }
        data.setString(KEY_VEHICLE_LABEL_TAG, label);
        data.setString(KEY_OWNER_NAME_TAG, owner);
        return true;
    }

    private static String getKeyVehicleLabel(EntityVehicleF_Physics vehicle) {
        String callsign = "";
        for (Entry<JSONText, String> entry : vehicle.text.entrySet()) {
            JSONText text = entry.getKey();
            if (text.fieldName == null || text.variableName != null || entry.getValue() == null) {
                continue;
            }
            String fieldName = text.fieldName.trim();
            String value = KEY_LABEL_FORMATTING.matcher(entry.getValue()).replaceAll("").trim();
            if (value.isEmpty()) {
                continue;
            }
            if ("License Plate".equalsIgnoreCase(fieldName)) {
                return value;
            }
            if (callsign.isEmpty() && "Callsign".equalsIgnoreCase(fieldName)) {
                callsign = value;
            }
        }
        return callsign.isEmpty() ? KEY_LABEL_FORMATTING.matcher(vehicle.cachedItem.getItemName()).replaceAll("") : callsign;
    }

    @Override
    public boolean canBreakBlocks() {
        return !(definition.item.type.equals(ItemComponentType.WRENCH) || definition.item.type.equals(ItemComponentType.SCREWDRIVER));
    }

    @Override
    public void addTooltipLines(List<String> tooltipLines, IWrapperNBT data) {
        if (isBoundKey(data)) {
            String label = data.getString(KEY_VEHICLE_LABEL_TAG);
            if (!label.isEmpty()) {
                tooltipLines.add("\u00a76" + label);
            }
            String owner = data.getString(KEY_OWNER_NAME_TAG);
            if (owner.isEmpty()) {
                owner = LanguageSystem.ITEMINFO_KEY_UNKNOWN_OWNER.getCurrentValue();
            }
            tooltipLines.add(String.format(LanguageSystem.ITEMINFO_KEY_OWNER.getCurrentValue(), owner));
        }
        super.addTooltipLines(tooltipLines, data);
        switch (definition.item.type) {
            case SCANNER: {
                Collections.addAll(tooltipLines, LanguageSystem.ITEMINFO_SCANNER.getCurrentValue().split("\n"));
                break;
            }
            case WRENCH: {
                Collections.addAll(tooltipLines, LanguageSystem.ITEMINFO_WRENCH.getCurrentValue().split("\n"));
                break;
            }
            case SCREWDRIVER: {
                Collections.addAll(tooltipLines, LanguageSystem.ITEMINFO_SCREWDRIVER.getCurrentValue().split("\n"));
                break;
            }
            case PAINT_GUN: {
                Collections.addAll(tooltipLines, LanguageSystem.ITEMINFO_PAINTGUN.getCurrentValue().split("\n"));
                break;
            }
            case KEY: {
                Collections.addAll(tooltipLines, LanguageSystem.ITEMINFO_KEY.getCurrentValue().split("\n"));
                break;
            }
            case TICKET: {
                Collections.addAll(tooltipLines, LanguageSystem.ITEMINFO_TICKET.getCurrentValue().split("\n"));
                break;
            }
            case FUEL_HOSE: {
                Collections.addAll(tooltipLines, LanguageSystem.ITEMINFO_FUELHOSE.getCurrentValue().split("\n"));
                break;
            }
            case JUMPER_CABLES: {
                Collections.addAll(tooltipLines, LanguageSystem.ITEMINFO_JUMPERCABLES.getCurrentValue().split("\n"));
                break;
            }
            case JUMPER_PACK: {
                Collections.addAll(tooltipLines, LanguageSystem.ITEMINFO_JUMPERPACK.getCurrentValue().split("\n"));
                break;
            }
            case REPAIR_PACK: {
                if (definition.repair.repairableParts != null) {
                    tooltipLines.add(LanguageSystem.ITEMINFO_REPAIRPACK_PART.getCurrentValue() + definition.repair.amount + " HP");
                    for (String partPrefix : definition.repair.repairableParts) {
                        if (partPrefix.startsWith("engine")) {
                            tooltipLines.add(LanguageSystem.ITEMINFO_REPAIRPACK_ENGINE.getCurrentValue());
                        }
                    }
                } else {
                    tooltipLines.add(LanguageSystem.ITEMINFO_REPAIRPACK_VEHICLE.getCurrentValue() + definition.repair.amount + " HP");
                }
                if (definition.repair.canRepairTotaled) {
                    tooltipLines.add(LanguageSystem.ITEMINFO_REPAIRPACK_UNTOTAL.getCurrentValue());
                }
                break;
            }
            case Y2K_BUTTON: {
                Collections.addAll(tooltipLines, LanguageSystem.ITEMINFO_Y2KBUTTON.getCurrentValue().split("\n"));
                break;
            }
            default: //Do nothing.
        }
    }

    @Override
    public CallbackType doEntityInteraction(AEntityE_Interactable<?> entity, BoundingBox hitBox, IWrapperPlayer player, boolean rightClick) {
        EntityVehicleF_Physics vehicle = entity instanceof EntityVehicleF_Physics ? (EntityVehicleF_Physics) entity : (entity instanceof APart ? ((APart) entity).vehicleOn : null);
        switch (definition.item.type) {
	    	case WRENCH: 
	    	case SCREWDRIVER: {
                if (!entity.world.isClient()) {
                    //If the vehicle isn't unlocked, or the player isn't OP, they can't interact with it.
                    if (vehicle == null || !vehicle.lockedVar.isActive) {
                        if (rightClick) {
                            //Right-clicking opens GUIs.
                            if (player.isSneaking()) {
                                //If we clicked a part without text, use the master entity instead.  This allows players to click wheels and engines.
                                if (entity instanceof APart && entity.text.isEmpty()) {
                                    player.sendPacket(new PacketEntityGUIRequest(((APart) entity).masterEntity, player, PacketEntityGUIRequest.EntityGUIType.TEXT_EDITOR));
                                } else {
                                    player.sendPacket(new PacketEntityGUIRequest(entity, player, PacketEntityGUIRequest.EntityGUIType.TEXT_EDITOR));
                                }
                            } else if (vehicle != null) {
                                if (ConfigSystem.settings.general.devMode.value && vehicle.allParts.contains(player.getEntityRiding())) {
                                    player.sendPacket(new PacketEntityGUIRequest(vehicle, player, PacketEntityGUIRequest.EntityGUIType.PACK_EXPORTER));
                                } else if (!vehicle.allParts.contains(player.getEntityRiding())) {
                                    player.sendPacket(new PacketEntityGUIRequest(vehicle, player, PacketEntityGUIRequest.EntityGUIType.INSTRUMENTS));
                                }
                            }
                        } else {
                            //Left clicking removes parts, or removes vehicles, if we were sneaking.
                            if(player.isSneaking()) {
                                if(vehicle != null) {
                                    if (vehicle.definition.motorized.packTime > 0) {
                                        //Timed packing is handled by PacketVehiclePacking after server-side duration validation.
                                        return CallbackType.NONE;
                                    } else if ((!ConfigSystem.settings.general.opPickupVehiclesOnly.value || player.isOP()) && (!ConfigSystem.settings.general.creativePickupVehiclesOnly.value || player.isCreative()) && entity.isValid) {
                                        packVehicle(vehicle, hitBox.globalCenter);
                                    }
                                }
                            }else {
                                if (entity instanceof APart) {
                                    APart part = (APart) entity;
                                    if (!part.isPermanent && part.isValid) {
                                        LanguageEntry partResult = part.checkForRemoval(player);
                                        if (part.definition.generic.removeTime > 0) {
                                            //Timed removals are handled by PacketEntityInteract after server-side duration validation.
                                            if (partResult != null) {
                                                player.sendPacket(new PacketPlayerChatMessage(player, partResult));
                                            }
                                            return CallbackType.NONE;
                                        } else if (partResult != null) {
                                            player.sendPacket(new PacketPlayerChatMessage(player, partResult));
                                            return CallbackType.NONE;
                                        } else {
                                            //Player can remove part, spawn item in the world and remove part.
                                            part.entityOn.world.spawnItemStack(part.getStack(), part.position, null);
                                            part.entityOn.removePart(part, true, true);
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_VEHICLE_LOCKED));
                    }
                }
                return CallbackType.NONE;
            }
            case PAINT_GUN: {
                if (!entity.definition.general.disableRepaint && !entity.world.isClient() && rightClick) {
                    if (vehicle == null || !vehicle.lockedVar.isActive) {
                        player.sendPacket(new PacketEntityGUIRequest(entity, player, PacketEntityGUIRequest.EntityGUIType.PAINT_GUN));
                    } else {
                        player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_VEHICLE_LOCKED));
                    }
                }
                return CallbackType.NONE;
            }
            case KEY: {
                if (vehicle != null) {
                    if (rightClick && !entity.world.isClient()) {
                        //Try to lock the entity.
                        //First check to see if we need to set this key's entity.
                        IWrapperItemStack stack = player.getHeldStack();
                        IWrapperNBT data = stack.getData();
                        UUID keyUUID = data != null ? data.getUUID(KEY_UUID_TAG) : null;
                        if (keyUUID == null) {
                            boolean firstKey = vehicle.keyUUID == null;
                            keyUUID = vehicle.bindKey(player);
                            if (keyUUID == null) {
                                player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_KEY_OWNER_ONLY));
                                return CallbackType.NONE;
                            }
                            if (data == null) {
                                data = InterfaceManager.coreInterface.getNewNBTWrapper();
                            }
                            data.setUUID(KEY_UUID_TAG, keyUUID);
                            updateKeyDetails(data, vehicle);
                            stack.setData(data);
                            if (firstKey) {
                                InterfaceManager.packetInterface.sendToAllClients(new PacketEntityKeyChange(vehicle, keyUUID));
                            }
                            player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_KEY_BIND));
                            return CallbackType.NONE;
                        }

                        //Try to lock or unlock this entity.
                        //If we succeed, send callback to clients to change locked state.
                        if (!keyUUID.equals(vehicle.keyUUID)) {
                            player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_KEY_WRONGKEY));
                        } else {
                            if (updateKeyDetails(data, vehicle)) {
                                stack.setData(data);
                            }
                            if (entity instanceof PartSeat) {
                                //Entity clicked is a seat, don't do locking changes, instead, change seat.
                                //Returning skip will make the seat-clicking code activate in the packet.
                                return CallbackType.SKIP;
                            } else if (vehicle.lockedVar.isActive) {
                                //Unlock entity and process hitbox action if it's a closed door.
                                vehicle.toggleLock();
                                player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_KEY_UNLOCK));
                                if (hitBox.definition != null) {
                                    if (hitBox.definition.action != null && !entity.getOrCreateVariable(hitBox.definition.action.variable).isActive && hitBox.definition.action.variable.startsWith("door")) {
                                        return CallbackType.SKIP;
                                    }
                                }
                            } else {
                                //Lock vehicle.  Don't interact with hitbox unless it's NOT a door, as the locking code will close doors.
                                //If we skipped, we'd just re-open the closed door.
                                vehicle.toggleLock();
                                player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_KEY_LOCK));
                                if (hitBox.definition != null) {
                                    if (hitBox.definition.action != null && hitBox.definition.action.variable != null && entity.getOrCreateVariable(hitBox.definition.action.variable).isActive && !hitBox.definition.action.variable.startsWith("door")) {
                                        return CallbackType.SKIP;
                                    }
                                }
                            }
                        }
                    }
                }
                return CallbackType.NONE;
            }
            case CREATIVE_LOCKPICK: {
                if (rightClick && vehicle != null && !entity.world.isClient() && vehicle.lockedVar.isActive) {
                    if (player.isServerOperator()) {
                        vehicle.toggleLock();
                        player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_KEY_UNLOCK));
                    } else {
                        player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_LOCKPICK_ADMIN_ONLY));
                    }
                }
                return CallbackType.NONE;
            }
            case TICKET: {
                if (!entity.world.isClient() && rightClick) {
                    if (entity instanceof PartSeat) {
                        if (player.isSneaking()) {
                            if (entity.rider != null) {
                                entity.removeRider();
                            }
                        } else {
                            if (entity.rider == null) {
                                entity.world.loadEntities(new BoundingBox(player.getPosition(), 8D, 8D, 8D), entity);
                            }
                        }
                    } else {
                        AEntityF_Multipart<?> master;
                        if (entity instanceof APart) {
                            master = ((APart) entity).masterEntity;
                        } else {
                            master = (AEntityF_Multipart<?>) entity;
                        }
                        if (player.isSneaking()) {
                            for (APart otherPart : master.allParts) {
                                if (otherPart.rider != null) {
                                    otherPart.removeRider();
                                }
                            }
                        } else {
                            master.world.loadEntities(new BoundingBox(player.getPosition(), 8D, 8D, 8D), master);
                        }
                    }
                }
                return CallbackType.NONE;
            }
            case FUEL_HOSE: {
                if (!entity.world.isClient() && rightClick) {
                    if (firstPartClicked == null) {
                        if (entity instanceof PartInteractable) {
                            PartInteractable interactable = (PartInteractable) entity;
                            if (interactable.tank != null) {
                                if (interactable.linkedPart == null && interactable.linkedVehicle == null) {
                                    firstPartClicked = interactable;
                                    player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_FUELHOSE_FIRSTLINK));
                                } else {
                                    player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_FUELHOSE_ALREADYLINKED));
                                }
                            }
                        }
                    } else {
                        if (entity instanceof PartInteractable) {
                            PartInteractable interactable = (PartInteractable) entity;
                            if (interactable.tank != null && !interactable.equals(firstPartClicked)) {
                                if (interactable.linkedPart == null && interactable.linkedVehicle == null) {
                                    if (interactable.position.isDistanceToCloserThan(firstPartClicked.position, 16)) {
                                        if (interactable.tank.getFluid().isEmpty() || interactable.tank.getFluid().equals(firstPartClicked.tank.getFluid())) {
                                            firstPartClicked.linkedPart = interactable;
                                            InterfaceManager.packetInterface.sendToAllClients(new PacketPartInteractable(firstPartClicked, player));
                                            player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_FUELHOSE_SECONDLINK));
                                        } else {
                                            player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_FUELHOSE_DIFFERENTFLUIDS));
                                        }
                                    } else {
                                        player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_FUELHOSE_TOOFAR));
                                    }
                                } else {
                                    player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_FUELHOSE_ALREADYLINKED));
                                }
                                firstPartClicked = null;
                            }
                        } else if (vehicle != null) {
                            if (vehicle.position.isDistanceToCloserThan(firstPartClicked.position, 16)) {
                                if (vehicle.fuelTank.getFluid().isEmpty() || vehicle.fuelTank.getFluid().equals(firstPartClicked.tank.getFluid())) {
                                    firstPartClicked.linkedVehicle = vehicle;
                                    InterfaceManager.packetInterface.sendToAllClients(new PacketPartInteractable(firstPartClicked, player));
                                    player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_FUELHOSE_SECONDLINK));
                                } else {
                                    player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_FUELHOSE_DIFFERENTFLUIDS));
                                }
                            } else {
                                player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_FUELHOSE_TOOFAR));
                            }
                            firstPartClicked = null;
                        }
                    }
                }
                return CallbackType.NONE;
            }
            case JUMPER_CABLES: {
                if (!entity.world.isClient() && rightClick) {
                    if (entity instanceof PartEngine) {
                        PartEngine engine = (PartEngine) entity;
                        if (engine.vehicleOn != null) {
                            if (engine.linkedEngine == null) {
                                if (firstEngineClicked == null) {
                                    firstEngineClicked = engine;
                                    player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_JUMPERCABLE_FIRSTLINK));
                                } else if (!firstEngineClicked.equals(engine)) {
                                    if (firstEngineClicked.vehicleOn.equals(engine.vehicleOn)) {
                                        firstEngineClicked = null;
                                        player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_JUMPERCABLE_SAMEVEHICLE));
                                    } else if (engine.position.isDistanceToCloserThan(firstEngineClicked.position, 15)) {
                                        engine.linkedEngine = firstEngineClicked;
                                        firstEngineClicked.linkedEngine = engine;
                                        InterfaceManager.packetInterface.sendToAllClients(new PacketPartEngine(engine, firstEngineClicked));
                                        InterfaceManager.packetInterface.sendToAllClients(new PacketPartEngine(firstEngineClicked, engine));
                                        firstEngineClicked = null;
                                        player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_JUMPERCABLE_SECONDLINK));
                                    } else {
                                        firstEngineClicked = null;
                                        player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_JUMPERCABLE_TOOFAR));
                                    }
                                }
                            } else {
                                player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_JUMPERCABLE_ALREADYLINKED));
                            }
                        }
                    }
                }
                return CallbackType.NONE;
            }
            case JUMPER_PACK: {
                if (rightClick) {
                    if (entity instanceof EntityVehicleF_Physics) {
                        //Use jumper on vehicle.
                        ((EntityVehicleF_Physics) entity).electricPower = (((EntityVehicleF_Physics) entity).batteryCapacityVar.currentValue * AEntityVehicleE_Powered.BATTERY_DEFAULT_CHARGE);
                        if (!entity.world.isClient()) {
                            InterfaceManager.packetInterface.sendToPlayer(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_VEHICLE_JUMPERPACK), player);
                            if (!player.isCreative()) {
                                player.getInventory().removeFromSlot(player.getHotbarIndex(), 1);
                            }
                            return CallbackType.ALL;
                        }
                    }
                }
                return CallbackType.NONE;
            }
            case REPAIR_PACK: {
                if (rightClick && !entity.world.isClient()) {
                    if (definition.repair.repairableParts != null) {
                        if (!(entity instanceof APart)) {
                            InterfaceManager.packetInterface.sendToPlayer(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_REPAIR_WRONGTYPE), player);
                            return CallbackType.NONE;
                        } else {
                            boolean partMatches = false;
                            for (String typePrefix : definition.repair.repairableParts) {
                                if (((APart) entity).definition.generic.type.startsWith(typePrefix)) {
                                    partMatches = true;
                                    break;
                                }
                                if (!partMatches) {
                                    InterfaceManager.packetInterface.sendToPlayer(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_REPAIR_WRONGTYPE), player);
                                    return CallbackType.NONE;
                                }
                            }
                        }
                    } else {
                        if (vehicle == null) {
                            InterfaceManager.packetInterface.sendToPlayer(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_REPAIR_WRONGTYPE), player);
                            return CallbackType.NONE;
                        }
                        entity = vehicle;
                    }

                    if (entity.repairCooldownTicks == 0) {
                        if (!entity.outOfHealth || definition.repair.canRepairTotaled) {
                            if (entity.damageVar.currentValue == 0 && (!(entity instanceof PartEngine) || ((PartEngine) entity).hoursVar.currentValue == 0)) {
                                InterfaceManager.packetInterface.sendToPlayer(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_REPAIR_NONEED), player);
                                return CallbackType.NONE;
                            } else {
                                double amountRepaired = definition.repair.amount;
                                if (vehicle.damageVar.currentValue < amountRepaired) {
                                    amountRepaired = entity.damageVar.currentValue;
                                }
                                double newDamage = entity.damageVar.currentValue - amountRepaired;
                                entity.damageVar.setTo(newDamage, true);
                                if (definition.repair.canRepairTotaled && entity instanceof EntityVehicleF_Physics) {
                                    EntityVehicleF_Physics vehicleToCharge = (EntityVehicleF_Physics) entity;
                                    vehicleToCharge.electricUsageVar.adjustBy(vehicleToCharge.electricPower - vehicleToCharge.batteryCapacityVar.currentValue * AEntityVehicleE_Powered.BATTERY_DEFAULT_CHARGE, true);
                                }
                                if (entity instanceof PartEngine) {
                                    ((PartEngine) entity).hoursVar.setTo(0, true);
                                }
                                entity.repairCooldownTicks = 200;
                                InterfaceManager.packetInterface.sendToPlayer(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_REPAIR_PASS, new Object[] { amountRepaired, entity.definition.general.health - newDamage, entity.definition.general.health }), player);
                                entity.repairedVar.setActive(true, true);
                                if (!player.isCreative()) {
                                    player.getInventory().removeFromSlot(player.getHotbarIndex(), 1);
                                }
                            }
                        } else {
                            InterfaceManager.packetInterface.sendToPlayer(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_REPAIR_TOTALED), player);
                        }
                    } else {
                        InterfaceManager.packetInterface.sendToPlayer(new PacketPlayerChatMessage(player, LanguageSystem.INTERACT_REPAIR_TOOSOON), player);
                    }
                }
                return CallbackType.NONE;
            }
            default:
                return CallbackType.SKIP;
        }
    }

    public static void packVehicle(EntityVehicleF_Physics vehicle, Point3D itemSpawnPosition) {
        vehicle.disconnectAllConnections();
        vehicle.world.spawnItemStack(vehicle.getStack(), itemSpawnPosition, null);
        vehicle.remove();
    }

    @Override
    public boolean onBlockClicked(AWrapperWorld world, IWrapperPlayer player, Point3D position, Axis axis) {
        if (definition.item.type == ItemComponentType.PAINT_GUN) {
            if (!world.isClient()) {
                ATileEntityBase<?> tile = world.getTileEntity(position);
                if (tile instanceof TileEntityDecor) {
                    if (!tile.definition.general.disableRepaint) {
                        player.sendPacket(new PacketEntityGUIRequest(tile, player, PacketEntityGUIRequest.EntityGUIType.PAINT_GUN));
                    }
                    return true;
                } else if (tile instanceof TileEntityPole) {
                    TileEntityPole pole = (TileEntityPole) tile;
                    //Change the axis to match the 8-dim axis for poles.  Blocks only get a 4-dim axis.
                    axis = Axis.getFromRotation(player.getYaw(), pole.definition.pole.allowsDiagonals).getOpposite();
                    if (pole.components.containsKey(axis)) {
                        if (!pole.components.get(axis).definition.general.disableRepaint) {
                            player.sendPacket(new PacketEntityGUIRequest(pole.components.get(axis), player, PacketEntityGUIRequest.EntityGUIType.PAINT_GUN));
                        }
                    }
                    return true;
                }
            }
        } else if (definition.item.type.equals(ItemComponentType.BOOKLET)) {
            if (!world.isClient()) {
                player.sendPacket(new PacketGUIRequest(player, PacketGUIRequest.GUIType.BOOKLET, this));
            }
        }
        return false;
    }

    @Override
    public boolean onUsed(AWrapperWorld world, IWrapperPlayer player) {
        if (definition.item.type.equals(ItemComponentType.BOOKLET)) {
            if (!world.isClient()) {
                player.sendPacket(new PacketGUIRequest(player, PacketGUIRequest.GUIType.BOOKLET, this));
            }
        } else if (definition.item.type.equals(ItemComponentType.Y2K_BUTTON)) {
            if (!world.isClient() && player.isOP()) {
                if (player.isSneaking()) {
                    for (EntityVehicleF_Physics vehicle : world.getEntitiesOfType(EntityVehicleF_Physics.class)) {
                        player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.SYSTEM_DEBUG, "Vehicle:" + vehicle + " present at " + vehicle.position));
                    }
                } else {
                    for (EntityVehicleF_Physics vehicle : world.getEntitiesOfType(EntityVehicleF_Physics.class)) {
                        vehicle.runningLightVar.setTo(0, true);
                        vehicle.headLightVar.setTo(0, true);
                        vehicle.navigationLightVar.setTo(0, true);
                        vehicle.strobeLightVar.setTo(0, true);
                        vehicle.taxiLightVar.setTo(0, true);
                        vehicle.landingLightVar.setTo(0, true);
                        vehicle.throttleVar.setTo(0, true);
                        vehicle.parkingBrakeVar.setTo(0, true);
                        vehicle.engines.forEach(engine -> engine.magnetoVar.setTo(0, true));
                    }
                    player.sendPacket(new PacketPlayerChatMessage(player, LanguageSystem.SYSTEM_DEBUG, "Stopped all vehicles."));
                }
            }
        }
        return true;
    }

    @Override
    public int getTimeToEat() {
        return definition.item.type.equals(ItemComponentType.FOOD) ? definition.food.timeToEat : 0;
    }

    @Override
    public boolean isDrink() {
        return definition.food.isDrink;
    }

    @Override
    public int getHungerAmount() {
        return definition.food.hungerAmount;
    }

    @Override
    public float getSaturationAmount() {
        return definition.food.saturationAmount;
    }

    @Override
    public List<JSONPotionEffect> getEffects() {
        return definition.food.effects;
    }
}
