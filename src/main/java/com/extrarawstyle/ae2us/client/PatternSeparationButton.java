package com.extrarawstyle.ae2us.client;

import appeng.client.gui.Icon;
import appeng.client.gui.me.items.PatternEncodingTermScreen;
import appeng.parts.encoding.EncodingMode;
import com.extrarawstyle.ae2us.SeparationConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "ae2us", value = Dist.CLIENT)
public final class PatternSeparationButton extends Button {
    private final PatternEncodingTermScreen<?> screen;
    private final String player;
    private boolean enabled;

    @SubscribeEvent
    public static void onInit(ScreenEvent.Init.Post event) {
        var player = Minecraft.getInstance().player;
        if (player != null && event.getScreen() instanceof PatternEncodingTermScreen<?> screen) {
            event.addListener(new PatternSeparationButton(screen, player.getStringUUID()));
        }
    }

    private PatternSeparationButton(PatternEncodingTermScreen<?> screen, String player) {
        super(0, 0, 16, 16, Component.translatable("ae2us.separation"),
                button -> SeparationConfig.toggle(player), DEFAULT_NARRATION);
        this.screen = screen;
        this.player = player;
        updateHint();
    }

    @Override
    public void onPress() {
        if (screen.isHandlingRightClick()) return;
        super.onPress();
        updateHint();
    }

    private void updateHint() {
        enabled = SeparationConfig.enabled(player);
        setTooltip(Tooltip.create(Component.translatable(enabled ? "ae2us.separation.on" : "ae2us.separation.off")
                .append("\n").append(Component.translatable("ae2us.separation.hint"))
                .append("\n\n").append(Component.translatable(enabled ? "ae2us.separation.disable" : "ae2us.separation.enable"))));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        visible = active = screen.getMenu().getMode() == EncodingMode.PROCESSING;
        setPosition(screen.getGuiLeft() + 85, screen.getGuiTop() + screen.getYSize() - 120);
        super.render(graphics, mouseX, mouseY, delta);
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        int x = getX();
        int y = getY();
        Icon.TOOLBAR_BUTTON_BACKGROUND.getBlitter().dest(x, y).blit(graphics);
        int color = enabled ? 0xFF72FF74 : 0xFF585858;
        graphics.fill(x + 3, y + 7, x + 11, y + 9, color);
        graphics.fill(x + 5, y + 3, x + 7, y + 13, color);
        for (int row = 3; row <= 11; row += 4) {
            graphics.fill(x + 6, y + row, x + 13, y + row + 2, color);
            graphics.fill(x + 10, y + row - 1, x + 12, y + row + 3, color);
        }
        if (isHoveredOrFocused()) graphics.fill(x, y, x + 16, y + 16, 0x40FFFFFF);
    }
}
