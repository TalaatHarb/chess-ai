package net.talaatharb.chess.ui;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javafx.scene.chart.BarChart;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.layout.HBox;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.engine.Search;
import net.talaatharb.chess.engine.SearchConfig;
import net.talaatharb.chess.engine.SearchResult;
import net.talaatharb.chess.engine.TaperedEvaluator;
import net.talaatharb.chess.engine.TranspositionTable;
import net.talaatharb.chess.engine.MatchRunner;

/** Technique 11: tapered middlegame/endgame evaluation with mobility, pawn structure and king safety. */
final class TaperedPane extends TechniquePane<SearchResult> {
    private final Slider mobility = slider("tapered-mobility");
    private final Slider pawns = slider("tapered-pawns");
    private final Slider king = slider("tapered-king");
    private final Spinner<Integer> depth = Ui.integer("tapered-depth", 1, 30, 10);
    private final Spinner<Integer> time = Ui.integer("tapered-time", 100, 20_000, 1500);
    private final ProgressBar phaseBar = new ProgressBar(1);
    private final Label phaseText = Ui.value("tapered-phase");
    private final BarChart<String, Number> terms = Ui.barChart("tapered-terms",
            "Evaluation terms (white's view): middlegame, endgame and blended", "centipawns");
    private final BarChart<String, Number> scores = Ui.barChart("tapered-scores", "Root move scores", "pawns");

    TaperedPane() {
        super("tapered", "17. Tapered evaluation & complex heuristics",
                "Every term is scored twice, once for the middlegame and once for the endgame, and blended by "
                        + "game phase: phase = 1 per minor piece, 2 per rook, 4 per queen (24 at the start), "
                        + "score = (mg * phase + eg * (24 - phase)) / 24. This removes the jumps of a hard "
                        + "middlegame/endgame switch: the king hides in the middlegame and centralises in the "
                        + "endgame. On top of the PSTs come mobility, pawn structure (doubled, isolated and passed "
                        + "pawns), king safety (pawn shield and attacks near the king) and the bishop pair. Use the "
                        + "sliders to re-weight the heuristics (100% = default). The search is the full engine: "
                        + "iterative deepening, alpha-beta, quiescence, transposition table and draw handling.");
        phaseBar.setPrefWidth(260);
        build(Ui.controls(Ui.labeled("Mobility %", mobility), Ui.labeled("Pawn structure %", pawns),
                        Ui.labeled("King safety %", king), Ui.labeled("Max depth", depth), Ui.labeled("Time (ms)", time)),
                new HBox(10, phaseBar, phaseText), terms, scores);
        board.addPositionListener(this::updateBreakdown);
        for (Slider slider : new Slider[] {mobility, pawns, king}) {
            slider.valueProperty().addListener((o, a, b) -> updateBreakdown());
        }
        updateBreakdown();
    }

    private static Slider slider(String id) {
        Slider slider = new Slider(0, 200, 100);
        slider.setId(id);
        slider.setShowTickLabels(true);
        slider.setMajorTickUnit(100);
        slider.setPrefWidth(130);
        return slider;
    }

    private TaperedEvaluator evaluator() {
        return new TaperedEvaluator(new TaperedEvaluator.Weights((int) mobility.getValue(), (int) pawns.getValue(),
                (int) king.getValue()));
    }

    private void updateBreakdown() {
        Board position = board.position();
        TaperedEvaluator.Breakdown breakdown = evaluator().breakdown(position);
        Map<String, Number> mg = new LinkedHashMap<>();
        Map<String, Number> eg = new LinkedHashMap<>();
        Map<String, Number> blended = new LinkedHashMap<>();
        for (int term = 0; term < TaperedEvaluator.TERMS.size(); term++) {
            if (term == TaperedEvaluator.MATERIAL) {
                continue;
            }
            String name = TaperedEvaluator.TERMS.get(term);
            mg.put(name, breakdown.mg()[term]);
            eg.put(name, breakdown.eg()[term]);
            blended.put(name, breakdown.tapered(term));
        }
        Ui.setBars(terms, Ui.series("middlegame", mg), Ui.series("endgame", eg), Ui.series("tapered", blended));
        double phase = (double) breakdown.phase() / TaperedEvaluator.MAX_PHASE;
        phaseBar.setProgress(phase);
        phaseText.setText(String.format("phase %d/%d = %.0f%% middlegame; material %+d; total %+.2f (white)",
                breakdown.phase(), TaperedEvaluator.MAX_PHASE, phase * 100,
                breakdown.tapered(TaperedEvaluator.MATERIAL), breakdown.whiteScore() / 100.0));
    }

    @Override
    MatchRunner.Player matchPlayer() {
        return MatchEngines.search("Tapered evaluation", new SearchConfig().iterativeDeepening(true)
                .depth(depth.getValue()).timeLimitMs(time.getValue()).quiescence(true).historyAware(true),
                evaluator(), 18);
    }

    @Override
    protected SearchResult think(Board position, BooleanSupplier stop) {
        SearchConfig config = new SearchConfig().iterativeDeepening(true).depth(depth.getValue())
                .timeLimitMs(time.getValue()).ordering(SearchConfig.Ordering.MVV_LVA).quiescence(true)
                .hashMoveFirst(true).historyAware(true);
        return new Search(config, evaluator(), new TranspositionTable(18)).run(position, stop, null);
    }

    @Override
    protected int moveOf(SearchResult result) {
        return result.bestMove;
    }

    @Override
    protected void show(SearchResult result, Board position) {
        showRootScores(scores, result);
        showPv(result);
        status.setText(stats(result));
    }
}
