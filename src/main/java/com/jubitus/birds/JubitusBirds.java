package com.jubitus.birds;

import com.jubitus.birds.config.BirdsConfig;
import com.jubitus.jubiconfig.JubiConfig;
import com.jubitus.jubiconfig.network.MsgOpenConfigGui;
import com.jubitus.jubiconfig.network.MsgSaveConfigGui;
import com.jubitus.birds.proxy.CommonProxy;
import com.jubitus.birds.species.DefaultSpeciesExtractor;
import com.jubitus.jubitusbirds.Tags;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;

@Mod(
        modid = Tags.MOD_ID,
        name = Tags.MOD_NAME,
        version = Tags.VERSION,
        clientSideOnly = true,
        acceptableRemoteVersions = "*",
        guiFactory = "com.jubitus.birds.gui.JubitusBirdsGuiFactory"
)
public class JubitusBirds {
    public static final Logger LOGGER = LogManager.getLogger(Tags.MOD_NAME);
    private static final SimpleNetworkWrapper CONFIG_CHANNEL = NetworkRegistry.INSTANCE.newSimpleChannel(Tags.MOD_ID + ":net");

    @SidedProxy(
            clientSide = "com.jubitus.birds.proxy.ClientProxy",
            serverSide = "com.jubitus.birds.proxy.CommonProxy"
    )
    public static CommonProxy proxy;


    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        LOGGER.info("Hello From {}!", Tags.MOD_NAME);

        DefaultSpeciesExtractor.extractMissingDefaults(event);
        JubiConfig.builder(Tags.MOD_ID, Tags.MOD_NAME, BirdsConfig.class, CONFIG_CHANNEL,
                        new File(event.getModConfigurationDirectory(), Tags.MOD_ID))
                .clientOnly()
                .register();
        // jubiconfig needs a channel even for a client-only mod; it never sends on it
        CONFIG_CHANNEL.registerMessage(new MsgOpenConfigGui.Handler(), MsgOpenConfigGui.class, 0, Side.CLIENT);
        CONFIG_CHANNEL.registerMessage(MsgSaveConfigGui.Handler.class, MsgSaveConfigGui.class, 1, Side.SERVER);

        proxy.preInit(event);
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        proxy.init(event);
    }

}

