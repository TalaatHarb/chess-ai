package net.talaatharb.chess.engine;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import net.talaatharb.chess.core.Board;
import org.junit.jupiter.api.Test;

class LazySmpTest {
    @Test
    void sharedTableSnapshotsRemainCoherentUnderCollisionsAndKeepLocalStats() throws Exception {
        TranspositionTable table = new TranspositionTable(4);
        try (var executor = Executors.newFixedThreadPool(4)) {
            List<Future<?>> work = new ArrayList<>();
            for (int worker = 0; worker < 4; worker++) {
                int id = worker;
                TranspositionTable view = table.fork();
                work.add(executor.submit(() -> {
                    for (int i = 1; i < 10_000; i++) {
                        long key = (long) i * 4 + id;
                        int signature = i * 4 + id;
                        view.store(key, signature, -signature, signature % 100, signature % 3);
                        TranspositionTable.Entry entry = view.lookup(key);
                        if (entry != null) {
                            assertEquals(signature, entry.move());
                            assertEquals(-signature, entry.score());
                            assertEquals(signature % 100, entry.depth());
                            assertEquals(signature % 3, entry.bound());
                        }
                    }
                    assertEquals(9_999, view.stats().probes);
                    assertTrue(view.stats().stores > 0);
                }));
            }
            for (Future<?> future : work) future.get();
        }
        assertEquals(0, table.stats().probes);
        assertTrue(table.used() <= table.capacity());
    }

    @Test
    void workersReportLegalMovesAndLeaveBoardAndPrimarySelectionIntact() {
        Board board = Board.startPosition();
        SearchResult result = LazySmp.run(board, new SearchConfig().depth(4).iterativeDeepening(true)
                .principalVariationSearch(true), new PstEvaluator(), new TranspositionTable(14), 3, () -> false, null);
        assertEquals(Board.START_FEN, board.toFen());
        assertEquals(3, result.workers.size());
        assertEquals(4, result.depth);
        assertEquals(result.bestSan, result.iterations.getLast().bestSan());
        assertEquals(result.nodes, result.workers.getFirst().nodes());
        assertEquals(result.totalWorkerNodes, result.workers.stream().mapToLong(SearchResult.Worker::nodes).sum());
        for (SearchResult.Worker worker : result.workers) assertTrue(board.isLegal(board.parseUci(worker.bestMove())));
        for (int move : result.pv) {
            assertTrue(board.isLegal(move));
            board.makeMove(move);
        }
        assertNoWorkers();
    }

    @Test
    void stoppingPreservesACompletedPrimaryIterationAndJoinsHelpers() {
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            AtomicBoolean stop = new AtomicBoolean();
            SearchResult result = LazySmp.run(Board.startPosition(), new SearchConfig().depth(40).iterativeDeepening(true),
                    new PstEvaluator(), new TranspositionTable(14), 3, stop::get, iteration -> stop.set(true));
            assertTrue(result.depth >= 1 && result.depth < 40);
            assertEquals(result.depth, result.iterations.getLast().depth());
            assertEquals(result.bestMove, result.iterations.getLast().bestMove());
            assertTrue(Board.startPosition().isLegal(result.bestMove));
            assertTrue(result.aborted);
            assertNoWorkers();
        });
    }

    @Test
    void workerFailuresStopThePrimaryAndAreNotSilenced() {
        Evaluator broken = new Evaluator() {
            public int evaluate(Board board) {
                if (Thread.currentThread().getName().startsWith("chess-lazy-smp-")) {
                    throw new IllegalStateException("helper evaluation failed");
                }
                return 0;
            }
            public String name() { return "Failure test"; }
        };
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            IllegalStateException error = assertThrows(IllegalStateException.class,
                    () -> LazySmp.run(Board.startPosition(), new SearchConfig().depth(40).iterativeDeepening(true),
                            broken, new TranspositionTable(12), 3, () -> false, null));
            assertEquals("helper evaluation failed", error.getCause().getMessage());
            assertNoWorkers();
        });
    }

    @Test
    void statefulNnueWorkersHaveIndependentAccumulators() {
        NnueNetwork network = new NnueNetwork(16, 5);
        NnueEvaluator original = new NnueEvaluator(network);
        Board board = Board.startPosition();
        original.reset(board);
        int before = original.evaluate(board);
        SearchResult result = LazySmp.run(board, new SearchConfig().depth(3).quiescence(true)
                .lateMoveReductions(true).futilityPruning(true).seeOrdering(true).seePruning(true).checkExtensions(true),
                original, new TranspositionTable(12), 2, () -> false, null);
        assertTrue(board.isLegal(result.bestMove));
        assertEquals(before, original.evaluate(board));
        assertEquals(1, original.refreshes(), "Workers must not use the original accumulator");
        assertNoWorkers();
    }

    private static void assertNoWorkers() {
        assertTrue(Thread.getAllStackTraces().keySet().stream()
                .noneMatch(thread -> thread.isAlive() && thread.getName().startsWith("chess-lazy-smp-")));
    }
}
