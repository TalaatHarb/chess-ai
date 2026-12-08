package net.talaatharb.chess.engine;

import static org.junit.jupiter.api.Assertions.*;

import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.core.Piece;
import org.junit.jupiter.api.Test;

class QuietMoveHeuristicsTest {
    @Test
    void killersAreTwoDistinctRecentQuietRefutationsScopedByPly() {
        Board board = Board.startPosition();
        int first = board.parseUci("e2e4");
        int second = board.parseUci("d2d4");
        int third = board.parseUci("g1f3");
        QuietMoveHeuristics heuristics = new QuietMoveHeuristics(true, false);
        heuristics.recordCutoff(Piece.WHITE, first, 4, 3);
        heuristics.recordCutoff(Piece.WHITE, first, 4, 3);
        assertEquals(Move.NONE, heuristics.killerSnapshot().getFirst().second());
        heuristics.recordCutoff(Piece.WHITE, second, 4, 3);
        assertTrue(heuristics.score(board, second, SearchConfig.Ordering.MVV_LVA, 3)
                > heuristics.score(board, first, SearchConfig.Ordering.MVV_LVA, 3));
        heuristics.recordCutoff(Piece.WHITE, first, 4, 3);
        assertEquals(second, heuristics.killerSnapshot().getFirst().second());
        heuristics.recordCutoff(Piece.WHITE, third, 4, 3);
        assertFalse(heuristics.isKiller(3, second));
        assertFalse(heuristics.isKiller(2, third));
        assertTrue(heuristics.isKiller(3, first));
    }

    @Test
    void historyRewardsDepthAndSeparatesColoursWithoutOverflowOrOutrankingTactics() {
        Board board = Board.fromFen("4k3/8/8/3q4/2P5/8/8/3QK3 w - - 0 1");
        int shallow = board.parseUci("d1c1");
        int deep = board.parseUci("d1b1");
        int capture = board.parseUci("c4d5");
        QuietMoveHeuristics heuristics = new QuietMoveHeuristics(true, true);
        heuristics.recordCutoff(Piece.WHITE, shallow, 1, 2);
        heuristics.recordCutoff(Piece.WHITE, deep, 4, 2);
        assertTrue(heuristics.historyScore(Piece.WHITE, deep) > heuristics.historyScore(Piece.WHITE, shallow));
        assertEquals(0, heuristics.historyScore(Piece.BLACK, deep));
        for (int i = 0; i < 100_000; i++) {
            heuristics.recordCutoff(Piece.WHITE, deep, 64, 2);
        }
        assertTrue(heuristics.historyScore(Piece.WHITE, deep) > 0);
        assertTrue(heuristics.historyScore(Piece.WHITE, deep) <= 16_384);
        assertTrue(heuristics.score(board, capture, SearchConfig.Ordering.MVV_LVA, 2)
                > heuristics.score(board, deep, SearchConfig.Ordering.MVV_LVA, 2));
    }

    @Test
    void capturesEnPassantAndPromotionsDoNotTrainQuietHeuristics() {
        QuietMoveHeuristics heuristics = new QuietMoveHeuristics(true, true);
        for (int move : new int[] {
                Move.of(0, 8, 0, Move.CAPTURE),
                Move.of(32, 41, 0, Move.CAPTURE | Move.EN_PASSANT),
                Move.of(48, 56, Piece.QUEEN, 0),
                Move.of(48, 57, Piece.KNIGHT, Move.CAPTURE)}) {
            heuristics.recordCutoff(Piece.WHITE, move, 5, 2);
        }
        assertTrue(heuristics.killerSnapshot().isEmpty());
        assertTrue(heuristics.historySnapshot().isEmpty());
    }
}
