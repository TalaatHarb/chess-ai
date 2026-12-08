package net.talaatharb.chess.core;

/**
 * Moves are packed integers: bits 0-5 from, 6-11 to, 12-14 promotion type, 15-18 flags.
 * {@link #NONE} (0) is never a legal move because from and to would be equal.
 */
public final class Move {
    public static final int NONE = 0;
    public static final int CAPTURE = 1;
    public static final int EN_PASSANT = 2;
    public static final int CASTLE = 4;
    public static final int DOUBLE_PUSH = 8;

    private Move() {}

    public static int of(int from, int to, int promotion, int flags) {
        return from | (to << 6) | (promotion << 12) | (flags << 15);
    }

    public static int from(int move) {
        return move & 63;
    }

    public static int to(int move) {
        return (move >>> 6) & 63;
    }

    public static int promotion(int move) {
        return (move >>> 12) & 7;
    }

    public static int flags(int move) {
        return move >>> 15;
    }

    public static boolean isCapture(int move) {
        return (flags(move) & CAPTURE) != 0;
    }

    public static boolean isEnPassant(int move) {
        return (flags(move) & EN_PASSANT) != 0;
    }

    public static boolean isCastle(int move) {
        return (flags(move) & CASTLE) != 0;
    }

    public static boolean isTactical(int move) {
        return isCapture(move) || promotion(move) != 0;
    }

    public static String square(int square) {
        return "" + (char) ('a' + (square & 7)) + (char) ('1' + (square >> 3));
    }

    public static int parseSquare(String text) {
        if (text.length() != 2 || text.charAt(0) < 'a' || text.charAt(0) > 'h'
                || text.charAt(1) < '1' || text.charAt(1) > '8') {
            throw new IllegalArgumentException("Bad square: " + text);
        }
        return (text.charAt(0) - 'a') + 8 * (text.charAt(1) - '1');
    }

    public static String toUci(int move) {
        if (move == NONE) {
            return "0000";
        }
        String text = square(from(move)) + square(to(move));
        return promotion(move) == 0 ? text : text + Character.toLowerCase(Piece.letter(promotion(move)));
    }
}
