package net.talaatharb.chess.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javafx.scene.chart.BarChart;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import javafx.scene.control.TreeView;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.engine.PstEvaluator;
import net.talaatharb.chess.engine.Search;
import net.talaatharb.chess.engine.SearchConfig;
import net.talaatharb.chess.engine.SearchResult;
import net.talaatharb.chess.engine.MatchRunner;

/** Technique 6: alpha-beta pruning; same answer as negamax, a fraction of the nodes. */
final class AlphaBetaPane extends TechniquePane<AlphaBetaPane.Result> {
    record Result(SearchResult search, List<long[]> comparison) {}

    private static final int NEGAMAX_LIMIT = 4;
    private final Spinner<Integer> depth = Ui.integer("alphabeta-depth", 1, 7, 4);
    private final ComboBox<SearchConfig.Ordering> ordering = Ui.combo("alphabeta-ordering",
            SearchConfig.Ordering.MVV_LVA, SearchConfig.Ordering.values());
    private final BarChart<String, Number> nodes = Ui.barChart("alphabeta-nodes",
            "Nodes per depth: negamax vs alpha-beta", "log10(nodes)");
    private final TableView<List<String>> table = Ui.table("alphabeta-table", "Depth", "Negamax nodes",
            "Alpha-beta nodes", "Saved", "Same score");
    private final TreeView<String> tree = treeView("alphabeta-tree");

    AlphaBetaPane() {
        super("alphabeta", "6. Alpha-beta pruning",
                "Alpha is the score the side to move is already guaranteed, beta the score the opponent will "
                        + "allow. As soon as one reply proves a move is worse than an alternative already found "
                        + "(score >= beta) the remaining replies cannot matter and are pruned. The result is "
                        + "identical to negamax; with good ordering the tree shrinks to about the square root of "
                        + "its size, roughly doubling the reachable depth. Negamax comparisons are capped at depth "
                        + NEGAMAX_LIMIT + ".");
        build(Ui.controls(Ui.labeled("Depth (plies)", depth), Ui.labeled("Ordering", ordering)), nodes, table,
                Ui.section("Alpha-beta tree (first 2 plies, pruned replies marked)"), tree);
    }

    @Override
    MatchRunner.Player matchPlayer() {
        return MatchEngines.search("Alpha-beta pruning", new SearchConfig().depth(depth.getValue())
                .ordering(ordering.getValue()).hashMoveFirst(false), new PstEvaluator(), 0);
    }

    @Override
    protected Result think(Board position, BooleanSupplier stop) {
        int maxDepth = depth.getValue();
        SearchConfig.Ordering scheme = ordering.getValue();
        List<long[]> comparison = new ArrayList<>();
        for (int d = 1; d <= maxDepth && !stop.getAsBoolean(); d++) {
            SearchConfig base = new SearchConfig().depth(d).ordering(scheme).hashMoveFirst(false);
            SearchResult ab = new Search(base, new PstEvaluator(), null).run(position, stop, null);
            long negamaxNodes = -1;
            long same = -1;
            if (d <= Math.min(NEGAMAX_LIMIT, maxDepth)) {
                SearchResult nm = new Search(new SearchConfig().algorithm(SearchConfig.Algorithm.NEGAMAX).depth(d)
                        .ordering(scheme).hashMoveFirst(false), new PstEvaluator(), null).run(position, stop, null);
                negamaxNodes = nm.nodes;
                same = nm.score == ab.score ? 1 : 0;
            }
            comparison.add(new long[] {d, negamaxNodes, ab.nodes, same});
        }
        SearchConfig config = new SearchConfig().depth(maxDepth).ordering(scheme).hashMoveFirst(false).treePlies(2);
        SearchResult search = new Search(config, new PstEvaluator(), null).run(position, stop, null);
        return new Result(search, comparison);
    }

    @Override
    protected int moveOf(Result result) {
        return result.search().bestMove;
    }

    @Override
    protected void show(Result result, Board position) {
        Map<String, Number> negamax = new LinkedHashMap<>();
        Map<String, Number> alphaBeta = new LinkedHashMap<>();
        List<List<String>> rows = new ArrayList<>();
        for (long[] row : result.comparison()) {
            String key = "depth " + row[0];
            if (row[1] >= 0) {
                negamax.put(key, Ui.log10(row[1]));
            }
            alphaBeta.put(key, Ui.log10(row[2]));
            rows.add(List.of(String.valueOf(row[0]), row[1] < 0 ? "(skipped)" : Ui.number(row[1]),
                    Ui.number(row[2]), row[1] < 0 ? "" : Ui.percent(1 - (double) row[2] / Math.max(1, row[1])),
                    row[3] < 0 ? "" : row[3] == 1 ? "yes" : "NO"));
        }
        Ui.setBars(nodes, Ui.series("negamax", negamax), Ui.series("alpha-beta", alphaBeta));
        table.getItems().setAll(rows);
        showTree(tree, result.search());
        showPv(result.search());
        status.setText(stats(result.search()) + String.format("%nbeta cutoffs %s, %s of them on the first move",
                Ui.number(result.search().betaCutoffs), Ui.percent(result.search().firstMoveCutoffRate())));
    }
}
