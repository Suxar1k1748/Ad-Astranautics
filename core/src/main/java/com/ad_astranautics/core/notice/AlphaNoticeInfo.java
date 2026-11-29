package com.ad_astranautics.core.notice;

public final class AlphaNoticeInfo {

    public static final String DISCORD_URL = "https://discord.com/invite/eKvVZgcc3T";

    public static final String GITHUB_URL = "";

    private static final String ANSI_BOLD_RED = "\u001B[1;31m";
    private static final String ANSI_BOLD_YELLOW = "\u001B[1;33m";
    private static final String ANSI_RESET = "\u001B[0m";

    private AlphaNoticeInfo() {}

    public static boolean hasGithubUrl() {
        return !GITHUB_URL.isBlank();
    }

    public static String buildCrashFileBanner() {
        String githubLine = hasGithubUrl()
                ? "  GitHub  : " + GITHUB_URL
                : "  GitHub  : (coming soon / будет добавлен позже)";
        return """
                ################################################################################
                ##                                                                            ##
                ##        !!! AD ASTRANAUTICS - EARLY ALPHA CRASH NOTICE / ВНИМАНИЕ !!!       ##
                ##                                                                            ##
                ##  THIS MOD IS IN EARLY ALPHA! BUGS & MOD INCOMPATIBILITIES ARE EXPECTED.    ##
                ##  DO NOT REPORT THIS CRASH TO AD ASTRA OR CREATE AERONAUTICS / SABLE DEVS!  ##
                ##                                                                            ##
                ##  МОД НАХОДИТСЯ В РАННЕЙ АЛЬФЕ: ВОЗМОЖНЫ БАГИ И НЕСОВМЕСТИМОСТИ МОДОВ.    ##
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
                + "  [AD ASTRANAUTICS - EARLY ALPHA WARNING]\n"
                + "  Мод находится в ранней альфе! Возможны баги и несовместимости с модами.\n"
                + "  DO NOT report crashes to Ad Astra or Create Aeronautics / Sable developers!\n"
                + "  НЕ пишите официальным разработчикам Ad Astra и Create Aeronautics / Sable!\n"
                + ANSI_BOLD_YELLOW
                + "  Report here -> Discord: " + DISCORD_URL + " | " + githubLine + "\n"
                + ANSI_BOLD_RED
                + "================================================================================"
                + ANSI_RESET;
    }
}
