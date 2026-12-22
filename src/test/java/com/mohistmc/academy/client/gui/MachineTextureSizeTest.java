package com.mohistmc.academy.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class MachineTextureSizeTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/academy/textures/guis");

    @Test void officialMachineTexturesHaveExplicitFullImageSamplingContract() throws Exception {
        BufferedImage panel = ImageIO.read(ASSETS.resolve("parent/parent_background.png").toFile());
        BufferedImage overlay = ImageIO.read(ASSETS.resolve("ui/ui_phasegen.png").toFile());
        BufferedImage icon = ImageIO.read(ASSETS.resolve("icons/icon_inv.png").toFile());
        assertEquals(352, panel.getWidth());
        assertEquals(374, panel.getHeight());
        assertEquals(352, overlay.getWidth());
        assertEquals(374, overlay.getHeight());
        assertEquals(48, icon.getWidth());
        assertEquals(48, icon.getHeight());
    }

    @Test void tutorialScalingUsesIntrinsicPngDimensionsInsteadOfDestinationSize() throws Exception {
        BufferedImage portrait = ImageIO.read(Path.of(
                "src/main/resources/assets/academy/textures/tutorial/ability_ui.png").toFile());
        BufferedImage strip = ImageIO.read(Path.of(
                "src/main/resources/assets/academy/textures/tutorial/overload.png").toFile());
        assertTrue(portrait.getHeight() > portrait.getWidth());
        assertTrue(strip.getWidth() > strip.getHeight() * 5);
    }
}
