package minecrafttransportsimulator.guis.instances;

import minecrafttransportsimulator.baseclasses.ColorRGB;
import minecrafttransportsimulator.blocks.tileentities.instances.ATileEntityFuelPump;
import minecrafttransportsimulator.guis.components.AGUIBase;
import minecrafttransportsimulator.guis.components.GUIComponentButton;
import minecrafttransportsimulator.guis.components.GUIComponentCutout;
import minecrafttransportsimulator.guis.components.GUIComponentItem;
import minecrafttransportsimulator.guis.components.GUIComponentLabel;
import minecrafttransportsimulator.mcinterface.IWrapperItemStack;
import minecrafttransportsimulator.mcinterface.IWrapperPlayer;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import minecrafttransportsimulator.packets.instances.PacketEntityInteractGUI;
import minecrafttransportsimulator.packets.instances.PacketTileEntityFuelPumpPayment;
import minecrafttransportsimulator.systems.LanguageSystem;

/** Screen for choosing an offer at a paid fuel pump. */
public class GUIFuelPump extends AGUIBase {
    private static final int PANEL_FOOTER_Y = 128;
    private static final int PANEL_FOOTER_HEIGHT = 4;
    private static final int OFFER_HEADER_OFFSET = 16;

    private final ATileEntityFuelPump pump;
    private final IWrapperPlayer player;
    private final String ownerName;
    private int panelHeight;

    public GUIFuelPump(ATileEntityFuelPump pump, String ownerName) {
        this.pump = pump;
        this.player = InterfaceManager.clientInterface.getClientPlayer();
        this.ownerName = ownerName;
    }

    @Override
    public void setupComponentsInit(int screenWidth, int screenHeight) {
        int lastOfferY = FuelPumpMenu.offerY(0);
        for (int offer = 0; offer < ATileEntityFuelPump.OFFER_SLOTS; ++offer) {
            if (!pump.fuelItems.getStack(offer).isEmpty()) {
                lastOfferY = Math.max(lastOfferY, FuelPumpMenu.offerY(offer));
            }
        }
        panelHeight = OFFER_HEADER_OFFSET + lastOfferY - 1 + GUIComponentButton.ITEM_BUTTON_SIZE + 6 + PANEL_FOOTER_HEIGHT;
        super.setupComponentsInit(screenWidth, screenHeight);
    }

    @Override
    public void setupComponents() {
        super.setupComponents();
        //Close the shorter buyer panel with the bottom edge of the shared inventory atlas.
        addComponent(new GUIComponentCutout(this, guiLeft, guiTop + getHeight() - PANEL_FOOTER_HEIGHT,
            getWidth(), PANEL_FOOTER_HEIGHT, 0, PANEL_FOOTER_Y));
        String owner = ownerName.isEmpty() ? LanguageSystem.GUI_FUELPUMP_UNKNOWN_OWNER.getCurrentValue() : ownerName;
        addComponent(new GUIComponentLabel(guiLeft + 8, guiTop + 9, ColorRGB.DARK_GRAY,
            String.format(LanguageSystem.GUI_FUELPUMP_OWNER.getCurrentValue(), owner)));

        String unit = pump.getAmountUnit();
        for (int slot = 0; slot < ATileEntityFuelPump.OFFER_SLOTS; ++slot) {
            IWrapperItemStack stack = pump.fuelItems.getStack(slot);
            if (stack.isEmpty()) {
                continue;
            }

            final int offer = slot;
            int x = guiLeft + FuelPumpMenu.offerX(offer) - 1;
            int y = guiTop + OFFER_HEADER_OFFSET + FuelPumpMenu.offerY(offer) - 1;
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
        return panelHeight;
    }

    @Override
    protected GUIComponentCutout createBackground() {
        return new GUIComponentCutout(this, guiLeft, guiTop, getWidth(), getHeight() - PANEL_FOOTER_HEIGHT, 0, 0);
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
