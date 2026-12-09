package net.talaatharb.chess.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import javafx.scene.chart.BarChart;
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

final class RefinementsPane extends TechniquePane<RefinementsPane.Result> {
    record Result(SearchResult selected, SearchResult baseline) {}

    private final Spinner<Integer> depth = Ui.integer("refinements-depth", 2, 6, 4);
    private final CheckBox lmr = Ui.check("refinements-lmr", "Late move reductions", true);
    private final CheckBox futility = Ui.check("refinements-futility", "Futility pruning", true);
    private final CheckBox checks = Ui.check("refinements-checks", "Check extensions (maximum 2 per path)", false);
    private final CheckBox mate = Ui.check("refinements-mate", "Mate-distance pruning", true);
    private final TableView<List<String>> comparison = Ui.table("refinements-comparison", "Search", "Depth",
            "Score", "Nodes", "Reduced", "Re-searched", "Futility", "Extensions", "Mate cutoffs");
    private final TreeView<String> tree = treeView("refinements-tree");
    private final BarChart<String, Number> scores = Ui.barChart("refinements-scores", "Root move scores", "pawns");

    RefinementsPane() {
        super("refinements", "12. Selective search & horizon refinements",
                "LMR searches late quiet moves one ply less at non-PV nodes, then re-searches at full depth "
                        + "if they improve alpha. Futility skips shallow quiet moves whose static score plus "
                        + "a margin cannot reach alpha, but always searches a legal move. Captures, promotions, "
                        + "checks and evasions are protected. Both heuristics are selective: scores can change. "
                        + "Check extensions add at most two plies per path and deliberately disable TT scores "
                        + "because extension budgets are path-dependent. Mate-distance bounds retain mate scores.");
        build(new VBox(8, Ui.controls(Ui.labeled("Depth (plies)", depth), lmr, futility),
                Ui.controls(checks, mate), Ui.controls(Ui.button("refinements-middlegame", "Middlegame",
                        () -> board.loadFen("r1bqkb1r/pppp1ppp/2n2n2/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4")),
                        Ui.button("refinements-mate-position", "Mate in one",
                                () -> board.loadFen("6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1")))),
                comparison, Ui.section("First three plies: reduced moves and futility skips"), tree, scores);
    }

    @Override
    MatchRunner.Player matchPlayer() {
        return MatchEngines.search("LMR, futility & extensions", new SearchConfig().depth(depth.getValue())
                .iterativeDeepening(true).principalVariationSearch(true).lateMoveReductions(lmr.isSelected())
                .futilityPruning(futility.isSelected()).checkExtensions(checks.isSelected())
                .mateDistancePruning(mate.isSelected()), new PstEvaluator(), 0);
    }

    @Override
    protected Result think(Board position, BooleanSupplier stop) {
        SearchConfig config = new SearchConfig().depth(depth.getValue()).iterativeDeepening(true)
                .principalVariationSearch(true).lateMoveReductions(lmr.isSelected()).futilityPruning(futility.isSelected())
                .checkExtensions(checks.isSelected()).mateDistancePruning(mate.isSelected()).treePlies(3);
        SearchResult selected = new Search(config, new PstEvaluator(), null).run(position, stop, null);
        SearchResult baseline = stop.getAsBoolean() ? null : new Search(config.copy().lateMoveReductions(false)
                .futilityPruning(false).checkExtensions(false).mateDistancePruning(false), new PstEvaluator(), null)
                .run(position, stop, null);
        return new Result(selected, baseline);
    }

    @Override
    protected int moveOf(Result result) { return result.selected().bestMove; }

    @Override
    protected void show(Result result, Board position) {
        List<List<String>> rows = new ArrayList<>();
        row(rows, "Selected refinements", result.selected());
        row(rows, "Alpha-beta + PVS", result.baseline());
        comparison.getItems().setAll(rows);
        showTree(tree, result.selected());
        showRootScores(scores, result.selected());
        showPv(result.selected());
        status.setText(stats(result.selected()));
    }

    private static void row(List<List<String>> rows, String name, SearchResult result) {
        if (result == null) return;
        rows.add(List.of(name, String.valueOf(result.depth), SearchResult.format(result.score), Ui.number(result.nodes),
                Ui.number(result.reductions), Ui.number(result.reductionResearches), Ui.number(result.futilitySkips),
                Ui.number(result.checkExtensions), Ui.number(result.mateDistanceCutoffs)));
    }
}
