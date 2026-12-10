package minecrafttransportsimulator.items.components;

import java.util.Collections;
import java.util.List;

import minecrafttransportsimulator.jsondefs.AJSONMultiModelProvider;
import minecrafttransportsimulator.entities.components.AEntityD_Definable;
import minecrafttransportsimulator.jsondefs.JSONPaintGroup;
import minecrafttransportsimulator.jsondefs.JSONPaintGroup.PaintDefinition;
import minecrafttransportsimulator.jsondefs.JSONSubDefinition;
import minecrafttransportsimulator.mcinterface.IWrapperNBT;
import minecrafttransportsimulator.systems.LanguageSystem.LanguageEntry;

public abstract class AItemSubTyped<JSONDefinition extends AJSONMultiModelProvider> extends AItemPack<JSONDefinition> {
    public JSONSubDefinition subDefinition;
    public LanguageEntry languageSubDescription;

    public AItemSubTyped(JSONDefinition definition, JSONSubDefinition subDefinition, String sourcePackID) {
        super(definition, sourcePackID);
        this.subDefinition = subDefinition;
    }

    @Override
    public String getRegistrationName() {
        return super.getRegistrationName() + subDefinition.subName;
    }

    @Override
    public void addTooltipLines(List<String> tooltipLines, IWrapperNBT data) {
        super.addTooltipLines(tooltipLines, data);
        String text = languageSubDescription.getCurrentValue();
        if (!text.isEmpty()) {
            Collections.addAll(tooltipLines, text.split("\n"));
        }

        IWrapperNBT paintData = data != null ? data.getData(AEntityD_Definable.PAINT_SELECTIONS_TAG) : null;
        if (paintData != null) {
            for (JSONPaintGroup group : definition.getPaintGroups()) {
                PaintDefinition option = group.getDefinition(paintData.getString(group.getKey()));
                if (option != null && option.description != null && !option.description.isEmpty()) {
                    Collections.addAll(tooltipLines, option.description.split("\n"));
                }
            }
        }
    }

    @Override
    public void populateRepairMaterials(List<String> materials, int recipeIndex) {
        super.populateRepairMaterials(materials, recipeIndex);
        if (subDefinition.extraRepairMaterialLists != null) {
            materials.addAll(subDefinition.extraRepairMaterialLists.get(recipeIndex));
        }
    }
}
