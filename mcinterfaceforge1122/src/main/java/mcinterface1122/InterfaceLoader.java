package mcinterface1122;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import minecrafttransportsimulator.mcinterface.InterfaceManager;
import minecrafttransportsimulator.packloading.PackParser;
import minecrafttransportsimulator.systems.ConfigSystem;
import minecrafttransportsimulator.systems.LanguageSystem;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.Mod.EventHandler;
import net.minecraftforge.fml.common.event.FMLConstructionEvent;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;

/**
 * Loader interface for the mod.  This class is not actually an interface, unlike everything else.
 * Instead, it keeps references to all interfaces, which are passed-in during construction.
 * It also handles initialization calls when the game is first booted.  There will only
 * be ONE loader per running instance of Minecraft.
 *
 * @author don_bruce
 */
@Mod(modid = InterfaceLoader.MODID, name = InterfaceLoader.MODNAME, version = InterfaceLoader.MODVER)
public final class InterfaceLoader {
    public static final String MODID = "mts";
    public static final String MODNAME = "Immersive Vehicles (MTS)";
    public static final String MODVER = "25.0.0";
	public static final Logger LOGGER = LogManager.getLogger(InterfaceManager.coreModID);

    @Mod.Instance(MODID)
    public static InterfaceLoader INSTANCE;
	
	@EventHandler
    public void modConstruction(FMLConstructionEvent event) {
        //Enable universal bucket so that we can use buckets on fuel pumps.
        FluidRegistry.enableUniversalBucket();
    }

    @EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        //Get game directory.
        String gameDirectory = event.getModConfigurationDirectory().getParent();

        //Chunks we keep loaded are only ever needed for a few seconds, so drop any left over from the last time the world was loaded.
        ForgeChunkManager.setForcedChunkLoadingCallback(this, (tickets, world) -> tickets.forEach(ForgeChunkManager::releaseTicket));

        //Init interfaces and send to the main game system.
        if (event.getSide().isClient()) {
            new InterfaceManager(MODID, gameDirectory, new InterfaceCore(), new InterfacePacket(), new InterfaceClient(), new InterfaceInput(), new InterfaceSound(), new InterfaceRender());
        } else {
            new InterfaceManager(MODID, gameDirectory, new InterfaceCore(), new InterfacePacket(), null, null, null, null);
        }
	    
        InterfaceManager.coreInterface.logError("Welcome to MTS VERSION: " + MODVER);

        //Parse packs
        ConfigSystem.loadFromDisk(event.getSide().isClient());
        List<File> packDirectories = new ArrayList<>();
        File modDirectory = new File(gameDirectory, "mods");
        if (modDirectory.exists()) {
            packDirectories.add(modDirectory);

            //Also add version-specific directory.
            File versionedModDirectory = new File(modDirectory, "1.12.2");
            if (versionedModDirectory.exists()) {
                packDirectories.add(versionedModDirectory);
            }

            //Parse the packs.
            PackParser.addDefaultItems();
            PackParser.parsePacks(packDirectories);
        } else {
            InterfaceManager.coreInterface.logError("Could not find mods directory!  Game directory is confirmed to: " + gameDirectory);
        }

        //Init language system.
        LanguageSystem.init(event.getSide().isClient());
    }

    @EventHandler
    public void init(FMLInitializationEvent event) {
        //Init networking interface.  This will register packets as well.
        InterfacePacket.init();

        if (event.getSide().isClient()) {
            //Populate language system names.
            LanguageSystem.populateNames();

            //Register client resource-reload handling only after the client interface is initialized.
            InterfaceClient.registerResourceReloadListener();

            //Init keybinds.
            InterfaceManager.inputInterface.initConfigKey();

            //Also put all liquids into the config file for use by modpack makers.
            ConfigSystem.settings.fuel.lastLoadedFluids = InterfaceManager.clientInterface.getAllFluidNames();

            //Also disable playerTweaks if some known-problematic mods are present.
            if (InterfaceManager.coreInterface.isModPresent("tails") || InterfaceManager.coreInterface.isModPresent("obfuscate") || InterfaceManager.coreInterface.isModPresent("mobends")) {
                ConfigSystem.client.renderingSettings.playerTweaks.value = false;
            }

            //Save modified config.
            ConfigSystem.saveToDisk();
        }
    }
}
