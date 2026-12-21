package com.extrarawstyle.ae2us.client;

import appeng.client.gui.Icon;
import appeng.client.gui.me.crafting.CraftConfirmScreen;
import com.extrarawstyle.ae2us.crafting.CraftingRoundSort.Mode;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "ae2us", value = Dist.CLIENT)
public final class CraftingRoundSortButton extends Button {
    public interface Host {
        Mode ae2us$mode();
        void ae2us$cycle();
    }

    private static final ResourceLocation ICONS =
            ResourceLocation.fromNamespaceAndPath("ae2us", "textures/gui/round_sort.png");
    private final Host host;

    @SubscribeEvent
    public static void onInit(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof CraftConfirmScreen screen) {
            int right = screen.getGuiLeft() + screen.getXSize();
            int x = right + 4;
            int y = screen.getGuiTop() + 8;
            if (x + 16 > screen.width) {
                x = right - 20;
                y = screen.getGuiTop() + 2;
            }
            event.addListener(new CraftingRoundSortButton(x, y, (Host) screen));
        }
    }

    private CraftingRoundSortButton(int x, int y, Host host) {
        super(x, y, 16, 16, Component.translatable("ae2us.sort"), button -> host.ae2us$cycle(), DEFAULT_NARRATION);
        this.host = host;
        updateHint();
    }

    @Override
    public void onPress() {
        if (((CraftConfirmScreen) host).isHandlingRightClick()) return;
        super.onPress();
        updateHint();
    }

    private void updateHint() {
        Mode mode = host.ae2us$mode();
        setTooltip(Tooltip.create(Component.translatable("ae2us.sort")
                .append("\n").append(Component.translatable("ae2us.current", label(mode)))
                .append("\n\n").append(Component.translatable("ae2us.left_click", label(mode.next())))));
    }

    private static Component label(Mode mode) {
        return Component.translatable("ae2us.sort." + mode.name().toLowerCase(Locale.ROOT));
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        Icon.TOOLBAR_BUTTON_BACKGROUND.getBlitter().dest(getX(), getY()).blit(graphics);
        graphics.blit(ICONS, getX(), getY(), host.ae2us$mode().ordinal() * 16, 0, 16, 16, 48, 16);
        if (isHoveredOrFocused()) {
            graphics.fill(getX(), getY(), getX() + 16, getY() + 16, 0x40FFFFFF);
        }
    }
}