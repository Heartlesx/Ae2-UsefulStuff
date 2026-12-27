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
        Mode ae2us$mode(boolean stock);
        void ae2us$cycle(boolean stock);
    }

    private static final ResourceLocation ICONS =
            ResourceLocation.fromNamespaceAndPath("ae2us", "textures/gui/round_sort.png");
    private static final ResourceLocation STOCK_ICONS =
            ResourceLocation.fromNamespaceAndPath("ae2us", "textures/gui/stock_sort.png");
    private final Host host;
    private final boolean stock;
    private Mode displayed;

    @SubscribeEvent
    public static void onInit(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof CraftConfirmScreen screen) {
            int right = screen.getGuiLeft() + screen.getXSize();
            int x = right + 4;
            int y = screen.getGuiTop() + 8;
            boolean inside = x + 16 > screen.width;
            if (inside) {
                x = right - 38;
                y = screen.getGuiTop() + 2;
            }
            event.addListener(new CraftingRoundSortButton(x, y, (Host) screen, false));
            event.addListener(new CraftingRoundSortButton(inside ? x + 18 : x, inside ? y : y + 18,
                    (Host) screen, true));
        }
    }

    private CraftingRoundSortButton(int x, int y, Host host, boolean stock) {
        super(x, y, 16, 16, Component.translatable(stock ? "ae2us.stock.sort" : "ae2us.sort"), button -> host.ae2us$cycle(stock), DEFAULT_NARRATION);
        this.host = host;
        this.stock = stock;
        updateHint();
    }

    @Override
    public void onPress() {
        if (((CraftConfirmScreen) host).isHandlingRightClick()) return;
        super.onPress();
        updateHint();
    }

    private void updateHint() {
        Mode mode = host.ae2us$mode(stock);
        if (mode == displayed) return;
        displayed = mode;
        setTooltip(Tooltip.create(Component.translatable(stock ? "ae2us.stock.sort" : "ae2us.sort")
                .append("\n").append(Component.translatable("ae2us.current", label(mode)))
                .append("\n\n").append(Component.translatable("ae2us.left_click", label(mode.next())))));
    }

    private Component label(Mode mode) {
        String prefix = stock ? "ae2us.stock.sort." : "ae2us.sort.";
        return Component.translatable(prefix + mode.name().toLowerCase(Locale.ROOT));
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        updateHint();
        Icon.TOOLBAR_BUTTON_BACKGROUND.getBlitter().dest(getX(), getY()).blit(graphics);
        graphics.blit(stock ? STOCK_ICONS : ICONS, getX(), getY(), displayed.ordinal() * 16, 0, 16, 16, 48, 16);
        if (isHoveredOrFocused()) {
            graphics.fill(getX(), getY(), getX() + 16, getY() + 16, 0x40FFFFFF);
        }
    }
}