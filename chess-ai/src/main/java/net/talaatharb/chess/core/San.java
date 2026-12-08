package net.talaatharb.chess.core;

/** Standard Algebraic Notation for display. */
public final class San {
    private San() {}

    /** Converts a legal move in {@code board} (which is left unchanged) to SAN. */
    public static String of(Board board, int move) {
        if (move == Move.NONE) {
            return "--";
        }
        int from = Move.from(move);
        int to = Move.to(move);
        int type = Piece.type(board.piece(from));
        StringBuilder san = new StringBuilder();
        if (Move.isCastle(move)) {
            san.append(to > from ? "O-O" : "O-O-O");
        } else if (type == Piece.PAWN) {
            if (Move.isCapture(move)) {
                san.append((char) ('a' + (from & 7))).append('x');
            }
            san.append(Move.square(to));
            if (Move.promotion(move) != 0) {
                san.append('=').append(Piece.letter(Move.promotion(move)));
            }
        } else {
            san.append(Piece.letter(type));
            MoveList legal = board.legalMoves();
            boolean ambiguous = false;
            boolean sameFile = false;
            boolean sameRank = false;
            for (int i = 0; i < legal.size(); i++) {
                int other = legal.get(i);
                int otherFrom = Move.from(other);
                if (other != move && Move.to(other) == to && otherFrom != from
                        && Piece.type(board.piece(otherFrom)) == type) {
                    ambiguous = true;
                    sameFile |= (otherFrom & 7) == (from & 7);
                    sameRank |= (otherFrom >> 3) == (from >> 3);
                }
            }
            if (ambiguous) {
                if (!sameFile) {
                    san.append((char) ('a' + (from & 7)));
                } else if (!sameRank) {
                    san.append((char) ('1' + (from >> 3)));
                } else {
                    san.append(Move.square(from));
                }
            }
            if (Move.isCapture(move)) {
                san.append('x');
            }
            san.append(Move.square(to));
        }
        board.makeMove(move);
        if (board.inCheck()) {
            san.append(board.hasLegalMove() ? '+' : '#');
        }
        board.unmakeMove();
        return san.toString();
    }

    /** SAN for a sequence of moves played from {@code board} (which is left unchanged). */
    public static String line(Board board, int[] moves) {
        StringBuilder text = new StringBuilder();
        int made = 0;
        for (int move : moves) {
            if (move == Move.NONE || !board.isLegal(move)) {
                break;
            }
            if (board.sideToMove() == Piece.WHITE) {
                text.append(board.fullmoveNumber()).append(". ");
            } else if (made == 0) {
                text.append(board.fullmoveNumber()).append("... ");
            }
            text.append(of(board, move)).append(' ');
            board.makeMove(move);
            made++;
        }
        for (int i = 0; i < made; i++) {
            board.unmakeMove();
        }
        return text.toString().trim();
    }
}
