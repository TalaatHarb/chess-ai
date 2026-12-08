package net.talaatharb.chess.engine;

import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Piece;

/** Material plus middlegame piece-square bonuses. */
public final class PstEvaluator implements Evaluator {
    /** White's positional (PST-only) score minus black's. */
    public static int positional(Board board) {
        int score = 0;
        for (int square = 0; square < 64; square++) {
            int piece = board.piece(square);
            if (piece != Piece.EMPTY) {
                int value = PieceSquareTables.mg(piece, square);
                score += Piece.color(piece) == Piece.WHITE ? value : -value;
            }
        }
        return score;
    }

    @Override
    public int evaluate(Board board) {
        int score = 0;
        for (int square = 0; square < 64; square++) {
            int piece = board.piece(square);
            if (piece != Piece.EMPTY) {
                int value = MaterialEvaluator.value(piece) + PieceSquareTables.mg(piece, square);
                score += Piece.color(piece) == Piece.WHITE ? value : -value;
            }
        }
        return Evaluator.fromWhite(board, score);
    }

    @Override
    public String name() {
        return "Material + PST";
    }
}
