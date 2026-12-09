package net.talaatharb.chess.engine;

import static org.junit.jupiter.api.Assertions.*;

import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.core.MoveList;
import net.talaatharb.chess.core.Piece;
import net.talaatharb.chess.core.San;
import org.junit.jupiter.api.Test;

class SearchRefinementsTest {
    private static final String MIDDLE = "r1bqkb1r/pppp1ppp/2n2n2/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4";

    private static SearchResult search(String fen, SearchConfig config) {
        Board board = Board.fromFen(fen);
        SearchResult result = new Search(config, new PstEvaluator(), null).run(board);
        assertEquals(fen, board.toFen());
        if (result.bestMove != Move.NONE) assertTrue(board.isLegal(result.bestMove));
        for (int move : result.pv) {
            assertTrue(board.isLegal(move), () -> Move.toUci(move) + " in " + board.toFen());
            board.makeMove(move);
        }
        return result;
    }

    @Test
    void lmrReducesLateQuietMovesAndResearchesImprovements() {
        SearchResult result = search(MIDDLE, new SearchConfig().depth(5).principalVariationSearch(true)
                .lateMoveReductions(true).treePlies(3));
        assertTrue(result.reductions > 0);
        assertTrue(result.reductionResearches > 0);
        assertEquals(0, search(MIDDLE, new SearchConfig().depth(2).lateMoveReductions(true)).reductions);
        assertQuietMarks(result.tree, Board.fromFen(MIDDLE));
    }

    private static void assertQuietMarks(SearchResult.TreeNode node, Board position) {
        if (!node.children.isEmpty()) {
            assertFalse(node.children.getFirst().reduced);
            assertNotEquals(SearchResult.TreeNode.Kind.FUTILITY, node.children.getFirst().kind);
        }
        MoveList legal = position.legalMoves();
        for (SearchResult.TreeNode child : node.children) {
            int move = Move.NONE;
            for (int i = 0; i < legal.size(); i++) {
                if (San.of(position, legal.get(i)).equals(child.san)) { move = legal.get(i); break; }
            }
            assertNotEquals(Move.NONE, move, child.san);
            boolean selective = child.reduced || child.kind == SearchResult.TreeNode.Kind.FUTILITY;
            if (selective) {
                assertFalse(position.inCheck(), "Never reduce or skip evasions");
                assertFalse(Move.isTactical(move), child.san);
            }
            position.makeMove(move);
            if (selective) assertFalse(position.inCheck(), "Never reduce or skip checking moves");
            assertQuietMarks(child, position);
            position.unmakeMove();
        }
    }

    @Test
    void futilitySkipsQuietMovesButPreservesTerminalPositionsAndMateWindows() {
        SearchConfig config = new SearchConfig().depth(4).principalVariationSearch(true)
                .futilityPruning(true).treePlies(3);
        SearchResult result = search(MIDDLE, config);
        assertTrue(result.futilitySkips > 0);
        assertQuietMarks(result.tree, Board.fromFen(MIDDLE));
        SearchResult mated = search("7k/6Q1/6K1/8/8/8/8/8 b - - 0 1", config);
        assertEquals(-Search.MATE, mated.score);
        assertEquals(Move.NONE, mated.bestMove);
        SearchResult stalemate = search("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1", config);
        assertEquals(0, stalemate.score);
        assertEquals(Move.NONE, stalemate.bestMove);
        SearchResult mate = search("6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1", config);
        assertEquals(Search.MATE - 1, mate.score);
    }

    @Test
    void seeOrderingIsNonSelectiveAndFilteringSkipsLosingCaptures() {
        SearchConfig config = new SearchConfig().depth(3).quiescence(true);
        SearchResult baseline = search(MIDDLE, config);
        SearchResult ordered = search(MIDDLE, config.copy().seeOrdering(true));
        assertEquals(baseline.score, ordered.score);
        assertTrue(ordered.seeEvaluations > 0);
        SearchResult filtered = search(MIDDLE, config.copy().seeOrdering(true).seePruning(true));
        assertTrue(filtered.seeSkips > 0);
        assertTrue(filtered.quiescenceNodes > 0);
    }

    @Test
    void checkExtensionsSeeMateAtTheHorizonAndRemainBounded() {
        String fen = "6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1";
        SearchResult horizon = search(fen, new SearchConfig().depth(1));
        assertFalse(SearchResult.isMate(horizon.score));
        SearchResult extended = search(fen, new SearchConfig().depth(1).checkExtensions(true));
        assertEquals(Search.MATE - 1, extended.score);
        assertTrue(extended.checkExtensions > 0);
        SearchResult checks = search("4k3/8/8/8/8/8/8/4R1K1 b - - 0 1",
                new SearchConfig().depth(2).checkExtensions(true));
        assertTrue(checks.checkExtensions > 0);
        assertTrue(checks.selectiveDepth <= 4, () -> "depth " + checks.selectiveDepth);
    }

    @Test
    void seeFilteringStillSearchesLosingChecksAndCheckEvasions() {
        assertProtectedCapture("3kb3/3p3p/8/8/8/8/8/3RK3 b - - 0 1",
                "h7h6", "d1d7", Piece.ROOK);
        assertProtectedCapture("7k/7p/8/5p2/5r2/3Q4/8/4K3 b - - 0 1",
                "f4e4", "d3e4", Piece.QUEEN);
        assertProtectedCapture("1r5k/P6p/8/8/8/8/8/6K1 b - - 0 1",
                "h7h6", "a7a8q", Piece.QUEEN);
    }

    private static void assertProtectedCapture(String fen, String rootMove, String capture, int piece) {
        Board board = Board.fromFen(fen);
        Board child = board.copy();
        child.makeMove(child.parseUci(rootMove));
        int move = child.parseUci(capture);
        assertTrue(StaticExchange.evaluate(child, move) < 0);
        int[] observed = {0};
        Evaluator evaluator = new Evaluator() {
            public int evaluate(Board position) { return new MaterialEvaluator().evaluate(position); }
            public String name() { return "Capture observer"; }
            public void afterMake(Board position) {
                if (position.piece(Move.to(move)) == Piece.make(Piece.WHITE, piece)) observed[0]++;
            }
        };
        SearchResult result = new Search(new SearchConfig().depth(1).exactRootScores(true).quiescence(true)
                .seePruning(true), evaluator, null).run(board);
        assertTrue(observed[0] > 0, "Protected losing capture must reach the evaluator");
        assertTrue(board.isLegal(result.bestMove));
    }

    @Test
    void mateDistancePruningPreservesScoresWithPvsAspirationAndExactRoots() {
        for (boolean exact : new boolean[] {false, true}) {
            SearchConfig config = new SearchConfig().depth(4).iterativeDeepening(true)
                    .principalVariationSearch(true).aspirationWindows(true).exactRootScores(exact);
            for (String fen : new String[] {MIDDLE, "6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1"}) {
                SearchResult baseline = search(fen, config);
                SearchResult bounded = search(fen, config.copy().mateDistancePruning(true));
                assertEquals(baseline.score, bounded.score);
                if (exact) {
                    for (SearchResult.RootMove move : baseline.rootMoves) {
                        assertEquals(move.score(), bounded.rootMoves.stream()
                                .filter(other -> other.move() == move.move()).findFirst().orElseThrow().score());
                    }
                }
            }
        }
        Board mate = Board.fromFen("6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1");
        SearchConfig config = new SearchConfig().depth(4).iterativeDeepening(true).quiescence(true)
                .principalVariationSearch(true).mateDistancePruning(true);
        SearchResult cached = new Search(config, new MaterialEvaluator(), new TranspositionTable(12)).run(mate);
        assertEquals(Search.MATE - 1, cached.score);
        assertTrue(cached.mateDistanceCutoffs > 0);
    }
}
