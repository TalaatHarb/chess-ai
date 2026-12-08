package net.talaatharb.chess.engine;

import java.util.List;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Piece;

/**
 * Tapered evaluation: separate middlegame (MG) and endgame (EG) scores are blended by a game phase
 * derived from the remaining non-pawn material (24 = all pieces, 0 = bare kings and pawns).
 */
public final class TaperedEvaluator implements Evaluator {
    public static final int MAX_PHASE = 24;
    private static final int[] PHASE = {0, 0, 1, 1, 2, 4, 0};
    private static final int[] MATERIAL_MG = {0, 90, 320, 330, 480, 950, 0};
    private static final int[] MATERIAL_EG = {0, 110, 290, 310, 530, 960, 0};
    private static final int[] PASSED_MG = {0, 5, 10, 15, 25, 40, 60, 0};
    private static final int[] PASSED_EG = {0, 10, 20, 35, 55, 80, 110, 0};
    private static final int[] ATTACK_WEIGHT = {0, 0, 2, 2, 3, 5, 0};
    private static final int[] MOBILITY_BASE = {0, 0, 4, 6, 7, 14, 0};
    private static final int[] MOBILITY_MG = {0, 0, 4, 5, 2, 1, 0};
    private static final int[] MOBILITY_EG = {0, 0, 4, 5, 4, 2, 0};

    public static final int MATERIAL = 0;
    public static final int PIECE_SQUARE = 1;
    public static final int MOBILITY = 2;
    public static final int PAWN_STRUCTURE = 3;
    public static final int KING_SAFETY = 4;
    public static final int BISHOP_PAIR = 5;
    public static final List<String> TERMS = List.of("Material", "Piece-square", "Mobility", "Pawn structure",
            "King safety", "Bishop pair");

    /** Percentage multipliers (100 = default) for the tunable heuristic terms. */
    public record Weights(int mobility, int pawnStructure, int kingSafety) {
        public static final Weights DEFAULT = new Weights(100, 100, 100);
    }

    /** White-minus-black MG and EG scores per term, phase, and the blended result (white's view). */
    public record Breakdown(int[] mg, int[] eg, int phase, int whiteScore) {
        public int tapered(int term) {
            return (mg[term] * phase + eg[term] * (MAX_PHASE - phase)) / MAX_PHASE;
        }
    }

    private final Weights weights;

    public TaperedEvaluator() {
        this(Weights.DEFAULT);
    }

    public TaperedEvaluator(Weights weights) {
        this.weights = weights;
    }

    public Weights weights() {
        return weights;
    }

    @Override
    public int evaluate(Board board) {
        return Evaluator.fromWhite(board, breakdown(board).whiteScore());
    }

    @Override
    public String name() {
        return "Tapered";
    }

    public static int phase(Board board) {
        int phase = 0;
        for (int square = 0; square < 64; square++) {
            phase += PHASE[Piece.type(board.piece(square))];
        }
        return Math.min(phase, MAX_PHASE);
    }

    public Breakdown breakdown(Board board) {
        int[] mg = new int[TERMS.size()];
        int[] eg = new int[TERMS.size()];
        int[][] pawnFiles = new int[2][8];
        int[] bishops = new int[2];
        int phase = 0;
        for (int square = 0; square < 64; square++) {
            int piece = board.piece(square);
            if (piece == Piece.EMPTY) continue;
            int type = Piece.type(piece);
            int sign = Piece.color(piece) == Piece.WHITE ? 1 : -1;
            phase += PHASE[type];
            mg[MATERIAL] += sign * MATERIAL_MG[type];
            eg[MATERIAL] += sign * MATERIAL_EG[type];
            mg[PIECE_SQUARE] += sign * PieceSquareTables.mg(piece, square);
            eg[PIECE_SQUARE] += sign * PieceSquareTables.eg(piece, square);
            if (type == Piece.PAWN) pawnFiles[Piece.color(piece)][square & 7]++;
            if (type == Piece.BISHOP) bishops[Piece.color(piece)]++;
        }
        phase = Math.min(phase, MAX_PHASE);
        for (int color = 0; color < 2; color++) {
            int sign = color == Piece.WHITE ? 1 : -1;
            if (bishops[color] >= 2) {
                mg[BISHOP_PAIR] += sign * 30;
                eg[BISHOP_PAIR] += sign * 50;
            }
        }
        pieceActivity(board, mg, eg);
        pawnStructure(board, pawnFiles, mg, eg);
        kingShield(board, mg);
        mg[MOBILITY] = mg[MOBILITY] * weights.mobility() / 100;
        eg[MOBILITY] = eg[MOBILITY] * weights.mobility() / 100;
        mg[PAWN_STRUCTURE] = mg[PAWN_STRUCTURE] * weights.pawnStructure() / 100;
        eg[PAWN_STRUCTURE] = eg[PAWN_STRUCTURE] * weights.pawnStructure() / 100;
        mg[KING_SAFETY] = mg[KING_SAFETY] * weights.kingSafety() / 100;
        int totalMg = 0;
        int totalEg = 0;
        for (int term = 0; term < TERMS.size(); term++) {
            totalMg += mg[term];
            totalEg += eg[term];
        }
        int score = (totalMg * phase + totalEg * (MAX_PHASE - phase)) / MAX_PHASE;
        return new Breakdown(mg, eg, phase, score);
    }

    /** Mobility and king-zone attacks share one pass over every piece's attacked squares. */
    private static void pieceActivity(Board board, int[] mg, int[] eg) {
        int[] attackUnits = new int[2];
        int[] kingZone = {board.kingSquare(Piece.WHITE), board.kingSquare(Piece.BLACK)};
        for (int square = 0; square < 64; square++) {
            int piece = board.piece(square);
            int type = Piece.type(piece);
            if (type < Piece.KNIGHT || type > Piece.QUEEN) continue;
            int color = Piece.color(piece);
            int enemyKing = kingZone[color ^ 1];
            int mobility = 0;
            int zoneHits = 0;
            if (type == Piece.KNIGHT) {
                for (int target : Board.knightTargets(square)) {
                    int occupant = board.piece(target);
                    if (occupant == Piece.EMPTY || Piece.color(occupant) != color) mobility++;
                    if (nearKing(target, enemyKing)) zoneHits++;
                }
            } else {
                int first = type == Piece.BISHOP ? 4 : 0;
                int last = type == Piece.ROOK ? 4 : 8;
                for (int d = first; d < last; d++) {
                    for (int target : Board.ray(square, d)) {
                        int occupant = board.piece(target);
                        if (occupant == Piece.EMPTY || Piece.color(occupant) != color) mobility++;
                        if (nearKing(target, enemyKing)) zoneHits++;
                        if (occupant != Piece.EMPTY) break;
                    }
                }
            }
            int sign = color == Piece.WHITE ? 1 : -1;
            mg[MOBILITY] += sign * (mobility - MOBILITY_BASE[type]) * MOBILITY_MG[type];
            eg[MOBILITY] += sign * (mobility - MOBILITY_BASE[type]) * MOBILITY_EG[type];
            attackUnits[color] += zoneHits * ATTACK_WEIGHT[type];
        }
        for (int color = 0; color < 2; color++) {
            int units = attackUnits[color];
            int penalty = Math.min(units * units / 8, 400);
            // Attacks by "color" endanger the opponent: positive for the attacker.
            mg[KING_SAFETY] += color == Piece.WHITE ? penalty : -penalty;
        }
    }

    private static boolean nearKing(int square, int king) {
        return Math.abs((square & 7) - (king & 7)) <= 1 && Math.abs((square >> 3) - (king >> 3)) <= 1;
    }

    private static void kingShield(Board board, int[] mg) {
        for (int color = 0; color < 2; color++) {
            int king = board.kingSquare(color);
            int relativeRank = color == Piece.WHITE ? king >> 3 : 7 - (king >> 3);
            if (relativeRank > 1) {
                mg[KING_SAFETY] += color == Piece.WHITE ? -25 : 25;
                continue;
            }
            int forward = color == Piece.WHITE ? 8 : -8;
            int pawn = Piece.make(color, Piece.PAWN);
            int shield = 0;
            for (int file = Math.max(0, (king & 7) - 1); file <= Math.min(7, (king & 7) + 1); file++) {
                int one = (king & ~7) + file + forward;
                int two = one + forward;
                if (board.piece(one) == pawn) {
                    shield += 12;
                } else if (two >= 0 && two < 64 && board.piece(two) == pawn) {
                    shield += 6;
                } else {
                    shield -= 14;
                }
            }
            mg[KING_SAFETY] += color == Piece.WHITE ? shield : -shield;
        }
    }

    private static void pawnStructure(Board board, int[][] files, int[] mg, int[] eg) {
        for (int color = 0; color < 2; color++) {
            int sign = color == Piece.WHITE ? 1 : -1;
            for (int file = 0; file < 8; file++) {
                if (files[color][file] > 1) {
                    mg[PAWN_STRUCTURE] -= sign * 12 * (files[color][file] - 1);
                    eg[PAWN_STRUCTURE] -= sign * 24 * (files[color][file] - 1);
                }
                boolean isolated = (file == 0 || files[color][file - 1] == 0)
                        && (file == 7 || files[color][file + 1] == 0);
                if (isolated && files[color][file] > 0) {
                    mg[PAWN_STRUCTURE] -= sign * 10 * files[color][file];
                    eg[PAWN_STRUCTURE] -= sign * 16 * files[color][file];
                }
            }
        }
        for (int square = 0; square < 64; square++) {
            int piece = board.piece(square);
            if (Piece.type(piece) != Piece.PAWN) continue;
            int color = Piece.color(piece);
            if (isPassed(board, square, color)) {
                int rank = color == Piece.WHITE ? square >> 3 : 7 - (square >> 3);
                int sign = color == Piece.WHITE ? 1 : -1;
                mg[PAWN_STRUCTURE] += sign * PASSED_MG[rank];
                eg[PAWN_STRUCTURE] += sign * PASSED_EG[rank];
            }
        }
    }

    public static boolean isPassed(Board board, int square, int color) {
        int enemyPawn = Piece.make(color ^ 1, Piece.PAWN);
        int file = square & 7;
        int step = color == Piece.WHITE ? 1 : -1;
        for (int rank = (square >> 3) + step; rank >= 0 && rank < 8; rank += step) {
            for (int f = Math.max(0, file - 1); f <= Math.min(7, file + 1); f++) {
                if (board.piece(rank * 8 + f) == enemyPawn) return false;
            }
        }
        return true;
    }
}
