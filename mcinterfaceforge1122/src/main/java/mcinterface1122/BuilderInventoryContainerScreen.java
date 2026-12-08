package mcinterface1122;

import java.io.IOException;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import minecrafttransportsimulator.blocks.tileentities.instances.ATileEntityFuelPump;
import minecrafttransportsimulator.guis.instances.FuelPumpMenu;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;

/** Native 1.12 inventory screen retaining IV's pack-selectable atlas and draggable scrollbar. */
public class BuilderInventoryContainerScreen extends GuiContainer {
    private static final int GUI_WIDTH = 194;
    private static final int GUI_HEIGHT = 221;
    private static final int SCROLLBAR_X = 174;
    private static final int SCROLLBAR_TOP = 21;
    private static final int SCROLLBAR_TRAVEL = 73;
    private static final int SCROLLBAR_WIDTH = 12;
    private static final int SCROLLBAR_HEIGHT = 15;

    private final BuilderInventoryContainerMenu menu;
    private final ResourceLocation texture;
    private boolean draggingScrollbar;
    private GuiTextField[] amounts;

    public BuilderInventoryContainerScreen(BuilderInventoryContainerMenu menu) {
        super(menu);
        this.menu = menu;
        this.xSize = GUI_WIDTH;
        this.ySize = GUI_HEIGHT;
        this.texture = new ResourceLocation(menu.getTexture());
    }

    @Override
    public void initGui() {
        super.initGui();
        FuelPumpMenu pump = menu.getFuelPump();
        if (pump != null) {
            amounts = new GuiTextField[ATileEntityFuelPump.OFFER_SLOTS];
            for (int offer = 0; offer < amounts.length; ++offer) {
                GuiTextField field = new GuiTextField(offer, fontRenderer, guiLeft + FuelPumpMenu.amountX(offer),
                    guiTop + FuelPumpMenu.offerY(offer), FuelPumpMenu.AMOUNT_WIDTH, 16);
                field.setMaxStringLength(10);
                field.setValidator(FuelPumpMenu::isValidAmount);
                field.setText(pump.getAmount(offer));
                amounts[offer] = field;
            }
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        super.drawScreen(mouseX, mouseY, partialTicks);
        if (amounts != null) {
            for (int offer = 0; offer < amounts.length; ++offer) {
                amounts[offer].drawTextBox();
                fontRenderer.drawString(menu.getFuelPump().getAmountUnit(), guiLeft + FuelPumpMenu.amountX(offer) + FuelPumpMenu.AMOUNT_WIDTH + 3,
                    guiTop + FuelPumpMenu.offerY(offer) + 4, 0x404040);
            }
            fontRenderer.drawString("Payments", guiLeft + 8, guiTop + FuelPumpMenu.PAYMENT_Y - 10, 0x404040);
        }
        renderHoveredToolTip(mouseX, mouseY);
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        //The IV atlas does not reserve space for vanilla inventory labels.
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        mc.getTextureManager().bindTexture(texture);
        drawModalRectWithCustomSizedTexture(guiLeft, guiTop, 0, 0, GUI_WIDTH, GUI_HEIGHT, 256, 256);

        for (int slot = 0; slot < menu.getVisibleSlots(); ++slot) {
            int x = guiLeft + 8 + 18 * (slot % BuilderInventoryContainerMenu.COLUMNS);
            int y = guiTop + 12 + menu.getInventoryYOffset() + 18 * (slot / BuilderInventoryContainerMenu.COLUMNS);
            drawModalRectWithCustomSizedTexture(x, y, 194, 0, 18, 18, 256, 256);
        }

        if (menu.getFuelPump() != null) {
            for (int offer = 0; offer < ATileEntityFuelPump.OFFER_SLOTS; ++offer) {
                int x = guiLeft + FuelPumpMenu.offerX(offer) - 1;
                int y = guiTop + FuelPumpMenu.offerY(offer) - 1;
                drawModalRectWithCustomSizedTexture(x, y, 194, 0, 18, 18, 256, 256);
            }
        }

        if (menu.getMaxRowOffset() > 0) {
            drawModalRectWithCustomSizedTexture(guiLeft + 174, guiTop + 11, 220, 0, 12, 7, 256, 256);
            drawModalRectWithCustomSizedTexture(guiLeft + 174, guiTop + 112, 232, 0, 12, 7, 256, 256);
            drawModalRectWithCustomSizedTexture(guiLeft + 173, guiTop + 20, 242, 45, 14, 90, 256, 256);
            int thumbY = SCROLLBAR_TOP + SCROLLBAR_TRAVEL * menu.getRowOffset() / menu.getMaxRowOffset();
            drawModalRectWithCustomSizedTexture(guiLeft + SCROLLBAR_X, guiTop + thumbY, 244, 15, SCROLLBAR_WIDTH, SCROLLBAR_HEIGHT, 256, 256);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (amounts != null && keyCode != Keyboard.KEY_ESCAPE) {
            for (int offer = 0; offer < amounts.length; ++offer) {
                GuiTextField field = amounts[offer];
                if (field.isFocused()) {
                    String previous = field.getText();
                    field.textboxKeyTyped(typedChar, keyCode);
                    if (!field.getText().equals(previous)) {
                        menu.getFuelPump().editAmount(offer, field.getText());
                    }
                    return;
                }
            }
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        if (amounts != null) {
            boolean clickedField = false;
            for (GuiTextField field : amounts) {
                clickedField |= field.mouseClicked(mouseX, mouseY, mouseButton);
            }
            if (clickedField) {
                return;
            }
        }
        if (mouseButton == 0 && menu.getMaxRowOffset() > 0) {
            if (isInside(mouseX, mouseY, SCROLLBAR_X, 11, SCROLLBAR_WIDTH, 7)) {
                changeRow(menu.getRowOffset() - 1);
                return;
            }
            if (isInside(mouseX, mouseY, SCROLLBAR_X, 112, SCROLLBAR_WIDTH, 7)) {
                changeRow(menu.getRowOffset() + 1);
                return;
            }
            if (isInside(mouseX, mouseY, SCROLLBAR_X, SCROLLBAR_TOP, SCROLLBAR_WIDTH, SCROLLBAR_TRAVEL + SCROLLBAR_HEIGHT)) {
                draggingScrollbar = true;
                updateScrollbar(mouseY);
                return;
            }
        }
        super.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int clickedMouseButton, long timeSinceLastClick) {
        if (draggingScrollbar && clickedMouseButton == 0) {
            updateScrollbar(mouseY);
        } else {
            super.mouseClickMove(mouseX, mouseY, clickedMouseButton, timeSinceLastClick);
        }
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        if (state == 0 && draggingScrollbar) {
            draggingScrollbar = false;
        } else {
            super.mouseReleased(mouseX, mouseY, state);
        }
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheelDelta = Mouse.getEventDWheel();
        if (menu.getMaxRowOffset() > 0 && wheelDelta != 0) {
            changeRow(menu.getRowOffset() + (wheelDelta < 0 ? 1 : -1));
        }
    }

    private boolean isInside(int mouseX, int mouseY, int x, int y, int width, int height) {
        return mouseX >= guiLeft + x && mouseX < guiLeft + x + width && mouseY >= guiTop + y && mouseY < guiTop + y + height;
    }

    private void updateScrollbar(int mouseY) {
        double thumbCenter = mouseY - guiTop - SCROLLBAR_TOP - SCROLLBAR_HEIGHT / 2.0D;
        int requestedRow = (int) Math.round(thumbCenter * menu.getMaxRowOffset() / SCROLLBAR_TRAVEL);
        changeRow(requestedRow);
    }

    private void changeRow(int requestedRow) {
        int clampedRow = Math.max(0, Math.min(menu.getMaxRowOffset(), requestedRow));
        if (clampedRow != menu.getRowOffset()) {
            menu.setRowOffset(clampedRow);
            mc.playerController.sendEnchantPacket(menu.windowId, clampedRow);
        }
    }
}
