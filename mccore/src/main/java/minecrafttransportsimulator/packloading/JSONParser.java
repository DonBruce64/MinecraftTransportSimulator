package minecrafttransportsimulator.packloading;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.TypeAdapter;
import com.google.gson.TypeAdapterFactory;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;

import minecrafttransportsimulator.baseclasses.ColorRGB;
import minecrafttransportsimulator.baseclasses.Point3D;
import minecrafttransportsimulator.baseclasses.RotationMatrix;
import minecrafttransportsimulator.items.components.AItemSubTyped;
import minecrafttransportsimulator.jsondefs.AJSONBase;
import minecrafttransportsimulator.jsondefs.AJSONInteractableEntity;
import minecrafttransportsimulator.jsondefs.AJSONItem;
import minecrafttransportsimulator.jsondefs.AJSONMultiModelProvider;
import minecrafttransportsimulator.jsondefs.AJSONPartProvider;
import minecrafttransportsimulator.jsondefs.JSONBullet;
import minecrafttransportsimulator.jsondefs.JSONDecor;
import minecrafttransportsimulator.jsondefs.JSONInstrument;
import minecrafttransportsimulator.jsondefs.JSONItem;
import minecrafttransportsimulator.jsondefs.JSONPaintGroup;
import minecrafttransportsimulator.jsondefs.JSONPanel;
import minecrafttransportsimulator.jsondefs.JSONPart;
import minecrafttransportsimulator.jsondefs.JSONPoleComponent;
import minecrafttransportsimulator.jsondefs.JSONRoadComponent;
import minecrafttransportsimulator.jsondefs.JSONSubDefinition;
import minecrafttransportsimulator.jsondefs.JSONVehicle;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import minecrafttransportsimulator.rendering.ModelParserLT.LTBox;
import minecrafttransportsimulator.systems.ConfigSystem;

/**
 * This class contains various methods to parse out JSON data from JSON files.
 * Contains  custom type adapters used in JSON parsing operations, and annotations for fields.
 * Put here to customize how we import/export JSONs.  For importing, this is pretty much
 * un-changed, sans for checks on the null-ness of fields.  For exporting, this prevents writing
 * default values to the JSON for clarity and changes how lists are written to make the JSONs more compact.
 *
 * @author don_bruce
 */
public class JSONParser {
    private static byte exportRetryCounter;

    private static final TypeAdapter<Boolean> booleanAdapter = new TypeAdapter<Boolean>() {
        @Override
        public Boolean read(JsonReader reader) throws IOException {
            if (reader.peek() == JsonToken.NULL) {
                reader.nextNull();
                return null;
            } else {
                return reader.nextBoolean();
            }
        }

        @Override
        public void write(JsonWriter writer, Boolean value) throws IOException {
            //Only write booleans that are true to save space.
            if (!value) {
                writer.nullValue();
            } else {
                writer.value(value);
            }
        }
    };

    private static final TypeAdapter<Integer> integerAdapter = new TypeAdapter<Integer>() {
        @Override
        public Integer read(JsonReader reader) throws IOException {
            if (reader.peek() == JsonToken.NULL) {
                reader.nextNull();
                return null;
            } else {
                return reader.nextInt();
            }
        }

        @Override
        public void write(JsonWriter writer, Integer value) throws IOException {
            //Only write non-zero integers to save space.
            if (value == 0) {
                writer.nullValue();
            } else {
                writer.value(value);
            }
        }
    };

    private static final TypeAdapter<Float> floatAdapter = new TypeAdapter<Float>() {
        @Override
        public Float read(JsonReader reader) throws IOException {
            if (reader.peek() == JsonToken.NULL) {
                reader.nextNull();
                return null;
            } else {
                return (float) reader.nextDouble();
            }
        }

        @Override
        public void write(JsonWriter writer, Float value) throws IOException {
            //Only write non-zero floats to save space.
            if (value == 0) {
                writer.nullValue();
            } else {
                writer.value(value);
            }
        }
    };

    private static final TypeAdapter<Point3D> point3DAdapter = new TypeAdapter<Point3D>() {
        @Override
        public Point3D read(JsonReader reader) throws IOException {
            if (reader.peek() == JsonToken.NULL) {
                reader.nextNull();
                return null;
            } else if (reader.peek() == JsonToken.NUMBER) {
                double value = reader.nextDouble();
                return new Point3D(value, value, value);
            } else {
                reader.beginArray();
                Point3D value = new Point3D(reader.nextDouble(), reader.nextDouble(), reader.nextDouble());
                reader.endArray();
                return value;
            }
        }

        @Override
        public void write(JsonWriter writer, Point3D value) throws IOException {
            if (value == null) {
                writer.nullValue();
            } else {
                //Setting the indent to nothing prevents GSON from applying newlines to Point3ds.
                //We need to set the indent to the value afterwards though to keep pretty printing.
                writer.beginArray();
                writer.setIndent("");
                writer.value(value.x);
                writer.value(value.y);
                writer.value(value.z);
                writer.endArray();
                writer.setIndent("  ");
            }
        }
    };

    private static final TypeAdapter<RotationMatrix> rotationMatrixAdapter = new TypeAdapter<RotationMatrix>() {
        @Override
        public RotationMatrix read(JsonReader reader) throws IOException {
            if (reader.peek() == JsonToken.NULL) {
                reader.nextNull();
                return null;
            } else {
                reader.beginArray();
                RotationMatrix value = new RotationMatrix().setToAngles(new Point3D(reader.nextDouble(), reader.nextDouble(), reader.nextDouble()));
                reader.endArray();
                return value;
            }
        }

        @Override
        public void write(JsonWriter writer, RotationMatrix value) throws IOException {
            if (value == null) {
                writer.nullValue();
            } else {
                //Setting the indent to nothing prevents GSON from applying newlines to Point3ds.
                //We need to set the indent to the value afterwards though to keep pretty printing.
                writer.beginArray();
                writer.setIndent("");
                writer.value(value.angles.x);
                writer.value(value.angles.y);
                writer.value(value.angles.z);
                writer.endArray();
                writer.setIndent("  ");
            }
        }
    };

    private static final TypeAdapter<ColorRGB> colorAdapter = new TypeAdapter<ColorRGB>() {
        @Override
        public ColorRGB read(JsonReader reader) throws IOException {
            if (reader.peek() == JsonToken.NULL) {
                reader.nextNull();
                return null;
            } else if (reader.peek() == JsonToken.BEGIN_ARRAY) {

                List<Integer> hsv = new ArrayList<>();

                reader.beginArray();
                while (reader.hasNext()) {
                    hsv.add(reader.nextInt());
                }
                reader.endArray();

                float hue = hsv.get(0);
                float sat = hsv.get(1);
                float val = hsv.get(2);

                return new ColorRGB(hue, sat, val, true);

            } else {
                return new ColorRGB(reader.nextString());
            }
        }

        @Override
        public void write(JsonWriter writer, ColorRGB value) throws IOException {
            if (value == null) {
                writer.nullValue();
            } else if (ConfigSystem.settings != null && ConfigSystem.settings.general.useHSV.value) {
                writer.beginArray();
                writer.setIndent("");
                for (Integer item : value.hsv) {
                    writer.value(item);
                }
                writer.endArray();
                writer.setIndent("  ");
            } else {
                StringBuilder hexString = new StringBuilder(Integer.toHexString(value.rgbInt).toUpperCase(Locale.ROOT));
                while (hexString.length() < 6) {
                    hexString.insert(0, "0");
                }
                writer.value(hexString.toString());
            }
        }
    };

    private static final TypeAdapter<LTBox> ltBoxAdapter = new TypeAdapter<LTBox>() {
        @Override
        public LTBox read(JsonReader reader) throws IOException {
            if (reader.peek() == JsonToken.NULL) {
                reader.nextNull();
                return null;
            } else {
                reader.beginArray();
                LTBox value = new LTBox();
                //First item is actually a string due to dumb semicolon.
                reader.nextString();
                value.pos1 = new int[]{reader.nextInt(), reader.nextInt(), reader.nextInt()};
                value.pos2 = new int[]{reader.nextInt(), reader.nextInt(), reader.nextInt()};

                //Consume remaining tokens in case we have supplemental data.
                while (reader.hasNext()) {
                    reader.nextInt();
                }
                reader.endArray();
                return value;
            }
        }

        @Override
        public void write(JsonWriter writer, LTBox value) throws IOException {
            //No need to parse back out the LT box.  We don't export them.
            writer.nullValue();
        }
    };

    private static final TypeAdapter<List<Integer>> intListAdapter = new TypeAdapter<List<Integer>>() {
        @Override
        public List<Integer> read(JsonReader reader) throws IOException {
            if (reader.peek() == JsonToken.NULL) {
                reader.nextNull();
                return null;
            } else {
                List<Integer> value = new ArrayList<>();
                reader.beginArray();
                while (reader.hasNext()) {
                    value.add(reader.nextInt());
                }
                reader.endArray();
                return value;
            }
        }

        @Override
        public void write(JsonWriter writer, List<Integer> value) throws IOException {
            if (value == null) {
                writer.nullValue();
            } else {
                //Setting the indent to nothing prevents GSON from applying newlines to lists.
                //We need to set the indent to the value afterwards though to keep pretty printing.
                writer.beginArray();
                writer.setIndent("");
                for (Integer item : value) {
                    writer.value(item);
                }
                writer.endArray();
                writer.setIndent("  ");
            }
        }
    };

    private static final TypeAdapter<List<Float>> floatListAdapter = new TypeAdapter<List<Float>>() {
        @Override
        public List<Float> read(JsonReader reader) throws IOException {
            if (reader.peek() == JsonToken.NULL) {
                reader.nextNull();
                return null;
            } else {
                List<Float> value = new ArrayList<>();
                reader.beginArray();
                while (reader.hasNext()) {
                    value.add((float) reader.nextDouble());
                }
                reader.endArray();
                return value;
            }
        }

        @Override
        public void write(JsonWriter writer, List<Float> value) throws IOException {
            if (value == null) {
                writer.nullValue();
            } else {
                //Setting the indent to nothing prevents GSON from applying newlines to lists.
                //We need to set the indent to the value afterwards though to keep pretty printing.
                writer.beginArray();
                writer.setIndent("");
                for (Float item : value) {
                    writer.value(item);
                }
                writer.endArray();
                writer.setIndent("  ");
            }
        }
    };

    private static final TypeAdapterFactory lowercaseEnumFactory = new TypeAdapterFactory() {
        @Override
        public <EnumType> TypeAdapter<EnumType> create(Gson gson, TypeToken<EnumType> type) {
            @SuppressWarnings("unchecked")
            Class<EnumType> rawType = (Class<EnumType>) type.getRawType();
            if (!rawType.isEnum()) {
                return null;
            } else {
                //Create a map lookup for the enums to speed up processing.
                final Map<String, EnumType> lowercaseToEnum = new HashMap<>();
                for (EnumType enumConstant : rawType.getEnumConstants()) {
                    lowercaseToEnum.put(enumConstant.toString().toLowerCase(Locale.ROOT), enumConstant);
                }

                //Return the new type adapter.
                return new TypeAdapter<EnumType>() {
                    @Override
                    public void write(JsonWriter writer, EnumType value) throws IOException {
                        if (value == null) {
                            writer.nullValue();
                        } else {
                            writer.value(value.toString().toLowerCase(Locale.ROOT));
                        }
                    }

                    @Override
                    public EnumType read(JsonReader reader) throws IOException {
                        if (reader.peek() == JsonToken.NULL) {
                            reader.nextNull();
                            return null;
                        } else {
                            return lowercaseToEnum.get(reader.nextString());
                        }
                    }
                };
            }
        }
    };

    //This needs to go down here AFTER we create the type adapters.
    private static final Gson packParser = getPackParserWithAdapters();

    private static Gson getPackParserWithAdapters() {
        return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().enableComplexMapKeySerialization() //Used for enum keys.
                .registerTypeAdapter(Boolean.class, booleanAdapter).registerTypeAdapter(Integer.class, integerAdapter).registerTypeAdapter(Float.class, floatAdapter).registerTypeAdapter(Point3D.class, point3DAdapter).registerTypeAdapter(RotationMatrix.class, rotationMatrixAdapter).registerTypeAdapter(ColorRGB.class, colorAdapter).registerTypeAdapter(LTBox.class, ltBoxAdapter).registerTypeAdapter(new TypeToken<List<Integer>>() {
                }.getType(), intListAdapter).registerTypeAdapter(new TypeToken<List<Float>>() {
                }.getType(), floatListAdapter).registerTypeAdapterFactory(lowercaseEnumFactory).create();
    }

    //This needs to go down here AFTER we create the type adapters.
    private static final Gson configParser = getConfigParserWithAdapters();

    private static Gson getConfigParserWithAdapters() {
        return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().registerTypeAdapter(new TypeToken<List<Integer>>() {
        }.getType(), intListAdapter).registerTypeAdapter(new TypeToken<List<Float>>() {
        }.getType(), floatListAdapter).create();
    }

    /**
     * Parses the passed in stream to the passed-in JSON type.
     *
     * @throws IOException
     */
    public static <JSONClass> JSONClass parseStream(InputStream stream, Class<JSONClass> retClass, String packID, String systemName) throws IOException {
        InputStreamReader jsonReader = new InputStreamReader(stream, StandardCharsets.UTF_8);
        JSONClass json;
        if (AJSONBase.class.isAssignableFrom(retClass)) {
            json = packParser.fromJson(jsonReader, retClass);
        } else {
            json = configParser.fromJson(jsonReader, retClass);
        }
        jsonReader.close();
        return json;
    }

    /**
     * Exports the passed-JSON to the passed-in stream.
     *
     * @throws IOException
     */
    public static void exportStream(Object jsonObject, OutputStream stream) throws IOException {
        OutputStreamWriter jsonWriter = new OutputStreamWriter(stream, StandardCharsets.UTF_8);
        if (AJSONBase.class.isAssignableFrom(jsonObject.getClass())) {
            packParser.toJson(jsonObject, jsonObject.getClass(), jsonWriter);
        } else {
            configParser.toJson(jsonObject, jsonObject.getClass(), jsonWriter);
        }
        jsonWriter.flush();
        jsonWriter.close();
    }

    /**
     * Duplicates the passed-in JSON, returning a new instance with a deep copy.
     */
    @SuppressWarnings("unchecked")
    public static <JSONClass> JSONClass duplicateJSON(JSONClass objToDuplicate) {
        return (JSONClass) packParser.fromJson(packParser.toJson(objToDuplicate), objToDuplicate.getClass());
    }

    /**
     * Exports all JSONs into the standard folder to be edited.
     */
    public static String exportAllJSONs() {
        File jsonDir = new File(InterfaceManager.gameDirectory, "mts_dev");
        if (!jsonDir.exists()) {
            if (!jsonDir.mkdir()) {
                return "ERROR: Could not create dev folder: " + jsonDir.getAbsolutePath() + "\nIs this location write-protected?";
            }
        }

        File lastModifiedFile = new File(jsonDir, "lastexported.txt");
        if (lastModifiedFile.exists()) {
            if (exportRetryCounter == 0) {
                ++exportRetryCounter;
                return "ERROR: Existing export detected!  Exporting will not continue.  If you truly want to overwrite your export folder, press this button twice more.";
            } else if (exportRetryCounter == 1) {
                ++exportRetryCounter;
                return "ERROR: Existing export detected!  Are you super sure you want to overwrite your exports?  Last chance to save your work!";
            } else if (exportRetryCounter == 2) {
                exportRetryCounter = 0;
            }
        }

        long lastTimeModified = 0;
        String debugText = "Export dir is: " + jsonDir.getAbsolutePath();
        for (String packID : PackParser.getAllPackIDs()) {
            File packDir = new File(jsonDir, packID);
            if (!packDir.exists()) {
                if (!packDir.mkdir()) {
                    return "ERROR: Could not create pack folder: " + packDir.getAbsolutePath() + "\nIs this location write-protected?";
                }
            }

            List<AJSONBase> jsons = new ArrayList<>();
            PackParser.getAllItemsForPack(packID, false).forEach(item -> jsons.add(item.definition));
            jsons.addAll(PackParser.getAllPanelsForPack(packID));

            for (AJSONBase definition : jsons) {
                try {
                    File jsonFile = new File(packDir, definition.classification.toDirectory() + definition.prefixFolders);
                    jsonFile.mkdirs();
                    jsonFile = new File(jsonFile, definition.systemName + ".json");
                    JSONParser.exportStream(definition, Files.newOutputStream(jsonFile.toPath()));
                    lastTimeModified = jsonFile.lastModified();
                } catch (IOException e) {
                    e.printStackTrace();
                    return "ERROR: Could not save pack definition to disk.  Error is:\n" + e.getMessage();
                }
            }
            debugText += "\nExported pack: " + packID;
        }

        try {
            FileWriter writer = new FileWriter(lastModifiedFile);
            writer.write(String.valueOf(lastTimeModified));
            writer.flush();
            writer.close();
            debugText += "\nExporting finished.";
        } catch (IOException e) {
            return "ERROR: Could not save last modified timestamp to disk.  Error is:\n" + e.getMessage();
        }
        return debugText;
    }

    /**
     * Imports all JSONs from the standard folder.
     * A multi-line string is returned with all status messages from the import process.
     */
    public static String importAllJSONs(boolean returnErrorsOnly) {
        File jsonDir = new File(InterfaceManager.gameDirectory, "mts_dev");
        if (jsonDir.exists()) {
            String debugText = returnErrorsOnly ? "" : "Import dir is: " + jsonDir.getAbsolutePath();
            File lastModifiedFile = new File(jsonDir, "lastexported.txt");
            if (lastModifiedFile.exists()) {
                long lastTimeModified;
                try {
                    FileReader reader = new FileReader(lastModifiedFile);
                    BufferedReader buffer = new BufferedReader(reader);
                    lastTimeModified = Long.parseLong(buffer.readLine());
                    buffer.close();
                } catch (Exception e) {
                    return "ERROR: Could not read last modified timestamp from disk.  Error is:\n" + e.getMessage();
                }

                Set<File> parsedFiles = new HashSet<>();
                for (String packID : PackParser.getAllPackIDs()) {
                    File packDir = new File(jsonDir, packID);
                    if (packDir.exists()) {
                        List<AJSONBase> jsons = new ArrayList<>();
                        PackParser.getAllItemsForPack(packID, false).forEach(item -> jsons.add(item.definition));
                        jsons.addAll(PackParser.getAllPanelsForPack(packID));

                        for (AJSONBase definition : jsons) {
                            File jsonFile = new File(packDir, definition.classification.toDirectory() + definition.prefixFolders + definition.systemName + ".json");
                            if (!parsedFiles.contains(jsonFile)) {
                                if (jsonFile.lastModified() > lastTimeModified) {
                                    debugText += JSONParser.importJSON(jsonFile, definition, returnErrorsOnly);
                                }
                                parsedFiles.add(jsonFile);
                            }
                        }
                    }
                }
                if(returnErrorsOnly) {
                    if(debugText.isEmpty()) {
                        return "Imported with no errors.";
                    }else {
                        return debugText;
                    }
                }else {
                    return debugText + "\nImporting finished.";
                }
            } else {
                return "ERROR: No last modified timestamp file found at location: " + lastModifiedFile.getAbsolutePath() + "\nPlease re-export your pack data.";
            }
        } else {
            return "ERROR: Could not find dev folder: " + jsonDir.getAbsolutePath();
        }
    }

    /**
     * Imports the passed-in JSON, replacing the passed-in JSON with this one.
     * Status message is returned, which either indicates import success, or error.
     */
    public static String importJSON(File jsonFile, AJSONBase definitionToOverride, boolean returnErrorsOnly) {
    	try {
            final AJSONBase loadedDefinition;
            switch (definitionToOverride.classification) {
                case VEHICLE: {
                    JSONVehicle vehicleDefinition = (JSONVehicle) definitionToOverride;
                    JSONVehicle loadedVehicleDefinition = JSONParser.parseStream(Files.newInputStream(jsonFile.toPath()), JSONVehicle.class, vehicleDefinition.packID, vehicleDefinition.systemName);
                    LegacyCompatSystem.performLegacyCompats(loadedVehicleDefinition);
                    JSONParser.validateFields(loadedVehicleDefinition, "/", 1);
                    vehicleDefinition.motorized = loadedVehicleDefinition.motorized;
                    loadedDefinition = loadedVehicleDefinition;
                    break;
                }
                case PART: {
                    JSONPart partDefinition = (JSONPart) definitionToOverride;
                    JSONPart loadedPartDefinition = JSONParser.parseStream(Files.newInputStream(jsonFile.toPath()), JSONPart.class, partDefinition.packID, partDefinition.systemName);
                    LegacyCompatSystem.performLegacyCompats(loadedPartDefinition);
                    JSONParser.validateFields(loadedPartDefinition, "/", 1);
                    partDefinition.generic = loadedPartDefinition.generic;
                    partDefinition.engine = loadedPartDefinition.engine;
                    partDefinition.ground = loadedPartDefinition.ground;
                    partDefinition.propeller = loadedPartDefinition.propeller;
                    partDefinition.seat = loadedPartDefinition.seat;
                    partDefinition.gun = loadedPartDefinition.gun;
                    partDefinition.interactable = loadedPartDefinition.interactable;
                    partDefinition.effector = loadedPartDefinition.effector;
                    loadedDefinition = loadedPartDefinition;
                    break;
                }
                case INSTRUMENT: {
                    JSONInstrument instrumentDefinition = (JSONInstrument) definitionToOverride;
                    JSONInstrument loadedInstrumentDefinition = JSONParser.parseStream(Files.newInputStream(jsonFile.toPath()), JSONInstrument.class, instrumentDefinition.packID, instrumentDefinition.systemName);
                    LegacyCompatSystem.performLegacyCompats(loadedInstrumentDefinition);
                    JSONParser.validateFields(loadedInstrumentDefinition, "/", 1);
                    instrumentDefinition.components = loadedInstrumentDefinition.components;
                    loadedDefinition = loadedInstrumentDefinition;
                    break;
                }
                case DECOR: {
                    JSONDecor decorDefinition = (JSONDecor) definitionToOverride;
                    JSONDecor loadedDecorDefinition = JSONParser.parseStream(Files.newInputStream(jsonFile.toPath()), JSONDecor.class, decorDefinition.packID, decorDefinition.systemName);
                    LegacyCompatSystem.performLegacyCompats(loadedDecorDefinition);
                    JSONParser.validateFields(loadedDecorDefinition, "/", 1);
                    decorDefinition.decor = loadedDecorDefinition.decor;
                    loadedDefinition = loadedDecorDefinition;
                    break;
                }
                case ROAD: {
                    JSONRoadComponent roadDefinition = (JSONRoadComponent) definitionToOverride;
                    JSONRoadComponent loadedRoadDefinition = JSONParser.parseStream(Files.newInputStream(jsonFile.toPath()), JSONRoadComponent.class, roadDefinition.packID, roadDefinition.systemName);
                    LegacyCompatSystem.performLegacyCompats(loadedRoadDefinition);
                    JSONParser.validateFields(loadedRoadDefinition, "/", 1);
                    roadDefinition.road = loadedRoadDefinition.road;
                    loadedDefinition = loadedRoadDefinition;
                    break;
                }
                case POLE: {
                    JSONPoleComponent poleDefinition = (JSONPoleComponent) definitionToOverride;
                    JSONPoleComponent loadedPoleDefinition = JSONParser.parseStream(Files.newInputStream(jsonFile.toPath()), JSONPoleComponent.class, poleDefinition.packID, poleDefinition.systemName);
                    LegacyCompatSystem.performLegacyCompats(loadedPoleDefinition);
                    JSONParser.validateFields(loadedPoleDefinition, "/", 1);
                    loadedDefinition = loadedPoleDefinition;
                    break;
                }
                case BULLET: {
                    JSONBullet bulletDefinition = (JSONBullet) definitionToOverride;
                    JSONBullet loadedBulletDefinition = JSONParser.parseStream(Files.newInputStream(jsonFile.toPath()), JSONBullet.class, bulletDefinition.packID, bulletDefinition.systemName);
                    LegacyCompatSystem.performLegacyCompats(loadedBulletDefinition);
                    JSONParser.validateFields(loadedBulletDefinition, "/", 1);
                    bulletDefinition.bullet = loadedBulletDefinition.bullet;
                    loadedDefinition = loadedBulletDefinition;
                    break;
                }
                case ITEM: {
                    JSONItem itemDefinition = (JSONItem) definitionToOverride;
                    JSONItem loadedItemDefinition = JSONParser.parseStream(Files.newInputStream(jsonFile.toPath()), JSONItem.class, itemDefinition.packID, itemDefinition.systemName);
                    LegacyCompatSystem.performLegacyCompats(loadedItemDefinition);
                    JSONParser.validateFields(loadedItemDefinition, "/", 1);
                    itemDefinition.item = loadedItemDefinition.item;
                    itemDefinition.booklet = loadedItemDefinition.booklet;
                    itemDefinition.food = loadedItemDefinition.food;
                    itemDefinition.weapon = loadedItemDefinition.weapon;
                    itemDefinition.repair = loadedItemDefinition.repair;
                    loadedDefinition = loadedItemDefinition;
                    break;
                }
                case PANEL: {
                    JSONPanel panelDefinition = (JSONPanel) definitionToOverride;
                    JSONPanel loadedPanelDefinition = JSONParser.parseStream(Files.newInputStream(jsonFile.toPath()), JSONPanel.class, panelDefinition.packID, panelDefinition.systemName);
                    LegacyCompatSystem.performLegacyCompats(loadedPanelDefinition);
                    JSONParser.validateFields(loadedPanelDefinition, "/", 1);
                    panelDefinition.panel = loadedPanelDefinition.panel;
                    loadedDefinition = loadedPanelDefinition;
                    break;
                }
                default:
                    return "\nERROR: Attempted to hotload unsuppoorted JSON type:" + definitionToOverride.classification;
            }

            //Do generic loading.
            if (definitionToOverride instanceof AJSONItem) {
                ((AJSONItem) definitionToOverride).general = ((AJSONItem) loadedDefinition).general;
                if (definitionToOverride instanceof AJSONMultiModelProvider) {
                    ((AJSONMultiModelProvider) definitionToOverride).definitions = ((AJSONMultiModelProvider) loadedDefinition).definitions;
                    ((AJSONMultiModelProvider) definitionToOverride).subDefinitions = ((AJSONMultiModelProvider) loadedDefinition).subDefinitions;
                    ((AJSONMultiModelProvider) definitionToOverride).variableModifiers = ((AJSONMultiModelProvider) loadedDefinition).variableModifiers;
                    ((AJSONMultiModelProvider) definitionToOverride).rendering = ((AJSONMultiModelProvider) loadedDefinition).rendering;
                    ((AJSONMultiModelProvider) definitionToOverride).constantValues = ((AJSONMultiModelProvider) loadedDefinition).constantValues;

                    //Reload item subdefs, since it will have changed.
                    for (JSONSubDefinition subDefinition : ((AJSONMultiModelProvider) definitionToOverride).definitions) {
                        AItemSubTyped<?> item = (AItemSubTyped<?>) PackParser.getItem(definitionToOverride.packID, definitionToOverride.systemName, subDefinition.subName);
                        item.subDefinition = subDefinition;
                    }

                    if (definitionToOverride instanceof AJSONInteractableEntity) {
                        ((AJSONInteractableEntity) definitionToOverride).collisionGroups = ((AJSONInteractableEntity) loadedDefinition).collisionGroups;
                        ((AJSONInteractableEntity) definitionToOverride).connectionGroups = ((AJSONInteractableEntity) loadedDefinition).connectionGroups;
                        ((AJSONInteractableEntity) definitionToOverride).instruments = ((AJSONInteractableEntity) loadedDefinition).instruments;
                        ((AJSONInteractableEntity) definitionToOverride).customKeybinds = ((AJSONInteractableEntity) loadedDefinition).customKeybinds;
                        if (definitionToOverride instanceof AJSONPartProvider) {
                            ((AJSONPartProvider) definitionToOverride).parts = ((AJSONPartProvider) loadedDefinition).parts;
                        }
                    }
                }
            }
            return returnErrorsOnly ? "" : "\nImported file: " + definitionToOverride.packID + ":" + definitionToOverride.systemName;
        } catch (Exception e) {
            e.printStackTrace();
            return "\nCould not import: " + definitionToOverride.packID + ":" + definitionToOverride.systemName + "\nERROR: " + e.getMessage();
        }
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.FIELD)
    public @interface JSONRequired {
        /**
         * Optional value for a linked field that is used to check if this field can be null.
         */
        String dependentField() default "";

        /**
         * Optional parameter for the optional variable value.  This field will only be marked as required if the
         * {@link #dependentField()} starts with one of these values.  As this is a list of strings, any non-string fields
         * will be converted to strings using the toString() method.  This allows for this field to be null as long as
         * the dependent doesn't have one of these values.  If this annotation element is not specified, then the
         * field must always be non-null.
         */
        String[] dependentValues() default {};

        /**
         * Optional subField for this linked field. Useful if a module is required in the main class if there's another
         * field with one of the dependentValues in a sub-class.
         */
        String subField() default "";

        /**
         * Optional alternative field that may be supplied in place of this field.  If the alternative is a collection,
         * it must contain at least one entry to count as present.
         */
        String alternativeField() default "";
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.TYPE, ElementType.FIELD})
    public @interface JSONDescription {
        /**
         * Description for this field.
         */
        String value();
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.FIELD)
    public @interface JSONDefaults {
        /**
         * Default values for this field.  Values are not exclusive to ALL values for this field.
         * Rather, they are the known values that are assured to be select-able.
         */
        Class<? extends Enum<?>> value();
    }

    /**
     * Helper method to validate fields.  Used for recursion.
     */
    public static void validateFields(Object obj, String priorObjects, int index) {
        //First get all fields that have the annotation with no values.
        for (Field field : obj.getClass().getFields()) {
            String errorValue = checkRequiredState(field, obj, priorObjects, index);
            if (errorValue != null) {
                throw new NullPointerException(errorValue);
            }

            //Check all fields of this field.
            //If we are a collection, validate each entry in ourselves rather than ourselves.
            //Only check for objects that are defined in the jsondefs class file.
            //If we extend recursion to others, it could get nasty...
            if (obj.getClass().getPackage().getName().contains("jsondefs")) {
                Object recursiveObject = null;
                try {
                    recursiveObject = field.get(obj);
                } catch (Exception e) {
                }

                if (recursiveObject != null) {
                    if (recursiveObject instanceof Collection) {
                        int collectionIndex = 1;
                        for (Object objEntry : ((Collection<?>) recursiveObject)) {
                            if (objEntry != null) {
                                validateFields(objEntry, priorObjects + field.getName() + "/", collectionIndex);
                                ++collectionIndex;
                            } else {
                                throw new NullPointerException("Unable to parse entry #" + collectionIndex + " in variable set " + priorObjects + field.getName() + " due to it not existing.  Check your commas!");
                            }
                        }
                    } else if (!recursiveObject.getClass().isEnum()) {
                        validateFields(recursiveObject, priorObjects + field.getName() + "/", 1);
                    }
                }
            }
        }

        if (obj instanceof AJSONMultiModelProvider) {
            Set<String> groupKeys = new HashSet<>();
            for (JSONPaintGroup group : ((AJSONMultiModelProvider) obj).getPaintGroups()) {
                if (group.getKey().trim().isEmpty() || !groupKeys.add(group.getKey())) {
                    throw new IllegalArgumentException(priorObjects + "subDefinitions needs a unique non-empty key for each group: " + group.getKey());
                }
                Set<String> optionNames = new HashSet<>();
                for (JSONSubDefinition option : group.definitions) {
                    if (option.subName.trim().isEmpty() || !optionNames.add(option.subName)) {
                        throw new IllegalArgumentException(priorObjects + "subDefinitions/" + group.getKey() + " needs a unique non-empty subName for each option: " + option.subName);
                    }
                }
            }
        }
    }

    /**
     * Checks to see if the passed-in field is required, and is missing or corrupt.  If so,
     * a text-based error message is returned.  If not, null is returned.
     */
    private static String checkRequiredState(Field field, Object objectOn, String pathPrefix, int index) {
        if (field.isAnnotationPresent(JSONRequired.class)) {
            Object testObj = null;
            try {
                testObj = field.get(objectOn);
            } catch (Exception e) {
            }

            if (testObj == null) {
                JSONRequired annotation = field.getAnnotation(JSONRequired.class);

                //If an alternative field is defined and present, this field does not need to be supplied.
                String alternativeVarName = annotation.alternativeField();
                if (!alternativeVarName.isEmpty()) {
                    Object alternativeObj = null;
                    try {
                        alternativeObj = objectOn.getClass().getField(alternativeVarName).get(objectOn);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                    if (alternativeObj != null && (!(alternativeObj instanceof Collection) || !((Collection<?>) alternativeObj).isEmpty())) {
                        return null;
                    }
                }

                //If we need another field, get it to check.
                String dependentVarName = annotation.dependentField();
                if (!dependentVarName.isEmpty()) {
                    Object depObj = null;
                    try {
                        if (annotation.subField().isEmpty()) {
                            depObj = objectOn.getClass().getField(dependentVarName).get(objectOn);
                        } else {
                            depObj = objectOn.getClass().getField(annotation.subField()).get(objectOn);
                            depObj = depObj.getClass().getField(dependentVarName).get(depObj);
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }

                    if (depObj != null) {
                        //Have object.  If the object has to be a set of values to throw an error, check this.
                        if (annotation.dependentValues().length == 0) {
                            return pathPrefix + field.getName() + ", entry #" + index + ", is required when '" + dependentVarName + "' is present!";
                        } else {
                            for (String possibleValue : annotation.dependentValues()) {
                                if (depObj.toString().startsWith(possibleValue)) {
                                    return pathPrefix + field.getName() + ", entry #" + index + ", is required when value of '" + dependentVarName + "' is '" + depObj + "'!";
                                }
                            }
                        }
                    }
                } else {
                    return pathPrefix + field.getName() + ", entry #" + index + ", is missing from the JSON and is required!";
                }
            }
        }
        return null;
    }
}
