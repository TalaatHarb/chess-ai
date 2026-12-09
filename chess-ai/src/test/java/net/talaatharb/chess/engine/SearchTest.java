package net.talaatharb.chess.engine;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.atomic.AtomicBoolean;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.core.MoveList;
import net.talaatharb.chess.core.Piece;
import org.junit.jupiter.api.Test;

class SearchTest {
    private static final String MIDDLEGAME = "r1bqkb1r/pppp1ppp/2n2n2/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4";

    private static SearchResult search(String fen, SearchConfig config, Evaluator evaluator, TranspositionTable tt) {
        return new Search(config, evaluator, tt).run(Board.fromFen(fen));
    }

    @Test
    void findsMateInOneAndFormatsMateScores() {
        SearchResult result = search("6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1", new SearchConfig().depth(2),
                new MaterialEvaluator(), null);
        assertEquals("Ra8#", result.bestSan);
        assertEquals("#1", SearchResult.format(result.score));
        assertEquals("+1.50", SearchResult.format(150));
    }

    @Test
    void minimaxNegamaxAndAlphaBetaAgreeButAlphaBetaVisitsFewerNodes() {
        Evaluator pst = new PstEvaluator();
        SearchResult minimax = search(MIDDLEGAME, new SearchConfig().algorithm(SearchConfig.Algorithm.MINIMAX).depth(3),
                pst, null);
        SearchResult negamax = search(MIDDLEGAME, new SearchConfig().algorithm(SearchConfig.Algorithm.NEGAMAX).depth(3),
                pst, null);
        SearchResult alphaBeta = search(MIDDLEGAME, new SearchConfig().depth(3), pst, null);
        assertEquals(minimax.score, negamax.score);
        assertEquals(minimax.score, alphaBeta.score);
        assertEquals(minimax.nodes, negamax.nodes);
        assertTrue(alphaBeta.nodes * 3 < minimax.nodes, () -> alphaBeta.nodes + " vs " + minimax.nodes);
    }

    @Test
    void mvvLvaOrderingCutsNodesWithoutChangingTheScore() {
        Evaluator pst = new PstEvaluator();
        SearchResult unordered = search(MIDDLEGAME, new SearchConfig().depth(4).ordering(SearchConfig.Ordering.NONE),
                pst, null);
        SearchResult ordered = search(MIDDLEGAME, new SearchConfig().depth(4).ordering(SearchConfig.Ordering.MVV_LVA),
                pst, null);
        assertEquals(unordered.score, ordered.score);
        assertTrue(ordered.nodes < unordered.nodes);
        Board board = Board.fromFen("4k3/8/8/3q4/2P5/8/8/3QK3 w - - 0 1");
        assertTrue(MoveOrdering.mvvLva(board, board.parseUci("c4d5")) > MoveOrdering.mvvLva(board, board.parseUci("d1d5")));
    }

    @Test
    void iterativeDeepeningReportsEveryDepthAndRespectsTime() {
        SearchResult result = search(MIDDLEGAME, new SearchConfig().iterativeDeepening(true).depth(4),
                new PstEvaluator(), null);
        assertEquals(4, result.iterations.size());
        assertEquals(4, result.depth);
        SearchResult timed = search(MIDDLEGAME, new SearchConfig().iterativeDeepening(true).depth(30).timeLimitMs(150),
                new PstEvaluator(), null);
        assertTrue(timed.depth >= 1 && timed.depth < 30);
        assertTrue(timed.timeMs < 2000, () -> "took " + timed.timeMs);
    }

    @Test
    void quiescenceSeesTheRecaptureBeyondTheHorizon() {
        String fen = "4k3/8/4p3/3p4/8/8/8/3QK3 w - - 0 1";
        SearchResult horizon = search(fen, new SearchConfig().depth(1), new MaterialEvaluator(), null);
        SearchResult quiet = search(fen, new SearchConfig().depth(1).quiescence(true), new MaterialEvaluator(), null);
        assertEquals("Qxd5", horizon.bestSan);
        assertNotEquals("Qxd5", quiet.bestSan);
        assertTrue(quiet.quiescenceNodes > 0);
    }

    @Test
    void transpositionTableSavesNodesAndRecordsBounds() {
        SearchConfig config = new SearchConfig().iterativeDeepening(true).depth(5).quiescence(true);
        SearchResult plain = search(MIDDLEGAME, config, new PstEvaluator(), null);
        TranspositionTable tt = new TranspositionTable(18);
        SearchResult cached = search(MIDDLEGAME, config, new PstEvaluator(), tt);
        assertTrue(cached.nodes < plain.nodes, () -> cached.nodes + " vs " + plain.nodes);
        assertTrue(cached.tt.hits > 0 && cached.tt.cutoffs > 0);
        assertTrue(cached.tt.exactStores > 0 && cached.tt.lowerStores > 0 && cached.tt.upperStores > 0);
        assertTrue(tt.used() > 0);
        SearchResult mate = search("6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1",
                new SearchConfig().iterativeDeepening(true).depth(4), new MaterialEvaluator(), new TranspositionTable(12));
        assertEquals("#1", SearchResult.format(mate.score));
    }

    @Test
    void historyAwareSearchScoresThreefoldRepetitionAsDraw() {
        Board board = Board.fromFen("7k/8/8/8/8/8/8/2Q3K1 w - - 0 1");
        String[] cycle = {"c1d1", "h8g8", "d1c1", "g8h8"};
        for (int i = 0; i < 2; i++) {
            for (String move : cycle) board.makeMove(board.parseUci(move));
        }
        board.makeMove(board.parseUci("c1d1"));
        board.makeMove(board.parseUci("h8g8"));
        int repeat = board.parseUci("d1c1");
        SearchConfig config = new SearchConfig().depth(2).historyAware(true);
        SearchResult aware = new Search(config, new MaterialEvaluator(), null).run(board);
        assertEquals(0, rootScore(aware, repeat));
        assertNotEquals(repeat, aware.bestMove);
        assertTrue(aware.score > 800);
        assertTrue(aware.repetitionDraws > 0);
        SearchResult naive = new Search(new SearchConfig().depth(2), new MaterialEvaluator(), null).run(board);
        assertEquals(900, rootScore(naive, repeat));
    }

    @Test
    void historyAwareSearchKnowsTheFiftyMoveRule() {
        String fen = "7k/8/8/8/8/8/8/2Q3K1 w - - 99 80";
        SearchResult aware = search(fen, new SearchConfig().depth(3).historyAware(true), new MaterialEvaluator(),
                new TranspositionTable(12));
        assertEquals(0, aware.score);
        assertTrue(aware.fiftyMoveDraws > 0);
        SearchResult naive = search(fen, new SearchConfig().depth(3), new MaterialEvaluator(), null);
        assertEquals(900, naive.score);
    }

    @Test
    void recordsSearchTreeWithPrunedBranches() {
        SearchResult result = search(MIDDLEGAME, new SearchConfig().depth(3).treePlies(2), new PstEvaluator(), null);
        assertEquals(result.rootMoves.size(), result.tree.children.size());
        assertTrue(result.tree.children.stream().anyMatch(n -> n.best));
        assertTrue(result.tree.children.stream().flatMap(n -> n.children.stream())
                .anyMatch(n -> n.kind == SearchResult.TreeNode.Kind.PRUNED));
    }

    @Test
    void noLegalMovesGivesNoMove() {
        SearchResult result = search("7k/6Q1/6K1/8/8/8/8/8 b - - 0 1", new SearchConfig(), new MaterialEvaluator(), null);
        assertEquals(Move.NONE, result.bestMove);
        assertEquals(-Search.MATE, result.score);
    }

    @Test
    void randomAndMaterialEnginesPlayLegalSensibleMoves() {
        Board board = Board.startPosition();
        RandomEngine.Result random = new RandomEngine(3).choose(board);
        assertTrue(board.isLegal(random.move()));
        assertEquals(20, random.legalMoves().size());
        assertEquals(random.move(), new RandomEngine(3).choose(board).move());
        Board hanging = Board.fromFen("4k3/8/8/3q4/8/8/8/3RK3 w - - 0 1");
        assertEquals("Rxd5", new MaterialEngine(true, 1).choose(hanging).san());
        Board defended = Board.fromFen("4k3/8/4p3/3p4/8/8/8/3QK3 w - - 0 1");
        MaterialEngine.Result careful = new MaterialEngine(true, 1).choose(defended);
        assertNotEquals("Qxd5", careful.san());
        assertEquals(-800, careful.options().stream().filter(o -> o.san().equals("Qxd5")).findFirst().orElseThrow().net());
        assertTrue(new MaterialEngine(false, 1).choose(defended).options().getFirst().san().equals("Qxd5"));
    }

    @Test
    void exactRootScoresRevealDrawsHiddenBehindUpperBounds() {
        Board board = Board.fromFen("7k/8/8/8/8/8/8/2Q3K1 w - - 0 1");
        for (String move : new String[] {"c1d1", "h8g8", "d1c1", "g8h8", "c1d1", "h8g8"}) {
            board.makeMove(board.parseUci(move));
        }
        int repeat = board.parseUci("d1c1");
        SearchConfig config = new SearchConfig().iterativeDeepening(true).depth(4).quiescence(true).historyAware(true);
        SearchResult bounded = new Search(config, new PstEvaluator(), new TranspositionTable(14)).run(board);
        SearchResult exact = new Search(config.exactRootScores(true), new PstEvaluator(), new TranspositionTable(14))
                .run(board);
        assertEquals(0, rootScore(exact, repeat));
        assertTrue(exact.rootMoves.stream().allMatch(SearchResult.RootMove::exact));
        assertEquals(bounded.score, exact.score);
    }

    private static int rootScore(SearchResult result, int move) {
        return result.rootMoves.stream().filter(r -> r.move() == move).findFirst().orElseThrow().score();
    }

    @Test
    void nullMovePruningIsOptInAndPrunesWithoutMutatingThePosition() {
        Board board = Board.fromFen(MIDDLEGAME);
        String fen = board.toFen();
        SearchConfig base = new SearchConfig().depth(5).iterativeDeepening(true).principalVariationSearch(true);
        SearchResult plain = new Search(base, new PstEvaluator(), null).run(board);
        SearchResult pruned = new Search(base.nullMovePruning(true), new PstEvaluator(), null).run(board);
        assertEquals(0, plain.nullMoveAttempts);
        assertTrue(pruned.nullMoveAttempts > 0);
        assertTrue(pruned.nullMoveCutoffs > 0);
        assertTrue(pruned.nullMoveNodes > 0);
        assertTrue(pruned.nodes < plain.nodes, () -> pruned.nodes + " vs " + plain.nodes);
        assertEquals(plain.score, pruned.score);
        assertTrue(board.isLegal(pruned.bestMove));
        assertEquals(fen, board.toFen());
    }

    @Test
    void nullMoveAvoidsPawnEndgamesAndNearFiftyMoveRule() {
        String pawnEndgame = "8/8/8/8/2k5/2p5/2K5/8 w - - 0 1";
        SearchResult pawns = search(pawnEndgame, new SearchConfig().depth(5).nullMovePruning(true),
                new PstEvaluator(), null);
        assertEquals(0, pawns.nullMoveAttempts);
        assertEquals(search(pawnEndgame, new SearchConfig().depth(5), new PstEvaluator(), null).score, pawns.score);
        String fifty = "7k/8/8/8/8/8/8/2Q3K1 w - - 98 80";
        SearchResult clock = search(fifty, new SearchConfig().depth(4).historyAware(true).nullMovePruning(true),
                new MaterialEvaluator(), new TranspositionTable(12));
        assertEquals(0, clock.nullMoveAttempts);
        assertEquals(search(fifty, new SearchConfig().depth(4).historyAware(true),
                new MaterialEvaluator(), new TranspositionTable(12)).score, clock.score);
    }

    @Test
    void nullMoveWorksWithTranspositionsQuiescenceAndIncrementalNnue() {
        Board position = Board.fromFen("4k2r/pp6/8/8/8/8/PP6/R3K3 w Qk - 0 1");
        long key = position.key();
        SearchConfig config = new SearchConfig().depth(5).iterativeDeepening(true)
                .principalVariationSearch(true).quiescence(true).historyAware(true).nullMovePruning(true);
        NnueEvaluator evaluator = new NnueEvaluator(new NnueNetwork(16, 5));
        SearchResult result = new Search(config, evaluator, new TranspositionTable(16)).run(position);
        assertTrue(result.nullMoveAttempts > 0);
        assertTrue(position.isLegal(result.bestMove));
        assertEquals(evaluator.fullEvaluation(position), evaluator.evaluate(position), 2);
        assertEquals(key, position.key());
        Board replay = position.copy();
        for (int move : result.pv) {
            assertTrue(replay.isLegal(move), Move.toUci(move));
            replay.makeMove(move);
        }
    }

    @Test
    void pvsAndAspirationPreserveAlphaBetaScoresAndLegalPrincipalVariations() {
        for (String fen : new String[] {MIDDLEGAME, Board.fromFen(MIDDLEGAME).mirrored().toFen()}) {
            SearchResult baseline = search(fen, new SearchConfig().depth(4).iterativeDeepening(true)
                    .killerMoves(true).historyHeuristic(true), new PstEvaluator(), null);
            for (boolean pvs : new boolean[] {false, true}) {
                for (boolean aspiration : new boolean[] {false, true}) {
                    SearchResult result = search(fen, new SearchConfig().depth(4).iterativeDeepening(true)
                            .killerMoves(true).historyHeuristic(true).principalVariationSearch(pvs)
                            .aspirationWindows(aspiration), new PstEvaluator(), null);
                    assertEquals(baseline.score, result.score, "PVS=" + pvs + " aspiration=" + aspiration);
                    assertEquals(4, result.depth);
                    assertTrue(Board.fromFen(fen).isLegal(result.bestMove));
                    assertEquals(result.bestMove, result.pv[0]);
                    Board replay = Board.fromFen(fen);
                    for (int move : result.pv) {
                        assertTrue(replay.isLegal(move), Move.toUci(move) + " in " + result.pvSan);
                        replay.makeMove(move);
                    }
                    if (pvs) assertTrue(result.scoutSearches > 0);
                    else assertEquals(0, result.scoutSearches);
                }
            }
        }
    }

    @Test
    void narrowAspirationWindowsWidenOnBothBoundsUntilIterationsAreExact() {
        SearchResult result = search(MIDDLEGAME, new SearchConfig().depth(4).iterativeDeepening(true)
                .principalVariationSearch(true).aspirationWindows(true).aspirationWindow(1),
                new PstEvaluator(), null);
        SearchResult baseline = search(MIDDLEGAME, new SearchConfig().depth(4).iterativeDeepening(true),
                new PstEvaluator(), null);
        assertEquals(baseline.score, result.score);
        assertTrue(result.aspirationFailLows > 0 && result.aspirationFailHighs > 0);
        assertTrue(result.pvsResearches > 0);
        assertTrue(result.windows.size() > result.iterations.size());
        for (SearchResult.Iteration iteration : result.iterations) {
            SearchResult.WindowAttempt last = result.windows.stream().filter(w -> w.depth() == iteration.depth())
                    .reduce((a, b) -> b).orElseThrow();
            assertFalse(last.aborted());
            assertTrue(last.score() > last.alpha() && last.score() < last.beta());
            assertEquals(iteration.score(), last.score());
        }
        assertThrows(IllegalArgumentException.class, () -> new SearchConfig().aspirationWindow(0));
    }

    @Test
    void exactRootScoresBypassRootScoutsAndAspirationButKeepInternalPvs() {
        SearchConfig config = new SearchConfig().depth(3).iterativeDeepening(true).exactRootScores(true);
        SearchResult baseline = search(MIDDLEGAME, config, new PstEvaluator(), null);
        SearchResult result = search(MIDDLEGAME, config.principalVariationSearch(true)
                .aspirationWindows(true).aspirationWindow(1), new PstEvaluator(), null);
        assertEquals(baseline.score, result.score);
        for (SearchResult.RootMove move : result.rootMoves) {
            assertTrue(move.exact());
            assertEquals(rootScore(baseline, move.move()), move.score(), move.san());
        }
        assertEquals(0, result.aspirationFailLows + result.aspirationFailHighs);
        assertTrue(result.windows.stream().allMatch(w -> w.alpha() == -Search.INF && w.beta() == Search.INF));
        assertTrue(result.scoutSearches > 0);
    }

    @Test
    void stoppingAnAspirationRetryKeepsTheLastCompleteIteration() {
        Board board = Board.fromFen("4k3/8/4p3/3p4/8/8/8/3QK3 w - - 0 1");
        SearchResult first = new Search(new SearchConfig().depth(1), new MaterialEvaluator(), null).run(board);
        AtomicBoolean stop = new AtomicBoolean();
        SearchResult result = new Search(new SearchConfig().depth(8).iterativeDeepening(true)
                .principalVariationSearch(true).aspirationWindows(true).aspirationWindow(1),
                new MaterialEvaluator(), null).run(board, stop::get, iteration -> stop.set(true));
        assertTrue(result.aborted);
        assertEquals(1, result.depth);
        assertEquals(1, result.iterations.size());
        assertEquals(first.score, result.score);
        assertEquals(first.bestMove, result.bestMove);
        assertTrue(result.aspirationFailLows > 0);
    }

    @Test
    void pvsAndAspirationWorkWithTranspositionsQuiescenceDrawsAndMates() {
        for (String fen : new String[] {MIDDLEGAME, "7k/8/8/8/8/8/8/2Q3K1 w - - 99 80",
                "6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1", "7k/6Q1/6K1/8/8/8/8/8 b - - 0 1"}) {
            SearchConfig config = new SearchConfig().depth(4).iterativeDeepening(true).quiescence(true)
                    .historyAware(true).killerMoves(true).historyHeuristic(true);
            SearchResult baseline = search(fen, config, new PstEvaluator(), new TranspositionTable(16));
            SearchResult result = search(fen, config.principalVariationSearch(true).aspirationWindows(true)
                    .aspirationWindow(1), new PstEvaluator(), new TranspositionTable(16));
            assertEquals(baseline.score, result.score, fen);
            if (result.bestMove != Move.NONE) assertTrue(Board.fromFen(fen).isLegal(result.bestMove));
        }
    }

    @Test
    void quietOrderingSwitchesPreserveSearchScoresForEitherSide() {
        for (String fen : new String[] {
                MIDDLEGAME,
                Board.fromFen(MIDDLEGAME).mirrored().toFen(),
                "4k3/8/8/8/8/8/3r4/4K3 w - - 0 1"}) {
            SearchResult baseline = search(fen, new SearchConfig().depth(4), new PstEvaluator(), null);
            for (boolean killers : new boolean[] {false, true}) {
                for (boolean history : new boolean[] {false, true}) {
                    SearchResult result = search(fen, new SearchConfig().depth(4).killerMoves(killers)
                            .historyHeuristic(history), new PstEvaluator(), null);
                    assertEquals(baseline.score, result.score, fen + " killers=" + killers + " history=" + history);
                    assertTrue(Board.fromFen(fen).isLegal(result.bestMove));
                    if (!killers) assertTrue(result.killers.isEmpty());
                    if (!history) assertTrue(result.history.isEmpty());
                }
            }
        }
    }

    @Test
    void quietOrderingLearnsAcrossIterationsAndReducesNodesOnMiddlegame() {
        SearchResult baseline = search(MIDDLEGAME, new SearchConfig().depth(5).iterativeDeepening(true),
                new PstEvaluator(), null);
        SearchResult learned = search(MIDDLEGAME, new SearchConfig().depth(5).iterativeDeepening(true)
                .killerMoves(true).historyHeuristic(true), new PstEvaluator(), null);
        assertEquals(baseline.score, learned.score);
        assertTrue(learned.nodes < baseline.nodes, () -> learned.nodes + " vs " + baseline.nodes);
        assertTrue(learned.quietCutoffs > 0);
        assertTrue(learned.killerCutoffs > 0 && learned.historyCutoffs > 0);
        assertFalse(learned.killers.isEmpty());
        assertFalse(learned.history.isEmpty());
        SearchResult fresh = search(MIDDLEGAME, new SearchConfig().depth(5).iterativeDeepening(true)
                .killerMoves(true).historyHeuristic(true), new PstEvaluator(), null);
        assertEquals(learned.nodes, fresh.nodes, "Each search must start with fresh heuristic tables");
        assertEquals(learned.killers, fresh.killers);
        assertEquals(learned.history, fresh.history);
    }

    @Test
    void movesAreSearchedOnlyWhenLegal() {
        Board board = Board.fromFen("4k3/8/8/8/8/8/3r4/4K3 w - - 0 1");
        MoveList legal = board.legalMoves();
        SearchResult result = new Search(new SearchConfig().depth(2), new MaterialEvaluator(), null).run(board);
        assertEquals(legal.size(), result.rootMoves.size());
        assertEquals(Piece.KING, Piece.type(board.piece(Move.from(result.bestMove))));
    }
}
