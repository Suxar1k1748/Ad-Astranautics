package com.ad_astranautics.core.physics.natives;

import net.minecraft.CrashReport;
import net.minecraft.CrashReportCategory;
import net.minecraft.ReportedException;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;

// подменяет штатный f32 Rapier в Sable на сборку с rapier3d-f64 под те же JNI-сигнатуры
// без этого физика на дистанциях до 30M блоков теряет точность, при несовпадении крашимся сразу
public final class DoublePrecisionNatives {

    private static final Logger LOGGER = LoggerFactory.getLogger("AdAstranautics/Natives");

    private static final String RESOURCE_DIR = "/natives/ad_astranautics/";
    private static final String SIGNATURES_RESOURCE = RESOURCE_DIR + "sable_rapier_jni.txt";
    private static final String LIB_PREFIX = "ad_astranautics_sable_rapier_f64";

    private static volatile boolean loaded;

    private DoublePrecisionNatives() {}

    public static boolean isLoaded() {
        return loaded;
    }

    public static Path prepare(Class<?> rapier3d) {
        String library = libraryName();
        try {
            verifySignatures(rapier3d);
            return extract(library);
        } catch (Throwable t) {
            LOGGER.error("Could not prepare the double-precision Sable physics natives ({})", library, t);
            CrashReport report = CrashReport.forThrowable(t, "Ad Astranautics: loading double-precision Sable natives");
            CrashReportCategory category = report.addCategory("Ad Astranautics natives");
            category.setDetail("Library", library);
            category.setDetail("Platform", System.getProperty("os.name") + " / " + System.getProperty("os.arch"));
            throw new ReportedException(report);
        }
    }

    public static void markLoaded(Path library) {
        loaded = true;
        LOGGER.info("Sable physics runs on the double-precision Rapier engine ({})", library.getFileName());
    }

    public static ReportedException loadFailure(Path library, Throwable cause) {
        String name = library != null ? library.getFileName().toString() : "unknown";
        LOGGER.error("Failed to link double-precision Sable physics natives ({})", library, cause);
        CrashReport report = CrashReport.forThrowable(cause, "Ad Astranautics: linking double-precision Sable natives");
        CrashReportCategory category = report.addCategory("Ad Astranautics natives");
        category.setDetail("Library", name);
        category.setDetail("Path", String.valueOf(library));
        category.setDetail("Platform", System.getProperty("os.name") + " / " + System.getProperty("os.arch"));
        return new ReportedException(report);
    }

    static String libraryName() {
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        String cpu;
        if (arch.equals("arm64") || arch.startsWith("aarch64")) {
            cpu = "aarch64";
        } else if (arch.equals("amd64") || arch.equals("x86_64") || arch.equals("x64")) {
            cpu = "x86_64";
        } else {
            throw new UnsupportedOperationException("Unsupported CPU architecture for double-precision Sable natives: " + arch);
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) return LIB_PREFIX + "_" + cpu + "_windows.dll";
        if (os.contains("mac") || os.contains("darwin")) return LIB_PREFIX + "_" + cpu + "_macos.dylib";
        return LIB_PREFIX + "_" + cpu + "_linux.so";
    }

    private static void verifySignatures(Class<?> rapier3d) throws IOException {
        Set<String> expected = new TreeSet<>();
        try (InputStream in = open(SIGNATURES_RESOURCE);
             BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (!line.isEmpty() && !line.startsWith("#")) expected.add(line);
            }
        }

        Set<String> actual = new TreeSet<>();
        for (Method m : rapier3d.getDeclaredMethods()) {
            if (Modifier.isNative(m.getModifiers())) actual.add(m.getName() + descriptor(m));
        }

        if (!actual.equals(expected)) {
            Set<String> missing = new TreeSet<>(expected);
            missing.removeAll(actual);
            Set<String> unknown = new TreeSet<>(actual);
            unknown.removeAll(expected);
            throw new IllegalStateException("The installed Sable is not the version the double-precision natives were"
                    + " built for. Methods our natives implement but Sable no longer declares: " + missing
                    + "; methods Sable declares that our natives do not implement: " + unknown
                    + ". Rebuild natives/sable_rapier from the matching Sable sources.");
        }
    }

    private static Path extract(String library) throws Exception {
        byte[] bytes;
        try (InputStream in = open(RESOURCE_DIR + library)) {
            bytes = in.readAllBytes();
        }
        // дописываем хеш в имя файла, чтобы на Windows не упереться в блокировку DLL другим процессом
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes), 0, 6);
        String fileName = library.replace(LIB_PREFIX, LIB_PREFIX + "-" + hash);

        Path dir = FMLPaths.GAMEDIR.get().resolve(".sable").resolve("natives").normalize();
        Files.createDirectories(dir);
        Path target = dir.resolve(fileName);
        if (Files.isRegularFile(target) && Files.size(target) == bytes.length) {
            return target.toAbsolutePath();
        }
        Path temp = Files.createTempFile(dir, fileName, ".tmp");
        try {
            Files.write(temp, bytes);
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            } catch (AccessDeniedException e) {
                // соседний процесс уже успел распаковать и залочить тот же самый файл
                if (Files.isRegularFile(target) && Files.size(target) == bytes.length) {
                    return target.toAbsolutePath();
                }
                throw e;
            }
        } finally {
            Files.deleteIfExists(temp);
        }
        return target.toAbsolutePath();
    }

    private static InputStream open(String resource) throws IOException {
        InputStream in = DoublePrecisionNatives.class.getResourceAsStream(resource);
        if (in == null) {
            throw new IOException("Missing resource " + resource + " in the Ad Astranautics jar (no double-precision"
                    + " natives were built for this platform)");
        }
        return in;
    }

    private static String descriptor(Method m) {
        StringBuilder sb = new StringBuilder("(");
        for (Class<?> p : m.getParameterTypes()) sb.append(descriptor(p));
        return sb.append(')').append(descriptor(m.getReturnType())).toString();
    }

    private static String descriptor(Class<?> c) {
        if (c.isArray()) return "[" + descriptor(c.getComponentType());
        if (c == void.class) return "V";
        if (c == boolean.class) return "Z";
        if (c == byte.class) return "B";
        if (c == char.class) return "C";
        if (c == short.class) return "S";
        if (c == int.class) return "I";
        if (c == long.class) return "J";
        if (c == float.class) return "F";
        if (c == double.class) return "D";
        return "L" + c.getName().replace('.', '/') + ";";
    }
}
