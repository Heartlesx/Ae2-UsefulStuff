package com.extrarawstyle.ae2us.client.pin;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.datafixers.util.Either;

import appeng.api.stacks.AEItemKey;
import appeng.client.gui.me.common.MEStorageScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Pin grid interaction and decoration for AE2 storage terminals.
 *
 * <p>The terminal handles layout and item rendering. This class coordinates
 * {@link PinCells}, the toolbar {@link PinButton} and hover hints, and routes
 * slot clicks and EMI drops into
 * {@link PinStore}. The clear confirmation dialog is drawn by {@link PinConfirm}
 * on top of the screen and dims the background itself.</p>
 *
 * <p>Pin slots are the first {@code rows() * cols} grid cells in linear
 * (row-major) index order; ordinary terminal slots follow them and are passed
 * to {@link #click(int, AEItemKey, int)} with their screen grid index so the
 * bound-sneak + middle-click quick pin shortcut can be recognised.</p>
 */
@Mod.EventBusSubscriber(modid = "ae2us", value = Dist.CLIENT)
public final class PinUi {
    public static final int MAX_ROWS = 4;

    private static final int SLOT = 18;
    private static final long FLASH_MS = 750L;
    private static final long MESSAGE_MS = 2000L;

    @Nullable
    private static Screen currentScreen;
    private static int cols;
    private static int totalRows;
    private static int gridX = -1;
    private static int gridY = -1;
    @Nullable
    private static PinButton pinButton;
    private static boolean dialogOpen;
    private static int hoverPinIndex = -1;
    private static int flashIndex = -1;
    private static long flashUntil;
    @Nullable
    private static String message;
    private static long messageUntil;

    private PinUi() {
    }

    /**
     * Opens the persisted pin state for the current save/server + player and
     * stores the terminal grid geometry. {@code totalRows} is the number of
     * terminal rows without the AE auto row; at least one of them is always
     * kept as an ordinary row, so pin rows are capped at {@code totalRows - 1}.
     */
    public static void open(Screen s, int cols, int totalRows) {
        if (s == null) {
            resetState();
            return;
        }
        PinStore.open();
        if (s != currentScreen) {
            dialogOpen = false;
            hoverPinIndex = -1;
            flashIndex = -1;
            flashUntil = 0L;
            message = null;
            messageUntil = 0L;
        }
        currentScreen = s;
        PinUi.cols = Math.max(0, cols);
        PinUi.totalRows = Math.max(0, totalRows);
        gridX = -1;
        gridY = -1;
        pinButton = PinUi.cols > 0 ? PinButton.install(s) : null;
    }

    /** Actual number of manual pin rows currently shown (0 when disabled). */
    public static int rows() {
        int stored = PinStore.rows();
        if (stored <= 0) return 0;
        return Math.min(stored, maxPinRows());
    }

    /**
     * Notifies the host screen through {@link PinHost#ae2us()} so it can
     * refresh its row count and scrollbar after pin state changes.
     */
    public static void changed(Screen s) {
        if (s instanceof PinHost host) host.ae2us();
    }

    /**
     * Handles a slot click on the terminal grid. {@code index} is the screen
     * grid index (pin rows first, ordinary slots after them), {@code key} is
     * the item currently shown in that cell (may be null) and {@code button}
     * is the vanilla mouse button (0 left, 1 right, 2 middle).
     *
     * <p>Pin cells: left click with an empty hand only tags an empty cell, and
     * with a carried stack only tags an empty cell (an occupied cell falls
     * through to vanilla). Right click is never intercepted. Removing or
     * replacing an existing pin requires the actually bound sneak key together
     * with the middle button (see {@link #boundSneakDown()}). Ordinary slots
     * use the same bound-sneak + middle-click combination to quick-pin. Every
     * path first checks {@link PinStore#indexOf} and, when the item is already
     * pinned anywhere, expands to and flashes that original cell instead of
     * creating a duplicate.</p>
     *
     * @return true when the click was consumed and vanilla handling must be
     *         cancelled. Does nothing while pin rows are disabled.
     */
    public static boolean click(int index, @Nullable AEItemKey key, int button) {
        if (dialogOpen) return false;
        Screen s = currentScreen;
        if (s == null || index < 0) return false;
        int vis = rows();
        if (vis <= 0 || cols <= 0) return false;
        int cap = vis * cols;
        LocalPlayer player = Minecraft.getInstance().player;
        ItemStack carried = player != null && player.containerMenu != null
                ? player.containerMenu.getCarried() : ItemStack.EMPTY;
        boolean sneaking = boundSneakDown();
        if (index < cap) {
            AEItemKey existing = PinStore.get(index);
            if (button == 0) {
                // Only ever tag an empty pin cell with a carried item; occupied
                // cells and empty-hand clicks fall through to vanilla.
                if (existing != null || carried.isEmpty()) return false;
                AEItemKey newKey = AEItemKey.of(carried.copyWithCount(1));
                if (newKey == null) return false;
                if (duplicateHandled(s, newKey)) return true;
                PinStore.set(index, newKey);
                flash(index);
                changed(s);
                return true;
            }
            if (button == 2 && sneaking) {
                if (carried.isEmpty()) {
                    if (existing == null) return false;
                    PinStore.set(index, null);
                    changed(s);
                    return true;
                }
                AEItemKey newKey = AEItemKey.of(carried.copyWithCount(1));
                if (newKey == null) return false;
                // Duplicate protection: expand and flash the original cell
                // (including when it is this very cell) instead of overwriting.
                if (duplicateHandled(s, newKey)) return true;
                PinStore.set(index, newKey);
                flash(index);
                changed(s);
                return true;
            }
            return false;
        }
        if (button == 2 && sneaking && key != null && carried.isEmpty()) {
            return pinAutomatic(key);
        }
        return false;
    }

    /**
     * Handles an EMI drag-and-drop. Only accepts a drop onto an empty visible
     * pin slot of the active storage terminal; never auto-expands on its own,
     * and does nothing while the clear-all dialog is open.
     */
    public static boolean drop(Screen screen, int x, int y, @Nullable ItemStack stack) {
        if (dialogOpen) return false;
        if (screen == null || screen != currentScreen) return false;
        if (!(screen instanceof MEStorageScreen<?>)) return false;
        if (stack == null || stack.isEmpty()) return false;
        int vis = rows();
        if (vis <= 0 || cols <= 0 || gridX < 0 || gridY < 0) return false;
        // Reject points above/left of the grid before integer division so
        // negative remainders cannot truncate to column/row 0.
        if (x < gridX || y < gridY) return false;
        if (x >= gridX + cols * SLOT || y >= gridY + vis * SLOT) return false;
        int col = (x - gridX) / SLOT;
        int row = (y - gridY) / SLOT;
        if (col < 0 || col >= cols || row < 0 || row >= vis) return false;
        int index = row * cols + col;
        if (PinStore.get(index) != null) return false;
        AEItemKey key = AEItemKey.of(stack.copyWithCount(1));
        if (key == null) return false;
        if (duplicateHandled(screen, key)) return true;
        PinStore.set(index, key);
        flash(index);
        changed(screen);
        return true;
    }

    /**
     * Renders individual cell backgrounds and inner borders, tooltips for the
     * button and empty cells, and transient messages. Occupied pin cells record
     * their hover index so {@link #onTooltipGather} can append the cancel /
     * replace hints to the item's own tooltip instead of drawing a separate
     * one. The clear-all dialog is drawn in {@link #onRenderPost}. {@code x}/
     * {@code y} is the absolute GUI position of the first cell's item top-left
     * corner.
     */
    public static void draw(GuiGraphics g, int x, int y, int mx, int my) {
        Screen s = currentScreen;
        if (s == null) return;
        gridX = x - 1;
        gridY = y - 1;
        hoverPinIndex = -1;
        long now = System.currentTimeMillis();
        Font font = Minecraft.getInstance().font;
        int vis = rows();
        int c = Math.max(0, cols);

        if (vis > 0 && c > 0) {
            PinCells.draw(g, gridX, gridY, vis, c);
            boolean flashing = flashIndex >= 0 && now < flashUntil;
            if (flashing && flashIndex >= 0 && flashIndex < vis * c) {
                int col = flashIndex % c;
                int row = flashIndex / c;
                int sx = gridX + col * SLOT;
                int sy = gridY + row * SLOT;
                int phase = (int) ((now - (flashUntil - FLASH_MS)) / 90L) & 1;
                int alpha = phase == 0 ? 0xB0 : 0x50;
                g.fill(sx + 1, sy + 1, sx + SLOT - 1, sy + SLOT - 1, (alpha << 24) | 0xFF3030);
            }
            if (flashIndex >= 0 && !flashing) flashIndex = -1;
        }

        boolean hoverButton = pinButton != null && pinButton.visible
                && inside(mx, my, pinButton.getX(), pinButton.getY(), pinButton.getWidth(), pinButton.getHeight());

        String msg = message;
        if (msg != null && now < messageUntil) {
            int ww = windowW();
            int wh = windowH();
            g.drawString(font, msg, Math.max(2, (ww - font.width(msg)) / 2), wh - 34, 0xFFFF5555, true);
        } else if (msg != null) {
            message = null;
        }

        if (dialogOpen) {
            return;
        }

        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && player.containerMenu != null
                && !player.containerMenu.getCarried().isEmpty()) {
            // The carried stack is drawn later at the cursor; a self-drawn
            // tooltip here would write at a higher depth and cover it. Keep
            // vanilla item tooltips (GatherComponents) and empty-hand hints.
            return;
        }

        if (hoverButton) {
            g.renderComponentTooltip(font, buttonTooltip(vis), mx, my);
            return;
        }

        if (vis > 0 && c > 0 && gridX >= 0 && gridY >= 0) {
            int col = (mx - gridX) / SLOT;
            int row = (my - gridY) / SLOT;
            if (mx >= gridX && my >= gridY && col >= 0 && col < c && row >= 0 && row < vis) {
                int index = row * c + col;
                AEItemKey pinned = PinStore.get(index);
                if (pinned == null) {
                    g.renderComponentTooltip(font, emptyCellTooltip(), mx, my);
                } else if (!(s instanceof PinHost host) || !host.ae2usHasEntry(index)) {
                    // Pinned item missing from the network: no vanilla item
                    // tooltip exists, so draw one compact self-contained box.
                    // hoverPinIndex stays -1 so onTooltipGather never adds a
                    // second box.
                    g.renderComponentTooltip(font, missingPinTooltip(pinned), mx, my);
                } else {
                    // The item's own tooltip is extended in onTooltipGather.
                    hoverPinIndex = index;
                }
            }
        }
    }

    private static List<Component> buttonTooltip(int vis) {
        String sneak = boundSneakName();
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(vis > 0
                ? "置顶：" + vis + " 行（左键 +1 / 右键 -1，循环 0-" + MAX_ROWS + "）"
                : "置顶：关闭（左键 / 右键循环开启 1-" + MAX_ROWS + " 行）"));
        lines.add(Component.literal(sneak + " + 右键：清空全部置顶（含隐藏行，保留行数）"));
        lines.add(Component.literal("置顶格：手持物品左键只标记空格（不消耗鼠标物品）；空手或已占用走原版"));
        lines.add(Component.literal("已占用置顶格：" + sneak + " + 中键 空手取消 / 手持替换"));
        lines.add(Component.literal("普通物品：" + sneak + " + 中键 空手快捷置顶，满则展开（最多 " + MAX_ROWS + " 行）"));
        lines.add(Component.literal("重复物品：自动展开并闪烁原位置，不重复添加"));
        lines.add(Component.literal("也可从 EMI 拖物品到空的置顶格"));
        return lines;
    }

    private static List<Component> missingPinTooltip(AEItemKey pinned) {
        String sneak = boundSneakName();
        List<Component> lines = new ArrayList<>();
        lines.add(pinned.toStack(1).getHoverName());
        lines.add(Component.literal(sneak + " + 中键 空手：取消此格置顶"));
        lines.add(Component.literal(sneak + " + 中键 手持物品：替换为此物品"));
        return lines;
    }

    private static List<Component> emptyCellTooltip() {
        String sneak = boundSneakName();
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal("空置顶格"));
        lines.add(Component.literal("手持物品左键：标记此格（不消耗鼠标物品）"));
        lines.add(Component.literal("从 EMI 拖入物品：也可标记此格"));
        lines.add(Component.literal(sneak + " + 中键（普通物品）：快捷置顶到空格"));
        return lines;
    }

    /**
     * Appends the two-line cancel / replace hint to an occupied pin cell's
     * original item tooltip, but only while the active terminal is the one
     * this UI belongs to and the hovered cell's pinned key matches the item
     * stack being tooltipped.
     */
    @SubscribeEvent
    public static void onTooltipGather(RenderTooltipEvent.GatherComponents event) {
        if (dialogOpen || hoverPinIndex < 0) return;
        Screen s = currentScreen;
        Minecraft mc = Minecraft.getInstance();
        if (s == null || mc == null || mc.screen != s) return;
        int vis = rows();
        if (vis <= 0 || cols <= 0 || hoverPinIndex >= vis * cols) return;
        AEItemKey pinned = PinStore.get(hoverPinIndex);
        if (pinned == null) return;
        ItemStack stack = event.getItemStack();
        if (stack == null || stack.isEmpty()) return;
        AEItemKey stackKey = AEItemKey.of(stack);
        if (stackKey == null || !stackKey.equals(pinned)) return;
        String sneak = boundSneakName();
        event.getTooltipElements().add(Either.left(Component.literal(sneak + " + 中键 空手：取消此格置顶")));
        event.getTooltipElements().add(Either.left(Component.literal(sneak + " + 中键 手持物品：替换为此物品")));
    }

    /**
     * Highest-priority modal guard: while the clear-all dialog is open, cancel
     * tooltip gathering entirely so neither vanilla nor EMI can draw tooltips
     * behind the dialog. {@link #onTooltipPre} stays as the fallback for
     * tooltips that never gather components.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onTooltipGatherModal(RenderTooltipEvent.GatherComponents event) {
        if (isActiveDialog(Minecraft.getInstance().screen)) {
            event.setCanceled(true);
        }
    }

    /** Suppresses the terminal's own tooltips while the clear-all dialog is open. */
    @SubscribeEvent
    public static void onTooltipPre(RenderTooltipEvent.Pre event) {
        if (isActiveDialog(Minecraft.getInstance().screen)) {
            event.setCanceled(true);
        }
    }

    /**
     * Draws the dim mask and the {@link PinConfirm} panel above every other
     * element at the lowest priority (fired last), at absolute GUI coordinates
     * from the event's {@link GuiGraphics}. The pose is flushed before the Z
     * lift and flushed again before restoring it, so the dialog batches after
     * the underlying screen and its tooltips.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderPost(ScreenEvent.Render.Post event) {
        if (!isActiveDialog(event.getScreen())) return;
        GuiGraphics g = event.getGuiGraphics();
        if (g == null) return;
        int mx = (int) event.getMouseX();
        int my = (int) event.getMouseY();
        g.flush();
        g.pose().pushPose();
        g.pose().translate(0.0D, 0.0D, 1000.0D);
        g.fill(0, 0, windowW(), windowH(), 0x60000000);
        PinConfirm.draw(g, mx, my);
        g.flush();
        g.pose().popPose();
    }

    @SubscribeEvent
    public static void onMouseButtonPressed(ScreenEvent.MouseButtonPressed.Pre event) {
        if (currentScreen == null || event.getScreen() != currentScreen) return;
        if (Minecraft.getInstance().screen != currentScreen) return;
        int mx = (int) event.getMouseX();
        int my = (int) event.getMouseY();
        int button = event.getButton();
        if (dialogOpen) {
            // Modal: consume every click so nothing passes through to the terminal.
            event.setCanceled(true);
            if (button == 0) {
                if (PinConfirm.hit(true, mx, my)) {
                    PinStore.clear();
                    dialogOpen = false;
                    flashIndex = -1;
                    flashUntil = 0L;
                    showMessage("已清空全部置顶（行数保留）");
                    changed(currentScreen);
                } else if (PinConfirm.hit(false, mx, my)) {
                    dialogOpen = false;
                }
            }
            return;
        }
        if (pinButton != null && pinButton.visible
                && inside(mx, my, pinButton.getX(), pinButton.getY(), pinButton.getWidth(), pinButton.getHeight())) {
            event.setCanceled(true);
            if (button == 1 && boundSneakDown()) {
                dialogOpen = true;
            } else if (button == 0) {
                cycleRows(1);
            } else if (button == 1) {
                cycleRows(-1);
            }
        }
    }

    @SubscribeEvent
    public static void onMouseButtonReleased(ScreenEvent.MouseButtonReleased.Pre event) {
        if (isActiveDialog(event.getScreen())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onMouseScrolled(ScreenEvent.MouseScrolled.Pre event) {
        if (isActiveDialog(event.getScreen())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onKeyPressed(ScreenEvent.KeyPressed.Pre event) {
        if (!isActiveDialog(event.getScreen())) return;
        // Modal: swallow every key (E, Esc, number keys, etc.). Esc only
        // dismisses the dialog itself instead of closing the terminal.
        event.setCanceled(true);
        if (event.getKeyCode() == GLFW.GLFW_KEY_ESCAPE) {
            dialogOpen = false;
        }
    }

    @SubscribeEvent
    public static void onCharacterTyped(ScreenEvent.CharacterTyped.Pre event) {
        if (isActiveDialog(event.getScreen())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onScreenClosing(ScreenEvent.Closing event) {
        if (event.getScreen() != currentScreen) return;
        // Drop every static reference to the closed screen so it can be GC'd.
        resetState();
    }

    /**
     * True while the clear-all confirmation dialog is open for {@code screen}.
     * Public so the client mixin on {@code AEBaseScreen} can suppress the
     * underlying screen's hover/tooltip pass while the modal is active.
     */
    public static boolean isActiveDialog(@Nullable Screen screen) {
        return dialogOpen && currentScreen != null && screen == currentScreen
                && Minecraft.getInstance().screen == currentScreen;
    }

    private static void resetState() {
        currentScreen = null;
        cols = 0;
        totalRows = 0;
        gridX = -1;
        gridY = -1;
        pinButton = null;
        dialogOpen = false;
        hoverPinIndex = -1;
        flashIndex = -1;
        flashUntil = 0L;
        message = null;
        messageUntil = 0L;
    }

    private static void cycleRows(int delta) {
        int max = maxPinRows();
        if (max <= 0) {
            showMessage("界面空间不足，无法展开置顶行");
            return;
        }
        int cur = Math.min(PinStore.rows(), max);
        int next;
        if (delta > 0) {
            next = cur + 1 > max ? 0 : cur + 1;
        } else {
            next = cur - 1 < 0 ? max : cur - 1;
        }
        PinStore.rows(next);
        flashIndex = -1;
        flashUntil = 0L;
        if (currentScreen != null) changed(currentScreen);
    }

    /**
     * Unified duplicate guard for every pin-marking path (left click, replace,
     * EMI drop, ordinary-slot quick pin): if {@code key} is already pinned at
     * any index, expand the grid when needed and flash that original cell.
     *
     * @return true when a duplicate existed and the caller must not add another.
     */
    private static boolean duplicateHandled(Screen s, AEItemKey key) {
        int existing = PinStore.indexOf(key);
        if (existing < 0) return false;
        revealAndFlash(s, existing);
        return true;
    }

    /** Expands rows if needed to make {@code index} visible, then flashes it. */
    private static void revealAndFlash(Screen s, int index) {
        int c = Math.max(0, cols);
        if (index < 0 || c <= 0) return;
        int vis = rows();
        if (index >= vis * c) {
            int needed = index / c + 1;
            int max = maxPinRows();
            if (needed > MAX_ROWS) needed = MAX_ROWS;
            if (needed > max) needed = max;
            if (needed > vis) {
                PinStore.rows(needed);
                if (s != null) changed(s);
                vis = rows();
            }
        }
        if (index < vis * c) {
            flash(index);
        } else {
            showMessage("该物品已置顶在第 " + (index / c + 1) + " 行（当前隐藏）");
        }
    }

    private static boolean pinAutomatic(AEItemKey key) {
        if (dialogOpen) return false;
        Screen s = currentScreen;
        if (s == null || key == null) return false;
        int vis = rows();
        if (vis <= 0 || cols <= 0) return false;
        if (duplicateHandled(s, key)) return true;
        int target = firstEmptyIndex(rows() * cols);
        if (target < 0) {
            // Full: expand one visible row at a time. firstEmptyIndex looks at
            // live pins only, so rows filled by hidden historical pins are
            // skipped and expansion continues until a truly empty cell appears.
            while (target < 0 && expandOneRow()) {
                target = firstEmptyIndex(rows() * cols);
            }
        }
        if (target < 0) {
            showMessage("置顶格已满（最多 " + MAX_ROWS + " 行），请先取消已有置顶");
            return true;
        }
        PinStore.set(target, key);
        flash(target);
        changed(s);
        return true;
    }

    /** Reveals exactly one additional visible row, ignoring hidden history. */
    private static boolean expandOneRow() {
        int vis = rows();
        int max = maxPinRows();
        if (vis >= max) return false;
        int next = Math.min(MAX_ROWS, vis + 1);
        if (next > max) next = max;
        if (next <= vis) return false;
        PinStore.rows(next);
        if (rows() <= vis) return false;
        if (currentScreen != null) changed(currentScreen);
        return true;
    }

    /** First index in {@code [0, cap)} whose pin is empty, or -1 when none. */
    private static int firstEmptyIndex(int cap) {
        for (int i = 0; i < cap; i++) {
            if (PinStore.get(i) == null) return i;
        }
        return -1;
    }

    private static int maxPinRows() {
        return Math.max(0, Math.min(MAX_ROWS, totalRows - 1));
    }

    /**
     * Reads the actually bound sneak key (Options.keyShift, rebindable and
     * possibly bound to keyboard or mouse) with InputConstants. Falls back to
     * the GLFW left/right shift keys only when no options/mapping is available.
     */
    private static boolean boundSneakDown() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return false;
        KeyMapping sneak = mc.options != null ? mc.options.keyShift : null;
        if (sneak == null) {
            return InputConstants.isKeyDown(mc.getWindow().getWindow(), GLFW.GLFW_KEY_LEFT_SHIFT)
                    || InputConstants.isKeyDown(mc.getWindow().getWindow(), GLFW.GLFW_KEY_RIGHT_SHIFT);
        }
        InputConstants.Key bound = sneak.getKey();
        if (bound == null || bound.getValue() == InputConstants.UNKNOWN.getValue()) return false;
        if (bound.getType() == InputConstants.Type.KEYSYM) {
            if (sneak.isDown()) return true;
            long window = mc.getWindow() == null ? 0L : mc.getWindow().getWindow();
            return window != 0L && InputConstants.isKeyDown(window, bound.getValue());
        }
        if (bound.getType() == InputConstants.Type.SCANCODE) {
            if (sneak.isDown()) return true;
            long window = mc.getWindow() == null ? 0L : mc.getWindow().getWindow();
            return window != 0L && InputConstants.isKeyDown(window, bound.getValue());
        }
        if (bound.getType() == InputConstants.Type.MOUSE) {
            // Mouse-bound sneak: GLFW button state for the bound mouse button.
            long window = mc.getWindow() == null ? 0L : mc.getWindow().getWindow();
            return window != 0L && GLFW.glfwGetMouseButton(window, bound.getValue()) == GLFW.GLFW_PRESS;
        }
        return sneak.isDown();
    }

    private static String boundSneakName() {
        Minecraft mc = Minecraft.getInstance();
        KeyMapping sneak = mc != null && mc.options != null ? mc.options.keyShift : null;
        if (sneak == null) return "潜行";
        InputConstants.Key bound = sneak.getKey();
        if (bound == null || bound.getValue() == InputConstants.UNKNOWN.getValue()) return "潜行";
        return bound.getDisplayName().getString();
    }

    private static void flash(int index) {
        flashIndex = index;
        flashUntil = System.currentTimeMillis() + FLASH_MS;
    }

    private static void showMessage(String text) {
        message = text;
        messageUntil = System.currentTimeMillis() + MESSAGE_MS;
    }

    private static boolean inside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static int windowW() {
        Minecraft mc = Minecraft.getInstance();
        return mc.getWindow() == null ? 0 : mc.getWindow().getGuiScaledWidth();
    }

    private static int windowH() {
        Minecraft mc = Minecraft.getInstance();
        return mc.getWindow() == null ? 0 : mc.getWindow().getGuiScaledHeight();
    }
}
