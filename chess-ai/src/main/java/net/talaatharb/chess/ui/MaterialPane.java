package net.talaatharb.chess.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javafx.scene.chart.BarChart;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.paint.Color;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.engine.MaterialEngine;
import net.talaatharb.chess.engine.MaterialEvaluator;
import net.talaatharb.chess.engine.MatchRunner;

/** Technique 2: count material and grab it, optionally checking the opponent's best immediate recapture. */
final class MaterialPane extends TechniquePane<MaterialEngine.Result> {
    private final CheckBox replies = Ui.check("material-replies", "Check opponent's best reply (1-ply safety)", true);
    private final BarChart<String, Number> chart = Ui.barChart("material-chart", "Material outcome of each move",
            "pawns");
    private final TableView<List<String>> table = Ui.table("material-table", "Move", "Gain", "Risk", "Net",
            "Opponent's best reply");
    private final Label balance = Ui.value("material-balance");
    private int calls;

    MaterialPane() {
        super("material", "2. Material counting",
                "Pieces get standard values (pawn 1, knight 3, bishop 3, rook 5, queen 9). The engine plays the "
                        + "move with the best material result. Without reply checking it greedily grabs anything, "
                        + "even a pawn defended by a pawn with its queen. With reply checking it subtracts the "
                        + "most material the opponent can win straight back. Ties are broken randomly.");
        build(Ui.controls(replies), balance, chart, table);
        board.addPositionListener(this::updateBalance);
        updateBalance();
    }

    private void updateBalance() {
        Board position = board.position();
        balance.setText(String.format("Material: White %.0f  Black %.0f  balance %+.0f (pawns, kings excluded)",
                MaterialEvaluator.total(position, 0) / 100.0, MaterialEvaluator.total(position, 1) / 100.0,
                MaterialEvaluator.balance(position) / 100.0));
    }

    @Override
    MatchRunner.Player matchPlayer() {
        boolean safety = replies.isSelected();
        return new MatchRunner.Player("Material counting", "reply safety " + safety, () -> {
            long[] calls = {0};
            return (position, stop) -> MatchRunner.Decision.move(
                    new MaterialEngine(safety, 1000L + calls[0]++).choose(position).move());
        });
    }

    @Override
    protected MaterialEngine.Result think(Board position, BooleanSupplier stop) {
        return new MaterialEngine(replies.isSelected(), 1000L + calls++).choose(position);
    }

    @Override
    protected int moveOf(MaterialEngine.Result result) {
        return result.move();
    }

    @Override
    protected void show(MaterialEngine.Result result, Board position) {
        Map<String, Number> gain = new LinkedHashMap<>();
        Map<String, Number> risk = new LinkedHashMap<>();
        Map<String, Number> net = new LinkedHashMap<>();
        List<MaterialEngine.Option> top = result.options().subList(0, Math.min(12, result.options().size()));
        for (MaterialEngine.Option option : top) {
            gain.put(option.san(), pawns(option.gain()));
            risk.put(option.san(), -pawns(option.risk()));
            net.put(option.san(), pawns(option.net()));
        }
        Ui.setBars(chart, Ui.series("gain", gain), Ui.series("- risk", risk), Ui.series("net", net));
        List<List<String>> rows = new ArrayList<>();
        for (MaterialEngine.Option option : result.options()) {
            rows.add(List.of(option.san(), format(option.gain()), format(option.risk()), format(option.net()),
                    option.reply()));
        }
        table.getItems().setAll(rows);
        if (result.move() != Move.NONE) {
            board.showMoveArrow(result.move(), Color.rgb(30, 110, 220, 0.8));
        }
        long ties = result.options().stream().filter(o -> o.net() == result.options().getFirst().net()).count();
        status.setText("Chosen: " + result.san() + " (" + ties + " move(s) tied for the best net score)");
    }

    private static double pawns(int centipawns) {
        return Math.max(-20, Math.min(20, centipawns / 100.0));
    }

    private static String format(int centipawns) {
        if (Math.abs(centipawns) >= MaterialEngine.MATE_BONUS) {
            return centipawns > 0 ? "mate" : "-mate";
        }
        return String.format("%+.0f", centipawns / 100.0);
    }
}
