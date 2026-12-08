package minecrafttransportsimulator.guis.instances;

import minecrafttransportsimulator.baseclasses.ColorRGB;
import minecrafttransportsimulator.blocks.tileentities.instances.ATileEntityFuelPump;
import minecrafttransportsimulator.guis.components.AGUIBase;
import minecrafttransportsimulator.guis.components.GUIComponentButton;
import minecrafttransportsimulator.guis.components.GUIComponentItem;
import minecrafttransportsimulator.guis.components.GUIComponentLabel;
import minecrafttransportsimulator.mcinterface.IWrapperItemStack;
import minecrafttransportsimulator.mcinterface.IWrapperPlayer;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import minecrafttransportsimulator.packets.instances.PacketEntityInteractGUI;
import minecrafttransportsimulator.packets.instances.PacketTileEntityFuelPumpPayment;

/** Screen for choosing an offer at a paid fuel pump. */
public class GUIFuelPump extends AGUIBase {
    private final ATileEntityFuelPump pump;
    private final IWrapperPlayer player;

    public GUIFuelPump(ATileEntityFuelPump pump) {
        this.pump = pump;
        this.player = InterfaceManager.clientInterface.getClientPlayer();
    }

    @Override
    public void setupComponents() {
        super.setupComponents();
        String unit = pump.getAmountUnit();
        for (int slot = 0; slot < ATileEntityFuelPump.OFFER_SLOTS; ++slot) {
            IWrapperItemStack stack = pump.fuelItems.getStack(slot);
            if (stack.isEmpty()) {
                continue;
            }

            final int offer = slot;
            int x = guiLeft + FuelPumpMenu.offerX(offer) - 1;
            int y = guiTop + FuelPumpMenu.offerY(offer) - 1;
            GUIComponentButton button = new GUIComponentButton(this, x, y, true) {
                @Override
                public void onClicked(boolean leftSide) {
                    InterfaceManager.packetInterface.sendToServer(new PacketTileEntityFuelPumpPayment(pump, player, offer));
                }
            };
            addComponent(button);

            GUIComponentItem icon = new GUIComponentItem(button);
            icon.stack = stack;
            addComponent(icon);
            String amount = pump.fuelAmounts.get(offer).toString();
            addComponent(new GUIComponentLabel(x + 24, y + 5, ColorRGB.DARK_GRAY, unit.isEmpty() ? amount : amount + " " + unit));
        }
    }

    @Override
    public int getWidth() {
        return 194;
    }

    @Override
    public int getHeight() {
        return 76;
    }

    @Override
    protected String getTexture() {
        return pump.getPumpGUITexture();
    }

    @Override
    protected boolean canStayOpen() {
        return super.canStayOpen() && pump.isValid;
    }

    @Override
    public void close() {
        if (activeInputGUI == this && pump.isValid) {
            InterfaceManager.packetInterface.sendToServer(new PacketEntityInteractGUI(pump, player, false));
        }
        super.close();
    }
}
