package net.talaatharb.chess.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Single-game PGN interchange; annotations and variations are ignored on import. */
public final class Pgn {
    private static final Pattern TAG = Pattern.compile("\\[([A-Za-z0-9_]+)\\s+\"((?:\\\\.|[^\"\\\\])*)\"\\s*\\]");
    private static final List<String> RESULTS = List.of("*", "1-0", "0-1", "1/2-1/2");

    public record Game(String fen, List<Integer> moves, Map<String, String> tags, String result) {
        public Game {
            moves = List.copyOf(moves);
            tags = Map.copyOf(tags);
        }
    }

    private Pgn() {}

    public static Game parse(String text) {
        if (text.isBlank()) throw new IllegalArgumentException("PGN is empty");
        Map<String, String> tags = new LinkedHashMap<>();
        List<String> tokens = new ArrayList<>();
        int variation = 0;
        for (int i = 0; i < text.length();) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c) || c == '\uFEFF') {
                i++;
            } else if (c == '{') {
                int end = text.indexOf('}', i + 1);
                if (end < 0) throw new IllegalArgumentException("Unclosed PGN comment");
                i = end + 1;
            } else if (c == ';' || c == '%') {
                while (i < text.length() && text.charAt(i) != '\n') i++;
            } else if (c == '(') {
                variation++;
                i++;
            } else if (c == ')') {
                if (variation == 0) throw new IllegalArgumentException("Unmatched PGN variation");
                variation--;
                i++;
            } else if (c == '[') {
                Matcher matcher = TAG.matcher(text);
                matcher.region(i, text.length());
                if (!matcher.lookingAt()) throw new IllegalArgumentException("Invalid PGN tag at " + i);
                if (variation == 0) {
                    if (!tokens.isEmpty()) throw new IllegalArgumentException("Import one PGN game at a time");
                    String value = matcher.group(2).replaceAll("\\\\(.)", "$1");
                    tags.put(matcher.group(1), value);
                }
                i = matcher.end();
            } else {
                int end = i + 1;
                while (end < text.length() && !Character.isWhitespace(text.charAt(end))
                        && "{}();[".indexOf(text.charAt(end)) < 0) end++;
                if (variation == 0) tokens.add(text.substring(i, end));
                i = end;
            }
        }
        if (variation != 0) throw new IllegalArgumentException("Unclosed PGN variation");
        String fen = tags.getOrDefault("FEN", Board.START_FEN);
        if ("1".equals(tags.get("SetUp")) && !tags.containsKey("FEN")) {
            throw new IllegalArgumentException("SetUp requires a FEN tag");
        }
        Board board = Board.fromFen(fen);
        List<Integer> moves = new ArrayList<>();
        String result = tags.getOrDefault("Result", "*");
        if (!RESULTS.contains(result)) throw new IllegalArgumentException("Invalid PGN result: " + result);
        boolean ended = false;
        for (String raw : tokens) {
            String token = raw.replaceFirst("^\\d+\\.(?:\\.\\.)?", "");
            if (token.isEmpty() || token.equals("...") || token.matches("\\$\\d+") || token.equals("e.p.")) continue;
            token = token.replaceAll("\\$\\d+", "").replaceAll("[!?]+$", "");
            if (RESULTS.contains(token)) {
                if (ended) throw new IllegalArgumentException("Multiple PGN results");
                if (tags.containsKey("Result") && !result.equals(token)) {
                    throw new IllegalArgumentException("PGN result tag and movetext disagree");
                }
                result = token;
                ended = true;
                continue;
            }
            if (ended) throw new IllegalArgumentException("Moves after PGN result; import one game at a time");
            int found = Move.NONE;
            MoveList legal = board.legalMoves();
            for (int i = 0; i < legal.size(); i++) {
                int move = legal.get(i);
                if (normalize(San.of(board, move)).equals(normalize(token))) {
                    if (found != Move.NONE) throw new IllegalArgumentException("Ambiguous PGN move: " + token);
                    found = move;
                }
            }
            if (found == Move.NONE) throw new IllegalArgumentException("Illegal PGN move " + token
                    + " at ply " + (moves.size() + 1));
            moves.add(found);
            board.makeMove(found);
        }
        return new Game(fen, moves, tags, result);
    }

    private static String normalize(String san) {
        return san.replace('0', 'O').replaceAll("[+#]+$", "");
    }

    public static String write(Game game) {
        if (!RESULTS.contains(game.result())) throw new IllegalArgumentException("Invalid PGN result");
        Board board = Board.fromFen(game.fen());
        Map<String, String> tags = new LinkedHashMap<>();
        for (String name : List.of("Event", "Site", "Date", "Round", "White", "Black")) {
            tags.put(name, game.tags().getOrDefault(name, name.equals("Date") ? "????.??.??" : "?"));
        }
        tags.putAll(game.tags());
        tags.put("Result", game.result());
        if (!board.toFen().equals(Board.START_FEN)) {
            tags.put("SetUp", "1");
            tags.put("FEN", board.toFen());
        } else {
            tags.remove("SetUp");
            tags.remove("FEN");
        }
        StringBuilder text = new StringBuilder();
        tags.forEach((name, value) -> {
            if (!name.matches("[A-Za-z0-9_]+") || value.contains("\n") || value.contains("\r")) {
                throw new IllegalArgumentException("Invalid PGN tag: " + name);
            }
            text.append('[').append(name).append(" \"").append(value.replace("\\", "\\\\")
                    .replace("\"", "\\\"")).append("\"]\n");
        });
        text.append('\n');
        for (int i = 0; i < game.moves().size(); i++) {
            int move = game.moves().get(i);
            if (!board.isLegal(move)) throw new IllegalArgumentException("Illegal export move at ply " + (i + 1));
            if (board.sideToMove() == Piece.WHITE) text.append(board.fullmoveNumber()).append(". ");
            else if (i == 0) text.append(board.fullmoveNumber()).append("... ");
            text.append(San.of(board, move)).append(' ');
            board.makeMove(move);
        }
        return text.append(game.result()).append('\n').toString();
    }

    public static String result(Board board) {
        return switch (board.status()) {
            case CHECKMATE -> board.sideToMove() == Piece.WHITE ? "0-1" : "1-0";
            case ONGOING -> "*";
            default -> "1/2-1/2";
        };
    }
}
