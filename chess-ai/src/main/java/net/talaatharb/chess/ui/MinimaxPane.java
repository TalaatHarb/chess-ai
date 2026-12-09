package net.talaatharb.chess.ui;

import java.util.function.BooleanSupplier;
import javafx.scene.chart.BarChart;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Spinner;
import javafx.scene.control.TreeView;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.engine.PstEvaluator;
import net.talaatharb.chess.engine.Search;
import net.talaatharb.chess.engine.SearchConfig;
import net.talaatharb.chess.engine.SearchResult;
import net.talaatharb.chess.engine.MatchRunner;

/** Technique 5: full-width minimax (white maximises, black minimises) and its negamax formulation. */
final class MinimaxPane extends TechniquePane<SearchResult> {
    private final ComboBox<SearchConfig.Algorithm> algorithm = Ui.combo("minimax-algorithm",
            SearchConfig.Algorithm.NEGAMAX, SearchConfig.Algorithm.MINIMAX, SearchConfig.Algorithm.NEGAMAX);
    private final Spinner<Integer> depth = Ui.integer("minimax-depth", 1, 5, 3);
    private final TreeView<String> tree = treeView("minimax-tree");
    private final BarChart<String, Number> scores = Ui.barChart("minimax-scores", "Root move scores", "pawns");

    MinimaxPane() {
        super("minimax", "5. Minimax & negamax search",
                "Look ahead a fixed number of plies assuming both sides pick their best reply. Minimax keeps "
                        + "two cases (white maximises the score, black minimises it); negamax uses "
                        + "max(a, b) = -min(-a, -b) so one routine scores every node from the side to move's view. "
                        + "Both visit every node of the tree - the count grows roughly 30-40x per ply - and return "
                        + "exactly the same result. The tree below shows the first two plies with white's scores.");
        build(Ui.controls(Ui.labeled("Algorithm", algorithm), Ui.labeled("Depth (plies)", depth)), scores,
                Ui.section("Search tree (first 2 plies)"), tree);
    }

    @Override
    MatchRunner.Player matchPlayer() {
        return MatchEngines.search("Minimax & negamax", new SearchConfig().algorithm(algorithm.getValue())
                .depth(depth.getValue()).ordering(SearchConfig.Ordering.NONE).hashMoveFirst(false), new PstEvaluator(), 0);
    }

    @Override
    protected SearchResult think(Board position, BooleanSupplier stop) {
        SearchConfig config = new SearchConfig().algorithm(algorithm.getValue()).depth(depth.getValue())
                .ordering(SearchConfig.Ordering.NONE).hashMoveFirst(false).treePlies(2);
        return new Search(config, new PstEvaluator(), null).run(position, stop, null);
    }

    @Override
    protected int moveOf(SearchResult result) {
        return result.bestMove;
    }

    @Override
    protected void show(SearchResult result, Board position) {
        showRootScores(scores, result);
        showTree(tree, result);
        showPv(result);
        status.setText(stats(result) + String.format("%nbranching factor ~ %.1f",
                Math.pow(Math.max(1, result.leafEvaluations), 1.0 / Math.max(1, result.depth))));
    }
}
