package com.ad_astranautics.core.notice;

import com.ad_astranautics.core.AdAstranauticsConstants;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

public final class AlphaNoticeInfo {

    public static final String DISCORD_URL = "https://discord.com/invite/eKvVZgcc3T";

    public static final String GITHUB_URL = "https://github.com/Suxar1k1748/Ad-Astranautics";

    public static final String NEW_CURSEFORGE_URL = "https://www.curseforge.com/minecraft/mc-mods/ad-astranautics";

    public static final String OLD_CURSEFORGE_URL = "https://www.curseforge.com/minecraft/mc-addons/ad-astranautics";

    private static final String ANSI_BOLD_RED = "\u001B[1;31m";
    private static final String ANSI_BOLD_YELLOW = "\u001B[1;33m";
    private static final String ANSI_RESET = "\u001B[0m";

    private AlphaNoticeInfo() {}

    public static boolean hasGithubUrl() {
        return !GITHUB_URL.isBlank();
    }

    public static String getCurrentModVersion() {
        return ModList.get()
                .getModContainerById(AdAstranauticsConstants.MODID)
                .map(container -> container.getModInfo().getVersion().toString())
                .orElse("0.3.0");
    }

    public static boolean matchesChangelogVersion(@Nullable String modVersion, String entryPrefix) {
        if (modVersion == null || modVersion.isBlank() || entryPrefix == null || entryPrefix.isBlank()) {
            return false;
        }
        String normMod = stripLeadingV(modVersion.trim()).toLowerCase(Locale.ROOT);
        String normEntry = stripLeadingV(entryPrefix.trim()).toLowerCase(Locale.ROOT);
        return normMod.equals(normEntry)
                || normMod.startsWith(normEntry + "-")
                || normMod.startsWith(normEntry + "+");
    }

    private static String stripLeadingV(String version) {
        return (!version.isEmpty() && (version.charAt(0) == 'v' || version.charAt(0) == 'V'))
                ? version.substring(1)
                : version;
    }

    public static String buildCrashFileBanner() {
        String githubLine = hasGithubUrl()
                ? "  GitHub  : " + GITHUB_URL
                : "  GitHub  : (coming soon / будет добавлен позже)";
        return """
                ################################################################################
                ##                                                                            ##
                ##           !!! AD ASTRANAUTICS - BETA CRASH NOTICE / ВНИМАНИЕ !!!         ##
                ##                                                                            ##
                ##  THIS MOD IS IN BETA! BUGS & MOD INCOMPATIBILITIES MAY STILL OCCUR.        ##
                ##  DO NOT REPORT THIS CRASH TO AD ASTRA OR CREATE AERONAUTICS / SABLE DEVS!  ##
                ##                                                                            ##
                ##  МОД НАХОДИТСЯ В БЕТА-ВЕРСИИ: ВОЗМОЖНЫ БАГИ И НЕСОВМЕСТИМОСТИ МОДОВ.      ##
                ##  НЕ ПИШИТЕ ОБ ЭТОМ КРАШЕ РАЗРАБОТЧИКАМ AD ASTRA И CREATE AERONAUTICS/SABLE!##
                ##                                                                            ##
                ##  Report issues directly to us / Сообщите о проблеме нам:                 ##
                ##    Discord : https://discord.com/invite/eKvVZgcc3T                         ##
                """
                + String.format("##  %-74s##%n", githubLine)
                + """
                ##                                                                            ##
                ################################################################################

                """;
    }

    public static String buildCrashConsoleBanner() {
        String githubLine = hasGithubUrl() ? "GitHub: " + GITHUB_URL : "GitHub: (not set yet)";
        return "\n"
                + ANSI_BOLD_RED
                + "================================================================================\n"
                + "  [AD ASTRANAUTICS - BETA WARNING]\n"
                + "  Мод находится в бета-версии! Возможны баги и несовместимости с модами.\n"
                + "  DO NOT report crashes to Ad Astra or Create Aeronautics / Sable developers!\n"
                + "  НЕ пишите официальным разработчикам Ad Astra и Create Aeronautics / Sable!\n"
                + ANSI_BOLD_YELLOW
                + "  Report here -> Discord: " + DISCORD_URL + " | " + githubLine + "\n"
                + ANSI_BOLD_RED
                + "================================================================================"
                + ANSI_RESET;
    }
}
