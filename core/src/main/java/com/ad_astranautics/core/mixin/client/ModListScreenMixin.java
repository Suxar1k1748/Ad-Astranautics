package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.AdAstranauticsConstants;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.neoforged.neoforge.client.gui.ModListScreen;
import net.neoforged.neoforgespi.language.IModInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;

// в лаунчерах используется квадратная icon.png, а в меню модов оставляем широкий баннер logo.png
@Mixin(value = ModListScreen.class, remap = false)
public abstract class ModListScreenMixin {

    @WrapOperation(
            method = "updateCache",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/neoforged/neoforgespi/language/IModInfo;getLogoFile()Ljava/util/Optional;"
            ),
            require = 0
    )
    private Optional<String> ad_astranautics$useBannerLogoInModMenu(
            IModInfo modInfo,
            Operation<Optional<String>> original
    ) {
        if (AdAstranauticsConstants.MODID.equals(modInfo.getModId())) {
            return Optional.of("logo.png");
        }
        return original.call(modInfo);
    }
}
