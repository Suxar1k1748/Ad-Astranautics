package com.ad_astranautics.core.mixin.world;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongSortedSet;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import it.unimi.dsi.fastutil.longs.LongRBTreeSet;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntitySectionStorage.class)
public class EntitySectionStorageMixin<T extends EntityAccess> {

    @Shadow
    @Final
    private Long2ObjectMap<EntitySection<T>> sections;

    // У SectionPos под Y всего 20 бит - на больших высотах и гигантских хитбоксах проще пробежать sections напрямую
    @Inject(method = "forEachAccessibleNonEmptySection", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$optimizeLargeAABBAndUnlimitedY(AABB box, AbortableIterationConsumer<EntitySection<T>> consumer, CallbackInfo ci) {
        int minX = SectionPos.posToSectionCoord(box.minX - 2.0);
        int minY = SectionPos.posToSectionCoord(box.minY - 4.0);
        int minZ = SectionPos.posToSectionCoord(box.minZ - 2.0);
        int maxX = SectionPos.posToSectionCoord(box.maxX + 2.0);
        int maxY = SectionPos.posToSectionCoord(box.maxY + 0.0);
        int maxZ = SectionPos.posToSectionCoord(box.maxZ + 2.0);

        long countX = (long) maxX - (long) minX + 1L;
        long countZ = (long) maxZ - (long) minZ + 1L;
        long countY = (long) maxY - (long) minY + 1L;
        boolean yNear20BitLimit = minY < -500_000 || maxY > 500_000;

        if (yNear20BitLimit || (countX * countZ > 64 && countX * countZ > this.sections.size()) || countX * countY * countZ > 512L) {
            for (Long2ObjectMap.Entry<EntitySection<T>> entry : this.sections.long2ObjectEntrySet()) {
                EntitySection<T> section = entry.getValue();
                if (section == null || section.isEmpty() || !section.getStatus().isAccessible()) {
                    continue;
                }
                long key = entry.getLongKey();
                int sx = SectionPos.x(key);
                if (sx < minX || sx > maxX) continue;
                int sz = SectionPos.z(key);
                if (sz < minZ || sz > maxZ) continue;
                int sy = SectionPos.y(key);
                if (!yNear20BitLimit && (sy < minY || sy > maxY)) continue;

                if (consumer.accept(section).shouldAbort()) {
                    ci.cancel();
                    return;
                }
            }
            ci.cancel();
        }
    }

    // Если диапазон пересекает Y=0 или переполняется и to < from режем на отрицательную и положительную части вручную
    @WrapOperation(
        method = "forEachAccessibleNonEmptySection",
        at = @At(
            value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/longs/LongSortedSet;subSet(JJ)Lit/unimi/dsi/fastutil/longs/LongSortedSet;",
            remap = false
        )
    )
    private LongSortedSet ad_astranautics$safeSubSet(LongSortedSet set, long from, long to, Operation<LongSortedSet> original) {
        if (to < from) {
            int x = SectionPos.x(from);
            int z = SectionPos.z(from);
            long lastNegative = SectionPos.asLong(x, -1, z);
            long startPositive = SectionPos.asLong(x, 0, z);
            LongRBTreeSet combined = new LongRBTreeSet();
            if (lastNegative == Long.MAX_VALUE) {
                combined.addAll(set.tailSet(from));
            } else {
                long endNegative = lastNegative + 1L;
                if (from <= endNegative) {
                    combined.addAll(set.subSet(from, endNegative));
                }
            }
            if (startPositive <= to) {
                combined.addAll(set.subSet(startPositive, to));
            }
            return combined;
        }
        return original.call(set, from, to);
    }
}
