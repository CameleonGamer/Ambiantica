package com.ambiantica.fabric.gui;

import com.ambiantica.core.ProjectManager;
import com.ambiantica.core.debug.BugReportManager;
import com.ambiantica.fabric.IrisReloader;
import com.ambiantica.ui.AmbianticaI18n;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.opengl.GL11;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Collects live Minecraft, Fabric, GPU, Iris pipeline, compiler, and log diagnostics
 * to attach to in-game bug reports in {@link BugReportManager}.
 */
final class StudioBugCollector {

    private StudioBugCollector() {}

    static BugReportManager.EnvironmentInfo collectEnvironment() {
        String mcVer = modVersion("minecraft", "1.21.1");
        String modVer = modVersion("ambiantica", "unknown");
        String irisVer = modVersion("iris", "not-installed");
        String sodiumVer = modVersion("sodium", "not-installed");

        String gpu = "unknown";
        String glVer = "unknown";
        try {
            if (RenderSystem.isOnRenderThread()) {
                String r = GL11.glGetString(GL11.GL_RENDERER);
                String v = GL11.glGetString(GL11.GL_VERSION);
                if (r != null && !r.isBlank()) gpu = r;
                if (v != null && !v.isBlank()) glVer = v;
            }
        } catch (Throwable ignored) {}

        String dim = "none";
        int fps = 0;
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null) {
                fps = mc.getCurrentFps();
                if (mc.world != null) {
                    dim = mc.world.getRegistryKey().getValue().toString();
                }
            }
        } catch (Throwable ignored) {}

        ProjectManager pm = ProjectManager.getInstance();
        return new BugReportManager.EnvironmentInfo(
                mcVer, modVer, irisVer, sodiumVer,
                gpu, glVer, dim, fps,
                AmbianticaI18n.getLanguageMode(),
                pm.getStudioTheme()
        );
    }

    static BugReportManager.CapturedContext collectContext(StudioUiContext ui, int screenW, int screenH) {
        if (ui.lastCompilationResult == null || ui.shaderDirty) {
            ui.lastCompilationResult = ui.compiler.compile(ui.graph, "Ambiantica-Live", ui.isolatedPreviewNodeId);
        }

        BugReportManager.IrisSnapshot irisSnap = toIrisSnapshot(ui.lastReloadReport);
        return new BugReportManager.CapturedContext(
                ProjectManager.getInstance().getCurrentProjectName(),
                ui.isolatedPreviewNodeId,
                collectEnvironment(),
                BugReportManager.buildCanvasSnapshot(ui.graph, ui.canvas, screenW, screenH),
                BugReportManager.buildNodeSnapshot(ui.canvas.getSelectedNode()),
                BugReportManager.buildCompilerSnapshot(ui.lastCompilationResult),
                irisSnap,
                collectRecentLogErrors(25),
                ui.graph
        );
    }

    static String formatDisplayPath(Path p) {
        if (p == null) return "";
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null && mc.runDirectory != null) {
                Path runAbs = mc.runDirectory.toPath().toAbsolutePath().normalize();
                Path pAbs = p.toAbsolutePath().normalize();
                if (pAbs.startsWith(runAbs)) {
                    return runAbs.relativize(pAbs).toString().replace('\\', '/');
                }
            }
        } catch (Throwable ignored) {}
        return p.toAbsolutePath().normalize().toString().replace('\\', '/');
    }

    private static BugReportManager.IrisSnapshot toIrisSnapshot(IrisReloader.ReloadReport report) {
        if (report == null) {
            return new BugReportManager.IrisSnapshot(false, isModLoaded("iris"), false,
                    "Not reloaded yet in this session", "");
        }
        return new BugReportManager.IrisSnapshot(
                true, report.irisDetected(), report.success(), report.summary(), report.details()
        );
    }

    private static List<String> collectRecentLogErrors(int maxLines) {
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc == null || mc.runDirectory == null) return Collections.emptyList();
            Path logPath = mc.runDirectory.toPath().resolve("logs").resolve("latest.log");
            if (!Files.exists(logPath)) return Collections.emptyList();

            List<String> lines = Files.readAllLines(logPath, StandardCharsets.UTF_8);
            List<String> matches = new ArrayList<>();
            int start = Math.max(0, lines.size() - 600);
            for (int i = start; i < lines.size(); i++) {
                String line = lines.get(i);
                String lower = line.toLowerCase(Locale.ROOT);
                boolean relevant = lower.contains("[ambiantica]")
                        || ((lower.contains("iris") || lower.contains("shader") || lower.contains("glsl")
                        || lower.contains("syntax error") || lower.contains("error: 0:")
                        || lower.contains("info: 0:") || lower.contains("/error]"))
                        && (lower.contains("error") || lower.contains("failed") || lower.contains("exception")
                        || lower.contains("warn") || lower.contains("syntax") || lower.contains("ambiantica")));
                if (relevant) {
                    if (line.length() > 360) {
                        line = line.substring(0, 357) + "...";
                    }
                    matches.add(line);
                }
            }
            if (matches.size() > maxLines) {
                return new ArrayList<>(matches.subList(matches.size() - maxLines, matches.size()));
            }
            return matches;
        } catch (Throwable ignored) {
            return Collections.emptyList();
        }
    }

    private static String modVersion(String modId, String fallback) {
        try {
            return FabricLoader.getInstance()
                    .getModContainer(modId)
                    .map(c -> c.getMetadata().getVersion().getFriendlyString())
                    .orElse(fallback);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static boolean isModLoaded(String modId) {
        try {
            return FabricLoader.getInstance().isModLoaded(modId);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
