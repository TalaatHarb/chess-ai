package net.talaatharb.chess.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BoardTest {
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1;4;197281",
            "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1;3;97862",
            "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1;5;674624",
            "r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1;4;422333",
            "rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8;3;62379",
            "r4rk1/1pp1qppp/p1np1n2/2b1p1B1/2B1P1b1/P1NP1N2/1PP1QPPP/R4RK1 w - - 0 10;3;89890"})
    void perftMatchesReferenceCounts(String fen, int depth, long expected) {
        assertEquals(expected, Perft.count(Board.fromFen(fen), depth));
    }

    @Test
    void fenRoundTripsAndIgnoresUncapturableEnPassant() {
        String fen = "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 3 12";
        assertEquals(fen, Board.fromFen(fen).toFen());
        Board board = Board.startPosition();
        board.makeMove(board.parseUci("e2e4"));
        assertEquals(-1, board.enPassantSquare(), "No black pawn can capture on e3");
        assertEquals("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1", board.toFen());
    }

    @Test
    void syntheticNullPositionPreservesOriginalAndExpiresEnPassant() {
        Board original = Board.fromFen("r3k2r/8/8/3pP3/8/8/8/R3K2R w KQkq d6 3 12");
        long key = original.key();
        Board passed = original.nullMovePosition();
        assertEquals("r3k2r/8/8/3pP3/8/8/8/R3K2R b KQkq - 3 12", passed.toFen());
        assertEquals(Zobrist.compute(passed), passed.key());
        assertNotEquals(key, passed.key());
        assertEquals(0, passed.changeCount());
        assertEquals("r3k2r/8/8/3pP3/8/8/8/R3K2R w KQkq d6 3 12", original.toFen());
        assertEquals(key, original.key());
        Board checked = Board.fromFen("4k3/8/8/8/8/8/4r3/4K3 w - - 0 1");
        assertThrows(IllegalStateException.class, checked::nullMovePosition);
    }

    @Test
    void incrementalZobristMatchesRecomputationAndUnmakeRestores() {
        SplittableRandom random = new SplittableRandom(7);
        for (int game = 0; game < 20; game++) {
            Board board = Board.startPosition();
            String start = board.toFen();
            int played = 0;
            for (int ply = 0; ply < 120; ply++) {
                MoveList moves = board.legalMoves();
                if (moves.size() == 0) break;
                board.makeMove(moves.get(random.nextInt(moves.size())));
                played++;
                assertEquals(Zobrist.compute(board), board.key(), board::toFen);
                assertEquals(Board.fromFen(board.toFen()).key(), board.key());
            }
            for (int i = 0; i < played; i++) board.unmakeMove();
            assertEquals(start, board.toFen());
            assertEquals(Board.startPosition().key(), board.key());
        }
    }

    @Test
    void transpositionsShareKeysAndSideToMoveMatters() {
        Board a = Board.startPosition();
        for (String move : new String[] {"g1f3", "g8f6", "b1c3"}) a.makeMove(a.parseUci(move));
        Board b = Board.startPosition();
        for (String move : new String[] {"b1c3", "g8f6", "g1f3"}) b.makeMove(b.parseUci(move));
        assertEquals(a.key(), b.key());
        assertNotEquals(Board.fromFen("4k3/8/8/8/8/8/8/4K3 w - - 0 1").key(),
                Board.fromFen("4k3/8/8/8/8/8/8/4K3 b - - 0 1").key());
    }

    @Test
    void sanHandlesChecksMatesCastlingPromotionAndDisambiguation() {
        Board board = Board.startPosition();
        String[] moves = {"f2f3", "e7e5", "g2g4"};
        for (String move : moves) board.makeMove(board.parseUci(move));
        assertEquals("Qh4#", San.of(board, board.parseUci("d8h4")));
        Board castle = Board.fromFen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1");
        assertEquals("O-O", San.of(castle, castle.parseUci("e1g1")));
        assertEquals("O-O-O", San.of(castle, castle.parseUci("e1c1")));
        Board knights = Board.fromFen("4k3/8/8/8/8/8/8/1N2KN2 w - - 0 1");
        assertEquals("Nbd2", San.of(knights, knights.parseUci("b1d2")));
        Board rooks = Board.fromFen("4k3/R7/8/8/8/8/R7/4K3 w - - 0 1");
        assertEquals("R7a5", San.of(rooks, rooks.parseUci("a7a5")));
        Board promote = Board.fromFen("1n2k3/P7/8/8/8/8/8/4K3 w - - 0 1");
        assertEquals("axb8=Q+", San.of(promote, promote.parseUci("a7b8q")));
        assertEquals("1. Nf3 Nf6", San.line(Board.startPosition(), new int[] {
                Board.startPosition().parseUci("g1f3"), Board.fromFen(
                        "rnbqkbnr/pppppppp/8/8/8/5N2/PPPPPPPP/RNBQKB1R b KQkq - 1 1").parseUci("g8f6")}));
    }

    @Test
    void detectsMateStalemateAndDraws() {
        assertEquals(GameStatus.CHECKMATE, Board.fromFen("7k/6Q1/6K1/8/8/8/8/8 b - - 0 1").status());
        assertEquals(GameStatus.STALEMATE, Board.fromFen("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1").status());
        assertEquals(GameStatus.FIFTY_MOVE_RULE, Board.fromFen("7k/8/6K1/8/8/8/8/R7 b - - 100 80").status());
        assertEquals(GameStatus.INSUFFICIENT_MATERIAL, Board.fromFen("7k/8/6K1/8/8/8/8/B7 b - - 0 1").status());
        assertEquals(GameStatus.INSUFFICIENT_MATERIAL, Board.fromFen("7k/8/1b4K1/8/8/8/8/B7 b - - 0 1").status());
        assertEquals(GameStatus.ONGOING, Board.fromFen("7k/8/b5K1/8/8/8/8/B7 b - - 0 1").status());
        assertEquals(GameStatus.ONGOING, Board.fromFen("7k/8/6K1/8/8/8/8/BN6 b - - 0 1").status());
        Board board = Board.startPosition();
        for (int i = 0; i < 2; i++) {
            for (String move : new String[] {"g1f3", "g8f6", "f3g1", "f6g8"}) {
                board.makeMove(board.parseUci(move));
            }
        }
        assertEquals(2, board.repetitionCount());
        assertEquals(GameStatus.THREEFOLD_REPETITION, board.status());
    }

    @Test
    void rejectsInvalidFen() {
        assertThrows(IllegalArgumentException.class, () -> Board.fromFen("8/8/8/8/8/8/8/8 w - - 0 1"));
        assertThrows(IllegalArgumentException.class, () -> Board.fromFen("4k3/8/8/8/8/8/8/4R1K1 w - - 0 1"));
        assertThrows(IllegalArgumentException.class, () -> Board.fromFen("4k3/8/8/8/8/8/8/4K3 x - - 0 1"));
    }

    @Test
    void mirrorSwapsColours() {
        Board mirrored = Board.fromFen("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1").mirrored();
        assertEquals("r3k2r/pppbbppp/2n2q1P/1P2p3/3pn3/BN2PNP1/P1PPQPB1/R3K2R b KQkq - 0 1", mirrored.toFen());
    }
}
