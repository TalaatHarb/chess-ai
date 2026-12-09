package net.talaatharb.chess.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javafx.scene.chart.BarChart;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import javafx.scene.paint.Color;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.core.Perft;
import net.talaatharb.chess.core.Piece;
import net.talaatharb.chess.engine.RandomEngine;
import net.talaatharb.chess.engine.MatchRunner;

/** Technique 1: uniformly random legal moves, plus perft as a move-generator correctness harness. */
final class RandomPane extends TechniquePane<RandomPane.Result> {
    record Result(RandomEngine.Result choice, long[] perft, long[] perftMs) {}

    private final Spinner<Integer> seed = Ui.integer("random-seed", 0, 1_000_000, 42);
    private final Spinner<Integer> perftDepth = Ui.integer("random-perft-depth", 1, 5, 3);
    private final BarChart<String, Number> byPiece = Ui.barChart("random-chart", "Legal moves by piece", "moves");
    private final TableView<List<String>> perftTable = Ui.table("random-perft", "Depth", "Leaf nodes", "Time (ms)");
    private final Label probability = Ui.value("random-probability");
    private int calls;

    RandomPane() {
        super("random", "1. Random legal moves",
                "The baseline: generate every legal move and pick one uniformly at random. It is useless as a "
                        + "player but it proves that move generation, check detection, castling, en passant, "
                        + "promotion and turn handling all work. Perft (performance test) counts the leaf nodes "
                        + "of the legal move tree; the numbers must match published values exactly.");
        build(Ui.controls(Ui.labeled("Random seed", seed), Ui.labeled("Perft depth", perftDepth)),
                probability, byPiece, Ui.section("Perft move-generation check"), perftTable);
    }

    @Override
    MatchRunner.Player matchPlayer() {
        long selectedSeed = seed.getValue();
        return new MatchRunner.Player("Random moves", "seed " + selectedSeed, () -> {
            long[] calls = {0};
            return (position, stop) -> MatchRunner.Decision.move(
                    new RandomEngine(selectedSeed + 7919L * calls[0]++).choose(position).move());
        });
    }

    @Override
    protected Result think(Board position, BooleanSupplier stop) {
        RandomEngine.Result choice = new RandomEngine(seed.getValue() + 7919L * calls++).choose(position);
        int depth = perftDepth.getValue();
        long[] counts = new long[depth];
        long[] times = new long[depth];
        Board copy = position.copy();
        for (int d = 1; d <= depth && !stop.getAsBoolean(); d++) {
            long start = System.nanoTime();
            counts[d - 1] = Perft.count(copy, d);
            times[d - 1] = (System.nanoTime() - start) / 1_000_000;
        }
        return new Result(choice, counts, times);
    }

    @Override
    protected int moveOf(Result result) {
        return result.choice().move();
    }

    @Override
    protected void show(Result result, Board position) {
        RandomEngine.Result choice = result.choice();
        Map<String, Number> counts = new LinkedHashMap<>();
        for (int type = Piece.PAWN; type <= Piece.KING; type++) {
            counts.put(Piece.name(type), choice.movesByPiece()[type]);
        }
        Ui.setBars(byPiece, Ui.series("legal moves", counts));
        probability.setText(String.format("%d legal moves -> each has probability %.3f. Chosen: %s",
                choice.legalMoves().size(), choice.probability(), choice.san()));
        List<List<String>> rows = new ArrayList<>();
        for (int i = 0; i < result.perft().length; i++) {
            if (result.perft()[i] > 0) {
                rows.add(List.of(String.valueOf(i + 1), Ui.number(result.perft()[i]),
                        String.valueOf(result.perftMs()[i])));
            }
        }
        perftTable.getItems().setAll(rows);
        List<BoardCanvas.Arrow> arrows = new ArrayList<>();
        for (RandomEngine.Choice option : choice.legalMoves()) {
            if (option.move() != choice.move()) {
                arrows.add(new BoardCanvas.Arrow(Move.from(option.move()), Move.to(option.move()),
                        Color.rgb(90, 90, 90, 0.25), 0.04));
            }
        }
        if (choice.move() != Move.NONE) {
            arrows.add(new BoardCanvas.Arrow(Move.from(choice.move()), Move.to(choice.move()),
                    Color.rgb(30, 110, 220, 0.85), 0.12));
        }
        board.showArrows(arrows);
        status.setText("Random choice: " + choice.san());
    }
}
