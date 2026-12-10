package com.jubitus.birds.config;

import com.jubitus.jubiconfig.ConfigAdvanced;
import net.minecraftforge.common.config.Config;

import java.util.HashSet;
import java.util.Set;

/** Global settings, edited live in the jubiconfig screen (`/jubitusbirds config`). Species live in their own files. */
public class BirdsConfig {

    @Config.Comment("How many birds fly around you and where.")
    public static final Birds BIRDS = new Birds();

    @Config.Comment("How bird calls sound.")
    public static final Sound SOUND = new Sound();

    public static class Birds {
        @Config.Comment("How many birds the mod keeps flying around you.")
        @Config.RangeInt(min = 0, max = 2048)
        public int targetBirds = 48;

        @Config.Comment("The most birds around you at once: past the target, new birds come more and more rarely.")
        @Config.RangeInt(min = 0, max = 2048)
        public int maxBirds = 128;

        @Config.Comment("Dimension numbers without birds (the Nether is -1, the End is 1).")
        public String[] excludedDimensions = {"-1", "1"};
    }

    public static class Sound {
        @Config.Comment("Volume of all bird calls: 0 mutes them, 2 is twice as loud.")
        @Config.RangeDouble(min = 0.0, max = 4.0)
        public double volume = 1.0;

        @Config.Comment("Bird calls sound muffled while your head is underwater (Sound Physics does it itself when installed).")
        public boolean muffleUnderwater = true;

        @ConfigAdvanced
        @Config.Comment("How loud a single call can get after every boost.")
        @Config.RangeDouble(min = 0.0, max = 10.0)
        public double maxCallVolume = 2.0;

        @ConfigAdvanced
        @Config.Comment("How loud calls stay behind a thick wall or mountain (not used with Sound Physics).")
        @Config.RangeDouble(min = 0.0, max = 1.0)
        public double blockedVolume = 0.14;

        @ConfigAdvanced
        @Config.Comment("Precision of the check for walls between you and a bird: smaller is finer but costs more.")
        @Config.RangeDouble(min = 0.25, max = 2.0)
        public double wallCheckStep = 0.75;

        @ConfigAdvanced
        @Config.Comment("How quickly thicker walls muffle calls.")
        @Config.RangeDouble(min = 0.01, max = 0.5)
        public double wallMuffling = 0.12;

        @ConfigAdvanced
        @Config.Comment("Wall thickness past which calls get no quieter.")
        @Config.RangeDouble(min = 1.0, max = 256.0)
        public double maxWallThickness = 64.0;

        @ConfigAdvanced
        @Config.Comment("How loud calls stay while your head is underwater.")
        @Config.RangeDouble(min = 0.0, max = 1.0)
        public double underwaterVolume = 0.06;

        @ConfigAdvanced
        @Config.Comment("Pitch of calls underwater: lower sounds more muffled.")
        @Config.RangeDouble(min = 0.5, max = 1.2)
        public double underwaterPitch = 0.92;

        @ConfigAdvanced
        @Config.Comment("Distance from which far calls get a small boost, so distant flocks stay faintly audible.")
        @Config.RangeDouble(min = 0.0, max = 512.0)
        public double farCallDistance = 40.0;

        @ConfigAdvanced
        @Config.Comment("Volume boost of those far calls: 1 means none.")
        @Config.RangeDouble(min = 1.0, max = 4.0)
        public double farCallBoost = 1.4;
    }

    private static String[] parsedFrom;
    private static final Set<Integer> EXCLUDED = new HashSet<>();

    public static boolean isDimensionExcluded(int dim) {
        String[] current = BIRDS.excludedDimensions;
        if (current != parsedFrom) {
            EXCLUDED.clear();
            for (String s : current) {
                try {
                    EXCLUDED.add(Integer.parseInt(s.trim()));
                } catch (NumberFormatException ignored) {
                    // not a number: ignored, like an unknown dimension
                }
            }
            parsedFrom = current;
        }
        return EXCLUDED.contains(dim);
    }
}
