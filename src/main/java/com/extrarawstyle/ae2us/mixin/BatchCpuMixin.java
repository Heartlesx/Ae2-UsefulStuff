package com.extrarawstyle.ae2us.mixin;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.inv.ICraftingInventory;
import appeng.me.service.CraftingService;
import com.extrarawstyle.ae2us.dispatch.BatchDispatch;
import com.extrarawstyle.ae2us.dispatch.DispatchScheduler;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = {
    "appeng.crafting.execution.CraftingCpuLogic",
    "net.pedroksl.advanced_ae.common.logic.AdvCraftingCPULogic"
}, remap = false)
abstract class BatchCpuMixin {
    @Shadow(remap = false) public abstract long getWaitingFor(AEKey key);
    @Unique private final DispatchScheduler ae2us$scheduler = new DispatchScheduler();
    @Unique private BatchDispatch.Progress ae2us$progress;

    @Inject(method = {"finishJob", "readFromNBT"}, at = @At("HEAD"))
    private void ae2us$reset(CallbackInfo ci) {
        ae2us$scheduler.clear();
        ae2us$progress = null;
    }

    @Redirect(method = "executeCrafting", at = @At(value = "INVOKE",
            target = "Ljava/util/Set;iterator()Ljava/util/Iterator;"))
    private Iterator<?> ae2us$begin(Set<Object> tasks, int maxPatterns, CraftingService service,
                                    IEnergyService energy, Level level) {
        return ae2us$scheduler.begin(tasks, service, level);
    }

    @Redirect(method = "executeCrafting", at = @At(value = "INVOKE", ordinal = 0,
            target = "Ljava/util/Iterator;hasNext()Z"))
    private boolean ae2us$nextTask(Iterator<?> tasks) {
        return tasks.hasNext() && ae2us$scheduler.visit();
    }

    @Redirect(method = "executeCrafting", at = @At(value = "INVOKE", ordinal = 1,
            target = "Ljava/util/Iterator;hasNext()Z"))
    private boolean ae2us$nextProvider(Iterator<?> providers) {
        return providers.hasNext() && ae2us$scheduler.moreProviders();
    }

    @Redirect(method = "executeCrafting", at = @At(value = "INVOKE",
            target = "Ljava/util/Map$Entry;getKey()Ljava/lang/Object;"))
    private Object ae2us$task(Map.Entry<?, ?> task) {
        ae2us$progress = (BatchDispatch.Progress) task.getValue();
        return task.getKey();
    }

    @Redirect(method = "executeCrafting", at = @At(value = "INVOKE",
            target = "Lappeng/crafting/execution/CraftingCpuHelper;extractPatternInputs(Lappeng/api/crafting/IPatternDetails;Lappeng/crafting/inv/ICraftingInventory;Lnet/minecraft/world/level/Level;Lappeng/api/stacks/KeyCounter;Lappeng/api/stacks/KeyCounter;)[Lappeng/api/stacks/KeyCounter;"))
    private KeyCounter[] ae2us$extract(IPatternDetails pattern, ICraftingInventory inventory, Level level,
                                       KeyCounter outputs, KeyCounter returns) {
        return ae2us$scheduler.extract(pattern, inventory, level, outputs, returns);
    }

    @Redirect(method = "executeCrafting", at = @At(value = "INVOKE",
            target = "Lappeng/api/networking/crafting/ICraftingProvider;isBusy()Z"))
    private boolean ae2us$busy(ICraftingProvider provider) {
        return ae2us$scheduler.busy(provider);
    }

    @Redirect(method = "executeCrafting", at = @At(value = "INVOKE",
            target = "Lappeng/api/networking/crafting/ICraftingProvider;pushPattern(Lappeng/api/crafting/IPatternDetails;[Lappeng/api/stacks/KeyCounter;)Z"))
    private boolean ae2us$push(ICraftingProvider provider, IPatternDetails pattern, KeyCounter[] inputs,
                               int maxPatterns, CraftingService service, IEnergyService energy, Level level) {
        return ae2us$scheduler.push(provider, pattern, inputs, ae2us$progress, this::getWaitingFor, energy);
    }
}
