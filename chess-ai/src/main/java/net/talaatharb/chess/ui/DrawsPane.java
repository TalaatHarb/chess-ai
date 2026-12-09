package net.talaatharb.chess.ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javafx.scene.chart.BarChart;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.engine.PstEvaluator;
import net.talaatharb.chess.engine.Search;
import net.talaatharb.chess.engine.SearchConfig;
import net.talaatharb.chess.engine.SearchResult;
import net.talaatharb.chess.engine.TranspositionTable;
import net.talaatharb.chess.engine.MatchRunner;

/** Technique 10: game-history-aware search that knows threefold repetition and the fifty-move rule. */
final class DrawsPane extends TechniquePane<SearchResult> {
    static final String REPETITION_FEN = "7k/8/8/8/8/8/8/2Q3K1 w - - 0 1";
    static final String[] REPETITION_LINE = {"c1d1", "h8g8", "d1c1", "g8h8", "c1d1", "h8g8"};
    static final String FIFTY_FEN = "7k/8/8/8/8/8/P7/2Q3K1 w - - 98 90";
    private final CheckBox aware = Ui.check("draws-aware", "History-aware draw detection", true);
    private final CheckBox exact = Ui.check("draws-exact", "Exact root scores", true);
    private final Spinner<Integer> contempt = Ui.integer("draws-contempt", -300, 300, 0);
    private final Spinner<Integer> depth = Ui.integer("draws-depth", 1, 30, 6);
    private final Spinner<Integer> time = Ui.integer("draws-time", 100, 20_000, 1500);
    private final Button repetition = Ui.button("draws-repetition", "Load repetition example",
            () -> board.loadLine(REPETITION_FEN, REPETITION_LINE));
    private final Button fifty = Ui.button("draws-fifty", "Load fifty-move example", () -> board.loadFen(FIFTY_FEN));
    private final TableView<List<String>> history = Ui.table("draws-history", "Ply", "Move", "Zobrist key",
            "Seen", "Halfmove clock");
    private final ProgressBar fiftyBar = new ProgressBar(0);
    private final Label fiftyText = Ui.value("draws-fifty-text");
    private final BarChart<String, Number> scores = Ui.barChart("draws-scores", "Root move scores", "pawns");

    DrawsPane() {
        super("draws", "15. History-aware draws & repetition",
                "Search must know the game history: a position seen twice before is a threefold repetition and "
                        + "100 plies without a capture or pawn move is a draw by the fifty-move rule. Repetitions "
                        + "inside the search path are scored as draws immediately. The transposition table is "
                        + "path-independent, so its scores can be wrong near these rules: cached cutoffs are "
                        + "skipped when the halfmove clock is close to 100, and repetition is checked before the "
                        + "table is probed. Contempt makes the engine avoid (positive) or seek (negative) draws. "
                        + "Try the examples: White is a queen up and must not repeat, nor let the clock run out. "
                        + "Exact root scores give every root move a full window, so draws show as 0.00 instead of "
                        + "alpha-beta upper bounds.");
        fiftyBar.setPrefWidth(260);
        build(Ui.controls(aware, exact, Ui.labeled("Contempt (cp)", contempt), Ui.labeled("Max depth", depth),
                        Ui.labeled("Time (ms)", time)),
                Ui.controls(repetition, fifty), new HBox(10, fiftyBar, fiftyText), scores,
                Ui.section("Game history (Zobrist keys)"), history);
        board.addPositionListener(this::updateHistory);
        updateHistory();
    }

    private void updateHistory() {
        Board position = board.position();
        List<String> sans = board.sanMoves();
        int plies = position.historySize();
        long[] keys = new long[plies + 1];
        int[] clocks = new int[plies + 1];
        Board walk = position.copy();
        for (int i = plies; i >= 0; i--) {
            keys[i] = walk.key();
            clocks[i] = walk.halfmoveClock();
            if (i > 0) {
                walk.unmakeMove();
            }
        }
        Map<Long, Integer> seen = new HashMap<>();
        List<List<String>> rows = new ArrayList<>();
        int offset = sans.size() - plies;
        for (int i = 0; i <= plies; i++) {
            int count = seen.merge(keys[i], 1, Integer::sum);
            String move = i == 0 ? "(start)" : (i - 1 + offset >= 0 && i - 1 + offset < sans.size()
                    ? sans.get(i - 1 + offset) : "?");
            rows.add(List.of(String.valueOf(i), move, String.format("%016x", keys[i]),
                    count + (count >= 3 ? " (threefold!)" : ""), String.valueOf(clocks[i])));
        }
        java.util.Collections.reverse(rows);
        history.getItems().setAll(rows);
        int clock = position.halfmoveClock();
        fiftyBar.setProgress(Math.min(1, clock / 100.0));
        fiftyText.setText(String.format("halfmove clock %d / 100, current position seen %d time(s) - %s", clock,
                position.repetitionCount() + 1, position.status().description()));
    }

    @Override
    MatchRunner.Player matchPlayer() {
        return MatchEngines.search("Draws & repetition", new SearchConfig().iterativeDeepening(true)
                .depth(depth.getValue()).timeLimitMs(time.getValue()).quiescence(true).historyAware(aware.isSelected())
                .contempt(contempt.getValue()).exactRootScores(exact.isSelected()), new PstEvaluator(), 16);
    }

    @Override
    protected SearchResult think(Board position, BooleanSupplier stop) {
        SearchConfig config = new SearchConfig().iterativeDeepening(true).depth(depth.getValue())
                .timeLimitMs(time.getValue()).ordering(SearchConfig.Ordering.MVV_LVA).quiescence(true)
                .hashMoveFirst(true).historyAware(aware.isSelected()).contempt(contempt.getValue())
                .exactRootScores(exact.isSelected());
        return new Search(config, new PstEvaluator(), new TranspositionTable(16)).run(position, stop, null);
    }

    @Override
    protected int moveOf(SearchResult result) {
        return result.bestMove;
    }

    @Override
    protected void show(SearchResult result, Board position) {
        showRootScores(scores, result, Integer.MAX_VALUE);
        showPv(result);
        status.setText(stats(result) + String.format(
                "%nrepetition draws %s, fifty-move draws %s, TT cutoffs skipped near the 50-move limit %s",
                Ui.number(result.repetitionDraws), Ui.number(result.fiftyMoveDraws),
                result.tt == null ? "0" : Ui.number(result.tt.drawGuardSkips)));
    }
}
