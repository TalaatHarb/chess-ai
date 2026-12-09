package net.talaatharb.chess.ui;

import java.util.ArrayList;
import java.util.Comparator;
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
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.core.Piece;
import net.talaatharb.chess.engine.PstEvaluator;
import net.talaatharb.chess.engine.Search;
import net.talaatharb.chess.engine.SearchConfig;
import net.talaatharb.chess.engine.SearchResult;
import net.talaatharb.chess.engine.MatchRunner;

/** Learned quiet-move ordering, compared against the same MVV-LVA alpha-beta search. */
final class HeuristicsPane extends TechniquePane<HeuristicsPane.Result> {
    private enum Mode {
        BASELINE("MVV-LVA", false, false),
        KILLERS("MVV-LVA + killers", true, false),
        HISTORY("MVV-LVA + history", false, true),
        BOTH("MVV-LVA + both", true, true);

        private final String label;
        private final boolean killers;
        private final boolean history;

        Mode(String label, boolean killers, boolean history) {
            this.label = label;
            this.killers = killers;
            this.history = history;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    record Result(SearchResult search, Map<Mode, SearchResult> comparison) {}

    private final ComboBox<Mode> mode = Ui.combo("heuristics-mode", Mode.BOTH, Mode.values());
    private final Spinner<Integer> depth = Ui.integer("heuristics-depth", 1, 5, 4);
    private final CheckBox iterative = Ui.check("heuristics-iterative", "Iterative deepening", true);
    private final BarChart<String, Number> nodes = Ui.barChart("heuristics-nodes", "Nodes per ordering", "nodes");
    private final TableView<List<String>> comparison = Ui.table("heuristics-comparison", "Ordering", "Depth",
            "Score", "Nodes", "Saved vs baseline", "First-move cutoffs", "Same score");
    private final TableView<List<String>> killers = Ui.table("heuristics-killers", "Search ply", "Latest killer",
            "Previous killer");
    private final TableView<List<String>> history = Ui.table("heuristics-history", "Side", "From", "To", "History score");
    private final BarChart<String, Number> rootScores = Ui.barChart("heuristics-scores", "Root move scores", "pawns");

    HeuristicsPane() {
        super("heuristics", "9. Killer moves & the history heuristic",
                "Quiet moves can refute a branch too. Keep two recent quiet beta-cutoff moves per search ply "
                        + "(killers), and reward quiet from/to moves by the square of the remaining depth "
                        + "(history, separately for White and Black). Try hash/PV moves first, then captures "
                        + "and promotions, killers, and history-ranked quiet moves. History scores are bounded. "
                        + "Tables start empty for each search and survive iterative-deepening iterations; "
                        + "only legal quiet cutoffs train them. This changes ordering, not evaluation or "
                        + "pruning rules. Node savings depend on the position, and can be negative.");
        Button example = Ui.button("heuristics-example", "Middlegame example", () -> board.loadFen(
                "r1bqkb1r/pppp1ppp/2n2n2/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4"));
        build(Ui.controls(Ui.labeled("Play with", mode), Ui.labeled("Depth (plies)", depth), iterative, example),
                nodes, comparison, Ui.section("Killer moves (UCI coordinates at a relative search ply)"), killers,
                Ui.section("Top 40 learned history entries (not game repetition history)"), history, rootScores);
    }

    private static SearchResult search(Board position, Mode mode, int depth, boolean iterative, BooleanSupplier stop) {
        SearchConfig config = new SearchConfig().depth(depth).iterativeDeepening(iterative)
                .killerMoves(mode.killers).historyHeuristic(mode.history);
        return new Search(config, new PstEvaluator(), null).run(position, stop, null);
    }

    @Override
    MatchRunner.Player matchPlayer() {
        Mode selected = mode.getValue();
        return MatchEngines.search("Killer moves & history", new SearchConfig().depth(depth.getValue())
                .iterativeDeepening(iterative.isSelected()).killerMoves(selected.killers)
                .historyHeuristic(selected.history), new PstEvaluator(), 0);
    }

    @Override
    protected Result think(Board position, BooleanSupplier stop) {
        Mode selected = mode.getValue();
        int plies = depth.getValue();
        boolean deepen = iterative.isSelected();
        Map<Mode, SearchResult> searches = new EnumMap<>(Mode.class);
        SearchResult chosen = search(position, selected, plies, deepen, stop);
        searches.put(selected, chosen);
        for (Mode other : Mode.values()) {
            if (other != selected && !stop.getAsBoolean()) {
                searches.put(other, search(position, other, plies, deepen, stop));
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
        for (Mode scheme : Mode.values()) {
            SearchResult search = result.comparison().get(scheme);
            if (search == null) {
                continue;
            }
            boolean comparable = baseline != null && !baseline.aborted && !search.aborted
                    && baseline.depth == search.depth;
            counts.put(scheme.toString(), search.nodes);
            rows.add(List.of(scheme.toString(), String.valueOf(search.depth), SearchResult.format(search.score),
                    Ui.number(search.nodes), comparable && baseline.nodes > 0
                            ? Ui.percent(1 - (double) search.nodes / baseline.nodes) : "--",
                    Ui.percent(search.firstMoveCutoffRate()), comparable
                            ? (search.score == baseline.score ? "yes" : "NO") : "(incomplete)"));
        }
        Ui.setBars(nodes, Ui.series("searched nodes", counts));
        comparison.getItems().setAll(rows);
        killers.getItems().setAll(result.search().killers.stream().map(killer -> List.of(
                String.valueOf(killer.ply()), Move.toUci(killer.first()),
                killer.second() == Move.NONE ? "--" : Move.toUci(killer.second()))).toList());
        history.getItems().setAll(result.search().history.stream()
                .sorted(Comparator.comparingInt(SearchResult.HistoryMove::score).reversed()).limit(40)
                .map(entry -> List.of(entry.color() == Piece.WHITE ? "White" : "Black", Move.square(entry.from()),
                        Move.square(entry.to()), String.valueOf(entry.score()))).toList());
        showRootScores(rootScores, result.search());
        showPv(result.search());
        status.setText(stats(result.search()) + String.format(
                "%nquiet cutoffs %s; matched stored killers %s, positive history %s (counts can overlap)",
                Ui.number(result.search().quietCutoffs), Ui.number(result.search().killerCutoffs),
                Ui.number(result.search().historyCutoffs)));
    }
}
