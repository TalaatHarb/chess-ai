package net.talaatharb.chess.ui;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javafx.collections.FXCollections;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.PieChart;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.Spinner;
import javafx.scene.layout.HBox;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Piece;
import net.talaatharb.chess.core.Zobrist;
import net.talaatharb.chess.engine.PstEvaluator;
import net.talaatharb.chess.engine.Search;
import net.talaatharb.chess.engine.SearchConfig;
import net.talaatharb.chess.engine.SearchResult;
import net.talaatharb.chess.engine.TranspositionTable;
import net.talaatharb.chess.engine.MatchRunner;

/** Technique 9: Zobrist hashing and a transposition table shared across searches. */
final class TranspositionPane extends TechniquePane<TranspositionPane.Result> {
    record Result(SearchResult with, SearchResult without, int used, int capacity) {}

    private final Spinner<Integer> bits = Ui.integer("tt-bits", 10, 22, 16);
    private final Spinner<Integer> depth = Ui.integer("tt-depth", 1, 30, 8);
    private final Spinner<Integer> time = Ui.integer("tt-time", 100, 20_000, 1500);
    private final CheckBox compare = Ui.check("tt-compare", "Also search without a TT", true);
    private final Button clear = Ui.button("tt-clear", "Clear table", this::clearTable);
    private final Label zobrist = Ui.value("tt-zobrist");
    private final ProgressBar fill = new ProgressBar(0);
    private final Label fillText = Ui.value("tt-fill");
    private final BarChart<String, Number> statsChart = Ui.barChart("tt-stats", "Table activity in the last search",
            "count");
    private final PieChart bounds = new PieChart();
    private final BarChart<String, Number> nodes = Ui.barChart("tt-nodes", "Nodes to reach the same depth", "nodes");
    private volatile TranspositionTable table = new TranspositionTable(16);

    TranspositionPane() {
        super("tt", "14. Transposition table & Zobrist hashing",
                "Different move orders reach the same position. A Zobrist key - the XOR of one random 64-bit "
                        + "number per (piece, square), side to move, castling rights and en-passant file - is "
                        + "updated incrementally with each move. The table caches (key, best move, score, depth, "
                        + "bound): EXACT scores, LOWER bounds (fail-high, score >= beta) and UPPER bounds (fail-low). "
                        + "An entry is only used for a cutoff if it was searched at least as deep and its bound "
                        + "fits the window. The full key is verified to detect index collisions, and the stored "
                        + "move is validated before use. The table persists between moves until cleared.");
        bits.valueProperty().addListener((o, a, b) -> clearTable());
        clear.disableProperty().bind(board.thinkingProperty());
        bits.disableProperty().bind(board.thinkingProperty());
        bounds.setId("tt-bounds");
        bounds.setTitle("Bounds stored");
        bounds.setAnimated(false);
        bounds.setPrefHeight(260);
        fill.setPrefWidth(260);
        build(Ui.controls(Ui.labeled("Size (2^n entries)", bits), Ui.labeled("Max depth", depth),
                Ui.labeled("Time (ms)", time), compare, clear), zobrist, new HBox(10, fill, fillText), statsChart,
                bounds, nodes);
        board.addPositionListener(this::updateKey);
        updateKey();
        updateFill();
    }

    private void clearTable() {
        table = new TranspositionTable(bits.getValue());
        updateFill();
        status.setText("Table cleared: " + Ui.number(table.capacity()) + " entries");
    }

    private void updateFill() {
        TranspositionTable current = table;
        double ratio = (double) current.used() / current.capacity();
        fill.setProgress(ratio);
        fillText.setText(Ui.number(current.used()) + " / " + Ui.number(current.capacity()) + " used ("
                + Ui.percent(ratio) + ")");
    }

    private void updateKey() {
        Board position = board.position();
        long pieces = 0;
        for (int square = 0; square < 64; square++) {
            int piece = position.piece(square);
            if (piece != Piece.EMPTY) {
                pieces ^= Zobrist.PIECES[Piece.index(piece)][square];
            }
        }
        long side = position.sideToMove() == Piece.BLACK ? Zobrist.SIDE : 0;
        long castling = Zobrist.CASTLING[position.castlingRights()];
        long ep = position.enPassantSquare() >= 0 ? Zobrist.EN_PASSANT_FILE[position.enPassantSquare() & 7] : 0;
        long combined = pieces ^ side ^ castling ^ ep;
        zobrist.setText(String.format("pieces    %016x%nside      %016x%ncastling  %016x%nen passant %016x%n"
                        + "key (XOR) %016x  incremental %016x  %s%nTT index  %d",
                pieces, side, castling, ep, combined, position.key(), combined == position.key() ? "match" : "MISMATCH",
                table.index(position.key())));
    }

    private SearchConfig config() {
        return new SearchConfig().iterativeDeepening(true).depth(depth.getValue()).timeLimitMs(time.getValue())
                .ordering(SearchConfig.Ordering.MVV_LVA).quiescence(true).hashMoveFirst(true);
    }

    @Override
    MatchRunner.Player matchPlayer() {
        return MatchEngines.search("Transposition table", config(), new PstEvaluator(), bits.getValue());
    }

    @Override
    protected Result think(Board position, BooleanSupplier stop) {
        TranspositionTable current = table;
        SearchResult with = new Search(config(), new PstEvaluator(), current).run(position, stop, null);
        SearchResult without = null;
        if (compare.isSelected() && !stop.getAsBoolean()) {
            without = new Search(config().iterativeDeepening(true).timeLimitMs(0).depth(with.depth),
                    new PstEvaluator(), null).run(position, stop, null);
        }
        return new Result(with, without, current.used(), current.capacity());
    }

    @Override
    protected int moveOf(Result result) {
        return result.with().bestMove;
    }

    @Override
    protected void show(Result result, Board position) {
        TranspositionTable.Stats s = result.with().tt;
        Map<String, Number> values = new LinkedHashMap<>();
        values.put("probes", s.probes);
        values.put("hits", s.hits);
        values.put("cutoffs", s.cutoffs);
        values.put("empty", s.emptyMisses);
        values.put("key mismatch", s.keyMismatches);
        values.put("stores", s.stores);
        values.put("overwrites", s.overwrites);
        values.put("bad move", s.rejectedMoves);
        Ui.setBars(statsChart, Ui.series("last search", values));
        bounds.setData(FXCollections.observableArrayList(
                new PieChart.Data("EXACT " + Ui.number(s.exactStores), s.exactStores),
                new PieChart.Data("LOWER " + Ui.number(s.lowerStores), s.lowerStores),
                new PieChart.Data("UPPER " + Ui.number(s.upperStores), s.upperStores)));
        Map<String, Number> counts = new LinkedHashMap<>();
        counts.put("with TT", result.with().nodes);
        if (result.without() != null) {
            counts.put("without TT", result.without().nodes);
        }
        Ui.setBars(nodes, Ui.series("depth " + result.with().depth, counts));
        updateFill();
        updateKey();
        showPv(result.with());
        status.setText(stats(result.with()) + String.format("%nhit rate %s, cutoff rate %s of probes",
                Ui.percent((double) s.hits / Math.max(1, s.probes)), Ui.percent((double) s.cutoffs / Math.max(1, s.probes))));
    }
}
