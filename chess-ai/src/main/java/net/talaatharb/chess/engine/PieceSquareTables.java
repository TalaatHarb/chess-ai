package net.talaatharb.chess.engine;

import net.talaatharb.chess.core.Piece;

/**
 * Original, formula-generated piece-square tables (white's point of view, a1 = 0). Black pieces use
 * the vertically mirrored square ({@code square ^ 56}). MG = middlegame, EG = endgame.
 */
public final class PieceSquareTables {
    public static final int[][] MG = new int[7][64];
    public static final int[][] EG = new int[7][64];

    static {
        int[] pawnMg = {0, 0, 4, 8, 16, 28, 48, 0};
        int[] pawnEg = {0, 0, 10, 20, 35, 55, 85, 0};
        for (int square = 0; square < 64; square++) {
            int file = square & 7;
            int rank = square >> 3;
            int centre = Math.min(file, 7 - file) + Math.min(rank, 7 - rank);
            boolean centralFile = file == 3 || file == 4;
            boolean nearCentralFile = file == 2 || file == 5;

            int pawn = pawnMg[rank];
            if (centralFile && (rank == 3 || rank == 4)) pawn += 12;
            if (nearCentralFile && (rank == 3 || rank == 4)) pawn += 5;
            if (centralFile && rank == 1) pawn -= 10;
            MG[Piece.PAWN][square] = rank == 0 || rank == 7 ? 0 : pawn;
            EG[Piece.PAWN][square] = pawnEg[rank];

            MG[Piece.KNIGHT][square] = -40 + 12 * Math.min(centre, 5) - (rank == 0 ? 10 : 0);
            EG[Piece.KNIGHT][square] = -30 + 10 * Math.min(centre, 5);

            MG[Piece.BISHOP][square] = -10 + 4 * centre - (rank == 0 ? 10 : 0);
            EG[Piece.BISHOP][square] = -10 + 4 * centre;

            MG[Piece.ROOK][square] = (rank == 6 ? 20 : 0) + (centralFile ? 5 : 0);
            EG[Piece.ROOK][square] = rank == 6 ? 15 : 0;

            MG[Piece.QUEEN][square] = -10 + 2 * centre;
            EG[Piece.QUEEN][square] = -15 + 5 * centre;

            int king;
            if (rank == 0) {
                king = switch (file) {
                    case 1, 2, 6 -> 20;
                    case 0, 7 -> 10;
                    default -> 0;
                };
            } else {
                king = -10 * Math.min(rank, 5) - (rank > 1 ? 10 : 0);
            }
            MG[Piece.KING][square] = king;
            EG[Piece.KING][square] = -40 + 12 * centre;
        }
    }

    private PieceSquareTables() {}

    /** Table index for a piece standing on {@code square}. */
    public static int relativeSquare(int piece, int square) {
        return Piece.color(piece) == Piece.WHITE ? square : square ^ 56;
    }

    public static int mg(int piece, int square) {
        return MG[Piece.type(piece)][relativeSquare(piece, square)];
    }

    public static int eg(int piece, int square) {
        return EG[Piece.type(piece)][relativeSquare(piece, square)];
    }
}
