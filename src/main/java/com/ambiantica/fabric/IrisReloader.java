package com.ambiantica.fabric;

import net.minecraft.client.MinecraftClient;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Bridge communicating with Iris API for selecting, hot-reloading, and diagnosing shaders.
 * Uses reflection so Ambiantica works cleanly even if Iris is absent or version differs.
 */
public class IrisReloader {

    public record ReloadReport(boolean irisDetected, boolean success, String summary, String details) {}

    public static boolean reloadShaders(String packName) {
        return reloadShadersDetailed(packName).success();
    }

    public static ReloadReport reloadShadersDetailed(String packName) {
        long logLineOffset = countLogLines();
        try {
            Class<?> irisClass = Class.forName("net.irisshaders.iris.Iris");

            try {
                Method getConfigMethod = irisClass.getMethod("getIrisConfig");
                Object irisConfig = getConfigMethod.invoke(null);
                if (irisConfig != null) {
                    Class<?> configClass = irisConfig.getClass();
                    configClass.getMethod("setShaderPackName", String.class).invoke(irisConfig, packName);
                    configClass.getMethod("setShadersEnabled", boolean.class).invoke(irisConfig, true);
                    configClass.getMethod("save").invoke(irisConfig);
                }
            } catch (Exception configEx) {
                System.err.println("[Ambiantica] Could not update Iris config directly: " + configEx.getMessage());
            }

            Method reloadMethod = irisClass.getMethod("reload");
            reloadMethod.invoke(null);

            String newIrisErrors = extractNewIrisErrors(logLineOffset);
            boolean pipelineOk = checkPipelineActive(irisClass);

            if (!newIrisErrors.isEmpty() || !pipelineOk) {
                String summary = !newIrisErrors.isEmpty()
                        ? "Iris GLSL/Shader Error! Open '<> GLSL' -> Diagnostics"
                        : "Iris fell back (pipeline inactive). Check '<> GLSL' -> Diagnostics";
                String detail = !newIrisErrors.isEmpty()
                        ? newIrisErrors
                        : "Iris.reload() completed, but no active WorldRenderingPipeline was bound (check shader compatibility or Iris toggle).";
                return new ReloadReport(true, false, summary, detail);
            }

            return new ReloadReport(true, true,
                    "Shaderpack compiled & active in Iris (" + packName + ")",
                    "No OpenGL or Iris shader errors detected during reload.");
        } catch (ClassNotFoundException e) {
            return new ReloadReport(false, false,
                    "Compiled to shaderpacks/" + packName + " (Iris not installed)",
                    "Iris mod class was not found in classpath. Files were exported normally.");
        } catch (Throwable t) {
            Throwable cause = t.getCause() != null ? t.getCause() : t;
            String newIrisErrors = extractNewIrisErrors(logLineOffset);
            String msg = cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName();
            return new ReloadReport(true, false,
                    "Iris reload error: " + msg,
                    newIrisErrors.isEmpty() ? msg : msg + "\n\n" + newIrisErrors);
        }
    }

    private static boolean checkPipelineActive(Class<?> irisClass) {
        try {
            Object pm = irisClass.getMethod("getPipelineManager").invoke(null);
            if (pm != null) {
                for (String methodName : List.of("getPipelineNullable", "getPipeline")) {
                    try {
                        Method m = pm.getClass().getMethod(methodName);
                        Object res = m.invoke(pm);
                        if (res instanceof Optional<?> opt) {
                            return opt.isPresent();
                        }
                        if (res != null) {
                            return true;
                        }
                        return false;
                    } catch (NoSuchMethodException ignored) {}
                }
            }
        } catch (Throwable ignored) {}
        return true; // Unknown Iris API version: assume OK if reload() didn't throw or log errors
    }

    private static long countLogLines() {
        try {
            Path logPath = MinecraftClient.getInstance().runDirectory.toPath().resolve("logs").resolve("latest.log");
            if (Files.exists(logPath)) {
                return Files.readAllLines(logPath, StandardCharsets.UTF_8).size();
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    private static String extractNewIrisErrors(long startLine) {
        try {
            Path logPath = MinecraftClient.getInstance().runDirectory.toPath().resolve("logs").resolve("latest.log");
            if (!Files.exists(logPath)) return "";
            List<String> lines = Files.readAllLines(logPath, StandardCharsets.UTF_8);
            StringBuilder sb = new StringBuilder();
            for (int i = (int) Math.max(0, startLine); i < lines.size(); i++) {
                String line = lines.get(i);
                String lower = line.toLowerCase();
                if (lower.contains("iris") && (lower.contains("error") || lower.contains("failed") || lower.contains("exception") || lower.contains("warning"))) {
                    sb.append(line).append("\n");
                } else if (lower.contains("info: 0:") || lower.contains("error: 0:") || lower.contains("syntax error")) {
                    sb.append(line).append("\n");
                }
            }
            return sb.toString().trim();
        } catch (Throwable ignored) {
            return "";
        }
    }
}
