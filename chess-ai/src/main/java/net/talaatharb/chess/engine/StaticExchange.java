package net.talaatharb.chess.engine;

import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.core.MoveList;
import net.talaatharb.chess.core.Piece;

/** Legal least-valuable-attacker exchange sequence on one square, with optional recaptures. */
public final class StaticExchange {
    private StaticExchange() {}

    public static int value(int type) {
        return switch (type) {
            case Piece.PAWN -> 100;
            case Piece.KNIGHT, Piece.BISHOP -> 300;
            case Piece.ROOK -> 500;
            case Piece.QUEEN -> 900;
            case Piece.KING -> 20_000;
            default -> 0;
        };
    }

    public static int evaluate(Board position, int move) {
        if (!position.isLegal(move)) throw new IllegalArgumentException("SEE requires a legal move");
        Board board = position.copy();
        int gain = gain(board, move);
        board.makeMove(move);
        return gain - recapture(board, Move.to(move));
    }

    private static int gain(Board board, int move) {
        int victim = Move.isEnPassant(move) ? Piece.PAWN : Piece.type(board.piece(Move.to(move)));
        return (Move.isCapture(move) ? value(victim) : 0)
                + (Move.promotion(move) == 0 ? 0 : value(Move.promotion(move)) - value(Piece.PAWN));
    }

    private static int recapture(Board board, int target) {
        MoveList moves = board.legalMoves();
        int best = Move.NONE;
        int cheapest = Integer.MAX_VALUE;
        for (int i = 0; i < moves.size(); i++) {
            int move = moves.get(i);
            if (!Move.isCapture(move) || Move.to(move) != target) continue;
            int attacker = value(Piece.type(board.piece(Move.from(move))));
            if (attacker < cheapest) {
                cheapest = attacker;
                best = move;
            }
        }
        if (best == Move.NONE) return 0;
        int gain = gain(board, best);
        board.makeMove(best);
        int result = Math.max(0, gain - recapture(board, target));
        board.unmakeMove();
        return result;
    }
}
