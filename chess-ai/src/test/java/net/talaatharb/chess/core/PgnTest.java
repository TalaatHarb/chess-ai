package net.talaatharb.chess.core;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class PgnTest {
    @Test
    void importsAnnotatedMainlineAndRoundTripsEscapedTags() {
        Pgn.Game game = Pgn.parse("""
                [Event "A \\"quoted\\" game"]
                [Result "1/2-1/2"]

                1.e4 {comment [not a tag]} e5 2.Nf3 $1 (2.Bc4 (2.d4) Nf6)
                Nc6 ; ignore this line
                3.Bb5 a6 4.Ba4 Nf6 5.0-0 Be7 1/2-1/2
                """);
        assertEquals(10, game.moves().size());
        assertEquals("A \"quoted\" game", game.tags().get("Event"));
        Pgn.Game copy = Pgn.parse(Pgn.write(game));
        assertEquals(game.moves(), copy.moves());
        assertEquals(game.result(), copy.result());
        assertEquals(game.tags().get("Event"), copy.tags().get("Event"));
        assertEquals(game.annotations(), copy.annotations());
        assertEquals(java.util.List.of("comment [not a tag]"), game.annotations().getFirst().comments());
        assertEquals(java.util.List.of(1), game.annotations().get(2).nags());
    }

    @Test
    void handlesBlackStartingFenPromotionAndGameResults() {
        Pgn.Game black = Pgn.parse("""
                [SetUp "1"]
                [FEN "7k/8/8/8/8/8/8/2Q3K1 b - - 0 90"]
                90...Kg8 91.Qd1 *
                """);
        assertTrue(Pgn.write(black).contains("90... Kg8"));
        assertEquals(black.moves(), Pgn.parse(Pgn.write(black)).moves());
        Pgn.Game promotion = Pgn.parse("""
                [FEN "1n2k3/P7/8/8/8/8/8/4K3 w - - 0 1"]
                1.axb8=Q+ *
                """);
        assertEquals(Piece.QUEEN, Move.promotion(promotion.moves().getFirst()));
        Pgn.Game mate = Pgn.parse("1.f3 e5 2.g4 Qh4# 0-1");
        Board board = Board.startPosition();
        mate.moves().forEach(board::makeMove);
        assertEquals("0-1", Pgn.result(board));
    }

    @Test
    void parsesCollectionsWithQuotedDelimitersCommentsNagsAndBlackStarts() {
        java.util.List<Pgn.Game> games = Pgn.parseAll("""
                [Event "First * [not another game]"]
                {opening note} 1.e4! {[%eval 0.25]} e5$2 ; reply note
                2.Nf3 (2.Bc4 {ignored} (2.d4) Nf6) Nc6 * {end note}

                [Event "Second"]
                [FEN "7k/8/8/8/8/8/8/2Q3K1 b - - 0 90"]
                90...Kg8 91.Qd1 1/2-1/2
                """);
        assertEquals(2, games.size());
        assertEquals(java.util.List.of("opening note"), games.getFirst().leadingComments());
        assertEquals(java.util.List.of(1), games.getFirst().annotations().getFirst().nags());
        assertEquals(java.util.List.of(2), games.getFirst().annotations().get(1).nags());
        assertEquals(java.util.List.of("reply note"), games.getFirst().annotations().get(1).comments());
        assertEquals(java.util.List.of("end note"), games.getFirst().annotations().getLast().comments());
        java.util.List<Pgn.Game> copy = Pgn.parseAll(Pgn.writeAll(games));
        for (int i = 0; i < games.size(); i++) {
            assertEquals(games.get(i).moves(), copy.get(i).moves());
            assertEquals(games.get(i).annotations(), copy.get(i).annotations());
            assertEquals(games.get(i).leadingComments(), copy.get(i).leadingComments());
            assertEquals(games.get(i).result(), copy.get(i).result());
        }
        assertEquals(2, Pgn.parseAll("1.e4 e5 *\n1.d4 d5 *").size());
        assertThrows(IllegalArgumentException.class, () -> Pgn.parseAll("1.e4 *\n1.d5 *"));
        assertThrows(IllegalArgumentException.class, () -> Pgn.parseAll("1.e4 $256 *"));
        assertThrows(IllegalArgumentException.class, () -> Pgn.parseAll("1.e4 [Event \"missing result\"] *"));
    }

    @Test
    void rejectsMalformedIllegalAndMultipleGames() {
        for (String text : new String[] {"", "1.e5 *", "1.e4 {oops", "1.e4 (e5", "1.e4 )",
                "1.e4 * 1.d4 *", "[SetUp \"1\"] *", "[Result \"1-0\"] 1.e4 0-1",
                "1.e4 * [Event \"next\"] 1.d4 *"}) {
            assertThrows(IllegalArgumentException.class, () -> Pgn.parse(text), text);
        }
    }
}
