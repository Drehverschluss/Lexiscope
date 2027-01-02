package com.drehverschluss.lexiscope.api;

import com.drehverschluss.lexiscope.client.ClientCodex;
import com.drehverschluss.lexiscope.client.screen.CodexScreen;
import com.drehverschluss.lexiscope.network.CodexList.Line;
import net.minecraft.world.entity.EntityType;

/** What other mods can ask Lexiscope on the client. Only from the client thread. */
public final class LexiscopeClientApi {
    private LexiscopeClientApi() {}

    /**
     * Is there a page about this mob that the player may see. The answer is also false if there is no world, if the server does not have Lexiscope, and if the player has not
     * found this boss yet. Lexiscope does not know on the client which of them it is, so nobody can tell from it that there is a boss to find.
     */
    public static boolean hasPage(EntityType<?> mob) {
        return ClientCodex.state() == ClientCodex.State.READY && ClientCodex.lines().stream().anyMatch(line -> isAbout(line, mob));
    }

    /**
     * Opens the page about this mob, with the tab that was open last. Esc leads back to the screen that is open now, or to the game if that was an inventory.
     *
     * @return false if there is none, see {@link #hasPage}. Then nothing happens
     */
    public static boolean openPage(EntityType<?> mob) {
        if (!hasPage(mob)) return false;
        CodexScreen.openPage(mob);
        return true;
    }

    private static boolean isAbout(Line line, EntityType<?> mob) {
        return line.type() == mob && line.special().isEmpty();
    }
}
