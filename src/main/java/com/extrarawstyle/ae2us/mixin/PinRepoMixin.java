package com.extrarawstyle.ae2us.mixin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.extrarawstyle.ae2us.client.pin.PinStore;
import com.extrarawstyle.ae2us.client.pin.PinUi;
import com.google.common.collect.BiMap;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.client.gui.me.common.Repo;
import appeng.client.gui.widgets.IScrollSource;
import appeng.menu.me.common.GridInventoryEntry;

/**
 * Adds the manual pin grid rows in front of the terminal's normal repository
 * view. Pin rows stay fixed at the top; every other row is delegated to the
 * original logic (including AE2's automatic pinned row).
 */
@Mixin(value = Repo.class, remap = false)
abstract class PinRepoMixin {
    @Shadow
    @Final
    private BiMap<Long, GridInventoryEntry> entries;

    @Shadow
    @Final
    private ArrayList<GridInventoryEntry> view;

    @Shadow
    @Final
    private ArrayList<GridInventoryEntry> pinnedRow;

    @Shadow
    @Final
    private IScrollSource src;

    @Shadow
    private int rowSize;

    @Unique
    private final Map<AEItemKey, GridInventoryEntry> ae2us$byKey = new HashMap<>();

    @Unique
    private int ae2us$manualSlots() {
        int rows = PinUi.rows();
        if (rows <= 0 || this.rowSize <= 0) return 0;
        return rows * this.rowSize;
    }

    /**
     * Rebuild the unfiltered key index whenever the repository refreshes its
     * view (data sync, search or filter change), never per rendered frame.
     */
    @Inject(method = "updateView", at = @At("HEAD"))
    private void ae2us$rebuildKeyIndex(CallbackInfo ci) {
        this.ae2us$byKey.clear();
        for (GridInventoryEntry entry : this.entries.values()) {
            if (entry == null) continue;
            AEKey what = entry.getWhat();
            if (!(what instanceof AEItemKey itemKey)) continue;
            GridInventoryEntry existing = this.ae2us$byKey.get(itemKey);
            if (existing == null || entry.getStoredAmount() > existing.getStoredAmount()) {
                this.ae2us$byKey.put(itemKey, entry);
            }
        }
    }

    @Inject(method = "clear", at = @At("TAIL"))
    private void ae2us$clearKeyIndex(CallbackInfo ci) {
        this.ae2us$byKey.clear();
    }

    @Inject(method = "get", at = @At("HEAD"), cancellable = true)
    private void ae2us$getWithPins(int idx, CallbackInfoReturnable<GridInventoryEntry> cir) {
        int manualSlots = this.ae2us$manualSlots();
        if (manualSlots <= 0 || idx < 0) return;

        if (idx < manualSlots) {
            AEItemKey key = PinStore.get(idx);
            if (key == null) {
                cir.setReturnValue(null);
                return;
            }
            // Real network entry (unfiltered) keeps its real serial for native
            // extraction/crafting interaction; absent entries render as empty.
            cir.setReturnValue(this.ae2us$byKey.get(key));
            return;
        }

        cir.setReturnValue(this.ae2us$originalGet(idx - manualSlots));
    }

    @Inject(method = "size", at = @At("RETURN"), cancellable = true)
    private void ae2us$sizeWithPins(CallbackInfoReturnable<Integer> cir) {
        int manualSlots = this.ae2us$manualSlots();
        if (manualSlots > 0) {
            cir.setReturnValue(cir.getReturnValue() + manualSlots);
        }
    }

    /**
     * Verbatim copy of {@code Repo.get(int)} without the manual pin prefix.
     */
    @Unique
    private GridInventoryEntry ae2us$originalGet(int idx) {
        if (!this.pinnedRow.isEmpty()) {
            if (idx < this.rowSize) {
                if (idx < this.pinnedRow.size()) {
                    return this.pinnedRow.get(idx);
                }
                return null;
            }
            idx -= this.rowSize;
        }

        idx += this.src.getCurrentScroll() * this.rowSize;

        if (idx < 0 || idx >= this.view.size()) {
            return null;
        }
        return this.view.get(idx);
    }
}
