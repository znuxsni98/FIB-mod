package com.fib.fib.client.render.custom.turret;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

/**
 * 手动接管炮塔的可自定义按键映射（v5.2）。
 */
public final class TurretKeyMappings {

    public static final String CATEGORY = "key.categories.fib_mod.turret";

    public static final KeyMapping EXIT_MANUAL = new KeyMapping(
            "key.fib_mod.turret_exit_manual",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_LEFT_ALT,
            CATEGORY);

    public static final KeyMapping RELOAD = new KeyMapping(
            "key.fib_mod.turret_reload",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_R,
            CATEGORY);

    public static final KeyMapping SWITCH_AMMO = new KeyMapping(
            "key.fib_mod.turret_switch_ammo",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_T,
            CATEGORY);

    public static final KeyMapping LOCK_TARGET = new KeyMapping(
            "key.fib_mod.turret_lock_target",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_F,
            CATEGORY);

    public static final KeyMapping OPEN_SETTINGS = new KeyMapping(
            "key.fib_mod.turret_open_settings",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_E,
            CATEGORY);

    public static final KeyMapping NIGHT_VISION = new KeyMapping(
            "key.fib_mod.turret_night_vision",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_Y,
            CATEGORY);

    public static final KeyMapping TOGGLE_TARGET_BOX = new KeyMapping(
            "key.fib_mod.turret_toggle_target_box",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_H,
            CATEGORY);

    private TurretKeyMappings() {
    }

    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(EXIT_MANUAL);
        event.register(RELOAD);
        event.register(SWITCH_AMMO);
        event.register(LOCK_TARGET);
        event.register(OPEN_SETTINGS);
        event.register(NIGHT_VISION);
        event.register(TOGGLE_TARGET_BOX);
    }
}
