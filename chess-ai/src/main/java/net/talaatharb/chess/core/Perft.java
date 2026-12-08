package net.talaatharb.chess.core;

/** Counts leaf nodes of the legal move tree: the standard move-generator correctness test. */
public final class Perft {
    private Perft() {}

    public static long count(Board board, int depth) {
        if (depth == 0) {
            return 1;
        }
        MoveList moves = new MoveList();
        board.generate(moves, false);
        long nodes = 0;
        for (int i = 0; i < moves.size(); i++) {
            board.makeMove(moves.get(i));
            if (!board.leftKingInCheck()) {
                nodes += depth == 1 ? 1 : count(board, depth - 1);
            }
            board.unmakeMove();
        }
        return nodes;
    }
}
