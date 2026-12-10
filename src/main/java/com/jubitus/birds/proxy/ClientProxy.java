package com.jubitus.birds.proxy;


import com.jubitus.birds.spawn.BirdManager;
import com.jubitus.birds.flight.ClientBird;
import com.jubitus.birds.command.CommandJubitusBirds;
import com.jubitus.birds.sound.BirdSoundRegistry;
import com.jubitus.birds.render.RenderBird;
import com.jubitus.birds.species.BirdSpeciesLoader;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.RenderingRegistry;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;

public class ClientProxy extends CommonProxy {

    @Override
    public void preInit(FMLPreInitializationEvent e) {
        MinecraftForge.EVENT_BUS.register(new BirdManager());

        RenderingRegistry.registerEntityRenderingHandler(ClientBird.class, manager -> new RenderBird(manager));

        BirdSoundRegistry.installResourcePackOnce();
    }

    @Override
    public void init(FMLInitializationEvent e) {
        BirdSpeciesLoader.loadAllSpecies();
        BirdSoundRegistry.reloadSoundsOnly();

        ClientCommandHandler.instance.registerCommand(new CommandJubitusBirds());
    }
}