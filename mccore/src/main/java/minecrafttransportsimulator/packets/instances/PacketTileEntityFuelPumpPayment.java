package minecrafttransportsimulator.packets.instances;

import java.util.UUID;

import io.netty.buffer.ByteBuf;
import minecrafttransportsimulator.blocks.tileentities.instances.ATileEntityFuelPump;
import minecrafttransportsimulator.guis.components.AGUIBase;
import minecrafttransportsimulator.guis.instances.GUIFuelPump;
import minecrafttransportsimulator.mcinterface.AWrapperWorld;
import minecrafttransportsimulator.mcinterface.IWrapperItemStack;
import minecrafttransportsimulator.mcinterface.IWrapperPlayer;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import minecrafttransportsimulator.packets.components.APacketEntityInteract;
import minecrafttransportsimulator.sound.SoundInstance;

/**
 * Packet sent to pumps to pay for fluids.  This will remove an item
 * from the player's inventory for the use of the pump if they have it, and will then allow
 * the pump to draw that much fluid into it for pumping.  However, if an amount is given, it is
 * assumed that this packet is changing the amount to pump, not requesting the pumping be started.
 *
 * @author don_bruce
 */
public class PacketTileEntityFuelPumpPayment extends APacketEntityInteract<ATileEntityFuelPump, IWrapperPlayer> {
    private final int slotClicked;
    private final int amountChangedTo;
    private UUID sendingPlayerID;

    public PacketTileEntityFuelPumpPayment(ATileEntityFuelPump pump, IWrapperPlayer player, int slotClicked, int amountChangedTo) {
        super(pump, player);
        this.slotClicked = slotClicked;
        this.amountChangedTo = amountChangedTo;
    }

    public PacketTileEntityFuelPumpPayment(ATileEntityFuelPump pump, IWrapperPlayer player, int slotClicked) {
        super(pump, player);
        this.slotClicked = slotClicked;
        this.amountChangedTo = -1;
    }

    public PacketTileEntityFuelPumpPayment(ByteBuf buf) {
        super(buf);
        this.slotClicked = buf.readInt();
        this.amountChangedTo = buf.readInt();
    }

    @Override
    public void writeToBuffer(ByteBuf buf) {
        super.writeToBuffer(buf);
        buf.writeInt(slotClicked);
        buf.writeInt(amountChangedTo);
    }

    @Override
    public void handleFromClient(AWrapperWorld world, IWrapperPlayer sendingPlayer) {
        sendingPlayerID = sendingPlayer.getID();
        super.handleFromClient(world, sendingPlayer);
    }

    @Override
    protected boolean handle(AWrapperWorld world, ATileEntityFuelPump pump, IWrapperPlayer player) {
        if (slotClicked < 0 || slotClicked >= pump.fuelItems.getSize()) {
            return false;
        }
        if (!world.isClient() && (!player.getID().equals(sendingPlayerID) || !pump.position.isDistanceToCloserThan(player.getPosition(), 8))) {
            return false;
        }
        if (amountChangedTo != -1) {
            if (amountChangedTo < 0 || (!world.isClient() && !pump.canConfigure(player))) {
                return false;
            }
            pump.fuelAmounts.set(slotClicked, amountChangedTo);
            pump.hasChanged = true;
            return true;
        } else {
            IWrapperItemStack stack = pump.fuelItems.getStack(slotClicked);
            if (world.isClient()) {
                pump.fuelPurchased = pump.fuelAmounts.get(slotClicked);
                pump.fuelDispensedThisPurchase = 0;
                if (player.equals(InterfaceManager.clientInterface.getClientPlayer())) {
                    InterfaceManager.soundInterface.playQuickSound(new SoundInstance(pump, InterfaceManager.coreModID + ":pump_pay"));
                    if (AGUIBase.activeInputGUI instanceof GUIFuelPump) {
                        AGUIBase.activeInputGUI.close();
                    }
                }
                return false;
            } else if (!stack.isEmpty() && pump.paymentItems.addStack(stack, stack.getSize(), false)
                    && player.getInventory().removeStack(stack, stack.getSize(), true)) {
                pump.paymentItems.addStack(stack.copy());
                pump.fuelPurchased = pump.fuelAmounts.get(slotClicked);
                pump.fuelDispensedThisPurchase = 0;
                pump.hasChanged = true;
                return true;
            }
            return false;
        }
    }
}
