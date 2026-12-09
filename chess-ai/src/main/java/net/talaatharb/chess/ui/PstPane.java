package net.talaatharb.chess.ui;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javafx.scene.chart.BarChart;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Piece;
import net.talaatharb.chess.engine.PieceSquareTables;
import net.talaatharb.chess.engine.PstEvaluator;
import net.talaatharb.chess.engine.Search;
import net.talaatharb.chess.engine.SearchConfig;
import net.talaatharb.chess.engine.SearchResult;
import net.talaatharb.chess.engine.MatchRunner;

/** Technique 4: piece-square tables reward good squares (centre knights, advanced pawns, safe kings). */
final class PstPane extends TechniquePane<SearchResult> {
    private static final String[] PIECES = {"Pawn", "Knight", "Bishop", "Rook", "Queen", "King"};
    private final ComboBox<String> piece = Ui.combo("pst-piece", "Knight", PIECES);
    private final ComboBox<String> phase = Ui.combo("pst-phase", "Middlegame", "Middlegame", "Endgame");
    private final Spinner<Integer> depth = Ui.integer("pst-depth", 1, 5, 4);
    private final SquareHeatmap table = new SquareHeatmap("pst-heatmap", 300);
    private final SquareHeatmap onBoard = new SquareHeatmap("pst-board-heatmap", 300);
    private final BarChart<String, Number> contributions = Ui.barChart("pst-contributions",
            "Positional (PST) bonus of the current position by piece type", "centipawns");
    private final BarChart<String, Number> scores = Ui.barChart("pst-scores", "Root move scores", "pawns");
    private final Label summary = Ui.value("pst-summary");

    PstPane() {
        super("pst", "4. Piece-square tables",
                "Material alone cannot tell a knight on the rim from one in the centre. A piece-square table "
                        + "adds a bonus or penalty for every piece on every square (white's view; black uses the "
                        + "mirrored square). The engine is alpha-beta + MVV-LVA on material + middlegame PSTs, so "
                        + "it now develops pieces and pushes pawns instead of shuffling.");
        piece.valueProperty().addListener((o, a, b) -> updateTable());
        phase.valueProperty().addListener((o, a, b) -> updateTable());
        HBox maps = new HBox(18, new VBox(4, Ui.text("Selected table (white's view)"), table),
                new VBox(4, Ui.text("PST value of each piece on the board (+white / -black)"), onBoard));
        build(Ui.controls(Ui.labeled("Table", piece), Ui.labeled("Phase", phase), Ui.labeled("Search depth", depth)),
                maps, summary, contributions, scores);
        board.addPositionListener(this::updatePosition);
        updateTable();
        updatePosition();
    }

    private void updateTable() {
        int type = piece.getSelectionModel().getSelectedIndex() + Piece.PAWN;
        int[][] tables = "Endgame".equals(phase.getValue()) ? PieceSquareTables.EG : PieceSquareTables.MG;
        double[] values = new double[64];
        for (int square = 0; square < 64; square++) {
            values[square] = tables[type][square];
        }
        table.setValues(values, "%.0f");
    }

    private void updatePosition() {
        Board position = board.position();
        double[] values = new double[64];
        Map<String, Number> white = new LinkedHashMap<>();
        Map<String, Number> black = new LinkedHashMap<>();
        for (int type = Piece.PAWN; type <= Piece.KING; type++) {
            white.put(Piece.name(type), 0);
            black.put(Piece.name(type), 0);
        }
        for (int square = 0; square < 64; square++) {
            int p = position.piece(square);
            if (p != Piece.EMPTY) {
                int value = PieceSquareTables.mg(p, square);
                boolean isWhite = Piece.color(p) == Piece.WHITE;
                values[square] = isWhite ? value : -value;
                Map<String, Number> target = isWhite ? white : black;
                target.merge(Piece.name(Piece.type(p)), value, (a, b) -> a.intValue() + b.intValue());
            }
        }
        onBoard.setValues(values, "%.0f");
        Ui.setBars(contributions, Ui.series("White", white), Ui.series("Black", black));
        summary.setText(String.format("Static evaluation: %+.2f (white's view), of which PST %+.2f",
                new PstEvaluator().evaluate(position) / 100.0 * (position.sideToMove() == Piece.WHITE ? 1 : -1),
                PstEvaluator.positional(position) / 100.0));
    }

    @Override
    MatchRunner.Player matchPlayer() {
        return MatchEngines.search("Piece-square tables", new SearchConfig().depth(depth.getValue()),
                new PstEvaluator(), 0);
    }

    @Override
    protected SearchResult think(Board position, BooleanSupplier stop) {
        SearchConfig config = new SearchConfig().depth(depth.getValue()).ordering(SearchConfig.Ordering.MVV_LVA);
        return new Search(config, new PstEvaluator(), null).run(position, stop, null);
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
