package net.talaatharb.chess.ui;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javafx.scene.chart.BarChart;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Spinner;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.engine.PstEvaluator;
import net.talaatharb.chess.engine.Search;
import net.talaatharb.chess.engine.SearchConfig;
import net.talaatharb.chess.engine.SearchResult;
import net.talaatharb.chess.engine.MatchRunner;

/** Technique 8: quiescence search resolves captures beyond the horizon before evaluating. */
final class QuiescencePane extends TechniquePane<QuiescencePane.Result> {
    record Result(SearchResult with, SearchResult without, boolean enabled) {
        SearchResult chosen() {
            return enabled ? with : without;
        }
    }

    static final String HORIZON_FEN = "4k3/8/4p3/3p4/8/8/8/3QK3 w - - 0 1";
    private final Spinner<Integer> depth = Ui.integer("quiescence-depth", 1, 6, 3);
    private final CheckBox enabled = Ui.check("quiescence-enabled", "Use quiescence search", true);
    private final Button preset = Ui.button("quiescence-preset", "Load horizon example",
            () -> {
                board.loadFen(HORIZON_FEN);
                depth.getValueFactory().setValue(1);
            });
    private final BarChart<String, Number> work = Ui.barChart("quiescence-work",
            "Nodes: main search vs quiescence", "nodes");
    private final BarChart<String, Number> scores = Ui.barChart("quiescence-scores",
            "Root move scores with and without quiescence", "pawns");

    QuiescencePane() {
        super("quiescence", "8. Quiescence search",
                "A fixed-depth search stops in the middle of exchanges: at depth 1 Qxd5 looks like winning a pawn "
                        + "because the recapture exd5 is just beyond the horizon. Quiescence search keeps "
                        + "searching captures (and check evasions) at the leaves until the position is quiet. The "
                        + "side to move may also 'stand pat' and take the static evaluation instead of capturing. "
                        + "The horizon example loads a position and sets depth 1 so you can compare with and without quiescence.");
        build(Ui.controls(Ui.labeled("Depth (plies)", depth), enabled, preset), work, scores);
    }

    @Override
    MatchRunner.Player matchPlayer() {
        return MatchEngines.search("Quiescence search", new SearchConfig().depth(depth.getValue())
                .quiescence(enabled.isSelected()), new PstEvaluator(), 0);
    }

    @Override
    protected Result think(Board position, BooleanSupplier stop) {
        SearchConfig base = new SearchConfig().depth(depth.getValue()).ordering(SearchConfig.Ordering.MVV_LVA);
        SearchResult with = new Search(base.quiescence(true), new PstEvaluator(), null).run(position, stop, null);
        SearchResult without = new Search(new SearchConfig().depth(depth.getValue())
                .ordering(SearchConfig.Ordering.MVV_LVA), new PstEvaluator(), null).run(position, stop, null);
        return new Result(with, without, enabled.isSelected());
    }

    @Override
    protected int moveOf(Result result) {
        return result.chosen().bestMove;
    }

    @Override
    protected void show(Result result, Board position) {
        Map<String, Number> main = new LinkedHashMap<>();
        Map<String, Number> quiet = new LinkedHashMap<>();
        main.put("with quiescence", result.with().nodes - result.with().quiescenceNodes);
        quiet.put("with quiescence", result.with().quiescenceNodes);
        main.put("without", result.without().nodes);
        quiet.put("without", 0);
        Ui.setBars(work, Ui.series("main search", main), Ui.series("quiescence", quiet));
        Map<String, Number> withScores = rootScores(result.with(), 12);
        Map<String, Number> withoutScores = new LinkedHashMap<>();
        Map<String, Number> all = rootScores(result.without(), 200);
        withScores.keySet().forEach(key -> withoutScores.put(key, all.getOrDefault(key,
                all.getOrDefault(key.replace("*", ""), all.getOrDefault(key + "*", 0)))));
        Ui.setBars(scores, Ui.series("with quiescence", withScores), Ui.series("without", withoutScores));
        showPv(result.chosen());
        status.setText(stats(result.chosen()) + String.format(
                "%nwith quiescence: %s (%s)   without: %s (%s)   selective depth %d",
                result.with().bestSan, SearchResult.format(result.with().score), result.without().bestSan,
                SearchResult.format(result.without().score), result.with().selectiveDepth));
    }
}
