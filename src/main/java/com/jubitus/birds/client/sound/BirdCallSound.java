package com.jubitus.birds.client.sound;

import com.jubitus.birds.client.ClientBird;
import com.jubitus.birds.client.config.BirdConfig;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * Builds one-shot bird call sounds, like vanilla animal sounds: fired at the
 * bird's current position with normal vanilla attenuation, so Sound Physics
 * (when installed) can apply its own real occlusion/reverb instead of us
 * fighting it with a hand-rolled distance curve.
 */
public final class BirdCallSound {

    private BirdCallSound() {
    }

    public static ISound build(ClientBird bird, World world, SoundEvent event, float volume, float pitch) {
        double bx = bird.pos.x;
        double by = bird.pos.y;
        double bz = bird.pos.z;

        float finalVolume = volume;
        float finalPitch = pitch;

        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.player != null && world != null) {
            double px = mc.player.posX;
            double py = mc.player.posY + mc.player.getEyeHeight();
            double pz = mc.player.posZ;

            double dx = bx - px;
            double dy = by - py;
            double dz = bz - pz;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);

            if (!BirdSoundSystem.isSoundPhysicsInstalled()) {
                Vec3d listener = new Vec3d(px, py, pz);
                Vec3d source = new Vec3d(bx, by, bz);
                finalVolume *= occlusionGain(world, listener, source);

                if (BirdConfig.underwaterMuffleEnabled) {
                    BlockPos eyePos = new BlockPos(px, py, pz);
                    boolean eyesInWater = world.getBlockState(eyePos).getMaterial() == Material.WATER;
                    if (eyesInWater) {
                        finalVolume *= (float) BirdConfig.underwaterGain;
                        finalPitch *= (float) BirdConfig.underwaterPitchMul;
                    }
                }
            }

            if (dist > BirdConfig.farCallBoostStartDistance) {
                finalVolume *= (float) BirdConfig.farCallVolumeBoost;
            }
        }

        return new PositionedSoundRecord(
                event.getSoundName(),
                SoundCategory.AMBIENT,
                finalVolume,
                finalPitch,
                false,
                0,
                ISound.AttenuationType.LINEAR,
                (float) bx, (float) by, (float) bz
        );
    }

    /**
     * One-shot occlusion check: samples along the listener->source ray, counts
     * how many blocks of solid material are in the way, and converts that
     * thickness to a muffling gain. Only used when Sound Physics isn't installed
     * (it does its own, better, occlusion/reverb).
     */
    private static float occlusionGain(World world, Vec3d listener, Vec3d source) {
        Vec3d dir = source.subtract(listener);
        double dist = dir.length();
        if (dist < 0.001) return 1.0f;

        dir = dir.scale(1.0 / dist);

        float step = (float) Math.max(0.25, Math.min(2.0, BirdConfig.occlusionSampleStep));
        float maxThickness = (float) Math.max(1.0, Math.min(256.0, BirdConfig.occlusionThicknessMax));

        float thickness = 0.0f;
        for (float t = 1.0f; t < dist; t += step) {
            if (thickness >= maxThickness) break;

            Vec3d p = listener.add(dir.scale(t));
            IBlockState st = world.getBlockState(new BlockPos(p));
            if (countsAsOccluder(st)) {
                thickness += step;
            }
        }

        if (thickness <= 0.05f) return 1.0f;

        float k = (float) BirdConfig.occlusionThicknessK;
        float gain = (float) Math.exp(-k * thickness);

        float floor = (float) BirdConfig.occludedGain;
        return Math.max(floor, gain);
    }

    private static boolean countsAsOccluder(IBlockState st) {
        if (st == null) return false;

        Material m = st.getMaterial();
        if (m == null) return false;

        // ignore "soft" stuff so bushes don't act like mountains
        if (m == Material.PLANTS || m == Material.VINE || m == Material.LEAVES || m == Material.WEB) return false;
        if (m.isLiquid()) return false;

        return m.blocksMovement();
    }
}
