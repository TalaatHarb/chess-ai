package net.talaatharb.chess.ui;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javafx.scene.chart.BarChart;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import javafx.scene.layout.VBox;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.engine.LazySmp;
import net.talaatharb.chess.engine.PstEvaluator;
import net.talaatharb.chess.engine.Search;
import net.talaatharb.chess.engine.SearchConfig;
import net.talaatharb.chess.engine.SearchResult;
import net.talaatharb.chess.engine.TranspositionTable;
import net.talaatharb.chess.engine.MatchRunner;

final class SmpPane extends TechniquePane<SmpPane.Result> {
    record Result(SearchResult selected, SearchResult baseline) {}

    private final Spinner<Integer> depth = Ui.integer("smp-depth", 2, 6, 4);
    private final Spinner<Integer> threads = Ui.integer("smp-threads", 1, 8, 2);
    private final TableView<List<String>> workers = Ui.table("smp-workers", "Worker", "Completed depth", "Score",
            "Best move (UCI)", "Nodes", "Stopped");
    private final BarChart<String, Number> work = Ui.barChart("smp-work", "Search work (not speedup)", "nodes");
    private final BarChart<String, Number> scores = Ui.barChart("smp-scores", "Primary root move scores", "pawns");

    SmpPane() {
        super("smp", "16. Lazy SMP parallel search",
                "Independent workers have their own boards, evaluator state, PVs and ordering tables. They "
                        + "share full-key transposition entries through coherent locked snapshots and start "
                        + "with different root ordering. Only the primary worker chooses the played move and "
                        + "streams completed iterations; helper results report work, not independent votes. "
                        + "Stopping joins every worker. Scheduling and a shared cache make node counts and "
                        + "tie-breaking variable; more threads do not guarantee a speedup.");
        build(new VBox(8, Ui.controls(Ui.labeled("Depth (plies)", depth), Ui.labeled("Workers", threads))),
                workers, work, scores);
    }

    @Override
    MatchRunner.Player matchPlayer() {
        return MatchEngines.search("Lazy SMP", new SearchConfig().depth(depth.getValue()).iterativeDeepening(true)
                .principalVariationSearch(true).quiescence(true).historyAware(true).killerMoves(true)
                .historyHeuristic(true), new PstEvaluator(), 16, threads.getValue());
    }

    @Override
    protected Result think(Board position, BooleanSupplier stop) {
        SearchConfig config = new SearchConfig().depth(depth.getValue()).iterativeDeepening(true)
                .principalVariationSearch(true).quiescence(true).historyAware(true).killerMoves(true).historyHeuristic(true);
        SearchResult selected = LazySmp.run(position, config, new PstEvaluator(), new TranspositionTable(16),
                threads.getValue(), stop, null);
        SearchResult baseline = stop.getAsBoolean() ? null : new Search(config.copy(), new PstEvaluator(),
                new TranspositionTable(16)).run(position, stop, null);
        return new Result(selected, baseline);
    }

    @Override
    protected int moveOf(Result result) { return result.selected().bestMove; }

    @Override
    protected void show(Result result, Board position) {
        SearchResult selected = result.selected();
        List<SearchResult.Worker> summaries = selected.workers.isEmpty()
                ? List.of(new SearchResult.Worker(0, selected.depth, selected.score,
                        Move.toUci(selected.bestMove), selected.nodes, selected.aborted))
                : selected.workers;
        workers.getItems().setAll(summaries.stream().map(worker -> List.of(
                worker.index() == 0 ? "Primary" : "Helper " + worker.index(), String.valueOf(worker.depth()),
                SearchResult.format(worker.score()), worker.bestMove(), Ui.number(worker.nodes()),
                worker.aborted() ? "yes" : "no")).toList());
        Map<String, Number> values = new LinkedHashMap<>();
        values.put("Primary", selected.nodes);
        values.put("All workers", selected.workers.isEmpty() ? selected.nodes : selected.totalWorkerNodes);
        if (result.baseline() != null) values.put("Single worker", result.baseline().nodes);
        Ui.setBars(work, Ui.series("nodes", values));
        showRootScores(scores, selected);
        showPv(selected);
        status.setText(stats(selected) + (result.baseline() == null ? "" : String.format(
                "%nSingle worker: %s ms, %s nodes, %s; parallel time includes joining workers.",
                Ui.number(result.baseline().timeMs), Ui.number(result.baseline().nodes),
                SearchResult.format(result.baseline().score))));
    }
}
