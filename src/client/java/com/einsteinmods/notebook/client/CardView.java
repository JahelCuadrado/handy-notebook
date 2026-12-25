package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Place;
import java.util.List;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A card ready to draw: its title and the start of its notes already wrapped to the card's width,
 * its icon ({@link ItemStack#EMPTY} for none), its colour strip (0 for none), its subtask progress
 * ("2/5", {@link FormattedCharSequence#EMPTY} without subtasks), every subtask cut to one line
 * (ticked ones struck through) with a bit per ticked subtask in {@code subtasksTicked} (bit i for
 * subtask i; there are at most 50), the place it links to (null for none or a deleted one) with its
 * name and coordinates fitted to one line, and its height (which leaves a line under the place for
 * its distance), and on a live board who else is editing it (empty for nobody) with the line that
 * says so. Also on a live board, who it is given to (those on the board): their faces, up to a few,
 * and a label (the name of the only one, "+N" for the rest) on line {@code peopleLine} (-1 for
 * nobody), all their names for the tooltip, and per subtask who has it, or null. Built when the
 * board changes, never per frame.
 */
record CardView(
    List<FormattedCharSequence> titleLines,
    List<FormattedCharSequence> previewLines,
    int height,
    boolean done,
    ItemStack icon,
    int stripColor,
    FormattedCharSequence progress,
    boolean allSubtasksDone,
    List<FormattedCharSequence> subtaskLines,
    long subtasksTicked,
    @Nullable Place place,
    FormattedCharSequence placeLine,
    String editor,
    FormattedCharSequence editorLine,
    List<Team.Person> faces,
    FormattedCharSequence peopleLabel,
    List<FormattedCharSequence> peopleNames,
    int peopleLine,
    Team.@Nullable Person[] subtaskPeople,
    boolean pinned) {}
