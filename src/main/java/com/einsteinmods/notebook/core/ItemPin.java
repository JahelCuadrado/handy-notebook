package com.einsteinmods.notebook.core;

/**
 * Something with an id pinned to the game screen. Kept in the player's own notebook next to its
 * boards, not in the thing itself: what is shared looks the same for everyone and never says who
 * pinned it.
 */
public record ItemPin(ItemRef ref, Pin pin) {}
