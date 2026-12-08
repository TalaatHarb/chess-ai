package net.talaatharb.chess.engine;

import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.core.MoveList;
import net.talaatharb.chess.core.Piece;

/** Move-ordering heuristics shared by the search and the visualizations. */
public final class MoveOrdering {
    private MoveOrdering() {}

    /**
     * Most Valuable Victim - Least Valuable Attacker: captures of big pieces by small pieces first,
     * then promotions; quiet moves score 0.
     */
    public static int mvvLva(Board board, int move) {
        int score = 0;
        if (Move.isCapture(move)) {
            int victim = Move.isEnPassant(move) ? Piece.PAWN : Piece.type(board.piece(Move.to(move)));
            int attacker = Piece.type(board.piece(Move.from(move)));
            score = 10_000 + victim * 100 - attacker;
        }
        if (Move.promotion(move) == Piece.QUEEN) {
            score += 9_000;
        } else if (Move.promotion(move) != 0) {
            score += 100;
        }
        return score;
    }

    public static int score(Board board, int move, SearchConfig.Ordering ordering) {
        return switch (ordering) {
            case NONE -> 0;
            case CAPTURES_FIRST -> Move.isTactical(move) ? 1 : 0;
            case MVV_LVA -> mvvLva(board, move);
        };
    }

    /** Scores every move then sorts (stable), so equal scores keep generation order. */
    public static void sort(Board board, MoveList moves, SearchConfig.Ordering ordering) {
        for (int i = 0; i < moves.size(); i++) {
            moves.setScore(i, score(board, moves.get(i), ordering));
        }
        for (int i = 0; i < moves.size(); i++) {
            moves.pickBest(i);
        }
    }
}
