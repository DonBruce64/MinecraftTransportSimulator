package minecrafttransportsimulator.guis.instances;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import minecrafttransportsimulator.baseclasses.ColorRGB;
import minecrafttransportsimulator.entities.components.AEntityD_Definable;
import minecrafttransportsimulator.guis.components.AGUIBase;
import minecrafttransportsimulator.guis.components.GUIComponent3DModel;
import minecrafttransportsimulator.guis.components.GUIComponentButton;
import minecrafttransportsimulator.guis.components.GUIComponentCutout;
import minecrafttransportsimulator.guis.components.GUIComponentItem;
import minecrafttransportsimulator.guis.components.GUIComponentLabel;
import minecrafttransportsimulator.items.components.AItemPack;
import minecrafttransportsimulator.items.components.AItemSubTyped;
import minecrafttransportsimulator.jsondefs.JSONPaintGroup;
import minecrafttransportsimulator.jsondefs.JSONPaintGroup.PaintDefinition;
import minecrafttransportsimulator.jsondefs.JSONSubDefinition;
import minecrafttransportsimulator.mcinterface.IWrapperPlayer;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import minecrafttransportsimulator.packets.instances.PacketEntityColorChange;
import minecrafttransportsimulator.packets.instances.PacketEntityColorChange.PaintChange;
import minecrafttransportsimulator.packloading.PackMaterialComponent;
import minecrafttransportsimulator.packloading.PackParser;
import minecrafttransportsimulator.rendering.RenderText.TextAlignment;
import minecrafttransportsimulator.rendering.RenderableData;
import minecrafttransportsimulator.rendering.RenderableVertices;
import minecrafttransportsimulator.systems.LanguageSystem;

/**Selects and previews base paint jobs and independent paint options.**/
public class GUIPaintGun extends AGUIBase {
    private static String lastGroupKey = "";

    private final AEntityD_Definable<?> entity;
    private final IWrapperPlayer player;
    private final List<AItemSubTyped<?>> basePaints = new ArrayList<>();
    private final List<PaintSelection> selections = new ArrayList<>();

    private GUIComponentLabel basePaintName;
    private GUIComponentLabel groupName;
    private GUIComponentLabel optionName;
    private GUIComponentButton upGroupButton;
    private GUIComponentButton downGroupButton;
    private GUIComponentButton prevColorButton;
    private GUIComponentButton nextColorButton;
    private GUIComponentButton nextRecipeButton;
    private GUIComponentButton confirmButton;

    private final List<GUIComponentItem> craftingItemIcons = new ArrayList<>();
    private final List<GUIComponentCutout> craftingItemBackgrounds = new ArrayList<>();
    private final List<PaintChange> pendingChanges = new ArrayList<>();
    private List<PackMaterialComponent> materials = Collections.emptyList();
    private boolean validRecipes = true;
    private GUIComponent3DModel modelRender;

    private int groupIndex;
    private int previewTextureIndex;

    public GUIPaintGun(AEntityD_Definable<?> entity, IWrapperPlayer player) {
        super();
        this.entity = entity;
        this.player = player;
        for (AItemPack<?> item : PackParser.getAllItemsForPack(entity.definition.packID, true)) {
            if (item instanceof AItemSubTyped && item.definition == entity.definition) {
                basePaints.add((AItemSubTyped<?>) item);
            }
        }
        selections.add(new PaintSelection(null, Math.max(0, basePaints.indexOf(entity.cachedItem))));
        for (JSONPaintGroup group : entity.definition.getPaintGroups()) {
            if (group.getKey().equals(lastGroupKey)) {
                groupIndex = selections.size();
            }
            selections.add(new PaintSelection(group, group.definitions.indexOf(entity.getPaintOption(group)) + 1));
        }
    }

    @Override
    public void setupComponents() {
        super.setupComponents();
        if (selections.size() > 1) {
            addComponent(upGroupButton = new GroupButton(33, true));
            addComponent(downGroupButton = new GroupButton(54, false));
        }

        addComponent(prevColorButton = new GUIComponentButton(this, guiLeft + 38, guiTop + 135, 20, 20, 40, 196, 20, 20) {
            @Override
            public void onClicked(boolean leftSide) {
                changeChoice(-1);
            }
        });
        addComponent(nextColorButton = new GUIComponentButton(this, guiLeft + 160, guiTop + 135, 20, 20, 60, 196, 20, 20) {
            @Override
            public void onClicked(boolean leftSide) {
                changeChoice(1);
            }
        });
        addComponent(nextRecipeButton = new GUIComponentButton(this, guiLeft + 233, guiTop + 100, 20, 20, 80, 196, 20, 20) {
            @Override
            public void onClicked(boolean leftSide) {
                PaintSelection selection = selections.get(groupIndex);
                selection.updateRecipe((selection.recipeIndex + 1) % selection.getRecipeCount());
                updateCosts();
                updateButtons();
            }
        });
        addComponent(basePaintName = new GUIComponentLabel(guiLeft + 60, guiTop + 120, ColorRGB.WHITE, "", TextAlignment.LEFT_ALIGNED, 1.0F, 98));
        addComponent(groupName = new GUIComponentLabel(guiLeft + 60, guiTop + 119, ColorRGB.WHITE, "", TextAlignment.LEFT_ALIGNED, 1.0F, 98, null, true));
        addComponent(optionName = new GUIComponentLabel(guiLeft + 60, guiTop + 135, ColorRGB.WHITE, "", TextAlignment.LEFT_ALIGNED, 1.0F, 98, null, true));

        craftingItemIcons.clear();
        craftingItemBackgrounds.clear();
        for (int i = 0; i < 8; ++i) {
            GUIComponentItem craftingItem = new GUIComponentItem(guiLeft + 225 + GUIComponentButton.ITEM_BUTTON_SIZE * (i / 4), guiTop + 26 + GUIComponentButton.ITEM_BUTTON_SIZE * (i % 4), 1.0F);
            GUIComponentCutout itemBackground = new GUIComponentCutout(this, craftingItem.constructedX, craftingItem.constructedY, craftingItem.width, craftingItem.height, 160, 236, 20, 20);
            itemBackground.visible = false;
            addComponent(craftingItem);
            addComponent(itemBackground);
            craftingItemIcons.add(craftingItem);
            craftingItemBackgrounds.add(itemBackground);
        }

        addComponent(modelRender = new GUIComponent3DModel(guiLeft + 109, guiTop + 57, 32.0F, true, true, false));
        modelRender.textureOverlaySource = entity;
        addComponent(confirmButton = new GUIComponentButton(this, guiLeft + 99, guiTop + 167, 20, 20, 20, 196, 20, 20) {
            @Override
            public void onClicked(boolean leftSide) {
                InterfaceManager.packetInterface.sendToServer(new PacketEntityColorChange(entity, pendingChanges));
                close();
            }
        });
        updateSelection();
    }

    @Override
    public void setStates() {
        super.setStates();
        updateButtons();

        for (int i = 0; i < craftingItemIcons.size(); ++i) {
            PackMaterialComponent material = i < materials.size() ? materials.get(i) : null;
            craftingItemIcons.get(i).stacks = material != null ? material.possibleItems : null;
            craftingItemBackgrounds.get(i).visible = material != null && !player.isCreative() && inClockPeriod(20, 10)
                    && PackMaterialComponent.planPaintPayment(player.getInventory(), Collections.singletonList(material)) == null;
        }
        if (previewTextureIndex != entity.getTextureIndex()) {
            updatePreview();
        }
    }

    @Override
    public int getWidth() {
        return 327;
    }

    @Override
    public int getHeight() {
        return 196;
    }

    @Override
    protected String getTexture() {
        return selections != null && selections.size() > 1 ? "mts:textures/guis/repainting_groups.png" : "mts:textures/guis/repainting.png";
    }

    private void changeChoice(int direction) {
        PaintSelection selection = selections.get(groupIndex);
        selection.choiceIndex += direction;
        selection.updateRecipe(0);
        updateCosts();
        updateSelection();
    }

    private void updateButtons() {
        PaintSelection selection = selections.get(groupIndex);
        if (upGroupButton != null) {
            upGroupButton.enabled = groupIndex + 1 < selections.size();
            downGroupButton.enabled = groupIndex > 0;
        }
        prevColorButton.enabled = selection.choiceIndex > 0;
        nextColorButton.enabled = selection.choiceIndex + 1 < (selection.group == null ? basePaints.size() : selection.group.definitions.size() + 1);
        nextRecipeButton.enabled = selection.isChanged() && selection.getRecipeCount() > 1;
        confirmButton.enabled = !pendingChanges.isEmpty()
                && (player.isCreative() || (validRecipes && PackMaterialComponent.planPaintPayment(player.getInventory(), materials) != null));
    }

    private void updateSelection() {
        PaintSelection selection = selections.get(groupIndex);
        basePaintName.visible = selection.group == null;
        groupName.visible = optionName.visible = selection.group != null;
        if (selection.group == null) {
            basePaintName.text = !basePaints.isEmpty() ? basePaints.get(selection.choiceIndex).getItemName() : "";
        } else {
            JSONSubDefinition paint = selection.getPaint();
            groupName.text = selection.group.name + ":";
            optionName.text = paint == null ? LanguageSystem.GUI_PAINTGUN_NONE.getCurrentValue() : paint.name != null ? paint.name : paint.subName;
        }
        updatePreview();
        updateButtons();
    }

    private void updateCosts() {
        pendingChanges.clear();
        List<PackMaterialComponent> combinedCosts = new ArrayList<>();
        validRecipes = true;
        for (PaintSelection selection : selections) {
            if (selection.isChanged()) {
                JSONSubDefinition paint = selection.getPaint();
                pendingChanges.add(new PaintChange(selection.group != null ? selection.group.getKey() : "",
                        paint != null ? paint.subName : "", selection.recipeIndex));
                if (selection.materials != null) {
                    combinedCosts.addAll(selection.materials);
                } else {
                    validRecipes = false;
                }
            }
        }
        materials = PackMaterialComponent.combinePaintMaterials(combinedCosts);
    }

    private void updatePreview() {
        Map<JSONPaintGroup, PaintDefinition> previewOptions = new HashMap<>();
        for (int index = 1; index < selections.size(); ++index) {
            PaintSelection selection = selections.get(index);
            if (selection.isChanged()) {
                previewOptions.put(selection.group, (PaintDefinition) selection.getPaint());
            }
        }
        PaintSelection baseSelection = selections.get(0);
        JSONSubDefinition basePaint = baseSelection.isChanged() ? baseSelection.getPaint() : entity.subDefinition;
        previewTextureIndex = entity.getTextureIndex();
        modelRender.modelLocation = entity.getModelLocation(basePaint, previewOptions);
        modelRender.textureLocation = entity.getPreviewTexture(basePaint, previewOptions);
        modelRender.textureOverlays = entity.getPaintTextures(basePaint, previewOptions);
    }

    private class PaintSelection {
        private final JSONPaintGroup group;
        private final int originalChoice;
        private int choiceIndex;
        private int recipeIndex;
        private List<PackMaterialComponent> materials;

        private PaintSelection(JSONPaintGroup group, int originalChoice) {
            this.group = group;
            this.originalChoice = originalChoice;
            this.choiceIndex = originalChoice;
        }

        private boolean isChanged() {
            return choiceIndex != originalChoice;
        }

        private JSONSubDefinition getPaint() {
            if (group == null) {
                return basePaints.get(choiceIndex).subDefinition;
            }
            return choiceIndex > 0 ? group.definitions.get(choiceIndex - 1) : null;
        }

        private int getRecipeCount() {
            if (group == null) {
                return basePaints.isEmpty() ? 1 : Math.max(1, getPaint().extraMaterialLists.size());
            }
            PaintDefinition paint = (PaintDefinition) getPaint();
            return paint != null ? paint.getRecipeCount() : 1;
        }

        private void updateRecipe(int firstRecipe) {
            recipeIndex = firstRecipe;
            if (!isChanged()) {
                return;
            }

            StringBuilder errors = new StringBuilder();
            int count = getRecipeCount();
            do {
                materials = group == null ? PackMaterialComponent.parseFromJSON(basePaints.get(choiceIndex), recipeIndex, false, true, false, false)
                        : PackMaterialComponent.parsePaintMaterials(entity.definition, group, (PaintDefinition) getPaint(), recipeIndex);
                if (materials != null) {
                    return;
                }
                errors.append(PackMaterialComponent.lastErrorMessage).append('\n');
                recipeIndex = (recipeIndex + 1) % count;
            } while (recipeIndex != firstRecipe);
            InterfaceManager.coreInterface.logError(errors.toString());
        }
    }

    private class GroupButton extends GUIComponentButton {
        private final boolean up;

        private GroupButton(int top, boolean up) {
            super(GUIPaintGun.this, guiLeft + 45, guiTop + top, 12, 12);
            this.up = up;
            renderable = createArrow(200);
            renderable2 = createArrow(220);
            renderable3 = createArrow(240);
            textureSectionWidth = textureSectionHeight = 12;
        }

        private RenderableData createArrow(int row) {
            //Rotate the small right-arrow sprite from the recipe button, using its three button states.
            float left = 84F / getTextureWidth();
            float right = 96F / getTextureWidth();
            float top = row / (float) getTextureHeight();
            float bottom = (row + 12F) / getTextureHeight();
            RenderableVertices arrow = RenderableVertices.createSprite(1, null, null);
            if (up) {
                arrow.setSpritePropertiesAdvancedTexture(0, 0, 0, width, height, right, top, left, top, left, bottom, right, bottom);
            } else {
                arrow.setSpritePropertiesAdvancedTexture(0, 0, 0, width, height, left, bottom, right, bottom, right, top, left, top);
            }
            return new RenderableData(arrow, getTexture());
        }

        @Override
        public void onClicked(boolean leftSide) {
            groupIndex += up ? 1 : -1;
            JSONPaintGroup group = selections.get(groupIndex).group;
            lastGroupKey = group != null ? group.getKey() : "";
            updateSelection();
        }
    }
}
