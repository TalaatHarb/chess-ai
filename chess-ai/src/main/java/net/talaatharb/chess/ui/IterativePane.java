package net.talaatharb.chess.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.engine.PstEvaluator;
import net.talaatharb.chess.engine.Search;
import net.talaatharb.chess.engine.SearchConfig;
import net.talaatharb.chess.engine.SearchResult;
import net.talaatharb.chess.engine.MatchRunner;

/** Technique 7: iterative deepening; search depth 1, 2, 3... until the time budget runs out. */
final class IterativePane extends TechniquePane<SearchResult> {
    private final Spinner<Integer> maxDepth = Ui.integer("iterative-depth", 1, 30, 20);
    private final Spinner<Integer> time = Ui.integer("iterative-time", 50, 20_000, 1000);
    private final CheckBox bestFirst = Ui.check("iterative-best-first", "Search previous best move first", true);
    private final TableView<List<String>> table = Ui.table("iterative-table", "Depth", "Best", "Score", "Nodes",
            "Time (ms)", "Principal variation");
    private final LineChart<Number, Number> chart = Ui.lineChart("iterative-chart", "Cost of each iteration",
            "depth", "log10");
    private final XYChart.Series<Number, Number> nodeSeries = new XYChart.Series<>();
    private final XYChart.Series<Number, Number> timeSeries = new XYChart.Series<>();

    IterativePane() {
        super("iterative", "7. Iterative deepening",
                "Instead of guessing a depth, search depth 1, then 2, then 3... Each iteration costs several "
                        + "times the previous one, so the repeated shallow work is cheap, and it pays for itself: "
                        + "the best move of the previous iteration is searched first (better alpha-beta cutoffs) "
                        + "and the engine always has a complete answer when the time budget expires. Iterations "
                        + "stream into the table live; a new iteration is not started when it would likely not "
                        + "finish in time.");
        nodeSeries.setName("log10(nodes)");
        timeSeries.setName("log10(ms + 1)");
        chart.getData().addAll(List.of(nodeSeries, timeSeries));
        build(Ui.controls(Ui.labeled("Max depth", maxDepth), Ui.labeled("Time budget (ms)", time), bestFirst),
                table, chart);
    }

    @Override
    MatchRunner.Player matchPlayer() {
        return MatchEngines.search("Iterative deepening", new SearchConfig().iterativeDeepening(true)
                .depth(maxDepth.getValue()).timeLimitMs(time.getValue()).hashMoveFirst(bestFirst.isSelected()),
                new PstEvaluator(), 0);
    }

    @Override
    protected SearchResult think(Board position, BooleanSupplier stop) {
        Platform.runLater(() -> {
            if (!board.isCurrentComputation(stop)) {
                return;
            }
            table.getItems().clear();
            nodeSeries.getData().clear();
            timeSeries.getData().clear();
        });
        SearchConfig config = new SearchConfig().iterativeDeepening(true).depth(maxDepth.getValue())
                .timeLimitMs(time.getValue()).ordering(SearchConfig.Ordering.MVV_LVA)
                .hashMoveFirst(bestFirst.isSelected());
        return new Search(config, new PstEvaluator(), null).run(position, stop,
                iteration -> Platform.runLater(() -> {
                    if (board.isCurrentComputation(stop)) {
                        addIteration(iteration);
                    }
                }));
    }

    private void addIteration(SearchResult.Iteration iteration) {
        table.getItems().add(row(iteration));
        nodeSeries.getData().add(new XYChart.Data<>(iteration.depth(), Ui.log10(iteration.nodes())));
        timeSeries.getData().add(new XYChart.Data<>(iteration.depth(), Ui.log10(iteration.timeMs() + 1)));
    }

    private static List<String> row(SearchResult.Iteration iteration) {
        return List.of(String.valueOf(iteration.depth()), iteration.bestSan(), SearchResult.format(iteration.score()),
                Ui.number(iteration.nodes()), String.valueOf(iteration.timeMs()), iteration.pv());
    }

    @Override
    protected int moveOf(SearchResult result) {
        return result.bestMove;
    }

    @Override
    protected void show(SearchResult result, Board position) {
        List<List<String>> rows = new ArrayList<>();
        nodeSeries.getData().clear();
        timeSeries.getData().clear();
        for (SearchResult.Iteration iteration : result.iterations) {
            rows.add(row(iteration));
            nodeSeries.getData().add(new XYChart.Data<>(iteration.depth(), Ui.log10(iteration.nodes())));
            timeSeries.getData().add(new XYChart.Data<>(iteration.depth(), Ui.log10(iteration.timeMs() + 1)));
        }
        table.getItems().setAll(rows);
        long changes = 0;
        for (int i = 1; i < result.iterations.size(); i++) {
            if (result.iterations.get(i).bestMove() != result.iterations.get(i - 1).bestMove()) {
                changes++;
            }
        }
        showPv(result);
        status.setText(stats(result) + String.format("%ncompleted depth %d in %d ms; best move changed %d time(s)",
                result.depth, result.timeMs, changes));
    }
}
