package io.github.puloduplo;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public class GoldenArrowEntity extends AbstractArrow {
    private static final double BASE_DAMAGE = 2.5D; // a flecha normal usa 2.0

    public GoldenArrowEntity(EntityType<? extends GoldenArrowEntity> type, Level level) {
        super(type, level);
        this.setBaseDamage(BASE_DAMAGE);
    }

    public GoldenArrowEntity(Level level, LivingEntity shooter) {
        super(DoubleJumpMod.GOLDEN_ARROW_ENTITY.get(), shooter, level);
        this.setBaseDamage(BASE_DAMAGE);
    }

    @Override
    protected ItemStack getPickupItem() {
        return new ItemStack(DoubleJumpMod.GOLDEN_ARROW.get());
    }
}
