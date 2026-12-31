package com.extrarawstyle.ae2us.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.extrarawstyle.ae2us.client.pin.PinButton;
import com.extrarawstyle.ae2us.client.pin.PinHost;
import com.extrarawstyle.ae2us.client.pin.PinStore;
import com.extrarawstyle.ae2us.client.pin.PinUi;
import com.mojang.blaze3d.vertex.PoseStack;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEItemKey;
import appeng.client.gui.me.common.MEStorageScreen;
import appeng.client.gui.me.common.Repo;
import appeng.client.gui.me.common.RepoSlot;
import appeng.client.gui.me.items.PatternEncodingTermScreen;
import appeng.menu.me.common.GridInventoryEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.inventory.Slot;

/**
 * Screen-side integration for the terminal pin grid: opens the pin layout on
 * init, draws pin UI, intercepts clicks before AE2's own handling and refreshes
 * the scrollbar through {@link PinHost}.
 *
 * <p>Applies to every {@link MEStorageScreen} subclass, including the pattern
 * encoding terminal and its wireless variants.</p>
 */
@Mixin(value = MEStorageScreen.class, remap = false)
abstract class PinMEStorageScreenMixin implements PinHost, PinButton.Holder {
    private static final int AE2US_SLOT_SIZE = 18;

    @Shadow
    @Final
    protected Repo repo;

    @Shadow
    private int rows;

    @Shadow
    private void updateScrollbar() {
        throw new AssertionError();
    }

    @Unique
    private int ae2us$firstSlotRelX;

    @Unique
    private int ae2us$firstSlotRelY;

    @Unique
    private boolean ae2us$hasFirstSlot;

    @Unique
    private int ae2us$guiLeft;

    @Unique
    private int ae2us$guiTop;

    @Unique
    private boolean ae2us$hasGuiOrigin;

    @Unique
    private PinButton ae2us$pinButton;

    @Override
    public PinButton ae2usPinButton() {
        return this.ae2us$pinButton;
    }

    @Override
    public void ae2usPinButton(PinButton button) {
        this.ae2us$pinButton = button;
    }

    @Override
    public void ae2us() {
        this.updateScrollbar();
    }

    @Override
    public boolean ae2usHasEntry(int index) {
        return this.repo.get(index) != null;
    }

    @Inject(method = "m_7856_", at = @At("HEAD"))
    private void ae2us$preInstallPinButton(CallbackInfo ci) {
        // Pattern encoding terminals install the pin button mid-init from
        // PinEncodingToolbarMixin so AE2's circuit button registers first.
        if (!((Object) this instanceof PatternEncodingTermScreen<?>)) {
            PinButton.install((Screen) (Object) this);
        }
    }

    @Inject(method = "m_7856_", at = @At("TAIL"))
    private void ae2us$openPins(CallbackInfo ci) {
        // AE2's own automatic pinned row is one plain row shifted down by
        // the Repo mixin, so reserve one row for it.
        int autoRows = this.repo.hasPinnedRow() ? 1 : 0;
        int cols = this.repo.getRowSize();
        int totalRows = Math.max(0, this.rows - autoRows);
        PinUi.open((Screen) (Object) this, cols, totalRows);
        this.ae2us();
    }

    /**
     * Runs before AE2's middle-click crafting shortcut and before vanilla slot
     * clicking so bound-sneak + middle click can be claimed by the pin grid.
     *
     * <p>Slot positions are derived from the recorded grid origin instead of
     * calling a vanilla shadow method, keeping the mixin free of MC member
     * shadows.</p>
     */
    @Inject(method = "m_6375_", at = @At("HEAD"), cancellable = true)
    private void ae2us$pinClick(double x, double y, int btn, CallbackInfoReturnable<Boolean> cir) {
        if (!this.ae2us$hasFirstSlot || !this.ae2us$hasGuiOrigin) return;
        int cols = this.repo.getRowSize();
        if (cols <= 0 || PinUi.rows() <= 0) return;

        double gx = x - this.ae2us$guiLeft;
        double gy = y - this.ae2us$guiTop;
        int dx = (int) Math.floor(gx - this.ae2us$firstSlotRelX);
        int dy = (int) Math.floor(gy - this.ae2us$firstSlotRelY);
        if (dx < 0 || dy < 0) return;
        int col = dx / AE2US_SLOT_SIZE;
        int row = dy / AE2US_SLOT_SIZE;
        if (col < 0 || col >= cols || row < 0 || row >= this.rows) return;
        // Ensure the point is inside the cell, not in the 16px layout margin.
        if (dx % AE2US_SLOT_SIZE >= 16 || dy % AE2US_SLOT_SIZE >= 16) return;

        int index = row * cols + col;
        GridInventoryEntry entry = this.repo.get(index);
        AEItemKey key = null;
        if (entry != null && entry.getWhat() instanceof AEItemKey itemKey) {
            key = itemKey;
        }
        if (key == null) {
            int manualSlots = PinUi.rows() * cols;
            if (index >= 0 && index < manualSlots) {
                AEItemKey pinned = PinStore.get(index);
                if (pinned != null) key = pinned;
            }
        }

        if (PinUi.click(index, key, btn)) {
            cir.setReturnValue(true);
        }
    }

    /**
     * Pinned items missing from the network have no real entry, so render a
     * dim icon with a red 0 on top of the (otherwise empty) slot.
     */
    @Inject(method = "m_280092_", at = @At("RETURN"))
    private void ae2us$renderMissingPin(GuiGraphics guiGraphics, Slot slot, CallbackInfo ci) {
        if (!(slot instanceof RepoSlot repoSlot)) return;

        int index = repoSlot.getRepoViewIndex();
        if (index == 0) {
            this.ae2us$firstSlotRelX = slot.x;
            this.ae2us$firstSlotRelY = slot.y;
            this.ae2us$hasFirstSlot = true;
        }
        if (!this.repo.hasPower()) return;

        int manualSlots = PinUi.rows() * this.repo.getRowSize();
        if (index < 0 || index >= manualSlots) return;

        AEItemKey key = PinStore.get(index);
        if (key == null) return;
        if (this.repo.get(index) != null) return;

        Minecraft minecraft = Minecraft.getInstance();
        int x = slot.x;
        int y = slot.y;
        try {
            AEKeyRendering.drawInGui(minecraft, guiGraphics, x, y, key);
        } catch (Exception ignored) {
            // Keep rendering resilient to broken stack renderers.
        }

        PoseStack pose = guiGraphics.pose();
        pose.pushPose();
        pose.translate(0.0, 0.0, 250.0);
        guiGraphics.fill(x, y, x + 16, y + 16, 0x99141414);
        String zero = "0";
        int textX = x + 16 - minecraft.font.width(zero) - 1;
        int textY = y + 16 - 8;
        guiGraphics.drawString(minecraft.font, zero, textX, textY, 0xFFFF4444, true);
        pose.popPose();
    }

    /**
     * AE2 draws the automatic pinned-row background right after checking
     * {@code repo.hasPinnedRow()}. Shift only that blit's Y by the manual pin
     * rows so it stays aligned with the shifted auto-pinned entries.
     */
    @ModifyArg(
            method = "drawBG",
            at = @At(
                    value = "INVOKE",
                    target = "Lappeng/client/gui/style/Blitter;dest(II)Lappeng/client/gui/style/Blitter;",
                    slice = "ae2us$pinnedRowBackground"),
            index = 1,
            remap = false,
            slice = @Slice(
                    id = "ae2us$pinnedRowBackground",
                    from = @At(value = "INVOKE", target = "Lappeng/client/gui/me/common/Repo;hasPinnedRow()Z")))
    private int ae2us$shiftPinnedRowBackground(int y) {
        return y + PinUi.rows() * AE2US_SLOT_SIZE;
    }

    /**
     * drawFG runs inside AE2's pose translated by the GUI origin, while
     * {@link PinUi#draw} works in absolute GUI coordinates. Cancel the
     * translation around the call so drawing and mouse hit-testing line up.
     */
    @Inject(method = "drawFG", at = @At("TAIL"))
    private void ae2us$drawPinUi(GuiGraphics guiGraphics, int offsetX, int offsetY, int mouseX, int mouseY,
            CallbackInfo ci) {
        this.ae2us$guiLeft = offsetX;
        this.ae2us$guiTop = offsetY;
        this.ae2us$hasGuiOrigin = true;
        if (!this.ae2us$hasFirstSlot) return;

        int absX = offsetX + this.ae2us$firstSlotRelX;
        int absY = offsetY + this.ae2us$firstSlotRelY;
        PoseStack pose = guiGraphics.pose();
        pose.pushPose();
        pose.translate(-offsetX, -offsetY, 0.0);
        PinUi.draw(guiGraphics, absX, absY, mouseX, mouseY);
        pose.popPose();
    }
}
