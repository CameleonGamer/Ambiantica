package com.ambiantica;

import com.ambiantica.fabric.gui.NodeEditorScreen;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import static org.junit.jupiter.api.Assertions.*;

public class KeyboardLayoutTest {

    @Test
    public void testAzertyAndQwertyLogicalKeyMatching() {
        // AZERTY physical 'Q' key reports GLFW_KEY_Q (81), but layout key name is "a"
        assertTrue(NodeEditorScreen.matchesLogicalKey("a", GLFW.GLFW_KEY_Q, GLFW.GLFW_KEY_A, "a"));
        assertTrue(NodeEditorScreen.matchesLogicalKey("A", GLFW.GLFW_KEY_Q, GLFW.GLFW_KEY_A, "a"));
        // Physical 'Q' on AZERTY has key name "q" and must not trigger Shift+A
        assertFalse(NodeEditorScreen.matchesLogicalKey("q", GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_A, "a"));

        // AZERTY Z (physical W = 87), M (physical ; = 59), Comma (physical M = 77)
        assertTrue(NodeEditorScreen.matchesLogicalKey("z", GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_Z, "z"));
        assertTrue(NodeEditorScreen.matchesLogicalKey("m", GLFW.GLFW_KEY_SEMICOLON, GLFW.GLFW_KEY_M, "m"));
        assertTrue(NodeEditorScreen.matchesLogicalKey(",", GLFW.GLFW_KEY_M, GLFW.GLFW_KEY_COMMA, ","));
        assertFalse(NodeEditorScreen.matchesLogicalKey(",", GLFW.GLFW_KEY_M, GLFW.GLFW_KEY_M, "m"));

        // Fallback when glfwGetKeyName returns null or empty uses physical GLFW keyCode
        assertTrue(NodeEditorScreen.matchesLogicalKey(null, GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_A, "a"));
        assertFalse(NodeEditorScreen.matchesLogicalKey("", GLFW.GLFW_KEY_Q, GLFW.GLFW_KEY_A, "a"));
    }
}
