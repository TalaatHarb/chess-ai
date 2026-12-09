package net.talaatharb.chess.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Small curated catalog of named positions, reached by legal mainline PGN moves. */
public final class OpeningCatalog {
    public record Opening(String eco, String name, String pgn, List<Integer> moves, String fen) {
        public Opening {
            moves = List.copyOf(moves);
        }

        @Override public String toString() { return eco + " - " + name; }
    }

    /** pliesAgo is zero for the current position, positive for the last known position. */
    public record Match(Opening opening, int pliesAgo) {}

    private static final List<Opening> OPENINGS;
    private static final Map<String, Opening> POSITIONS;

    static {
        List<Opening> entries = new ArrayList<>();
        Map<String, Opening> positions = new LinkedHashMap<>();
        add(entries, positions, "B00", "King's Pawn Opening", "1. e4");
        add(entries, positions, "C20", "King's Pawn Game", "1. e4 e5");
        add(entries, positions, "C40", "King's Knight Opening", "1. e4 e5 2. Nf3");
        add(entries, positions, "C50", "Italian Game", "1. e4 e5 2. Nf3 Nc6 3. Bc4");
        add(entries, positions, "C60", "Ruy Lopez", "1. e4 e5 2. Nf3 Nc6 3. Bb5");
        add(entries, positions, "C20", "Bishop's Opening", "1. e4 e5 2. Bc4");
        add(entries, positions, "C44", "Scotch Game", "1. e4 e5 2. Nf3 Nc6 3. d4");
        add(entries, positions, "C42", "Petrov's Defence", "1. e4 e5 2. Nf3 Nf6");
        add(entries, positions, "C30", "King's Gambit", "1. e4 e5 2. f4");
        add(entries, positions, "B20", "Sicilian Defence", "1. e4 c5");
        add(entries, positions, "B90", "Sicilian Defence: Najdorf Variation",
                "1. e4 c5 2. Nf3 d6 3. d4 cxd4 4. Nxd4 Nf6 5. Nc3 a6");
        add(entries, positions, "C00", "French Defence", "1. e4 e6");
        add(entries, positions, "B10", "Caro-Kann Defence", "1. e4 c6");
        add(entries, positions, "B01", "Scandinavian Defence", "1. e4 d5");
        add(entries, positions, "B07", "Pirc Defence", "1. e4 d6 2. d4 Nf6 3. Nc3 g6");
        add(entries, positions, "A40", "Queen's Pawn Opening", "1. d4");
        add(entries, positions, "D00", "Queen's Pawn Game", "1. d4 d5");
        add(entries, positions, "D06", "Queen's Gambit", "1. d4 d5 2. c4");
        add(entries, positions, "D30", "Queen's Gambit Declined", "1. d4 d5 2. c4 e6");
        add(entries, positions, "D10", "Slav Defence", "1. d4 d5 2. c4 c6");
        add(entries, positions, "E00", "Catalan Opening", "1. d4 Nf6 2. c4 e6 3. g3");
        add(entries, positions, "E20", "Nimzo-Indian Defence", "1. d4 Nf6 2. c4 e6 3. Nc3 Bb4");
        add(entries, positions, "E60", "King's Indian Defence", "1. d4 Nf6 2. c4 g6 3. Nc3 Bg7");
        add(entries, positions, "A80", "Dutch Defence", "1. d4 f5");
        add(entries, positions, "A10", "English Opening", "1. c4");
        add(entries, positions, "A04", "Reti Opening", "1. Nf3");
        OPENINGS = List.copyOf(entries);
        POSITIONS = Map.copyOf(positions);
    }

    private OpeningCatalog() {}

    private static void add(List<Opening> entries, Map<String, Opening> positions, String eco, String name, String pgn) {
        Pgn.Game game = Pgn.parse(pgn + " *");
        Board board = Board.startPosition();
        game.moves().forEach(board::makeMove);
        Opening opening = new Opening(eco, name, pgn, game.moves(), board.toFen());
        if (positions.putIfAbsent(positionKey(board), opening) != null) {
            throw new IllegalStateException("Duplicate opening position: " + name);
        }
        entries.add(opening);
    }

    public static List<Opening> all() { return OPENINGS; }

    /** Matches placement, side, castling and en passant, ignoring move clocks. */
    public static Optional<Opening> at(Board board) {
        return Optional.ofNullable(POSITIONS.get(positionKey(board)));
    }

    /** Uses recorded history, so identification survives a departure from the catalog. */
    public static Optional<Match> identify(Board board) {
        Board previous = board.copy();
        int ago = 0;
        do {
            Opening opening = POSITIONS.get(positionKey(previous));
            if (opening != null) return Optional.of(new Match(opening, ago));
            if (previous.historySize() == 0) break;
            previous.unmakeMove();
            ago++;
        } while (true);
        return Optional.empty();
    }

    private static String positionKey(Board board) {
        String[] parts = board.toFen().split(" ");
        return String.join(" ", parts[0], parts[1], parts[2], parts[3]);
    }
}
