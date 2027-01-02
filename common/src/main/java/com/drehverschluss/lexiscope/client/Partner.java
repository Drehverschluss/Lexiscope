package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.Constants;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;

/**
 * Another mod whose window belongs together with this one, as Gearscope: it says how both look, and it has the button that opens Lexiscope. What the player has chosen here
 * stays in the config and is valid again without that mod. Without one, and after an error of it, every answer is null.
 */
public final class Partner {
    public interface Window {
        /** The style to use. There may be none with this id. Asked for every picture, so it has to be quick. */
        ResourceLocation style();

        /** Is the GUI scale lowered if the window is too small. */
        boolean autoScale();
    }

    @Nullable
    private static Window window;

    private Partner() {}

    /** @param partner null for none */
    public static void set(@Nullable Window partner) {
        window = partner;
    }

    public static boolean isThere() {
        return window != null;
    }

    @Nullable
    public static ResourceLocation style() {
        return ask(Window::style);
    }

    @Nullable
    public static Boolean autoScale() {
        return ask(Window::autoScale);
    }

    @Nullable
    private static <T> T ask(Function<Window, T> question) {
        if (window == null) return null;
        try {
            return question.apply(window);
        } catch (RuntimeException | LinkageError e) {
            window = null;
            Constants.LOG.error("Lexiscope: another mod throws an error when it is asked for its style. Until the next start the own settings count", e);
            return null;
        }
    }
}
