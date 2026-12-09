package net.talaatharb.chess.engine;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.core.Piece;

/** Headless UCI endpoint; command input stays responsive during asynchronous search. */
public final class Uci implements AutoCloseable {
    private final PrintWriter output;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Board position = Board.startPosition();
    private int hashMb = 16;
    private TranspositionTable table = new TranspositionTable(tableBits(16));
    private String evaluation = "Tapered";
    private boolean pvs = true;
    private boolean killers = true;
    private boolean history = true;
    private boolean nullMove;
    private boolean lmr;
    private boolean futility;
    private boolean seeOrdering;
    private boolean seePruning;
    private boolean checkExtensions;
    private boolean mateDistance;
    private int threads = 1;
    private long generation;
    private AtomicBoolean stop = new AtomicBoolean();

    public Uci(PrintWriter output) {
        this.output = output;
    }

    public void run(BufferedReader input) throws IOException {
        for (String line; (line = input.readLine()) != null;) {
            if (!command(line)) break;
        }
    }

    public synchronized boolean command(String line) {
        String[] tokens = line.trim().split("\\s+");
        try {
            switch (tokens[0]) {
                case "uci" -> {
                    send("id name Chess AI Explorer");
                    send("id author TalaatHarb");
                    send("option name Hash type spin default 16 min 1 max 256");
                    send("option name Evaluation type combo default Tapered var Material var PST var Tapered");
                    send("option name PVS type check default true");
                    send("option name KillerMoves type check default true");
                    send("option name HistoryHeuristic type check default true");
                    send("option name NullMove type check default false");
                    send("option name LMR type check default false");
                    send("option name Futility type check default false");
                    send("option name SEEOrdering type check default false");
                    send("option name SEEPruning type check default false");
                    send("option name CheckExtensions type check default false");
                    send("option name MateDistance type check default false");
                    send("option name Threads type spin default 1 min 1 max 8");
                    send("option name Clear Hash type button");
                    send("uciok");
                }
                case "isready" -> send("readyok");
                case "ucinewgame" -> {
                    cancel();
                    table = new TranspositionTable(tableBits(hashMb));
                }
                case "setoption" -> setOption(line);
                case "position" -> setPosition(tokens);
                case "go" -> go(tokens);
                case "stop" -> {
                    stop.set(true);
                    notifyAll();
                }
                case "quit" -> {
                    cancel();
                    return false;
                }
                case "", "debug" -> { }
                default -> send("info string unsupported command: " + tokens[0]);
            }
        } catch (IllegalArgumentException error) {
            send("info string error: " + error.getMessage());
        }
        return true;
    }

    private void setOption(String line) {
        String[] parts = line.trim().split("\\s+name\\s+", 2);
        if (parts.length != 2) throw new IllegalArgumentException("setoption requires name");
        String[] option = parts[1].split("\\s+value\\s+", 2);
        String name = option[0].trim();
        String value = option.length == 2 ? option[1].trim() : "";
        if (name.equals("Clear Hash")) {
            cancel();
            table = new TranspositionTable(tableBits(hashMb));
            return;
        }
        switch (name) {
            case "Hash" -> {
                int mb = number(value, 1, 256);
                cancel();
                hashMb = mb;
                table = new TranspositionTable(tableBits(mb));
            }
            case "Evaluation" -> {
                if (!Arrays.asList("Material", "PST", "Tapered").contains(value)) {
                    throw new IllegalArgumentException("Evaluation must be Material, PST or Tapered");
                }
                cancel();
                evaluation = value;
                table = new TranspositionTable(tableBits(hashMb));
            }
            case "PVS" -> { boolean flag = flag(value); cancel(); pvs = flag; }
            case "KillerMoves" -> { boolean flag = flag(value); cancel(); killers = flag; }
            case "HistoryHeuristic" -> { boolean flag = flag(value); cancel(); history = flag; }
            case "NullMove" -> {
                boolean flag = flag(value); cancel(); nullMove = flag;
                table = new TranspositionTable(tableBits(hashMb));
            }
            case "Threads" -> { int count = number(value, 1, 8); cancel(); threads = count; }
            case "LMR", "Futility", "SEEOrdering", "SEEPruning", "CheckExtensions", "MateDistance" -> {
                boolean flag = flag(value);
                cancel();
                switch (name) {
                    case "LMR" -> lmr = flag;
                    case "Futility" -> futility = flag;
                    case "SEEOrdering" -> seeOrdering = flag;
                    case "SEEPruning" -> seePruning = flag;
                    case "CheckExtensions" -> checkExtensions = flag;
                    case "MateDistance" -> mateDistance = flag;
                    default -> throw new IllegalArgumentException("Unknown search option: " + name);
                }
                table = new TranspositionTable(tableBits(hashMb));
            }
            default -> throw new IllegalArgumentException("Unknown option: " + name);
        }
    }

    private static int tableBits(int mb) {
        // Primitive TT entries use 18 bytes; allow headroom for array headers.
        return 31 - Integer.numberOfLeadingZeros(mb * 1024 * 1024 / 20);
    }

    private static boolean flag(String value) {
        if (!value.equals("true") && !value.equals("false")) throw new IllegalArgumentException("Expected true or false");
        return Boolean.parseBoolean(value);
    }

    private static int number(String value, int min, int max) {
        int number = Integer.parseInt(value);
        if (number < min || number > max) throw new IllegalArgumentException("Value must be " + min + ".." + max);
        return number;
    }

    private void setPosition(String[] tokens) {
        if (tokens.length < 2) throw new IllegalArgumentException("position requires startpos or fen");
        int moves = Arrays.asList(tokens).indexOf("moves");
        int end = moves < 0 ? tokens.length : moves;
        Board next;
        if (tokens[1].equals("startpos") && end == 2) next = Board.startPosition();
        else if (tokens[1].equals("fen") && end == 8) next = Board.fromFen(String.join(" ", Arrays.copyOfRange(tokens, 2, end)));
        else throw new IllegalArgumentException("Invalid position command");
        for (int i = moves < 0 ? tokens.length : moves + 1; i < tokens.length; i++) {
            next.makeMove(next.parseUci(tokens[i]));
        }
        cancel();
        position = next;
        table = new TranspositionTable(tableBits(hashMb));
    }

    private void go(String[] tokens) {
        int depth = 64;
        long movetime = -1, remaining = -1, increment = 0;
        int movesToGo = 30;
        boolean infinite = false;
        for (int i = 1; i < tokens.length; i++) {
            String token = tokens[i];
            if (token.equals("infinite")) { infinite = true; continue; }
            if (!Arrays.asList("depth", "movetime", "wtime", "btime", "winc", "binc", "movestogo").contains(token)
                    || i + 1 == tokens.length) {
                throw new IllegalArgumentException("Unsupported go limit: " + token);
            }
            long value = Long.parseLong(tokens[++i]);
            if (value < 0 || value > Integer.MAX_VALUE) throw new IllegalArgumentException("Invalid go limit");
            switch (token) {
                case "depth" -> depth = number(Long.toString(value), 1, 64);
                case "movetime" -> movetime = Math.max(1, value);
                case "movestogo" -> movesToGo = number(Long.toString(value), 1, Integer.MAX_VALUE);
                case "wtime", "btime" -> {
                    if (token.equals(position.sideToMove() == Piece.WHITE ? "wtime" : "btime")) remaining = value;
                }
                case "winc", "binc" -> {
                    if (token.equals(position.sideToMove() == Piece.WHITE ? "winc" : "binc")) increment = value;
                }
                default -> throw new IllegalArgumentException("Unsupported go limit");
            }
        }
        long budget = infinite ? 0 : movetime >= 0 ? movetime : remaining >= 0
                ? Math.max(1, Math.min(Math.max(1, remaining - 20), remaining / movesToGo + increment / 2)) : 0;
        cancel();
        long id = generation;
        AtomicBoolean flag = stop;
        Board snapshot = position.copy();
        TranspositionTable cache = table;
        Evaluator evaluator = switch (evaluation) {
            case "Material" -> new MaterialEvaluator();
            case "PST" -> new PstEvaluator();
            default -> new TaperedEvaluator();
        };
        SearchConfig config = new SearchConfig().depth(depth).iterativeDeepening(true).timeLimitMs(budget)
                .quiescence(true).historyAware(true).principalVariationSearch(pvs).killerMoves(killers)
                .historyHeuristic(history).nullMovePruning(nullMove).lateMoveReductions(lmr)
                .futilityPruning(futility).seeOrdering(seeOrdering).seePruning(seePruning)
                .checkExtensions(checkExtensions).mateDistancePruning(mateDistance);
        int workerCount = threads;
        boolean waitForStop = infinite;
        long deadline = budget > 0 ? System.nanoTime() + budget * 1_000_000L : Long.MAX_VALUE;
        worker.submit(() -> {
            try {
                SearchResult result = LazySmp.run(snapshot, config, evaluator, cache, workerCount,
                        () -> flag.get() || System.nanoTime() >= deadline,
                        iteration -> emit(id, "info depth " + iteration.depth() + " score " + score(iteration.score())
                                + " nodes " + iteration.nodes() + " time " + iteration.timeMs()));
                synchronized (this) {
                    while (waitForStop && generation == id && !flag.get()) wait();
                    if (generation == id) {
                        String pv = String.join(" ", Arrays.stream(result.pv).mapToObj(Move::toUci).toList());
                        for (SearchResult.Worker helper : result.workers) {
                            send("info string worker " + helper.index() + " depth " + helper.depth()
                                    + " nodes " + helper.nodes() + " bestmove " + helper.bestMove());
                        }
                        long nodes = result.workers.isEmpty() ? result.nodes : result.totalWorkerNodes;
                        send("info depth " + result.depth + " score " + score(result.score) + " nodes " + nodes
                                + " time " + result.timeMs + " pv " + pv);
                        send("bestmove " + Move.toUci(result.bestMove));
                    }
                }
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException error) {
                emit(id, "info string search error: " + error.getMessage());
                emit(id, "bestmove 0000");
            }
        });
    }

    private static String score(int score) {
        if (!SearchResult.isMate(score)) return "cp " + score;
        int moves = (Search.MATE - Math.abs(score) + 1) / 2;
        return "mate " + (score < 0 ? -moves : moves);
    }

    private synchronized void emit(long id, String message) {
        if (generation == id) send(message);
    }

    private void send(String message) {
        output.println(message.replace('\n', ' ').replace('\r', ' '));
        output.flush();
    }

    private void cancel() {
        generation++;
        stop.set(true);
        stop = new AtomicBoolean();
        notifyAll();
    }

    @Override
    public synchronized void close() {
        cancel();
        worker.shutdownNow();
    }
}
