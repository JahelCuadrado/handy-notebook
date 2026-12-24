package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.Random;
import org.junit.jupiter.api.Test;

class LiveReplicaTest {
  private static final int CLIENTS = 3;
  private static final int STEPS = 2000;
  private static final int COLUMNS = 3;

  private static LiveContent start() {
    List<LiveColumn> columns = new ArrayList<>();
    for (int column = 0; column < COLUMNS; column++) {
      List<LiveCard> cards = new ArrayList<>();
      for (int card = 0; card < 4; card++) {
        cards.add(new LiveCard("c" + column + card, new Card("Card", "", false)));
      }
      columns.add(new LiveColumn("k" + column, "Column", cards));
    }
    return new LiveContent("Base", columns, List.of());
  }

  @Test
  void ownChangesShowAtOnceAndAreUndoneWhenRefused() {
    LiveReplica replica = new LiveReplica(start(), 5);
    assertNull(replica.change(1, new BoardChange.RenameBoard("Mine", "")));
    assertEquals("Mine", replica.shown().title());
    replica.changed(6, new BoardChange.DeleteCard("c00"));
    assertEquals("Mine", replica.shown().title());
    assertNull(replica.shown().find("c00"));
    replica.refused(1);
    assertEquals("Base", replica.shown().title());
    assertEquals(6, replica.revision());
    assertFalse(replica.stale());
  }

  @Test
  void aChangeThatCannotBeMadeIsNotKept() {
    LiveReplica replica = new LiveReplica(start(), 0);
    assertEquals(LiveRefusal.GONE, replica.change(1, new BoardChange.DeleteCard("nope")));
    assertEquals(start(), replica.shown());
  }

  @Test
  void aMissedRevisionWaitsForTheWholeBoard() {
    LiveReplica replica = new LiveReplica(start(), 0);
    replica.changed(2, new BoardChange.RenameBoard("Later", ""));
    assertTrue(replica.stale());
    assertEquals("Base", replica.shown().title());
    LiveContent whole = new LiveContent("Later", List.of(), List.of());
    replica.reset(whole, 2);
    assertFalse(replica.stale());
    assertEquals(whole, replica.shown());
  }

  /** What travels from the server to one client: a change of someone else, or an answer. */
  private record Down(long revision, int number, BoardChange change) {}

  private record Up(int number, BoardChange change) {}

  private static BoardChange random(Random random, LiveContent content, String newId) {
    LiveColumn column = content.columns().get(random.nextInt(content.columns().size()));
    LiveColumn other = content.columns().get(random.nextInt(content.columns().size()));
    String card = "c" + random.nextInt(COLUMNS) + random.nextInt(4);
    String before =
        other.cards().isEmpty() ? "" : other.cards().get(random.nextInt(other.cards().size())).id();
    return switch (random.nextInt(7)) {
      case 0 -> new BoardChange.AddCard(column.id(), newId, new Card(newId, "", false), null);
      case 1 -> new BoardChange.ReplaceCard(card, new Card(newId, "x", true), null);
      case 2 -> new BoardChange.RenameColumn(column.id(), newId);
      case 3 -> new BoardChange.MoveColumn(column.id(), other.id());
      case 4 ->
          before.isEmpty()
              ? new BoardChange.RenameBoard(newId, "")
              : new BoardChange.DeleteCard(before);
      default -> new BoardChange.MoveCard(card, other.id(), before);
    };
  }

  /** Everyone changes things at once, over slow connections: all end with the server's board. */
  @Test
  void everyoneEndsWithTheSameBoard() {
    Random random = new Random(42);
    LiveContent server = start();
    long revision = 0;
    List<LiveReplica> clients = new ArrayList<>();
    List<Queue<Up>> up = new ArrayList<>();
    List<Queue<Down>> down = new ArrayList<>();
    for (int client = 0; client < CLIENTS; client++) {
      clients.add(new LiveReplica(server, 0));
      up.add(new ArrayDeque<>());
      down.add(new ArrayDeque<>());
    }
    int refused = 0;
    for (int step = 1; step <= STEPS || pending(up, down); step++) {
      int client = random.nextInt(CLIENTS);
      LiveReplica replica = clients.get(client);
      int action = random.nextInt(3);
      if (action == 0 && step <= STEPS) {
        BoardChange change = random(random, replica.shown(), "n" + step);
        if (replica.change(step, change) == null) {
          up.get(client).add(new Up(step, change));
        }
      } else if (action == 1 && !up.get(client).isEmpty()) {
        Up sent = up.get(client).remove();
        if (server.apply(sent.change()) instanceof LiveContent.Outcome.Applied(var next)) {
          server = next;
          revision++;
          for (int other = 0; other < CLIENTS; other++) {
            boolean own = other == client;
            down.get(other)
                .add(new Down(revision, own ? sent.number() : 0, own ? null : sent.change()));
          }
        } else {
          refused++;
          down.get(client).add(new Down(-1, sent.number(), null));
        }
      } else if (action == 2 && !down.get(client).isEmpty()) {
        Down news = down.get(client).remove();
        if (news.revision() < 0) {
          replica.refused(news.number());
        } else if (news.change() == null) {
          replica.applied(news.revision(), news.number());
        } else {
          replica.changed(news.revision(), news.change());
        }
      }
    }
    assertTrue(revision > STEPS / 10 && refused > 0, revision + " applied, " + refused);
    for (LiveReplica replica : clients) {
      assertFalse(replica.stale());
      assertEquals(server, replica.shown());
      assertEquals(revision, replica.revision());
    }
  }

  private static boolean pending(List<Queue<Up>> up, List<Queue<Down>> down) {
    return up.stream().anyMatch(queue -> !queue.isEmpty())
        || down.stream().anyMatch(queue -> !queue.isEmpty());
  }

  @Test
  void snapshotsSurviveTheWire() {
    LiveContent content = start();
    assertEquals(content, LiveJson.read(LiveJson.write(content)).orElseThrow());
    assertInstanceOf(LiveContent.class, content);
  }
}
