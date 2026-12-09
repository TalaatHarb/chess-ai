package net.talaatharb.chess.engine;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.core.Pgn;
import net.talaatharb.chess.core.Piece;
import net.talaatharb.chess.core.San;
import net.talaatharb.chess.core.OpeningCatalog;

public final class MatchRunner {
    public record Config(int games, int maxPlies, String fen, List<Integer> openingMoves) {
        public Config {
            if (games < 1 || games > 1000) throw new IllegalArgumentException("Games must be 1..1000");
            if (maxPlies < 1 || maxPlies > 1000) throw new IllegalArgumentException("Move limit must be 1..1000 plies");
            fen = Board.fromFen(fen).toFen();
            openingMoves = List.copyOf(openingMoves);
            Board board = Board.fromFen(fen);
            for (int move : openingMoves) {
                if (!board.isLegal(move)) throw new IllegalArgumentException("Illegal opening move at ply "
                        + (board.historySize() + 1));
                board.makeMove(move);
            }
        }

        public Config(int games, int maxPlies, String fen) { this(games, maxPlies, fen, List.of()); }
    }

    public record Decision(int move, Integer score, int depth, long nodes, long timeMs, List<Integer> pv) {
        public Decision { pv = List.copyOf(pv); }
        public static Decision from(SearchResult search) {
            return new Decision(search.bestMove, search.depth == 0 ? null : search.score, search.depth,
                    search.workers.isEmpty() ? search.nodes : search.totalWorkerNodes, search.timeMs,
                    java.util.Arrays.stream(search.pv).boxed().toList());
        }
        public static Decision move(int move) { return new Decision(move, null, 0, 0, 0, List.of()); }
    }

    @FunctionalInterface
    public interface Engine { Decision choose(Board board, BooleanSupplier stop); }
    public record Player(String name, String settings, Supplier<Engine> newGame) {}
    public enum Ending { CHECKMATE, DRAW, MOVE_LIMIT, STOPPED }
    public record Played(Pgn.Game game, boolean aWhite, Ending ending) {}
    public record Progress(int gameNumber, int ply, String fen, String lastMove, Pgn.Game current,
            List<Played> games) {
        public Progress { games = List.copyOf(games); }
    }
    public record Result(List<Played> games, boolean stopped) {
        public Result { games = List.copyOf(games); }
        public Optional<EloEstimate> elo() {
            int wins = 0, draws = 0, losses = 0;
            for (Played played : games) {
                String result = played.game.result();
                if (result.equals("1/2-1/2")) draws++;
                else if (!result.equals("*")) {
                    if (result.equals(played.aWhite ? "1-0" : "0-1")) wins++;
                    else losses++;
                }
            }
            return EloEstimate.of(wins, draws, losses);
        }
    }

    private MatchRunner() {}

    public static Result run(Player a, Player b, Config config, BooleanSupplier stop, Consumer<Progress> listener) {
        List<Played> games = new ArrayList<>();
        for (int number = 1; number <= config.games; number++) {
            if (stop.getAsBoolean()) return new Result(games, true);
            boolean aWhite = number % 2 == 1;
            Engine aEngine = a.newGame.get();
            Engine bEngine = b.newGame.get();
            Board board = Board.fromFen(config.fen);
            List<Integer> moves = new ArrayList<>(config.openingMoves);
            List<Pgn.Annotation> annotations = new ArrayList<>(
                    java.util.Collections.nCopies(moves.size(), Pgn.Annotation.EMPTY));
            moves.forEach(board::makeMove);
            String lastMove = "";
            Ending ending;
            while (true) {
                if (stop.getAsBoolean()) { ending = Ending.STOPPED; break; }
                if (board.status().finished()) {
                    ending = board.status() == net.talaatharb.chess.core.GameStatus.CHECKMATE
                            ? Ending.CHECKMATE : Ending.DRAW;
                    break;
                }
                if (moves.size() - config.openingMoves.size() >= config.maxPlies) { ending = Ending.MOVE_LIMIT; break; }
                boolean aTurn = (board.sideToMove() == Piece.WHITE) == aWhite;
                Decision decision;
                try {
                    decision = (aTurn ? aEngine : bEngine).choose(board.copy(), stop);
                } catch (RuntimeException error) {
                    throw new IllegalStateException("Engine " + (aTurn ? a.name : b.name) + " failed in game "
                            + number + " at ply " + (moves.size() + 1), error);
                }
                if (stop.getAsBoolean()) { ending = Ending.STOPPED; break; }
                if (decision == null || !board.isLegal(decision.move)) {
                    throw new IllegalStateException("Illegal engine move from " + (aTurn ? a.name : b.name)
                            + " in game " + number + " at ply " + (moves.size() + 1));
                }
                lastMove = San.of(board, decision.move);
                annotations.add(annotation(board, decision));
                moves.add(decision.move);
                board.makeMove(decision.move);
                if (listener != null) listener.accept(new Progress(number, moves.size(), board.toFen(), lastMove,
                        game(a, b, config, number, aWhite, board, moves, annotations, "*", "in progress"), games));
            }
            String result = ending == Ending.CHECKMATE || ending == Ending.DRAW ? Pgn.result(board) : "*";
            Pgn.Game game = game(a, b, config, number, aWhite, board, moves, annotations, result, ending.toString());
            games.add(new Played(game, aWhite, ending));
            if (listener != null) listener.accept(new Progress(number, moves.size(), board.toFen(), lastMove, game, games));
            if (ending == Ending.STOPPED) return new Result(games, true);
        }
        return new Result(games, false);
    }

    private static Pgn.Game game(Player a, Player b, Config config, int number, boolean aWhite,
            Board board, List<Integer> moves, List<Pgn.Annotation> annotations, String result, String termination) {
        Map<String, String> tags = new LinkedHashMap<>();
        tags.put("Event", "Chess AI Explorer engine match");
        tags.put("Site", "Local");
        tags.put("Date", LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy.MM.dd")));
        tags.put("Round", String.valueOf(number));
        tags.put("White", aWhite ? a.name : b.name);
        tags.put("Black", aWhite ? b.name : a.name);
        tags.put("WhiteSettings", aWhite ? a.settings : b.settings);
        tags.put("BlackSettings", aWhite ? b.settings : a.settings);
        tags.put("Termination", termination);
        tags.put("PlyCount", String.valueOf(moves.size()));
        OpeningCatalog.identify(board).ifPresent(match -> {
            tags.put("ECO", match.opening().eco());
            tags.put("Opening", match.opening().name());
        });
        return new Pgn.Game(config.fen, moves, tags, result, annotations, List.of());
    }

    private static Pgn.Annotation annotation(Board position, Decision decision) {
        StringBuilder text = new StringBuilder();
        if (decision.score != null) {
            int whiteScore = position.sideToMove() == Piece.WHITE ? decision.score : -decision.score;
            String score = SearchResult.isMate(whiteScore) ? SearchResult.format(whiteScore)
                    : String.format(java.util.Locale.ROOT, "%.2f", whiteScore / 100.0);
            text.append("[%eval ").append(score).append("] ");
        }
        text.append("depth ").append(decision.depth).append("; nodes ").append(decision.nodes)
                .append("; time ").append(decision.timeMs).append(" ms");
        Board replay = position.copy();
        List<String> pv = new ArrayList<>();
        for (int move : decision.pv) {
            if (!replay.isLegal(move)) throw new IllegalStateException("Illegal engine principal variation");
            pv.add(San.of(replay, move));
            replay.makeMove(move);
        }
        if (!pv.isEmpty()) text.append("; PV ").append(String.join(" ", pv));
        return new Pgn.Annotation(List.of(text.toString()), List.of());
    }
}
