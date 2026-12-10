package com.jubitus.birds.flight;

import com.jubitus.birds.environment.BirdTime;
import com.jubitus.birds.spawn.BirdManager;
import com.jubitus.birds.species.BirdSpecies;
import com.jubitus.birds.species.SpeciesProfile;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumHandSide;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Collections;
import java.util.List;
import java.util.Random;

/** The client-only bird entity: wires flight and voice to Minecraft, holds what the renderer reads. */
public class ClientBird extends EntityLivingBase {

    public final BirdSpecies species;
    public final ResourceLocation texture;
    public final BirdFlight flight;

    private final long birdSeed;
    private final BirdVoice voice;
    private final double scaleMul;
    private final double flapAmpMul;
    private final double flapSpeedMul;

    /** Settings for the current time of day, refreshed every tick. */
    private SpeciesProfile profile;
    private long flockId = 0L;

    public byte renderLod = -1;
    /** Ticks since the world last updated this bird (counted by the manager, reset in onUpdate); read by the debug command. */
    public int idleTicks;

    private float rollDeg;
    private float prevRollDeg;

    public ClientBird(World world, BirdSpecies species, long birdSeed, Vec3d startPos, Vec3d initialDir, double speed) {
        super(world);
        this.setSilent(true);

        this.species = species;
        this.birdSeed = birdSeed;
        this.profile = species.profile(BirdTime.isDay(world));

        Random rng = new Random(birdSeed);
        SpeciesProfile.Variation vs = profile.variation;
        this.scaleMul = MathHelper.clamp(1.0 + jitter(rng, vs.scale), 0.2, 3.0);
        double speedMul = MathHelper.clamp(1.0 + jitter(rng, vs.speed), 0.2, 3.0);
        this.flapAmpMul = MathHelper.clamp(1.0 + jitter(rng, vs.flapAmplitude), 0.2, 3.0);
        this.flapSpeedMul = MathHelper.clamp(1.0 + jitter(rng, vs.flapRate), 0.2, 3.0);
        double callPitchMul = MathHelper.clamp(1.0 + jitter(rng, vs.callPitch), 0.5, 2.0);

        this.texture = species.pickTexture(birdSeed);
        this.flight = new BirdFlight(birdSeed, startPos, initialDir, speed, speedMul);
        this.voice = new BirdVoice(species, birdSeed, callPitchMul);

        this.noClip = true;
        this.isImmuneToFire = true;
        this.setSize(0.9F, 0.5F);
        this.setHealth(1.0F);

        flight.start(terrain(), profile);
        this.setPosition(flight.pos.x, flight.pos.y, flight.pos.z);
        this.prevPosX = this.lastTickPosX = this.posX;
        this.prevPosY = this.lastTickPosY = this.posY;
        this.prevPosZ = this.lastTickPosZ = this.posZ;

        voice.start(world, profile);
    }

    private static double jitter(Random rng, double frac) {
        return (rng.nextDouble() * 2.0 - 1.0) * MathHelper.clamp(frac, 0.0, 0.90);
    }

    private Terrain terrain() {
        BirdManager m = BirdManager.INSTANCE;
        return m != null ? m.terrainFor(world) : new Terrain(world);
    }

    public long getFlockId() {
        return flockId;
    }

    public void setFlockId(long flockId) {
        this.flockId = flockId;
        flight.joinFlock(flockId);
    }

    @Override
    public void onUpdate() {
        if (this.world == null || !this.world.isRemote) {
            this.setDead();
            return;
        }

        this.prevPosX = this.lastTickPosX = this.posX;
        this.prevPosY = this.lastTickPosY = this.posY;
        this.prevPosZ = this.lastTickPosZ = this.posZ;
        this.prevRotationYaw = this.rotationYaw;
        this.prevRotationPitch = this.rotationPitch;
        this.prevRollDeg = this.rollDeg;
        this.idleTicks = 0;

        profile = species.profile(BirdTime.isDay(world));

        BirdManager manager = BirdManager.INSTANCE;
        Flock flock = (manager != null && flockId != 0L) ? manager.getFlock(flockId) : null;
        List<BirdFlight> mates = (flock != null)
                ? manager.flockMates(this, profile.flocking.neighborRadius)
                : Collections.emptyList();

        flight.tick(terrain(), profile, flock != null ? flock.plan() : null, mates);
        voice.tick(world, profile, flight.pos, flockId);

        this.rotationYaw = flight.orientation.yawDeg;
        this.rotationPitch = flight.orientation.pitchDeg;
        this.rollDeg = flight.orientation.rollDeg;
        this.motionX = flight.vel.x;
        this.motionY = flight.vel.y;
        this.motionZ = flight.vel.z;
        this.setPosition(flight.pos.x, flight.pos.y, flight.pos.z);
    }

    // ---- read by the renderer ----

    public long getId() {
        return this.birdSeed;
    }

    public double getScale() {
        return profile.render.scale * scaleMul;
    }

    public double getFlapAmplitude() {
        return profile.render.flapAmplitude * flapAmpMul;
    }

    public double getFlapSpeed() {
        return profile.render.flapRadPerTick() * flapSpeedMul;
    }

    public float getRoll(float partialTicks) {
        return this.prevRollDeg + (this.rollDeg - this.prevRollDeg) * partialTicks;
    }

    @Override
    public AxisAlignedBB getRenderBoundingBox() {
        double r = Math.max(1.5D, getScale() * 2.2D);
        return new AxisAlignedBB(this.posX - r, this.posY - r, this.posZ - r, this.posX + r, this.posY + r, this.posZ + r);
    }

    @Override
    public boolean isInRangeToRenderDist(double distance) {
        double edge = this.getRenderBoundingBox().getAverageEdgeLength();
        if (Double.isNaN(edge) || edge <= 0.0D) edge = 4.0D;
        double max = edge * 64.0D * 4.0D;
        return distance < max * max;
    }

    // ---- a decoration: no inventory, damage, collision, potions or saving ----

    @Override
    protected void applyEntityAttributes() {
        super.applyEntityAttributes();
        this.getEntityAttribute(SharedMonsterAttributes.MAX_HEALTH).setBaseValue(1.0D);
    }

    @Override
    public Iterable<ItemStack> getArmorInventoryList() {
        return Collections.emptyList();
    }

    @Override
    public ItemStack getItemStackFromSlot(EntityEquipmentSlot slotIn) {
        return ItemStack.EMPTY;
    }

    @Override
    public void setItemStackToSlot(EntityEquipmentSlot slotIn, ItemStack stack) {
    }

    @Override
    public EnumHandSide getPrimaryHand() {
        return EnumHandSide.RIGHT;
    }

    @Override
    protected boolean canDropLoot() {
        return false;
    }

    @Override
    public boolean attackEntityFrom(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public boolean canBePushed() {
        return false;
    }

    @Override
    public boolean isEntityInsideOpaqueBlock() {
        return false;
    }

    @Override
    public boolean canBreatheUnderwater() {
        return true;
    }

    @Override
    public boolean isPotionApplicable(net.minecraft.potion.PotionEffect potioneffectIn) {
        return false;
    }

    @Override
    public void readEntityFromNBT(NBTTagCompound compound) {
    }

    @Override
    public void writeEntityToNBT(NBTTagCompound compound) {
    }
}
