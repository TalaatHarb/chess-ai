package net.talaatharb.chess.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javafx.scene.chart.BarChart;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import javafx.scene.control.TreeView;
import javafx.scene.layout.VBox;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.engine.PstEvaluator;
import net.talaatharb.chess.engine.Search;
import net.talaatharb.chess.engine.SearchConfig;
import net.talaatharb.chess.engine.SearchResult;
import net.talaatharb.chess.engine.MatchRunner;

/** Compares selective null-move pruning with a non-selective alpha-beta search. */
final class NullMovePane extends TechniquePane<NullMovePane.Result> {
    record Result(SearchResult selected, SearchResult baseline, SearchResult pruned) {}

    private final CheckBox enabled = Ui.check("null-enabled", "Use null-move pruning", true);
    private final Spinner<Integer> depth = Ui.integer("null-depth", 3, 6, 5);
    private final BarChart<String, Number> nodes = Ui.barChart("null-nodes", "Search work", "nodes");
    private final TableView<List<String>> comparison = Ui.table("null-comparison", "Search", "Depth", "Score",
            "Nodes", "Null attempts", "Null cutoffs", "Same score");
    private final TreeView<String> tree = treeView("null-tree");
    private final BarChart<String, Number> scores = Ui.barChart("null-scores", "Root move scores", "pawns");

    NullMovePane() {
        super("null", "11. Null-move pruning",
                "If a side can still exceed beta after hypothetically passing, the engine may prune without "
                        + "trying its real moves. A reduced-depth, one-centipawn null-window search tests this "
                        + "idea. Passing is never a legal chess move: the probe expires en passant and is "
                        + "isolated from game-history draws and the transposition table. The engine skips "
                        + "null searches in check, at stalemate, near the fifty-move rule, in low-material "
                        + "endgames and at full-window nodes. These safeguards cannot eliminate zugzwang: "
                        + "this selective heuristic may change the score or miss a good move.");
        Button middle = Ui.button("null-middlegame", "Middlegame", () -> board.loadFen(
                "r1bqkb1r/pppp1ppp/2n2n2/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4"));
        Button endgame = Ui.button("null-endgame", "Pawn endgame", () -> board.loadFen(
                "8/8/8/8/2k5/2p5/2K5/8 w - - 0 1"));
        build(new VBox(8, Ui.controls(Ui.labeled("Depth (plies)", depth), enabled),
                Ui.controls(middle, endgame)), nodes, comparison,
                Ui.section("Search tree (first 3 plies; null cutoffs are marked)"), tree, scores);
    }

    private static SearchResult search(Board position, int depth, boolean enabled, BooleanSupplier stop) {
        SearchConfig config = new SearchConfig().depth(depth).iterativeDeepening(true)
                .principalVariationSearch(true).historyAware(true).nullMovePruning(enabled).treePlies(3);
        return new Search(config, new PstEvaluator(), null).run(position, stop, null);
    }

    @Override
    MatchRunner.Player matchPlayer() {
        return MatchEngines.search("Null-move pruning", new SearchConfig().depth(depth.getValue())
                .iterativeDeepening(true).principalVariationSearch(true).historyAware(true)
                .nullMovePruning(enabled.isSelected()), new PstEvaluator(), 0);
    }

    @Override
    protected Result think(Board position, BooleanSupplier stop) {
        int plies = depth.getValue();
        boolean useNull = enabled.isSelected();
        SearchResult selected = search(position, plies, useNull, stop);
        SearchResult other = stop.getAsBoolean() ? null : search(position, plies, !useNull, stop);
        return new Result(selected, useNull ? other : selected, useNull ? selected : other);
    }

    @Override
    protected int moveOf(Result result) {
        return result.selected().bestMove;
    }

    @Override
    protected void show(Result result, Board position) {
        SearchResult baseline = result.baseline();
        SearchResult pruned = result.pruned();
        boolean comparable = baseline != null && pruned != null && !baseline.aborted && !pruned.aborted
                && baseline.depth == pruned.depth;
        List<List<String>> rows = new ArrayList<>();
        Map<String, Number> values = new LinkedHashMap<>();
        addRow(rows, values, "Alpha-beta + PVS", baseline, comparable, baseline, pruned);
        addRow(rows, values, "With null-move", pruned, comparable, baseline, pruned);
        Ui.setBars(nodes, Ui.series("all nodes", values));
        comparison.getItems().setAll(rows);
        showTree(tree, result.selected());
        showRootScores(scores, result.selected());
        showPv(result.selected());
        SearchResult selected = result.selected();
        status.setText(stats(selected) + String.format(
                "%nnull probes %s; cutoffs %s; probe nodes %s (included in total)",
                Ui.number(selected.nullMoveAttempts), Ui.number(selected.nullMoveCutoffs),
                Ui.number(selected.nullMoveNodes)));
    }

    private static void addRow(List<List<String>> rows, Map<String, Number> values, String label,
            SearchResult result, boolean comparable, SearchResult baseline, SearchResult pruned) {
        if (result == null) return;
        values.put(label, result.nodes);
        rows.add(List.of(label, String.valueOf(result.depth), SearchResult.format(result.score),
                Ui.number(result.nodes), Ui.number(result.nullMoveAttempts), Ui.number(result.nullMoveCutoffs),
                comparable ? (baseline.score == pruned.score ? "yes" : "NO") : "(incomplete)"));
    }
}
