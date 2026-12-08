package net.talaatharb.chess.engine;

import net.talaatharb.chess.core.Board;

/** Static evaluation in centipawns from the side to move's point of view. */
public interface Evaluator {
    int evaluate(Board board);

    String name();

    /** Called once at the start of a search with the root position. */
    default void reset(Board board) {}

    /** Called after every legal move made by the search (for incremental evaluators). */
    default void afterMake(Board board) {}

    /** Called after every matching unmake. */
    default void afterUnmake() {}

    /** Instance safe to use on another thread (stateful evaluators return a fresh copy). */
    default Evaluator fork() {
        return this;
    }

    static int fromWhite(Board board, int whiteScore) {
        return board.sideToMove() == net.talaatharb.chess.core.Piece.WHITE ? whiteScore : -whiteScore;
    }
}
