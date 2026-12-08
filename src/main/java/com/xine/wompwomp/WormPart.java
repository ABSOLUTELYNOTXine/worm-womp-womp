package com.xine.wompwomp;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.entity.PartEntity;

public final class WormPart extends PartEntity<BobbitWormEntity> {
    private static final EntityDimensions DEFAULT_SIZE = EntityDimensions.scalable(0.05F, 0.05F);

    private final String segmentName;
    private final String partName;

    public WormPart(BobbitWormEntity parent, String segmentName, String partName) {
        super(parent);
        this.segmentName = segmentName;
        this.partName = partName;
        this.noPhysics = true;
        this.noCulling = true;
        this.setNoGravity(true);
        this.refreshDimensions();
    }

    public String segmentName() {
        return this.segmentName;
    }

    public String partName() {
        return this.partName;
    }

    public void updateBounds(AABB bounds) {
        this.setPos(
                (bounds.minX + bounds.maxX) * 0.5,
                (bounds.minY + bounds.maxY) * 0.5,
                (bounds.minZ + bounds.maxZ) * 0.5
        );
        this.setBoundingBox(bounds);
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return DEFAULT_SIZE;
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean canBeCollidedWith() {
        return true;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return !this.isInvulnerableTo(source) && this.getParent().hurt(source, amount);
    }
}
