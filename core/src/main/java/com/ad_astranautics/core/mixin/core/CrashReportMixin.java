package com.ad_astranautics.core.mixin.core;

import com.ad_astranautics.core.notice.AlphaNoticeInfo;
import net.minecraft.CrashReport;
import net.minecraft.ReportType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

@Mixin(CrashReport.class)
public abstract class CrashReportMixin {

    @Shadow
    @Final
    private String title;

    @Unique
    private static final Set<CrashReport> AD_ASTRANAUTICS_LOGGED_REPORTS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    @Inject(
            method = "getFriendlyReport(Lnet/minecraft/ReportType;Ljava/util/List;)Ljava/lang/String;",
            at = @At("RETURN"),
            cancellable = true
    )
    private void ad_astranautics$prependAlphaNotice(
            ReportType type,
            List<String> links,
            CallbackInfoReturnable<String> cir
    ) {
        if (type != ReportType.CRASH || "Don't panic!".equals(this.title)) {
            return;
        }
        String original = cir.getReturnValue();
        if (original != null && !original.startsWith("################################################################################")) {
            cir.setReturnValue(AlphaNoticeInfo.buildCrashFileBanner() + original);
        }
        CrashReport self = (CrashReport) (Object) this;
        if (AD_ASTRANAUTICS_LOGGED_REPORTS.add(self)) {
            System.err.println(AlphaNoticeInfo.buildCrashConsoleBanner());
        }
    }
}
