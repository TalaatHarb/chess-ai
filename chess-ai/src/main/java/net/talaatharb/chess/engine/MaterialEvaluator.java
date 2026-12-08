package net.talaatharb.chess.engine;

import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Piece;

/** Classical material count: pawn 1, knight 3, bishop 3, rook 5, queen 9 (in centipawns). */
public final class MaterialEvaluator implements Evaluator {
    public static final int[] VALUES = {0, 100, 300, 300, 500, 900, 0};

    public static int value(int piece) {
        return VALUES[Piece.type(piece)];
    }

    /** White material minus black material. */
    public static int balance(Board board) {
        int score = 0;
        for (int square = 0; square < 64; square++) {
            int piece = board.piece(square);
            if (piece != Piece.EMPTY) {
                score += Piece.color(piece) == Piece.WHITE ? value(piece) : -value(piece);
            }
        }
        return score;
    }

    public static int total(Board board, int color) {
        int score = 0;
        for (int square = 0; square < 64; square++) {
            int piece = board.piece(square);
            if (piece != Piece.EMPTY && Piece.color(piece) == color) {
                score += value(piece);
            }
        }
        return score;
    }

    @Override
    public int evaluate(Board board) {
        return Evaluator.fromWhite(board, balance(board));
    }

    @Override
    public String name() {
        return "Material";
    }
}
