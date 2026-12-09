package net.talaatharb.chess.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class OpeningCatalogTest {
    private static Board line(String... moves) {
        Board board = Board.startPosition();
        for (String move : moves) board.makeMove(board.parseUci(move));
        return board;
    }

    @Test
    void everyPresetHasLegalPgnAndMatchingFen() {
        assertTrue(OpeningCatalog.all().size() >= 20);
        for (OpeningCatalog.Opening opening : OpeningCatalog.all()) {
            Pgn.Game game = Pgn.parse(opening.pgn() + " *");
            Board board = Board.startPosition();
            game.moves().forEach(board::makeMove);
            assertEquals(opening.moves(), game.moves());
            assertEquals(opening.fen(), board.toFen());
            assertEquals(opening, OpeningCatalog.at(board).orElseThrow());
        }
    }

    @Test
    void identifiesTranspositionsFenAndMostRecentEarlierPosition() {
        Board italian = line("e2e4", "e7e5", "g1f3", "b8c6", "f1c4");
        Board transposed = line("e2e4", "e7e5", "f1c4", "b8c6", "g1f3");
        assertEquals(italian.toFen(), transposed.toFen());
        assertEquals("Italian Game", OpeningCatalog.at(transposed).orElseThrow().name());
        String oldFen = italian.toFen();
        italian.makeMove(italian.parseUci("g8f6"));
        OpeningCatalog.Match last = OpeningCatalog.identify(italian).orElseThrow();
        assertEquals("Italian Game", last.opening().name());
        assertEquals(1, last.pliesAgo());
        italian.unmakeMove();
        assertEquals(0, OpeningCatalog.identify(italian).orElseThrow().pliesAgo());
        assertEquals("Italian Game", OpeningCatalog.at(Board.fromFen(oldFen.replace(" 3 3", " 77 99")))
                .orElseThrow().name());
        assertTrue(OpeningCatalog.identify(Board.startPosition()).isEmpty());
        assertTrue(OpeningCatalog.identify(Board.fromFen("7k/8/8/8/8/8/8/K7 w - - 0 1")).isEmpty());
    }

    @Test
    void respectsSideAndCastlingRightsAndNeverMutatesHistory() {
        Board original = line("e2e4", "e7e5", "g1f3", "b8c6", "f1c4");
        String fen = original.toFen();
        long key = original.key();
        int history = original.historySize();
        assertTrue(OpeningCatalog.at(Board.fromFen(fen.replace(" b KQkq ", " w KQkq "))).isEmpty());
        assertTrue(OpeningCatalog.at(Board.fromFen(fen.replace(" KQkq ", " - "))).isEmpty());
        OpeningCatalog.identify(original);
        assertEquals(fen, original.toFen());
        assertEquals(key, original.key());
        assertEquals(history, original.historySize());
        assertThrows(UnsupportedOperationException.class, () -> OpeningCatalog.all().clear());
        assertThrows(UnsupportedOperationException.class, () -> OpeningCatalog.all().getFirst().moves().add(0));
    }
}
