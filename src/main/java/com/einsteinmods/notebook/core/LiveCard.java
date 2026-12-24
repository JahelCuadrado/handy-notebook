package com.einsteinmods.notebook.core;

/** A card of a live board under the id that finds it wherever it is moved. */
public record LiveCard(String id, Card card) {}
