package com.ambiantica.fabric;

import com.ambiantica.fabric.gui.AmbianticaStudioScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

/**
 * Fabric Client entry point for Ambiantica.
 */
public class AmbianticaClient implements ClientModInitializer {

    public static final String MOD_ID = "ambiantica";
    public static KeyBinding openStudioKey;
    public static KeyBinding reportBugKey;

    @Override
    public void onInitializeClient() {
        System.out.println("[Ambiantica] Initializing Ambiantica Visual Shader Studio...");

        // Register studio keybinding (Default: 'O' key)
        openStudioKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.ambiantica.open_studio",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_O,
                "category.ambiantica.general"
        ));

        // Register quick bug-reporter keybinding (Default: 'F8' key)
        reportBugKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.ambiantica.report_bug",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_F8,
                "category.ambiantica.general"
        ));

        // Listen for keypresses on client tick
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openStudioKey.wasPressed()) {
                if (client.player != null) {
                    client.setScreen(new AmbianticaStudioScreen());
                }
            }
            while (reportBugKey.wasPressed()) {
                if (client.player != null) {
                    AmbianticaStudioScreen screen = new AmbianticaStudioScreen();
                    screen.openDebugModalOnInit();
                    client.setScreen(screen);
                }
            }
        });

        System.out.println("[Ambiantica] Shader Studio ready. Press 'O' in-game to open.");
    }
}
