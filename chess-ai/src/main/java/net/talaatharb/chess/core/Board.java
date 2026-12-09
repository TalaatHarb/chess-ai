package net.talaatharb.chess.core;

import java.util.Arrays;

/**
 * Mailbox chess position (a1 = 0, h8 = 63) with incremental Zobrist hashing, make/unmake and a
 * complete game history for repetition and fifty-move detection.
 */
public final class Board {
    public static final String START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
    public static final int WHITE_KINGSIDE = 1;
    public static final int WHITE_QUEENSIDE = 2;
    public static final int BLACK_KINGSIDE = 4;
    public static final int BLACK_QUEENSIDE = 8;

    static final int[][] KNIGHT_TARGETS = new int[64][];
    static final int[][] KING_TARGETS = new int[64][];
    /** RAYS[square][direction]; directions 0-3 orthogonal, 4-7 diagonal. */
    static final int[][][] RAYS = new int[64][8][];
    private static final int[][] DIRECTIONS = {{0, 1}, {0, -1}, {1, 0}, {-1, 0}, {1, 1}, {-1, 1}, {1, -1}, {-1, -1}};
    private static final int[] CASTLE_MASK = new int[64];
    private static final int[] PROMOTIONS = {Piece.QUEEN, Piece.ROOK, Piece.BISHOP, Piece.KNIGHT};

    static {
        int[][] knight = {{1, 2}, {2, 1}, {2, -1}, {1, -2}, {-1, -2}, {-2, -1}, {-2, 1}, {-1, 2}};
        for (int square = 0; square < 64; square++) {
            KNIGHT_TARGETS[square] = jumps(square, knight);
            KING_TARGETS[square] = jumps(square, DIRECTIONS);
            for (int d = 0; d < 8; d++) {
                int[] ray = new int[7];
                int count = 0;
                int file = (square & 7) + DIRECTIONS[d][0];
                int rank = (square >> 3) + DIRECTIONS[d][1];
                while (file >= 0 && file < 8 && rank >= 0 && rank < 8) {
                    ray[count++] = rank * 8 + file;
                    file += DIRECTIONS[d][0];
                    rank += DIRECTIONS[d][1];
                }
                RAYS[square][d] = Arrays.copyOf(ray, count);
            }
        }
        Arrays.fill(CASTLE_MASK, 15);
        CASTLE_MASK[0] &= ~WHITE_QUEENSIDE;
        CASTLE_MASK[7] &= ~WHITE_KINGSIDE;
        CASTLE_MASK[4] &= ~(WHITE_KINGSIDE | WHITE_QUEENSIDE);
        CASTLE_MASK[56] &= ~BLACK_QUEENSIDE;
        CASTLE_MASK[63] &= ~BLACK_KINGSIDE;
        CASTLE_MASK[60] &= ~(BLACK_KINGSIDE | BLACK_QUEENSIDE);
    }

    private static int[] jumps(int square, int[][] deltas) {
        int[] result = new int[8];
        int count = 0;
        for (int[] delta : deltas) {
            int file = (square & 7) + delta[0];
            int rank = (square >> 3) + delta[1];
            if (file >= 0 && file < 8 && rank >= 0 && rank < 8) {
                result[count++] = rank * 8 + file;
            }
        }
        return Arrays.copyOf(result, count);
    }

    public static int[] knightTargets(int square) {
        return KNIGHT_TARGETS[square];
    }

    public static int[] kingTargets(int square) {
        return KING_TARGETS[square];
    }

    /** Squares along a ray; directions 0-3 are orthogonal, 4-7 diagonal. Do not modify the result. */
    public static int[] ray(int square, int direction) {
        return RAYS[square][direction];
    }

    private final int[] squares = new int[64];
    private final int[] kings = new int[2];
    private int side;
    private int castling;
    private int enPassant = -1;
    private int halfmove;
    private int fullmove = 1;
    private long key;

    private int ply;
    private long[] keys = new long[64];
    private int[] historyMove = new int[64];
    private int[] historyCaptured = new int[64];
    private int[] historyCastling = new int[64];
    private int[] historyEnPassant = new int[64];
    private int[] historyHalfmove = new int[64];

    private final int[] changePiece = new int[4];
    private final int[] changeSquare = new int[4];
    private final boolean[] changeAdded = new boolean[4];
    private int changeCount;

    private Board() {}

    public static Board startPosition() {
        return fromFen(START_FEN);
    }

    public static Board fromFen(String fen) {
        String[] parts = fen.trim().split("\\s+");
        if (parts.length < 4) {
            throw new IllegalArgumentException("FEN needs at least 4 fields: " + fen);
        }
        Board board = new Board();
        String[] rows = parts[0].split("/");
        if (rows.length != 8) {
            throw new IllegalArgumentException("FEN board needs 8 ranks: " + fen);
        }
        Arrays.fill(board.kings, -1);
        for (int row = 0; row < 8; row++) {
            int rank = 7 - row;
            int file = 0;
            for (char c : rows[row].toCharArray()) {
                if (Character.isDigit(c)) {
                    file += c - '0';
                } else {
                    if (file > 7) {
                        throw new IllegalArgumentException("Too many squares in rank " + (rank + 1));
                    }
                    int piece = Piece.fromFenChar(c);
                    board.squares[rank * 8 + file] = piece;
                    if (Piece.type(piece) == Piece.KING) {
                        if (board.kings[Piece.color(piece)] >= 0) {
                            throw new IllegalArgumentException("Only one king per side is supported");
                        }
                        board.kings[Piece.color(piece)] = rank * 8 + file;
                    }
                    file++;
                }
            }
            if (file != 8) {
                throw new IllegalArgumentException("Rank " + (rank + 1) + " does not have 8 squares");
            }
        }
        if (board.kings[0] < 0 || board.kings[1] < 0) {
            throw new IllegalArgumentException("Both kings are required");
        }
        board.side = switch (parts[1]) {
            case "w" -> Piece.WHITE;
            case "b" -> Piece.BLACK;
            default -> throw new IllegalArgumentException("Side to move must be w or b");
        };
        if (!parts[2].equals("-")) {
            for (char c : parts[2].toCharArray()) {
                board.castling |= switch (c) {
                    case 'K' -> WHITE_KINGSIDE;
                    case 'Q' -> WHITE_QUEENSIDE;
                    case 'k' -> BLACK_KINGSIDE;
                    case 'q' -> BLACK_QUEENSIDE;
                    default -> throw new IllegalArgumentException("Bad castling field: " + parts[2]);
                };
            }
        }
        board.castling &= board.consistentCastling();
        if (!parts[3].equals("-")) {
            int square = Move.parseSquare(parts[3]);
            if (board.enPassantCapturable(square)) {
                board.enPassant = square;
            }
        }
        board.halfmove = parts.length > 4 ? Integer.parseInt(parts[4]) : 0;
        board.fullmove = parts.length > 5 ? Math.max(1, Integer.parseInt(parts[5])) : 1;
        if (board.isAttacked(board.kings[board.side ^ 1], board.side)) {
            throw new IllegalArgumentException("The side not to move is in check");
        }
        board.key = Zobrist.compute(board);
        return board;
    }

    private int consistentCastling() {
        int allowed = 0;
        if (squares[4] == Piece.make(Piece.WHITE, Piece.KING)) {
            if (squares[7] == Piece.make(Piece.WHITE, Piece.ROOK)) allowed |= WHITE_KINGSIDE;
            if (squares[0] == Piece.make(Piece.WHITE, Piece.ROOK)) allowed |= WHITE_QUEENSIDE;
        }
        if (squares[60] == Piece.make(Piece.BLACK, Piece.KING)) {
            if (squares[63] == Piece.make(Piece.BLACK, Piece.ROOK)) allowed |= BLACK_KINGSIDE;
            if (squares[56] == Piece.make(Piece.BLACK, Piece.ROOK)) allowed |= BLACK_QUEENSIDE;
        }
        return allowed;
    }

    /** The en passant square is only recorded when a capture is pseudo-legally possible. */
    private boolean enPassantCapturable(int target) {
        int pawnSquare = side == Piece.WHITE ? target - 8 : target + 8;
        if (pawnSquare < 0 || pawnSquare > 63
                || squares[pawnSquare] != Piece.make(side ^ 1, Piece.PAWN) || squares[target] != Piece.EMPTY) {
            return false;
        }
        int file = target & 7;
        int pawn = Piece.make(side, Piece.PAWN);
        return (file > 0 && squares[pawnSquare - 1] == pawn) || (file < 7 && squares[pawnSquare + 1] == pawn);
    }

    public Board copy() {
        Board copy = new Board();
        System.arraycopy(squares, 0, copy.squares, 0, 64);
        copy.kings[0] = kings[0];
        copy.kings[1] = kings[1];
        copy.side = side;
        copy.castling = castling;
        copy.enPassant = enPassant;
        copy.halfmove = halfmove;
        copy.fullmove = fullmove;
        copy.key = key;
        copy.ply = ply;
        copy.keys = keys.clone();
        copy.historyMove = historyMove.clone();
        copy.historyCaptured = historyCaptured.clone();
        copy.historyCastling = historyCastling.clone();
        copy.historyEnPassant = historyEnPassant.clone();
        copy.historyHalfmove = historyHalfmove.clone();
        return copy;
    }

    /**
     * Synthetic pass for search only: the opponent moves next, en passant expires, and no pieces
     * change. The returned position must not be used as a legal game position or for draw history.
     */
    public Board nullMovePosition() {
        if (inCheck()) throw new IllegalStateException("Cannot pass while in check");
        Board copy = copy();
        copy.side ^= 1;
        copy.enPassant = -1;
        copy.changeCount = 0;
        copy.key = Zobrist.compute(copy);
        return copy;
    }

    /** Colour-flipped mirror (ranks reversed, colours swapped); evaluations should be symmetric. */
    public Board mirrored() {
        StringBuilder fen = new StringBuilder(toFen());
        String[] parts = fen.toString().split(" ");
        String[] rows = parts[0].split("/");
        StringBuilder placement = new StringBuilder();
        for (int i = 7; i >= 0; i--) {
            placement.append(swapCase(rows[i]));
            if (i > 0) placement.append('/');
        }
        String rights = parts[2].equals("-") ? "-" : swapCase(parts[2]);
        String ep = parts[3].equals("-") ? "-" : parts[3].charAt(0) + String.valueOf((char) ('1' + '8' - parts[3].charAt(1)));
        return fromFen(placement + " " + (parts[1].equals("w") ? "b" : "w") + " " + rights + " " + ep
                + " " + parts[4] + " " + parts[5]);
    }

    private static String swapCase(String text) {
        StringBuilder result = new StringBuilder();
        for (char c : text.toCharArray()) {
            result.append(Character.isUpperCase(c) ? Character.toLowerCase(c) : Character.toUpperCase(c));
        }
        return result.toString();
    }

    public String toFen() {
        StringBuilder fen = new StringBuilder();
        for (int rank = 7; rank >= 0; rank--) {
            int empty = 0;
            for (int file = 0; file < 8; file++) {
                int piece = squares[rank * 8 + file];
                if (piece == Piece.EMPTY) {
                    empty++;
                } else {
                    if (empty > 0) {
                        fen.append(empty);
                        empty = 0;
                    }
                    fen.append(Piece.fenChar(piece));
                }
            }
            if (empty > 0) fen.append(empty);
            if (rank > 0) fen.append('/');
        }
        fen.append(side == Piece.WHITE ? " w " : " b ");
        String rights = ((castling & WHITE_KINGSIDE) != 0 ? "K" : "") + ((castling & WHITE_QUEENSIDE) != 0 ? "Q" : "")
                + ((castling & BLACK_KINGSIDE) != 0 ? "k" : "") + ((castling & BLACK_QUEENSIDE) != 0 ? "q" : "");
        fen.append(rights.isEmpty() ? "-" : rights);
        fen.append(' ').append(enPassant < 0 ? "-" : Move.square(enPassant));
        fen.append(' ').append(halfmove).append(' ').append(fullmove);
        return fen.toString();
    }

    public int piece(int square) {
        return squares[square];
    }

    public int sideToMove() {
        return side;
    }

    public int castlingRights() {
        return castling;
    }

    public int enPassantSquare() {
        return enPassant;
    }

    public int halfmoveClock() {
        return halfmove;
    }

    public int fullmoveNumber() {
        return fullmove;
    }

    public long key() {
        return key;
    }

    public int kingSquare(int color) {
        return kings[color];
    }

    /** Number of moves made on this board since it was set up. */
    public int historySize() {
        return ply;
    }

    public long historyKey(int index) {
        return index == ply ? key : keys[index];
    }

    public int historyMove(int index) {
        return historyMove[index];
    }

    public int lastMove() {
        return ply == 0 ? Move.NONE : historyMove[ply - 1];
    }

    public int lastCaptured() {
        return ply == 0 ? Piece.EMPTY : historyCaptured[ply - 1];
    }

    /** Piece placement changes caused by the most recent {@link #makeMove(int)} (for incremental evaluators). */
    public int changeCount() {
        return changeCount;
    }

    public int changePiece(int index) {
        return changePiece[index];
    }

    public int changeSquare(int index) {
        return changeSquare[index];
    }

    public boolean changeAdded(int index) {
        return changeAdded[index];
    }

    public boolean isAttacked(int square, int by) {
        int file = square & 7;
        int pawn = Piece.make(by, Piece.PAWN);
        if (by == Piece.WHITE) {
            if (file > 0 && square >= 9 && squares[square - 9] == pawn) return true;
            if (file < 7 && square >= 7 && squares[square - 7] == pawn) return true;
        } else {
            if (file > 0 && square <= 56 && squares[square + 7] == pawn) return true;
            if (file < 7 && square <= 54 && squares[square + 9] == pawn) return true;
        }
        int knight = Piece.make(by, Piece.KNIGHT);
        for (int target : KNIGHT_TARGETS[square]) {
            if (squares[target] == knight) return true;
        }
        int king = Piece.make(by, Piece.KING);
        for (int target : KING_TARGETS[square]) {
            if (squares[target] == king) return true;
        }
        int queen = Piece.make(by, Piece.QUEEN);
        int rook = Piece.make(by, Piece.ROOK);
        int bishop = Piece.make(by, Piece.BISHOP);
        for (int d = 0; d < 8; d++) {
            int slider = d < 4 ? rook : bishop;
            for (int target : RAYS[square][d]) {
                int piece = squares[target];
                if (piece != Piece.EMPTY) {
                    if (piece == slider || piece == queen) return true;
                    break;
                }
            }
        }
        return false;
    }

    public boolean inCheck() {
        return isAttacked(kings[side], side ^ 1);
    }

    /** After {@link #makeMove(int)}: true when the mover left its own king attacked (illegal move). */
    public boolean leftKingInCheck() {
        return isAttacked(kings[side ^ 1], side);
    }

    /** Generates pseudo-legal moves; tactical-only mode emits captures and promotions. */
    public void generate(MoveList list, boolean tacticalOnly) {
        list.clear();
        int enemy = side ^ 1;
        for (int from = 0; from < 64; from++) {
            int piece = squares[from];
            if (piece == Piece.EMPTY || Piece.color(piece) != side) continue;
            switch (Piece.type(piece)) {
                case Piece.PAWN -> pawnMoves(list, from, tacticalOnly);
                case Piece.KNIGHT -> jumpMoves(list, from, KNIGHT_TARGETS[from], enemy, tacticalOnly);
                case Piece.KING -> {
                    jumpMoves(list, from, KING_TARGETS[from], enemy, tacticalOnly);
                    if (!tacticalOnly) castleMoves(list, from);
                }
                case Piece.BISHOP -> slideMoves(list, from, 4, 8, enemy, tacticalOnly);
                case Piece.ROOK -> slideMoves(list, from, 0, 4, enemy, tacticalOnly);
                default -> slideMoves(list, from, 0, 8, enemy, tacticalOnly);
            }
        }
    }

    private void pawnMoves(MoveList list, int from, boolean tacticalOnly) {
        int forward = side == Piece.WHITE ? 8 : -8;
        int rank = from >> 3;
        int file = from & 7;
        boolean promotes = side == Piece.WHITE ? rank == 6 : rank == 1;
        int one = from + forward;
        if (squares[one] == Piece.EMPTY) {
            if (promotes) {
                for (int promotion : PROMOTIONS) list.add(Move.of(from, one, promotion, 0));
            } else if (!tacticalOnly) {
                list.add(Move.of(from, one, 0, 0));
                boolean start = side == Piece.WHITE ? rank == 1 : rank == 6;
                if (start && squares[one + forward] == Piece.EMPTY) {
                    list.add(Move.of(from, one + forward, 0, Move.DOUBLE_PUSH));
                }
            }
        }
        for (int df = -1; df <= 1; df += 2) {
            if (file + df < 0 || file + df > 7) continue;
            int to = one + df;
            int target = squares[to];
            if (target != Piece.EMPTY && Piece.color(target) != side) {
                if (promotes) {
                    for (int promotion : PROMOTIONS) list.add(Move.of(from, to, promotion, Move.CAPTURE));
                } else {
                    list.add(Move.of(from, to, 0, Move.CAPTURE));
                }
            } else if (to == enPassant) {
                list.add(Move.of(from, to, 0, Move.CAPTURE | Move.EN_PASSANT));
            }
        }
    }

    private void jumpMoves(MoveList list, int from, int[] targets, int enemy, boolean tacticalOnly) {
        for (int to : targets) {
            int target = squares[to];
            if (target == Piece.EMPTY) {
                if (!tacticalOnly) list.add(Move.of(from, to, 0, 0));
            } else if (Piece.color(target) == enemy) {
                list.add(Move.of(from, to, 0, Move.CAPTURE));
            }
        }
    }

    private void slideMoves(MoveList list, int from, int firstDirection, int lastDirection, int enemy,
            boolean tacticalOnly) {
        for (int d = firstDirection; d < lastDirection; d++) {
            for (int to : RAYS[from][d]) {
                int target = squares[to];
                if (target == Piece.EMPTY) {
                    if (!tacticalOnly) list.add(Move.of(from, to, 0, 0));
                } else {
                    if (Piece.color(target) == enemy) list.add(Move.of(from, to, 0, Move.CAPTURE));
                    break;
                }
            }
        }
    }

    private void castleMoves(MoveList list, int from) {
        int enemy = side ^ 1;
        if (side == Piece.WHITE && from == 4) {
            if ((castling & WHITE_KINGSIDE) != 0 && squares[5] == Piece.EMPTY && squares[6] == Piece.EMPTY
                    && !isAttacked(4, enemy) && !isAttacked(5, enemy)) {
                list.add(Move.of(4, 6, 0, Move.CASTLE));
            }
            if ((castling & WHITE_QUEENSIDE) != 0 && squares[3] == Piece.EMPTY && squares[2] == Piece.EMPTY
                    && squares[1] == Piece.EMPTY && !isAttacked(4, enemy) && !isAttacked(3, enemy)) {
                list.add(Move.of(4, 2, 0, Move.CASTLE));
            }
        } else if (side == Piece.BLACK && from == 60) {
            if ((castling & BLACK_KINGSIDE) != 0 && squares[61] == Piece.EMPTY && squares[62] == Piece.EMPTY
                    && !isAttacked(60, enemy) && !isAttacked(61, enemy)) {
                list.add(Move.of(60, 62, 0, Move.CASTLE));
            }
            if ((castling & BLACK_QUEENSIDE) != 0 && squares[59] == Piece.EMPTY && squares[58] == Piece.EMPTY
                    && squares[57] == Piece.EMPTY && !isAttacked(60, enemy) && !isAttacked(59, enemy)) {
                list.add(Move.of(60, 58, 0, Move.CASTLE));
            }
        }
    }

    public MoveList legalMoves() {
        MoveList list = new MoveList();
        generate(list, false);
        for (int i = list.size() - 1; i >= 0; i--) {
            makeMove(list.get(i));
            boolean illegal = leftKingInCheck();
            unmakeMove();
            if (illegal) list.remove(i);
        }
        return list;
    }

    public boolean hasLegalMove() {
        MoveList list = new MoveList();
        generate(list, false);
        for (int i = 0; i < list.size(); i++) {
            makeMove(list.get(i));
            boolean illegal = leftKingInCheck();
            unmakeMove();
            if (!illegal) return true;
        }
        return false;
    }

    public boolean isLegal(int move) {
        return move != Move.NONE && legalMoves().contains(move);
    }

    /** Finds the legal move matching a UCI string such as {@code e2e4} or {@code e7e8q}. */
    public int parseUci(String uci) {
        MoveList moves = legalMoves();
        for (int i = 0; i < moves.size(); i++) {
            if (Move.toUci(moves.get(i)).equals(uci)) return moves.get(i);
        }
        throw new IllegalArgumentException("Illegal move " + uci + " in " + toFen());
    }

    private void remove(int square) {
        int piece = squares[square];
        squares[square] = Piece.EMPTY;
        key ^= Zobrist.PIECES[Piece.index(piece)][square];
        changePiece[changeCount] = piece;
        changeSquare[changeCount] = square;
        changeAdded[changeCount++] = false;
    }

    private void add(int square, int piece) {
        squares[square] = piece;
        key ^= Zobrist.PIECES[Piece.index(piece)][square];
        if (Piece.type(piece) == Piece.KING) kings[Piece.color(piece)] = square;
        changePiece[changeCount] = piece;
        changeSquare[changeCount] = square;
        changeAdded[changeCount++] = true;
    }

    /** Makes a pseudo-legal move; callers must check {@link #leftKingInCheck()} and unmake illegal moves. */
    public void makeMove(int move) {
        if (ply == keys.length) grow();
        int from = Move.from(move);
        int to = Move.to(move);
        int piece = squares[from];
        keys[ply] = key;
        historyMove[ply] = move;
        historyCastling[ply] = castling;
        historyEnPassant[ply] = enPassant;
        historyHalfmove[ply] = halfmove;
        changeCount = 0;
        int captured = Piece.EMPTY;
        if (Move.isEnPassant(move)) {
            int square = side == Piece.WHITE ? to - 8 : to + 8;
            captured = squares[square];
            remove(square);
        } else if (Move.isCapture(move)) {
            captured = squares[to];
            remove(to);
        }
        historyCaptured[ply] = captured;
        remove(from);
        add(to, Move.promotion(move) == 0 ? piece : Piece.make(side, Move.promotion(move)));
        if (Move.isCastle(move)) {
            int rookFrom = to > from ? to + 1 : to - 2;
            int rookTo = to > from ? to - 1 : to + 1;
            int rook = squares[rookFrom];
            remove(rookFrom);
            add(rookTo, rook);
        }
        if (enPassant >= 0) key ^= Zobrist.EN_PASSANT_FILE[enPassant & 7];
        key ^= Zobrist.CASTLING[castling];
        castling &= CASTLE_MASK[from] & CASTLE_MASK[to];
        key ^= Zobrist.CASTLING[castling];
        enPassant = -1;
        halfmove = Piece.type(piece) == Piece.PAWN || captured != Piece.EMPTY ? 0 : halfmove + 1;
        if (side == Piece.BLACK) fullmove++;
        side ^= 1;
        key ^= Zobrist.SIDE;
        if ((Move.flags(move) & Move.DOUBLE_PUSH) != 0 && enPassantCapturable((from + to) >> 1)) {
            enPassant = (from + to) >> 1;
            key ^= Zobrist.EN_PASSANT_FILE[enPassant & 7];
        }
        ply++;
    }

    public void unmakeMove() {
        ply--;
        int move = historyMove[ply];
        side ^= 1;
        int from = Move.from(move);
        int to = Move.to(move);
        int piece = squares[to];
        if (Move.promotion(move) != 0) piece = Piece.make(side, Piece.PAWN);
        squares[to] = Piece.EMPTY;
        squares[from] = piece;
        if (Piece.type(piece) == Piece.KING) kings[side] = from;
        int captured = historyCaptured[ply];
        if (Move.isEnPassant(move)) {
            squares[side == Piece.WHITE ? to - 8 : to + 8] = captured;
        } else if (captured != Piece.EMPTY) {
            squares[to] = captured;
        }
        if (Move.isCastle(move)) {
            int rookFrom = to > from ? to + 1 : to - 2;
            int rookTo = to > from ? to - 1 : to + 1;
            squares[rookFrom] = squares[rookTo];
            squares[rookTo] = Piece.EMPTY;
        }
        if (side == Piece.BLACK) fullmove--;
        castling = historyCastling[ply];
        enPassant = historyEnPassant[ply];
        halfmove = historyHalfmove[ply];
        key = keys[ply];
    }

    private void grow() {
        int size = keys.length * 2;
        keys = Arrays.copyOf(keys, size);
        historyMove = Arrays.copyOf(historyMove, size);
        historyCaptured = Arrays.copyOf(historyCaptured, size);
        historyCastling = Arrays.copyOf(historyCastling, size);
        historyEnPassant = Arrays.copyOf(historyEnPassant, size);
        historyHalfmove = Arrays.copyOf(historyHalfmove, size);
    }

    /** How many earlier positions since the last irreversible move have the same key. */
    public int repetitionCount() {
        int count = 0;
        int limit = Math.max(0, ply - halfmove);
        for (int i = ply - 2; i >= limit; i -= 2) {
            if (keys[i] == key) count++;
        }
        return count;
    }

    public boolean isRepetition() {
        return repetitionCount() > 0;
    }

    public boolean insufficientMaterial() {
        int minors = 0;
        int knights = 0;
        int bishopColors = 0;
        for (int square = 0; square < 64; square++) {
            int type = Piece.type(squares[square]);
            switch (type) {
                case Piece.PAWN, Piece.ROOK, Piece.QUEEN -> {
                    return false;
                }
                case Piece.KNIGHT -> {
                    minors++;
                    knights++;
                }
                case Piece.BISHOP -> {
                    minors++;
                    bishopColors |= 1 << (((square >> 3) + (square & 7)) & 1);
                }
                default -> {
                }
            }
        }
        return minors <= 1 || (knights == 0 && bishopColors != 3);
    }

    public GameStatus status() {
        if (!hasLegalMove()) {
            return inCheck() ? GameStatus.CHECKMATE : GameStatus.STALEMATE;
        }
        if (repetitionCount() >= 2) return GameStatus.THREEFOLD_REPETITION;
        if (halfmove >= 100) return GameStatus.FIFTY_MOVE_RULE;
        if (insufficientMaterial()) return GameStatus.INSUFFICIENT_MATERIAL;
        return GameStatus.ONGOING;
    }

    @Override
    public String toString() {
        StringBuilder text = new StringBuilder();
        for (int rank = 7; rank >= 0; rank--) {
            for (int file = 0; file < 8; file++) {
                int piece = squares[rank * 8 + file];
                text.append(piece == Piece.EMPTY ? '.' : Piece.fenChar(piece));
            }
            text.append('\n');
        }
        return text.append(toFen()).toString();
    }
}
