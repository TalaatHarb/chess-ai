package net.talaatharb.chess.engine;

import static org.junit.jupiter.api.Assertions.*;

import java.util.SplittableRandom;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.MoveList;
import org.junit.jupiter.api.Test;

class EvaluationTest {
    private static final String[] POSITIONS = {
            Board.START_FEN,
            "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1",
            "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1",
            "r1bqkb1r/pppp1ppp/2n2n2/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R b KQkq - 4 4"};

    @Test
    void evaluationsAreColourSymmetric() {
        Evaluator[] evaluators = {new MaterialEvaluator(), new PstEvaluator(), new TaperedEvaluator()};
        for (String fen : POSITIONS) {
            Board board = Board.fromFen(fen);
            for (Evaluator evaluator : evaluators) {
                assertEquals(evaluator.evaluate(board), evaluator.evaluate(board.mirrored()), evaluator.name() + " " + fen);
            }
        }
        assertEquals(0, new TaperedEvaluator().evaluate(Board.startPosition()));
    }

    @Test
    void phaseTapersFromMiddlegameToEndgame() {
        assertEquals(TaperedEvaluator.MAX_PHASE, TaperedEvaluator.phase(Board.startPosition()));
        assertEquals(0, TaperedEvaluator.phase(Board.fromFen("4k3/4p3/8/8/8/8/4P3/4K3 w - - 0 1")));
        Board endgame = Board.fromFen("4k3/8/8/8/8/8/8/4K3 w - - 0 1");
        TaperedEvaluator.Breakdown breakdown = new TaperedEvaluator().breakdown(endgame);
        assertEquals(breakdown.eg()[TaperedEvaluator.PIECE_SQUARE], breakdown.tapered(TaperedEvaluator.PIECE_SQUARE));
    }

    @Test
    void heuristicTermsRewardGoodStructure() {
        TaperedEvaluator evaluator = new TaperedEvaluator();
        Board passed = Board.fromFen("4k3/8/8/3P4/8/8/8/4K3 w - - 0 1");
        assertTrue(TaperedEvaluator.isPassed(passed, 35, 0));
        Board doubled = Board.fromFen("4k3/8/8/8/3P4/3P4/8/4K3 w - - 0 1");
        assertTrue(evaluator.breakdown(doubled).eg()[TaperedEvaluator.PAWN_STRUCTURE]
                < evaluator.breakdown(Board.fromFen("4k3/8/8/8/3P4/4P3/8/4K3 w - - 0 1")).eg()[TaperedEvaluator.PAWN_STRUCTURE]);
        Board sheltered = Board.fromFen("6k1/5ppp/8/8/8/8/5PPP/6K1 w - - 0 1");
        Board exposed = Board.fromFen("6k1/5ppp/8/8/8/5PPP/8/6K1 w - - 0 1");
        assertTrue(evaluator.breakdown(sheltered).mg()[TaperedEvaluator.KING_SAFETY]
                > evaluator.breakdown(exposed).mg()[TaperedEvaluator.KING_SAFETY]);
        TaperedEvaluator noKingSafety = new TaperedEvaluator(new TaperedEvaluator.Weights(100, 100, 0));
        assertEquals(0, noKingSafety.breakdown(exposed).mg()[TaperedEvaluator.KING_SAFETY]);
    }

    @Test
    void nnueIncrementalAccumulatorMatchesFullRefresh() {
        NnueNetwork network = new NnueNetwork(16, 5);
        NnueEvaluator evaluator = new NnueEvaluator(network);
        SplittableRandom random = new SplittableRandom(11);
        Board board = Board.startPosition();
        evaluator.reset(board);
        int made = 0;
        for (int ply = 0; ply < 60; ply++) {
            MoveList moves = board.legalMoves();
            if (moves.size() == 0) break;
            board.makeMove(moves.get(random.nextInt(moves.size())));
            evaluator.afterMake(board);
            made++;
            assertEquals(evaluator.fullEvaluation(board), evaluator.evaluate(board), 2, board::toFen);
        }
        assertEquals(1, evaluator.refreshes(), "Only the initial refresh should be needed");
        for (int i = 0; i < made; i++) {
            board.unmakeMove();
            evaluator.afterUnmake();
        }
        assertEquals(evaluator.fullEvaluation(board), evaluator.evaluate(board), 2);
        assertEquals(1, evaluator.refreshes());
    }

    @Test
    void nnueAccumulatorSurvivesSyntheticPassAndFurtherMoves() {
        Board board = Board.startPosition();
        NnueEvaluator evaluator = new NnueEvaluator(new NnueNetwork(16, 5));
        evaluator.reset(board);
        Board passed = board.nullMovePosition();
        evaluator.afterMake(passed);
        assertEquals(evaluator.fullEvaluation(passed), evaluator.evaluate(passed), 2);
        passed.makeMove(passed.parseUci("e7e5"));
        evaluator.afterMake(passed);
        assertEquals(evaluator.fullEvaluation(passed), evaluator.evaluate(passed), 2);
        passed.unmakeMove();
        evaluator.afterUnmake();
        evaluator.afterUnmake();
        assertEquals(evaluator.fullEvaluation(board), evaluator.evaluate(board), 2);
    }

    @Test
    void nnueTrainingLearnsFromTheTeacher() {
        NnueTrainer.Result result = NnueTrainer.train(new NnueTrainer.Config(16, 1500, 4, 0.6, 3),
                new TaperedEvaluator(), () -> false, null);
        assertEquals(4, result.epochs().size());
        double first = result.epochs().getFirst().validationLoss();
        double last = result.epochs().getLast().validationLoss();
        assertTrue(last < result.baselineLoss(), () -> last + " vs baseline " + result.baselineLoss());
        assertTrue(last <= first * 1.05);
        SearchResult search = new Search(new SearchConfig().depth(3).quiescence(true),
                new NnueEvaluator(result.network()), null).run(Board.startPosition());
        assertTrue(Board.startPosition().isLegal(search.bestMove));
    }
}
