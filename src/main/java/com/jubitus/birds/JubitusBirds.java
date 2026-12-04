package com.jubitus.birds;

import com.jubitus.birds.client.config.BirdConfig;
import com.jubitus.birds.proxy.CommonProxy;
import com.jubitus.birds.species.DefaultSpeciesExtractor;
import com.jubitus.jubitusbirds.Tags;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(
        modid = Tags.MOD_ID,
        name = Tags.MOD_NAME,
        version = Tags.VERSION,
        guiFactory = "com.jubitus.birds.client.gui.JubitusBirdsGuiFactory"
)
public class JubitusBirds {
    public static final Logger LOGGER = LogManager.getLogger(Tags.MOD_NAME);

    @SidedProxy(
            clientSide = "com.jubitus.birds.proxy.ClientProxy",
            serverSide = "com.jubitus.birds.proxy.CommonProxy"
    )
    public static CommonProxy proxy;


    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        LOGGER.info("Hello From {}!", Tags.MOD_NAME);

        DefaultSpeciesExtractor.extractMissingDefaults(event);
        BirdConfig.reloadFromGuiConfig();

        proxy.preInit(event);
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        proxy.init(event);
    }

}

