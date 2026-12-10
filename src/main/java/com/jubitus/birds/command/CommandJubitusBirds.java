package com.jubitus.birds.command;

import com.jubitus.jubiconfig.command.CommandModConfigClient;
import com.jubitus.birds.JubitusBirds;
import com.jubitus.birds.spawn.BirdManager;
import com.jubitus.birds.flight.ClientBird;
import com.jubitus.birds.config.BirdsConfig;
import com.jubitus.birds.sound.BirdCallSound;
import com.jubitus.birds.sound.BirdCallType;
import com.jubitus.birds.sound.BirdSoundRegistry;
import com.jubitus.birds.environment.BirdTime;
import com.jubitus.birds.species.BirdSpecies;
import com.jubitus.birds.species.BirdSpeciesLoader;
import com.jubitus.birds.species.BirdSpeciesRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.CommandException;
import net.minecraft.command.WrongUsageException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.client.IClientCommand;

import javax.annotation.Nullable;
import java.util.*;

/** /jubitusbirds config | reload | playsound <speciesKey> [single|flock] | debug */
public class CommandJubitusBirds extends CommandBase implements IClientCommand {

    private static final List<String> SUBCOMMANDS = Arrays.asList("config", "reload", "playsound", "debug");

    @Override
    public String getName() {
        return "jubitusbirds";
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "jubitusbirds.command.usage";
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (args.length < 1) throw new WrongUsageException(getUsage(sender));
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "config":
                // jubiconfig's client command opens the screen once the chat has closed
                new CommandModConfigClient().execute(server, sender, new String[0]);
                break;
            case "reload":
                reload(sender);
                break;
            case "playsound":
                playSound(sender, args);
                break;
            case "debug":
                debug(sender);
                break;
            default:
                throw new WrongUsageException(getUsage(sender));
        }
    }

    private static void reload(ICommandSender sender) {
        BirdSpeciesLoader.loadAllSpecies();
        BirdSoundRegistry.reloadSoundsOnly();
        if (BirdManager.INSTANCE != null) BirdManager.INSTANCE.clearAllBirds();
        JubitusBirds.LOGGER.info("[JubitusBirds] Reloaded species via command.");
        sender.sendMessage(green(new TextComponentTranslation("jubitusbirds.command.reloaded")));
    }

    private static void playSound(ICommandSender sender, String[] args) throws WrongUsageException {
        Minecraft mc = Minecraft.getMinecraft();
        if (args.length < 2) throw new WrongUsageException("jubitusbirds.command.playsound.usage");
        if (mc.world == null || mc.player == null) return;

        String key = args[1].toLowerCase(Locale.ROOT);
        BirdCallType type = (args.length >= 3) ? BirdCallType.fromString(args[2]) : BirdCallType.SINGLE;

        if (!BirdSoundRegistry.hasSounds(key, type)) {
            sender.sendMessage(red(new TextComponentTranslation("jubitusbirds.command.playsound.none", key, type.name())));
            sender.sendMessage(new TextComponentTranslation("jubitusbirds.command.playsound.keys",
                    String.join(", ", BirdSoundRegistry.getAllSpeciesKeys())));
            return;
        }

        ResourceLocation rl = BirdSoundRegistry.getCallEvent(key, type);
        float vol = (float) Math.min(BirdsConfig.SOUND.volume, BirdsConfig.SOUND.maxCallVolume);
        Vec3d eye = new Vec3d(mc.player.posX, mc.player.posY + mc.player.getEyeHeight(), mc.player.posZ);
        mc.getSoundHandler().playSound(BirdCallSound.build(eye, mc.world, BirdSoundRegistry.getOrCreateEvent(rl), vol, 1.0f));
        sender.sendMessage(green(new TextComponentTranslation("jubitusbirds.command.playsound.played", rl.toString())));
    }

    /** Frozen = not updated by the world for a second; should always be 0 (probe). */
    private static void debug(ICommandSender sender) {
        Minecraft mc = Minecraft.getMinecraft();
        World world = mc.world;
        if (world == null || BirdManager.INSTANCE == null) return;

        Map<String, int[]> bySpecies = new TreeMap<>();
        int live = 0, queued = 0;
        for (ClientBird b : BirdManager.INSTANCE.getAllBirdsForDebug()) {
            boolean ticked = b.idleTicks <= 20;
            if (ticked) live++;
            else queued++;
            String name = (b.species != null) ? b.species.folderName : "?";
            int[] c = bySpecies.computeIfAbsent(name, k -> new int[2]);
            c[ticked ? 0 : 1]++;
        }

        sender.sendMessage(new TextComponentTranslation("jubitusbirds.command.debug.totals",
                live, queued, BirdsConfig.BIRDS.targetBirds, BirdsConfig.BIRDS.maxBirds));
        sender.sendMessage(new TextComponentTranslation("jubitusbirds.command.debug.time",
                world.getWorldTime() % 24000L, String.valueOf(BirdTime.isDay(world))));
        for (Map.Entry<String, int[]> e : bySpecies.entrySet()) {
            sender.sendMessage(new TextComponentString("  " + e.getKey() + ": " + e.getValue()[0] + " / " + e.getValue()[1]
                    + capSuffix(e.getKey())));
        }
    }

    private static String capSuffix(String folder) {
        for (BirdSpecies s : BirdSpeciesRegistry.all()) {
            if (folder.equals(s.folderName) && s.base().spawning.maxAround > 0) {
                return " (max " + s.base().spawning.maxAround + ")";
            }
        }
        return "";
    }

    private static TextComponentTranslation green(TextComponentTranslation t) {
        t.getStyle().setColor(TextFormatting.GREEN);
        return t;
    }

    private static TextComponentTranslation red(TextComponentTranslation t) {
        t.getStyle().setColor(TextFormatting.RED);
        return t;
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 0;
    }

    @Override
    public boolean checkPermission(MinecraftServer server, ICommandSender sender) {
        return true;
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args, @Nullable BlockPos targetPos) {
        if (args.length == 1) return getListOfStringsMatchingLastWord(args, SUBCOMMANDS);
        if (args.length == 2 && "playsound".equalsIgnoreCase(args[0])) {
            return getListOfStringsMatchingLastWord(args, new ArrayList<>(BirdSoundRegistry.getAllSpeciesKeys()));
        }
        if (args.length == 3 && "playsound".equalsIgnoreCase(args[0])) {
            return getListOfStringsMatchingLastWord(args, "single", "flock");
        }
        return Collections.emptyList();
    }

    @Override
    public boolean allowUsageWithoutPrefix(ICommandSender sender, String message) {
        return false;
    }
}
