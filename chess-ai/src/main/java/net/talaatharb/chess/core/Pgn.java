package net.talaatharb.chess.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Mainline PGN collections with comments and NAGs; recursive variations are ignored. */
public final class Pgn {
    private static final Pattern TAG = Pattern.compile("\\[([A-Za-z0-9_]+)\\s+\"((?:\\\\.|[^\"\\\\])*)\"\\s*\\]");
    private static final List<String> RESULTS = List.of("*", "1-0", "0-1", "1/2-1/2");

    public record Annotation(List<String> comments, List<Integer> nags) {
        public static final Annotation EMPTY = new Annotation(List.of(), List.of());

        public Annotation {
            comments = List.copyOf(comments);
            nags = List.copyOf(nags);
            for (int nag : nags) {
                if (nag < 0 || nag > 255) throw new IllegalArgumentException("NAG must be 0..255");
            }
        }
    }

    public record Game(String fen, List<Integer> moves, Map<String, String> tags, String result,
            List<Annotation> annotations, List<String> leadingComments) {
        public Game {
            moves = List.copyOf(moves);
            tags = Map.copyOf(tags);
            annotations = List.copyOf(annotations);
            leadingComments = List.copyOf(leadingComments);
            if (annotations.size() != moves.size()) throw new IllegalArgumentException("One annotation per ply required");
        }

        public Game(String fen, List<Integer> moves, Map<String, String> tags, String result) {
            this(fen, moves, tags, result, java.util.Collections.nCopies(moves.size(), Annotation.EMPTY), List.of());
        }
    }

    private record Token(char kind, String text) {}

    private Pgn() {}

    public static Game parse(String text) {
        List<Game> games = parseAll(text);
        if (games.size() != 1) throw new IllegalArgumentException("Select one game from the PGN collection");
        return games.getFirst();
    }

    public static List<Game> parseAll(String text) {
        if (text.isBlank()) throw new IllegalArgumentException("PGN is empty");
        List<Token> tokens = new ArrayList<>();
        int variation = 0;
        for (int i = 0; i < text.length();) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c) || c == '\uFEFF') {
                i++;
            } else if (c == '{') {
                int end = text.indexOf('}', i + 1);
                if (end < 0) throw new IllegalArgumentException("Unclosed PGN comment");
                if (variation == 0) tokens.add(new Token('C', text.substring(i + 1, end).trim()));
                i = end + 1;
            } else if (c == ';' || c == '%') {
                int begin = i + 1;
                while (i < text.length() && text.charAt(i) != '\n') i++;
                if (c == ';' && variation == 0) tokens.add(new Token('C', text.substring(begin, i).trim()));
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
                if (variation == 0) tokens.add(new Token('T', matcher.group()));
                i = matcher.end();
            } else if (c == '}') {
                throw new IllegalArgumentException("Unmatched PGN comment");
            } else {
                int end = i + 1;
                while (end < text.length() && !Character.isWhitespace(text.charAt(end))
                        && "{}();[".indexOf(text.charAt(end)) < 0) end++;
                if (variation == 0) tokens.add(new Token('M', text.substring(i, end)));
                i = end;
            }
        }
        if (variation != 0) throw new IllegalArgumentException("Unclosed PGN variation");
        List<Game> games = new ArrayList<>();
        List<Token> current = new ArrayList<>();
        boolean ended = false;
        boolean hasMoves = false;
        for (Token token : tokens) {
            if (ended && token.kind != 'C') {
                games.add(parseGame(current));
                current = new ArrayList<>();
                ended = false;
                hasMoves = false;
            }
            if (token.kind == 'T' && hasMoves) throw new IllegalArgumentException("Missing result before next PGN game");
            current.add(token);
            if (token.kind == 'M') {
                String move = stripNumber(token.text);
                if (RESULTS.contains(move)) ended = true;
                if (!move.isEmpty() && !move.equals("...") && !move.startsWith("$")) hasMoves = true;
            }
        }
        if (!current.isEmpty()) games.add(parseGame(current));
        if (games.isEmpty()) throw new IllegalArgumentException("PGN contains no games");
        return List.copyOf(games);
    }

    private static String stripNumber(String token) {
        return token.replaceFirst("^\\d+\\.(?:\\.\\.)?", "");
    }

    private static Game parseGame(List<Token> tokens) {
        Map<String, String> tags = new LinkedHashMap<>();
        for (Token token : tokens) {
            if (token.kind != 'T') continue;
            Matcher matcher = TAG.matcher(token.text);
            if (!matcher.matches()) throw new IllegalArgumentException("Invalid PGN tag");
            if (tags.put(matcher.group(1), matcher.group(2).replaceAll("\\\\(.)", "$1")) != null) {
                throw new IllegalArgumentException("Duplicate PGN tag: " + matcher.group(1));
            }
        }
        String fen = tags.getOrDefault("FEN", Board.START_FEN);
        if ("1".equals(tags.get("SetUp")) && !tags.containsKey("FEN")) {
            throw new IllegalArgumentException("SetUp requires a FEN tag");
        }
        Board board = Board.fromFen(fen);
        List<Integer> moves = new ArrayList<>();
        List<List<String>> comments = new ArrayList<>();
        List<List<Integer>> nags = new ArrayList<>();
        List<String> leading = new ArrayList<>();
        String result = tags.getOrDefault("Result", "*");
        if (!RESULTS.contains(result)) throw new IllegalArgumentException("Invalid PGN result: " + result);
        boolean ended = false;
        for (Token item : tokens) {
            if (item.kind == 'T') continue;
            if (item.kind == 'C') {
                (moves.isEmpty() ? leading : comments.getLast()).add(item.text);
                continue;
            }
            String token = stripNumber(item.text);
            if (token.isEmpty() || token.equals("...") || token.equals("e.p.")) continue;
            if (token.matches("\\$\\d+")) {
                if (moves.isEmpty()) throw new IllegalArgumentException("NAG before first move");
                nags.getLast().add(Integer.parseInt(token.substring(1)));
                continue;
            }
            List<Integer> moveNags = new ArrayList<>();
            Matcher nag = Pattern.compile("\\$(\\d+)").matcher(token);
            while (nag.find()) moveNags.add(Integer.parseInt(nag.group(1)));
            token = token.replaceAll("\\$\\d+", "");
            Matcher suffix = Pattern.compile("([!?]+)$").matcher(token);
            if (suffix.find()) {
                int value = switch (suffix.group()) {
                    case "!" -> 1; case "?" -> 2; case "!!" -> 3; case "??" -> 4; case "!?" -> 5; case "?!" -> 6;
                    default -> throw new IllegalArgumentException("Invalid annotation: " + suffix.group());
                };
                moveNags.add(value);
                token = token.substring(0, suffix.start());
            }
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
            comments.add(new ArrayList<>());
            nags.add(moveNags);
            board.makeMove(found);
        }
        List<Annotation> annotations = new ArrayList<>();
        for (int i = 0; i < moves.size(); i++) annotations.add(new Annotation(comments.get(i), nags.get(i)));
        return new Game(fen, moves, tags, result, annotations, leading);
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
        appendComments(text, game.leadingComments());
        for (int i = 0; i < game.moves().size(); i++) {
            int move = game.moves().get(i);
            if (!board.isLegal(move)) throw new IllegalArgumentException("Illegal export move at ply " + (i + 1));
            if (board.sideToMove() == Piece.WHITE) text.append(board.fullmoveNumber()).append(". ");
            else if (i == 0) text.append(board.fullmoveNumber()).append("... ");
            text.append(San.of(board, move)).append(' ');
            Annotation annotation = game.annotations().get(i);
            for (int nag : annotation.nags()) text.append('$').append(nag).append(' ');
            appendComments(text, annotation.comments());
            board.makeMove(move);
        }
        return text.append(game.result()).append('\n').toString();
    }

    private static void appendComments(StringBuilder text, List<String> comments) {
        for (String comment : comments) {
            if (comment.contains("{") || comment.contains("}")) throw new IllegalArgumentException("Invalid PGN comment");
            text.append('{').append(comment).append("} ");
        }
    }

    public static String writeAll(List<Game> games) {
        if (games.isEmpty()) throw new IllegalArgumentException("No PGN games to export");
        return String.join("\n", games.stream().map(Pgn::write).toList());
    }

    public static String result(Board board) {
        return switch (board.status()) {
            case CHECKMATE -> board.sideToMove() == Piece.WHITE ? "0-1" : "1-0";
            case ONGOING -> "*";
            default -> "1/2-1/2";
        };
    }
}
