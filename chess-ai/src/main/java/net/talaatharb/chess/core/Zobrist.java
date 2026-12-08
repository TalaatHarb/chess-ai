package net.talaatharb.chess.core;

import java.util.SplittableRandom;

/** Fixed pseudo-random 64-bit keys for Zobrist hashing. */
public final class Zobrist {
    /** [pieceIndex 0..11][square]. */
    public static final long[][] PIECES = new long[12][64];
    public static final long SIDE;
    /** One key per castling-rights bitmask (0..15). */
    public static final long[] CASTLING = new long[16];
    /** One key per en passant file. */
    public static final long[] EN_PASSANT_FILE = new long[8];

    static {
        SplittableRandom random = new SplittableRandom(0x5EED_C0FFEEL);
        for (long[] piece : PIECES) {
            for (int square = 0; square < 64; square++) {
                piece[square] = random.nextLong();
            }
        }
        SIDE = random.nextLong();
        long[] rights = new long[4];
        for (int i = 0; i < 4; i++) {
            rights[i] = random.nextLong();
        }
        for (int mask = 0; mask < 16; mask++) {
            long key = 0;
            for (int i = 0; i < 4; i++) {
                if ((mask & (1 << i)) != 0) {
                    key ^= rights[i];
                }
            }
            CASTLING[mask] = key;
        }
        for (int file = 0; file < 8; file++) {
            EN_PASSANT_FILE[file] = random.nextLong();
        }
    }

    private Zobrist() {}

    /** Computes a key from scratch; the board maintains the same value incrementally. */
    public static long compute(Board board) {
        long key = 0;
        for (int square = 0; square < 64; square++) {
            int piece = board.piece(square);
            if (piece != Piece.EMPTY) {
                key ^= PIECES[Piece.index(piece)][square];
            }
        }
        if (board.sideToMove() == Piece.BLACK) {
            key ^= SIDE;
        }
        key ^= CASTLING[board.castlingRights()];
        if (board.enPassantSquare() >= 0) {
            key ^= EN_PASSANT_FILE[board.enPassantSquare() & 7];
        }
        return key;
    }
}
