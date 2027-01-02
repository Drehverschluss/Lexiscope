package com.drehverschluss.lexiscope.client.config;

import java.util.List;
import java.util.function.IntSupplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;

/** Only a picture over the whole width, for example a preview of what the rows above it change. */
public final class PictureRow extends Row {
    private final IntSupplier height;
    private final CardRow.Preview preview;
    private int x;
    private int y;
    private int width;

    /** @param height asked all the time, because what fits well can depend on the GUI scale */
    public PictureRow(IntSupplier height, CardRow.Preview preview) {
        this.height = height;
        this.preview = preview;
    }

    @Override
    protected int height() {
        return this.height.getAsInt();
    }

    @Override
    protected List<? extends AbstractWidget> widgets() {
        return List.of();
    }

    @Override
    protected void place(int x, int y, int width) {
        this.x = x;
        this.y = y;
        this.width = width;
    }

    @Override
    protected void render(GuiGraphics guiGraphics, Font font, int mouseX, int mouseY, float partialTick) {
        this.preview.draw(guiGraphics, this.x, this.y, this.width, this.height.getAsInt());
    }
}
