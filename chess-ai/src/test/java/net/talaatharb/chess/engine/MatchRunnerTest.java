package net.talaatharb.chess.engine;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.core.Pgn;
import org.junit.jupiter.api.Test;

class MatchRunnerTest {
    private static MatchRunner.Player search(String name, AtomicInteger created) {
        return new MatchRunner.Player(name, "depth 2 material", () -> {
            created.incrementAndGet();
            return (board, stop) -> MatchRunner.Decision.from(new Search(new SearchConfig().depth(2),
                    new MaterialEvaluator(), null).run(board, stop, null));
        });
    }

    @Test
    void swapsColorsCreatesFreshEnginesAndExportsAnnotatedMates() {
        AtomicInteger aGames = new AtomicInteger(), bGames = new AtomicInteger();
        MatchRunner.Result result = MatchRunner.run(search("A", aGames), search("B", bGames),
                new MatchRunner.Config(2, 20, "6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1"), () -> false, null);
        assertEquals(2, result.games().size());
        assertEquals(2, aGames.get());
        assertEquals(2, bGames.get());
        assertTrue(result.games().getFirst().aWhite());
        assertFalse(result.games().getLast().aWhite());
        assertEquals("A", result.games().getFirst().game().tags().get("White"));
        assertEquals("B", result.games().getLast().game().tags().get("White"));
        for (MatchRunner.Played played : result.games()) {
            assertEquals(MatchRunner.Ending.CHECKMATE, played.ending());
            assertEquals("1-0", played.game().result());
            assertTrue(played.game().annotations().getFirst().comments().getFirst().contains("[%eval #1]"));
            assertTrue(played.game().annotations().getFirst().comments().getFirst().contains("PV Ra8#"));
            Pgn.Game imported = Pgn.parse(Pgn.write(played.game()));
            assertEquals(played.game().annotations(), imported.annotations());
        }
        assertEquals(2, Pgn.parseAll(Pgn.writeAll(result.games().stream().map(MatchRunner.Played::game).toList())).size());
        EloEstimate elo = result.elo().orElseThrow();
        assertEquals(1, elo.wins());
        assertEquals(1, elo.losses());
        assertEquals(0, elo.difference());
    }

    @Test
    void limitsAndCancellationKeepGamesUnfinishedAndDoNotInflateElo() {
        MatchRunner.Player player = search("A", new AtomicInteger());
        MatchRunner.Result limited = MatchRunner.run(player, player, new MatchRunner.Config(2, 1, Board.START_FEN),
                () -> false, null);
        assertFalse(limited.stopped());
        assertTrue(limited.elo().isEmpty());
        for (MatchRunner.Played game : limited.games()) {
            assertEquals("*", game.game().result());
            assertEquals(1, game.game().moves().size());
            assertEquals(MatchRunner.Ending.MOVE_LIMIT, game.ending());
        }
        AtomicBoolean stop = new AtomicBoolean();
        MatchRunner.Result cancelled = MatchRunner.run(player, player, new MatchRunner.Config(10, 200, Board.START_FEN),
                stop::get, progress -> { if (progress.ply() == 3) stop.set(true); });
        assertTrue(cancelled.stopped());
        assertEquals(1, cancelled.games().size());
        assertEquals(3, cancelled.games().getFirst().game().moves().size());
        assertEquals(MatchRunner.Ending.STOPPED, cancelled.games().getFirst().ending());
        assertTrue(cancelled.elo().isEmpty());
    }

    @Test
    void detectsNaturalDrawsAndExpressesEvaluationFromWhitesPerspective() {
        MatchRunner.Player player = search("A", new AtomicInteger());
        MatchRunner.Result draw = MatchRunner.run(player, player,
                new MatchRunner.Config(1, 10, "4k3/8/8/8/8/8/8/4K3 w - - 0 1"), () -> false, null);
        assertEquals(MatchRunner.Ending.DRAW, draw.games().getFirst().ending());
        assertEquals(1, draw.elo().orElseThrow().draws());
        MatchRunner.Player scored = new MatchRunner.Player("Scored", "test", () -> (board, stop) -> {
            int move = board.legalMoves().get(0);
            return new MatchRunner.Decision(move, 150, 3, 42, 9, List.of(move));
        });
        MatchRunner.Result black = MatchRunner.run(scored, scored, new MatchRunner.Config(1, 1,
                Board.START_FEN.replace(" w ", " b ")), () -> false, null);
        String comment = black.games().getFirst().game().annotations().getFirst().comments().getFirst();
        assertTrue(comment.contains("[%eval -1.50]"), comment);
        assertTrue(comment.contains("nodes 42; time 9 ms"), comment);
    }

    @Test
    void engineFailuresAndIllegalMovesAreExplicitButStopDiscardsAnInFlightMove() {
        MatchRunner.Config config = new MatchRunner.Config(1, 10, Board.START_FEN);
        MatchRunner.Player invalid = new MatchRunner.Player("Illegal", "", () -> (board, stop) ->
                MatchRunner.Decision.move(Move.NONE));
        assertThrows(IllegalStateException.class, () -> MatchRunner.run(invalid, invalid, config, () -> false, null));
        MatchRunner.Player broken = new MatchRunner.Player("Broken", "", () -> (board, stop) -> {
            throw new IllegalArgumentException("evaluation failed");
        });
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> MatchRunner.run(broken, broken, config, () -> false, null));
        assertTrue(error.getMessage().contains("Broken"));
        assertEquals("evaluation failed", error.getCause().getMessage());
        AtomicBoolean stop = new AtomicBoolean();
        MatchRunner.Player interrupted = new MatchRunner.Player("Stopped", "", () -> (board, requested) -> {
            stop.set(true);
            return MatchRunner.Decision.move(Move.NONE);
        });
        MatchRunner.Result result = MatchRunner.run(interrupted, interrupted, config, stop::get, null);
        assertTrue(result.stopped());
        assertEquals(0, result.games().getFirst().game().moves().size());
        assertEquals("*", result.games().getFirst().game().result());
    }

    @Test
    void eloUsesDrawHalfPointsHasBoundedScoreIntervalsAndNoInventedAbsoluteRating() {
        assertTrue(EloEstimate.of(0, 0, 0).isEmpty());
        EloEstimate estimate = EloEstimate.of(2, 2, 0).orElseThrow();
        assertEquals(0.75, estimate.score());
        assertEquals(400 * Math.log10(3), estimate.difference(), 1e-9);
        assertTrue(estimate.lower95() < estimate.difference());
        assertTrue(estimate.upper95() > estimate.difference());
        EloEstimate reversed = EloEstimate.of(0, 2, 2).orElseThrow();
        assertEquals(-estimate.difference(), reversed.difference(), 1e-9);
        assertEquals(-estimate.upper95(), reversed.lower95(), 1e-9);
        assertEquals(Double.POSITIVE_INFINITY, EloEstimate.of(5, 0, 0).orElseThrow().difference());
        assertEquals(Double.NEGATIVE_INFINITY, EloEstimate.of(0, 0, 5).orElseThrow().difference());
        EloEstimate more = EloEstimate.of(200, 200, 0).orElseThrow();
        assertTrue(more.upper95() - more.lower95() < estimate.upper95() - estimate.lower95());
    }
}
