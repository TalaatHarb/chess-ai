package net.talaatharb.chess.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import javafx.scene.chart.BarChart;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import javafx.scene.layout.VBox;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.core.MoveList;
import net.talaatharb.chess.core.San;
import net.talaatharb.chess.engine.PstEvaluator;
import net.talaatharb.chess.engine.Search;
import net.talaatharb.chess.engine.SearchConfig;
import net.talaatharb.chess.engine.SearchResult;
import net.talaatharb.chess.engine.StaticExchange;
import net.talaatharb.chess.engine.MatchRunner;

final class SeePane extends TechniquePane<SeePane.Result> {
    record Result(SearchResult selected, SearchResult baseline, List<List<String>> exchanges) {}

    private final Spinner<Integer> depth = Ui.integer("see-depth", 1, 5, 3);
    private final CheckBox ordering = Ui.check("see-ordering", "Order captures by SEE", true);
    private final CheckBox pruning = Ui.check("see-pruning", "Skip losing quiescence captures", true);
    private final TableView<List<String>> exchanges = Ui.table("see-exchanges", "Legal capture / promotion",
            "Exchange gain", "Interpretation");
    private final TableView<List<String>> comparison = Ui.table("see-comparison", "Search", "Score", "Nodes",
            "Quiescence nodes", "SEE calls", "Skipped captures");
    private final BarChart<String, Number> scores = Ui.barChart("see-scores", "Root move scores", "pawns");

    SeePane() {
        super("see", "13. Static exchange evaluation (SEE)",
                "SEE follows legal least-valuable attackers on one target square and lets either side decline "
                        + "a recapture. Recomputing legal attackers reveals x-rays and protects pinned pieces "
                        + "and kings, including en passant and promotions. Winning or equal exchanges precede "
                        + "quiet moves; losing exchanges follow them. Optional quiescence filtering never skips "
                        + "check evasions, checking captures or promotions. SEE is a local material estimate, "
                        + "not a tactical proof: filtering is selective and may miss sacrifices.");
        build(new VBox(8, Ui.controls(Ui.labeled("Depth (plies)", depth), ordering, pruning),
                Ui.controls(Ui.button("see-exchange-position", "Poisoned pawn",
                        () -> board.loadFen("4k3/8/4p3/3p4/8/8/8/3QK3 w - - 0 1")))),
                Ui.section("Exchanges in the current position (centipawns)"), exchanges, comparison, scores);
    }

    @Override
    MatchRunner.Player matchPlayer() {
        return MatchEngines.search("Static exchange evaluation", new SearchConfig().depth(depth.getValue())
                .quiescence(true).seeOrdering(ordering.isSelected()).seePruning(pruning.isSelected()),
                new PstEvaluator(), 0);
    }

    @Override
    protected Result think(Board position, BooleanSupplier stop) {
        SearchConfig config = new SearchConfig().depth(depth.getValue()).quiescence(true)
                .seeOrdering(ordering.isSelected()).seePruning(pruning.isSelected());
        SearchResult selected = new Search(config, new PstEvaluator(), null).run(position, stop, null);
        List<List<String>> rows = new ArrayList<>();
        MoveList moves = position.legalMoves();
        for (int i = 0; i < moves.size() && !stop.getAsBoolean(); i++) {
            int move = moves.get(i);
            if (!Move.isTactical(move)) continue;
            int value = StaticExchange.evaluate(position, move);
            rows.add(List.of(San.of(position, move), String.valueOf(value), value < 0 ? "losing" : "safe / profitable"));
        }
        SearchResult baseline = stop.getAsBoolean() ? null : new Search(config.copy().seeOrdering(false)
                .seePruning(false), new PstEvaluator(), null).run(position, stop, null);
        return new Result(selected, baseline, List.copyOf(rows));
    }

    @Override
    protected int moveOf(Result result) { return result.selected().bestMove; }

    @Override
    protected void show(Result result, Board position) {
        exchanges.getItems().setAll(result.exchanges());
        List<List<String>> rows = new ArrayList<>();
        row(rows, "Selected SEE settings", result.selected());
        row(rows, "MVV-LVA + quiescence", result.baseline());
        comparison.getItems().setAll(rows);
        showRootScores(scores, result.selected());
        showPv(result.selected());
        status.setText(stats(result.selected()));
    }

    private static void row(List<List<String>> rows, String name, SearchResult result) {
        if (result == null) return;
        rows.add(List.of(name, SearchResult.format(result.score), Ui.number(result.nodes),
                Ui.number(result.quiescenceNodes), Ui.number(result.seeEvaluations), Ui.number(result.seeSkips)));
    }
}
