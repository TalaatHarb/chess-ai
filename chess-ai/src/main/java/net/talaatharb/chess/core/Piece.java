package net.talaatharb.chess.core;

/** Integer piece encoding: {@code (color << 3) | type}; 0 is an empty square. */
public final class Piece {
    public static final int WHITE = 0;
    public static final int BLACK = 1;

    public static final int EMPTY = 0;
    public static final int PAWN = 1;
    public static final int KNIGHT = 2;
    public static final int BISHOP = 3;
    public static final int ROOK = 4;
    public static final int QUEEN = 5;
    public static final int KING = 6;

    private static final String LETTERS = " PNBRQK";

    private Piece() {}

    public static int make(int color, int type) {
        return (color << 3) | type;
    }

    public static int type(int piece) {
        return piece & 7;
    }

    public static int color(int piece) {
        return piece >> 3;
    }

    /** Dense index 0..11 (white pawn .. black king), useful for hashing and feature tables. */
    public static int index(int piece) {
        return color(piece) * 6 + type(piece) - 1;
    }

    public static char fenChar(int piece) {
        char c = LETTERS.charAt(type(piece));
        return color(piece) == WHITE ? c : Character.toLowerCase(c);
    }

    public static int fromFenChar(char c) {
        int type = LETTERS.indexOf(Character.toUpperCase(c));
        if (type <= 0) {
            throw new IllegalArgumentException("Unknown piece: " + c);
        }
        return make(Character.isUpperCase(c) ? WHITE : BLACK, type);
    }

    public static char letter(int type) {
        return LETTERS.charAt(type);
    }

    public static String name(int type) {
        return switch (type) {
            case PAWN -> "Pawn";
            case KNIGHT -> "Knight";
            case BISHOP -> "Bishop";
            case ROOK -> "Rook";
            case QUEEN -> "Queen";
            case KING -> "King";
            default -> "Empty";
        };
    }
}
