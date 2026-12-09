package net.talaatharb.chess.ui;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javafx.scene.chart.BarChart;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import javafx.scene.layout.VBox;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.engine.PstEvaluator;
import net.talaatharb.chess.engine.Search;
import net.talaatharb.chess.engine.SearchConfig;
import net.talaatharb.chess.engine.SearchResult;
import net.talaatharb.chess.engine.MatchRunner;

/** Principal variation search and aspiration windows under identical evaluation and ordering. */
final class PvsPane extends TechniquePane<PvsPane.Result> {
    private enum Mode {
        BASELINE("Alpha-beta", false, false),
        PVS("PVS", true, false),
        ASPIRATION("Aspiration", false, true),
        BOTH("PVS + aspiration", true, true);

        private final String label;
        private final boolean pvs;
        private final boolean aspiration;

        Mode(String label, boolean pvs, boolean aspiration) {
            this.label = label;
            this.pvs = pvs;
            this.aspiration = aspiration;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    record Result(SearchResult search, Map<Mode, SearchResult> comparison) {}

    private final ComboBox<Mode> mode = Ui.combo("pvs-mode", Mode.BOTH, Mode.values());
    private final Spinner<Integer> depth = Ui.integer("pvs-depth", 1, 6, 4);
    private final Spinner<Integer> window = Ui.integer("pvs-window", 1, 500, 25);
    private final CheckBox ordering = Ui.check("pvs-ordering", "Killer/history ordering", true);
    private final BarChart<String, Number> nodes = Ui.barChart("pvs-nodes", "Nodes per search strategy", "nodes");
    private final TableView<List<String>> comparison = Ui.table("pvs-comparison", "Strategy", "Depth", "Score",
            "Nodes", "Scouts", "PVS re-searches", "Window failures", "Same score");
    private final TableView<List<String>> windows = Ui.table("pvs-windows", "Depth", "Alpha (cp)", "Beta (cp)",
            "Score", "Result", "Nodes");
    private final BarChart<String, Number> scores = Ui.barChart("pvs-scores", "Root move scores", "pawns");

    PvsPane() {
        super("pvs", "10. Principal variation search & aspiration windows",
                "PVS searches the first legal move normally, then scouts later moves with a one-centipawn "
                        + "window. A move that improves alpha without cutting off is searched again with the "
                        + "full window. Aspiration starts each later iterative-deepening depth around the "
                        + "previous score; a fail-low (upper bound) or fail-high (lower bound) doubles the "
                        + "window until the result is exact. All strategies use identical PST evaluation "
                        + "and ordering. Retries count toward nodes; savings are position-dependent. "
                        + "Stop retains the last completed depth, not a failed window's bound.");
        Button example = Ui.button("pvs-example", "Narrow-window example", () -> {
            window.getValueFactory().setValue(1);
            board.loadFen("r1bqkb1r/pppp1ppp/2n2n2/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4");
        });
        build(new VBox(8, Ui.controls(Ui.labeled("Play with", mode), Ui.labeled("Depth (plies)", depth),
                Ui.labeled("Window half-width (cp)", window)), Ui.controls(ordering, example)), nodes, comparison,
                Ui.section("Root window attempts (only exact attempts complete an iteration)"), windows, scores);
    }

    private static SearchResult search(Board position, Mode mode, int depth, int window, boolean ordering,
            BooleanSupplier stop) {
        SearchConfig config = new SearchConfig().depth(depth).iterativeDeepening(true)
                .principalVariationSearch(mode.pvs).aspirationWindows(mode.aspiration).aspirationWindow(window)
                .killerMoves(ordering).historyHeuristic(ordering);
        return new Search(config, new PstEvaluator(), null).run(position, stop, null);
    }

    @Override
    MatchRunner.Player matchPlayer() {
        Mode selected = mode.getValue();
        return MatchEngines.search("PVS & aspiration windows", new SearchConfig().depth(depth.getValue())
                .iterativeDeepening(true).principalVariationSearch(selected.pvs).aspirationWindows(selected.aspiration)
                .aspirationWindow(window.getValue()).killerMoves(ordering.isSelected())
                .historyHeuristic(ordering.isSelected()), new PstEvaluator(), 0);
    }

    @Override
    protected Result think(Board position, BooleanSupplier stop) {
        Mode selected = mode.getValue();
        int plies = depth.getValue();
        int halfWidth = window.getValue();
        boolean quietOrdering = ordering.isSelected();
        Map<Mode, SearchResult> searches = new EnumMap<>(Mode.class);
        SearchResult chosen = search(position, selected, plies, halfWidth, quietOrdering, stop);
        searches.put(selected, chosen);
        for (Mode other : Mode.values()) {
            if (other != selected && !stop.getAsBoolean()) {
                searches.put(other, search(position, other, plies, halfWidth, quietOrdering, stop));
            }
        }
        return new Result(chosen, searches);
    }

    @Override
    protected int moveOf(Result result) {
        return result.search().bestMove;
    }

    @Override
    protected void show(Result result, Board position) {
        SearchResult baseline = result.comparison().get(Mode.BASELINE);
        Map<String, Number> counts = new LinkedHashMap<>();
        List<List<String>> rows = new ArrayList<>();
        for (Mode strategy : Mode.values()) {
            SearchResult search = result.comparison().get(strategy);
            if (search == null) continue;
            boolean comparable = baseline != null && !baseline.aborted && !search.aborted
                    && baseline.depth == search.depth;
            counts.put(strategy.toString(), search.nodes);
            rows.add(List.of(strategy.toString(), String.valueOf(search.depth), SearchResult.format(search.score),
                    Ui.number(search.nodes), Ui.number(search.scoutSearches), Ui.number(search.pvsResearches),
                    Ui.number(search.aspirationFailLows + search.aspirationFailHighs),
                    comparable ? (search.score == baseline.score ? "yes" : "NO") : "(incomplete)"));
        }
        Ui.setBars(nodes, Ui.series("searched nodes (including retries)", counts));
        comparison.getItems().setAll(rows);
        windows.getItems().setAll(result.search().windows.stream().map(attempt -> List.of(
                String.valueOf(attempt.depth()), bound(attempt.alpha()), bound(attempt.beta()),
                SearchResult.format(attempt.score()), attempt.aborted() ? "aborted"
                        : attempt.score() <= attempt.alpha() ? "fail-low"
                        : attempt.score() >= attempt.beta() ? "fail-high" : "exact",
                Ui.number(attempt.nodes()))).toList());
        showRootScores(scores, result.search());
        showPv(result.search());
        status.setText(stats(result.search()) + String.format(
                "%nscouts %s; PVS re-searches %s; aspiration failures: low %s, high %s",
                Ui.number(result.search().scoutSearches), Ui.number(result.search().pvsResearches),
                Ui.number(result.search().aspirationFailLows), Ui.number(result.search().aspirationFailHighs)));
    }

    private static String bound(int value) {
        return value == -Search.INF ? "-inf" : value == Search.INF ? "+inf" : String.valueOf(value);
    }
}
