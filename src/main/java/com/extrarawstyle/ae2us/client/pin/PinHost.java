package com.extrarawstyle.ae2us.client.pin;

/**
 * Implemented by AE2 storage terminal screens so {@link PinUi} can request a
 * scrollbar refresh after the pin grid changes and tell whether a grid cell
 * currently has a real inventory entry (a pinned item missing from the network
 * shows as an empty entry).
 */
public interface PinHost {
    void ae2us();

    /**
     * @param index screen grid index (pin rows first, ordinary slots after them)
     * @return true when the host's repo currently has a real entry at {@code index}
     */
    boolean ae2usHasEntry(int index);
}
