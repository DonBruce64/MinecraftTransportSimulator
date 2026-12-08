package minecrafttransportsimulator.guis.instances;

import java.util.UUID;

import minecrafttransportsimulator.blocks.tileentities.instances.ATileEntityFuelPump;
import minecrafttransportsimulator.entities.components.AEntityA_Base;
import minecrafttransportsimulator.mcinterface.AWrapperWorld;
import minecrafttransportsimulator.mcinterface.IWrapperItemStack;
import minecrafttransportsimulator.mcinterface.IWrapperPlayer;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import minecrafttransportsimulator.packets.instances.PacketEntityInteractGUI;
import minecrafttransportsimulator.packets.instances.PacketTileEntityFuelPumpPayment;

/** Shared layout and price editing for the pump's native inventory screens. */
public class FuelPumpMenu {
    public static final int PAYMENT_Y = 88;
    public static final int AMOUNT_WIDTH = 52;

    private final ATileEntityFuelPump pump;

    public FuelPumpMenu(AWrapperWorld world, UUID pumpID) {
        AEntityA_Base entity = world.getEntity(pumpID);
        this.pump = entity instanceof ATileEntityFuelPump ? (ATileEntityFuelPump) entity : null;
    }

    public static int offerX(int slot) {
        return 9 + 93 * (slot / 3);
    }

    public static int offerY(int slot) {
        return 13 + 22 * (slot % 3);
    }

    public static int amountX(int slot) {
        return offerX(slot) + 21;
    }

    public String getAmountUnit() {
        return pump != null ? pump.getAmountUnit() : "mB";
    }

    public String getAmount(int offer) {
        return Integer.toString(pump != null ? pump.fuelAmounts.get(offer) : 0);
    }

    public static boolean isValidAmount(String text) {
        if (text.isEmpty()) {
            return true;
        }
        try {
            return text.chars().allMatch(character -> character >= '0' && character <= '9') && Integer.parseInt(text) >= 0;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    public void editAmount(int offer, String text) {
        if (pump != null && isValidAmount(text)) {
            int amount = text.isEmpty() ? 0 : Integer.parseInt(text);
            if (pump.fuelAmounts.get(offer) != amount) {
                IWrapperPlayer player = InterfaceManager.clientInterface.getClientPlayer();
                pump.fuelAmounts.set(offer, amount);
                InterfaceManager.packetInterface.sendToServer(new PacketTileEntityFuelPumpPayment(pump, player, offer, amount));
            }
        }
    }

    public IWrapperItemStack getOffer(int offer) {
        return pump != null ? pump.fuelItems.getStack(offer) : null;
    }

    public boolean canConfigure(IWrapperPlayer player) {
        return pump != null && pump.isValid && pump.canConfigure(player) && pump.position.isDistanceToCloserThan(player.getPosition(), 8);
    }

    public void setOffer(int offer, IWrapperItemStack stack) {
        if (pump != null) {
            IWrapperItemStack previous = pump.fuelItems.getStack(offer);
            if (previous.getSize() == stack.getSize() && (stack.isEmpty() || previous.isCompleteMatch(stack))) {
                return;
            }
            pump.fuelItems.setStack(stack, offer);
            pump.hasChanged = true;
        }
    }

    public void markChanged() {
        if (pump != null) {
            pump.hasChanged = true;
        }
    }

    public void closed(IWrapperPlayer player) {
        if (pump != null && pump.playersInteracting.remove(player)) {
            InterfaceManager.packetInterface.sendToAllClients(new PacketEntityInteractGUI(pump, player, false));
        }
    }
}
