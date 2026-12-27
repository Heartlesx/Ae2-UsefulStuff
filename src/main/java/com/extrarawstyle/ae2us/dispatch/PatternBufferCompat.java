package com.extrarawstyle.ae2us.dispatch;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;

public interface PatternBufferCompat {
    Slot ae2us$slot(IPatternDetails pattern);

    interface Slot {
        long ae2us$stored(AEKey key);
        void ae2us$batch(KeyCounter[] inputs);
    }
}
