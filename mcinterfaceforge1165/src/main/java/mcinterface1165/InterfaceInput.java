package mcinterface1165;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;

import org.lwjgl.glfw.GLFW;

import minecrafttransportsimulator.baseclasses.EntityManager;
import minecrafttransportsimulator.guis.instances.GUIConfig;
import minecrafttransportsimulator.jsondefs.JSONConfigClient.ConfigJoystick;
import minecrafttransportsimulator.mcinterface.IInterfaceInput;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import minecrafttransportsimulator.packloading.JSONParser;
import minecrafttransportsimulator.systems.ConfigSystem;
import minecrafttransportsimulator.systems.ControlSystem;
import minecrafttransportsimulator.systems.ControlSystem.ControlsJoystick;
import minecrafttransportsimulator.systems.LanguageSystem;
import net.java.games.input.Controller;
import net.java.games.input.ControllerEnvironment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.client.util.InputMappings;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent.ClickInputEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.InputEvent.KeyInputEvent;
import net.minecraftforge.client.event.InputUpdateEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(Dist.CLIENT)
public class InterfaceInput implements IInterfaceInput {
    //Common variables.
    private static KeyBinding configKey;
    private static KeyBinding importKey;
    private static int lastScrollValue;

    //Joystick variables.
    private static boolean runningJoystickThread = false;
    private static boolean runningClassicMode = false;
    private static boolean joystickLoadingAttempted = false;
    private static boolean joystickEnabled = false;
    private static boolean joystickBlocked = false;
    private static final Map<String, Integer> joystickNameCounters = new HashMap<>();

    //Normal mode joystick variables.
    private static final Map<String, Integer> joystickMap = new LinkedHashMap<>();
    private static final Map<String, Integer> joystickAxisCounts = new LinkedHashMap<>();
    private static final Map<String, Integer> joystickHatCounts = new LinkedHashMap<>();
    private static final Map<String, Integer> joystickButtonCounts = new LinkedHashMap<>();
    private static final Map<String, Integer> joystickComponentCounts = new LinkedHashMap<>();

    //Classic mode joystick variables.
    private static final Map<String, net.java.games.input.Controller> classicJoystickMap = new LinkedHashMap<>();

    @Override
    public int getKeysetID() {
        return 16;
    }

    @Override
    public void initConfigKey() {
        configKey = new KeyBinding(LanguageSystem.GUI_MASTERCONFIG.getCurrentValue(), GLFW.GLFW_KEY_P, InterfaceLoader.MODNAME);
        ClientRegistry.registerKeyBinding(configKey);
        importKey = new KeyBinding(LanguageSystem.GUI_IMPORT.getCurrentValue(), GLFW.GLFW_KEY_UNKNOWN, InterfaceLoader.MODNAME);
        ClientRegistry.registerKeyBinding(importKey);
    }

    @Override
    public void initJoysticks() {
        //Populate the joystick device map.
        //Joystick will be enabled if at least one controller is found.  If none are found, we likely have an error.
        //We can re-try this if the user removes their mouse and we re-run this method.
        if (!runningJoystickThread) {
            runningJoystickThread = true;
            joystickBlocked = true;
            Thread joystickThread = new Thread(() -> {
                try {
                    joystickNameCounters.clear();
                    if (runningClassicMode) {
                        classicJoystickMap.clear();
                        for (Controller joystick : ControllerEnvironment.getDefaultEnvironment().getControllers()) {
                            joystickEnabled = true;
                            if (joystick.getType() != null && !joystick.getType().equals(Controller.Type.MOUSE) && !joystick.getType().equals(Controller.Type.KEYBOARD) && joystick.getName() != null && joystick.getComponents().length != 0) {
                                String joystickName = joystick.getName();

                                //Add an index on this joystick to be sure we don't override multi-component units.
                                if (!joystickNameCounters.containsKey(joystickName)) {
                                    joystickNameCounters.put(joystickName, 0);
                                }
                                classicJoystickMap.put(joystickName + "_" + joystickNameCounters.get(joystickName), joystick);
                                joystickNameCounters.put(joystickName, joystickNameCounters.get(joystickName) + 1);
                            }
                        }
                    } else {
                        joystickMap.clear();
                        joystickAxisCounts.clear();
                        joystickHatCounts.clear();
                        joystickButtonCounts.clear();
                        joystickComponentCounts.clear();
                        for (int i = GLFW.GLFW_JOYSTICK_1; i < GLFW.GLFW_JOYSTICK_16; ++i) {
                            joystickEnabled = true;
                            if (GLFW.glfwJoystickPresent(i) && GLFW.glfwGetJoystickName(i) != null && GLFW.glfwGetJoystickAxes(i).limit() > 0 && GLFW.glfwGetJoystickButtons(i).limit() > 0) {
                                String joystickName = GLFW.glfwGetJoystickName(i);

                                //Add an index on this joystick to be sure we don't override multi-component units.
                                if (!joystickNameCounters.containsKey(joystickName)) {
                                    joystickNameCounters.put(joystickName, 0);
                                }
                                String joystickID = joystickName + "_" + joystickNameCounters.get(joystickName);
                                joystickMap.put(joystickID, i);
                                joystickNameCounters.put(joystickName, joystickNameCounters.get(joystickName) + 1);
                                joystickAxisCounts.put(joystickID, GLFW.glfwGetJoystickAxes(i).limit());
                                joystickHatCounts.put(joystickID, GLFW.glfwGetJoystickHats(i).limit());
                                joystickButtonCounts.put(joystickID, GLFW.glfwGetJoystickButtons(i).limit());
                                joystickComponentCounts.put(joystickID, joystickAxisCounts.get(joystickID) + joystickHatCounts.get(joystickID) + joystickButtonCounts.get(joystickID));
                            }
                        }
                    }

                    //Validate joysticks are valid for this setup by making sure indexes aren't out of bounds.
                    Iterator<Entry<String, ConfigJoystick>> iterator = ConfigSystem.client.controls.joystick.entrySet().iterator();
                    while (iterator.hasNext()) {
                        try {
                            Entry<String, ConfigJoystick> controllerEntry = iterator.next();
                            ControlsJoystick control = ControlsJoystick.valueOf(controllerEntry.getKey().toUpperCase(Locale.ROOT));
                            ConfigJoystick config = controllerEntry.getValue();
                            if (runningClassicMode) {
                                if (classicJoystickMap.containsKey(config.joystickName)) {
                                    if (classicJoystickMap.get(config.joystickName).getComponents().length <= config.buttonIndex) {
                                        iterator.remove();
                                        InterfaceManager.coreInterface.logError("Removed classic joystick with too low count.  Had " + classicJoystickMap.get(config.joystickName).getComponents().length + " requested " + config.buttonIndex);
                                    }
                                }
                            } else {
                                if (joystickMap.containsKey(config.joystickName)) {
                                    if (control.isAxis) {
                                        if (joystickAxisCounts.get(config.joystickName) <= config.buttonIndex) {
                                            iterator.remove();
                                            InterfaceManager.coreInterface.logError("Removed joystick with too low axis count.  Had " + joystickAxisCounts.get(config.joystickName) + " requested " + config.buttonIndex);
                                        }
                                    } else {
                                        if (joystickComponentCounts.get(config.joystickName) <= config.buttonIndex) {
                                            iterator.remove();
                                            InterfaceManager.coreInterface.logError("Removed joystick with too low button count.  Had " + joystickComponentCounts.get(config.joystickName) + " requested " + config.buttonIndex);
                                        }
                                    }
                                }
                            }
                        } catch (Exception e) {
                            //Invalid control.
                            iterator.remove();
                        }
                    }

                    joystickBlocked = false;
                } catch (Exception e) {
                    e.printStackTrace();
                    InterfaceManager.coreInterface.logError(e.getMessage());
                    for (StackTraceElement s : e.getStackTrace()) {
                        InterfaceManager.coreInterface.logError(s.toString());
                    }
                }
                runningJoystickThread = false;
            });
            joystickThread.start();
        }
    }

    @Override
    public String getNameForKeyCode(int keyCode) {
        return InputMappings.getKey(keyCode, 0).getDisplayName().getString();
    }

    @Override
    public String getDismountKeyName() {
        return Minecraft.getInstance().options.keyShift.getTranslatedKeyMessage().getString();
    }

    @Override
    public int getKeyCodeForName(String name) {
        //Convert input to new control system prior to checking.
        //We only need to convert defaults.
        switch (name) {
            case "RSHIFT":
                return InputMappings.getKey("key.keyboard.right.shift").getValue();
            case "LMENU":
                return InputMappings.getKey("key.keyboard.left.alt").getValue();
            case "PRIOR":
                return InputMappings.getKey("key.keyboard.page.up").getValue();
            case "NEXT":
                return InputMappings.getKey("key.keyboard.page.down").getValue();
            case "SCROLL":
                return InputMappings.getKey("key.keyboard.scroll.lock").getValue();
            default: {
                if (name.contains("NUMPAD")) {
                    return InputMappings.getKey("key.keyboard.keypad." + name.substring(name.length() - 1)).getValue();
                } else {
                    return InputMappings.getKey("key.keyboard." + name.toLowerCase(Locale.ROOT)).getValue();
                }
            }
        }
    }

    @Override
    public boolean isKeyPressed(int keyCode) {
        return GLFW.glfwGetKey(Minecraft.getInstance().getWindow().getWindow(), keyCode) == GLFW.GLFW_PRESS;
    }

    @Override
    public void setGUIControls(boolean enabled) {
        //Nothing to do as these are always enabled it would seem.
    }

    @Override
    public boolean isJoystickSupportEnabled() {
        return joystickEnabled;
    }

    @Override
    public boolean isJoystickSupportBlocked() {
        return joystickBlocked;
    }

    @Override
    public boolean isJoystickPresent(String joystickName) {
        return runningClassicMode ? classicJoystickMap.containsKey(joystickName) : joystickMap.containsKey(joystickName);
    }

    @Override
    public List<String> getAllJoystickNames() {
        return new ArrayList<>(runningClassicMode ? classicJoystickMap.keySet() : joystickMap.keySet());
    }

    @Override
    public int getJoystickComponentCount(String joystickName) {
        return runningClassicMode ? classicJoystickMap.get(joystickName).getComponents().length : joystickComponentCounts.get(joystickName);
    }

    @Override
    public String getJoystickComponentName(String joystickName, int index) {
        if (runningClassicMode) {
            return classicJoystickMap.get(joystickName).getComponents()[index].getName();
        } else {
            if (isJoystickComponentAxis(joystickName, index)) {
                return "Axis: " + String.valueOf(index);
            } else {
                if (index < joystickAxisCounts.get(joystickName) + joystickHatCounts.get(joystickName)) {
                    return "Hat: " + String.valueOf(index - joystickAxisCounts.get(joystickName));
                } else {
                    return "Button: " + String.valueOf(index - joystickAxisCounts.get(joystickName) - joystickHatCounts.get(joystickName));
                }
            }
        }
    }

    @Override
    public boolean isJoystickComponentAxis(String joystickName, int index) {
        return runningClassicMode ? classicJoystickMap.get(joystickName).getComponents()[index].isAnalog() : GLFW.glfwGetJoystickAxes(joystickMap.get(joystickName)).limit() > index;
    }

    @Override
    public float getJoystickAxisValue(String joystickName, int index) {
        //Check to make sure this control is operational before testing.  It could have been removed from a prior game.
        if (runningClassicMode) {
            if (classicJoystickMap.containsKey(joystickName)) {
                classicJoystickMap.get(joystickName).poll();
                return classicJoystickMap.get(joystickName).getComponents()[index].getPollData();
            } else {
                return 0;
            }
        } else {
            //Make sure we're not calling this on non-axis.
            //This could be a hat switch hiding.
            if (joystickMap.containsKey(joystickName)) {
                if (isJoystickComponentAxis(joystickName, index)) {
                    return GLFW.glfwGetJoystickAxes(joystickMap.get(joystickName)).get(index);
                } else if (index < joystickAxisCounts.get(joystickName) + joystickHatCounts.get(joystickName)) {
                    switch (GLFW.glfwGetJoystickHats(joystickMap.get(joystickName)).get(index - joystickAxisCounts.get(joystickName))) {
                        case (GLFW.GLFW_HAT_UP):
                            return 0.25F;
                        case (GLFW.GLFW_HAT_LEFT):
                            return 0.5F;
                        case (GLFW.GLFW_HAT_DOWN):
                            return 0.75F;
                        case (GLFW.GLFW_HAT_RIGHT):
                            return 1.0F;
                        default:
                            return 1.0F;
                    }
                } else {
                    return GLFW.glfwGetJoystickButtons(joystickMap.get(joystickName)).get(index - joystickAxisCounts.get(joystickName) - joystickHatCounts.get(joystickName)) == GLFW.GLFW_PRESS ? 1 : 0;
                }
            } else {
                return 0;
            }
        }
    }

    @Override
    public boolean getJoystickButtonValue(String joystickName, int index) {
        //Check to make sure this control is operational before testing.  It could have been removed from a prior game.
        if (runningClassicMode) {
            if (classicJoystickMap.containsKey(joystickName)) {
                classicJoystickMap.get(joystickName).poll();
                return classicJoystickMap.get(joystickName).getComponents()[index].getPollData() > 0;
            } else {
                return false;
            }
        } else {
            if (joystickMap.containsKey(joystickName)) {
                return GLFW.glfwGetJoystickButtons(joystickMap.get(joystickName)).get(index - joystickAxisCounts.get(joystickName) - joystickHatCounts.get(joystickName)) == GLFW.GLFW_PRESS;
            } else {
                return false;
            }
        }
    }

    @Override
    public int getTrackedMouseWheel() {
        int returnValue = lastScrollValue;
        lastScrollValue = 0;
        return returnValue;
    }

    @Override
    public boolean isLeftMouseButtonDown() {
        return Minecraft.getInstance().options.keyAttack.isDown();
    }

    @Override
    public boolean isRightMouseButtonDown() {
        return Minecraft.getInstance().options.keyUse.isDown();
    }

    @Override
    public boolean isMouseButtonPressed(int mouseButton) {
        return GLFW.glfwGetMouseButton(Minecraft.getInstance().getWindow().getWindow(), mouseButton) == GLFW.GLFW_PRESS;
    }

    @Override
    public String getNameForMouseButton(int mouseButton) {
        switch (mouseButton) {
            case GLFW.GLFW_MOUSE_BUTTON_LEFT:
                return "MOUSE_LEFT";
            case GLFW.GLFW_MOUSE_BUTTON_RIGHT:
                return "MOUSE_RIGHT";
            case GLFW.GLFW_MOUSE_BUTTON_MIDDLE:
                return "MOUSE_MIDDLE";
            default:
                return "MOUSE_" + (mouseButton + 1);
        }
    }

    @Override
    public int getMouseButtonForName(String name) {
        switch (name) {
            case "MOUSE_LEFT":
                return GLFW.GLFW_MOUSE_BUTTON_LEFT;
            case "MOUSE_RIGHT":
                return GLFW.GLFW_MOUSE_BUTTON_RIGHT;
            case "MOUSE_MIDDLE":
                return GLFW.GLFW_MOUSE_BUTTON_MIDDLE;
            default:
                try {
                    return Integer.parseInt(name.substring(6)) - 1;
                } catch (NumberFormatException e) {
                    throw new IllegalStateException("ERROR: Client config file has a mouse button bound to a control that is not a number! Check your config or delete it and re-start.");
                }
        }
    }

    @SubscribeEvent
    public static void onIVMovementInput(InputUpdateEvent event) {
        //Block vanilla's double-tap toggle before it enables flight and sends an abilities packet.
        //The setPosition override handles flight that was already active before mounting.
        if (!event.getPlayer().isSpectator() && WrapperPlayer.getWrapperFor(event.getPlayer()).getEntityRiding() != null) {
            event.getMovementInput().jumping = false;
        }
        if (InterfaceManager.clientInterface != null && ControlSystem.shouldSuppressDismount(InterfaceManager.clientInterface.getClientPlayer(), event.getMovementInput().shiftKeyDown)) {
            event.getMovementInput().shiftKeyDown = false;
        }
    }

    @SubscribeEvent
    public static void onIVClickInput(ClickInputEvent event) {
        if (InterfaceManager.clientInterface != null
                && (event.isUseItem() && ControlSystem.shouldSuppressVanillaRightClick(InterfaceManager.clientInterface.getClientPlayer())
                        || event.isAttack() && ControlSystem.shouldSuppressVanillaLeftClick(InterfaceManager.clientInterface.getClientPlayer()))) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    /**
     * Opens the config screen when the config key is pressed.
     * Also init the joystick system if we haven't already.
     */
    @SubscribeEvent
    public static void onIVKeyInput(KeyInputEvent event) {
        if (event.getAction() == GLFW.GLFW_PRESS && event.getKey() == GLFW.GLFW_KEY_ESCAPE) {
            ControlSystem.resetMouseYoke();
        }

        //Check if we switched joystick modes.
        if (runningClassicMode ^ ConfigSystem.client.controlSettings.classicJystk.value) {
            runningClassicMode = ConfigSystem.client.controlSettings.classicJystk.value;
            joystickLoadingAttempted = false;
        }

        //Init joysticks if we haven't already tried or if we switched loaders.
        if (!joystickLoadingAttempted) {
            InterfaceManager.inputInterface.initJoysticks();
            joystickLoadingAttempted = true;
        }

        //Check if we pressed the config or import key.
        if (configKey.isDown() && !InterfaceManager.clientInterface.isGUIOpen()) {
            new GUIConfig();
        } else if (ConfigSystem.settings.general.devMode.value && importKey.isDown()) {
        	EntityManager.doImports(() -> InterfaceManager.clientInterface.getClientPlayer().displayChatMessage(LanguageSystem.SYSTEM_DEBUG, JSONParser.importAllJSONs(true)));
        }
    }

    /**
     * Gets mouse scroll data, since we have to register a listner, and MC already does this for us.
     */
    @SubscribeEvent
    public static void onIVMouseScroll(GuiScreenEvent.MouseScrollEvent.Post event) {
        if (InterfaceManager.clientInterface.isGUIOpen()) {
            lastScrollValue = (int) event.getScrollDelta();
            event.setCanceled(true);
        }
    }
}
