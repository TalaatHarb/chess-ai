package net.talaatharb.chess.ui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.chart.BarChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.engine.SearchResult;
import net.talaatharb.chess.engine.MatchRunner;

/**
 * Base layout for every technique: the playable board on the left and the engine's configuration and
 * visualisations on the right. Subclasses think on a background thread and display on the FX thread.
 */
abstract class TechniquePane<R> extends SplitPane implements AutoCloseable {
    protected final ChessBoardPane board;
    protected final Label status;
    protected final Button analyze;
    private final VBox right = new VBox(10);
    private final String prefix;

    TechniquePane(String prefix, String title, String description) {
        this.prefix = prefix;
        board = new ChessBoardPane(prefix);
        status = Ui.value(prefix + "-status");
        analyze = Ui.button(prefix + "-analyze", "Analyze position", this::analyze);
        analyze.setDefaultButton(false);
        analyze.disableProperty().bind(board.thinkingProperty());
        board.setEngine((position, stop) -> {
            R result = think(position, stop);
            javafx.application.Platform.runLater(() -> {
                if (board.isCurrentComputation(stop)) {
                    display(result, position);
                }
            });
            return moveOf(result);
        });
        right.setPadding(new Insets(16, 20, 20, 16));
        right.getChildren().addAll(Ui.heading(title), Ui.text(description));
        ScrollPane scroll = new ScrollPane(right);
        scroll.setFitToWidth(true);
        getItems().addAll(board, scroll);
        setDividerPositions(0.42);
    }

    String prefix() {
        return prefix;
    }

    ChessBoardPane board() {
        return board;
    }

    /** Called on the FX thread; the returned player owns immutable settings and per-game engine state. */
    abstract MatchRunner.Player matchPlayer();

    /** Adds the configuration controls, the Analyze row and the visualisations. */
    protected final void build(Node configuration, Node... visuals) {
        right.getChildren().addAll(Ui.section("Engine configuration"), configuration,
                Ui.controls(analyze), status, Ui.section("Engine thinking"));
        right.getChildren().addAll(visuals);
    }

    /** Runs on the engine thread on a private copy of the position. */
    protected abstract R think(Board position, BooleanSupplier stop);

    protected abstract int moveOf(R result);

    /** Runs on the FX thread after analysis or after the engine chose a move. */
    protected abstract void show(R result, Board position);

    private void display(R result, Board position) {
        try {
            show(result, position);
        } catch (RuntimeException error) {
            status.setText("Display error: " + error);
        }
    }

    protected void analyze() {
        Board position = board.position();
        if (position.status().finished()) {
            status.setText("The game is over: " + position.status().description());
            return;
        }
        status.setText("Thinking...");
        board.compute(stop -> think(position, stop), result -> display(result, position));
    }

    protected static String stats(SearchResult result) {
        return String.format(java.util.Locale.ROOT,
                "best %s  score %s  depth %d (sel %d)%nnodes %s (q %s)  evals %s  %d ms  %s nps%nPV %s%s",
                result.bestSan, SearchResult.format(result.score), result.depth, result.selectiveDepth,
                Ui.number(result.nodes), Ui.number(result.quiescenceNodes), Ui.number(result.leafEvaluations),
                result.timeMs, Ui.number(result.nodesPerSecond()), result.pvSan, result.aborted ? "  (stopped)" : "");
    }

    /** Root moves sorted by score (side to move's view), best first, at most {@code limit}. */
    protected static Map<String, Number> rootScores(SearchResult result, int limit) {
        List<SearchResult.RootMove> moves = new ArrayList<>(result.rootMoves);
        moves.sort(Comparator.comparingInt(SearchResult.RootMove::score).reversed());
        Map<String, Number> values = new LinkedHashMap<>();
        for (SearchResult.RootMove move : moves.subList(0, Math.min(limit, moves.size()))) {
            values.put(move.san() + (move.exact() ? "" : "*"), clampScore(move.score()) / 100.0);
        }
        return values;
    }

    protected static int clampScore(int score) {
        return Math.max(-2000, Math.min(2000, score));
    }

    protected static void showRootScores(BarChart<String, Number> chart, SearchResult result) {
        showRootScores(chart, result, 14);
    }

    protected static void showRootScores(BarChart<String, Number> chart, SearchResult result, int limit) {
        Ui.setBars(chart, Ui.series("score (pawns, * = upper bound)", rootScores(result, limit)));
    }

    protected static TreeItem<String> treeItem(SearchResult.TreeNode node, boolean whitePerspective) {
        StringBuilder text = new StringBuilder(node.san);
        if (node.whiteScore != null) {
            text.append("   ").append(SearchResult.format(node.whiteScore)).append(" (white)");
        }
        if (node.nodes > 0) {
            text.append("   ").append(Ui.number(node.nodes)).append(" nodes");
        }
        switch (node.kind) {
            case PRUNED -> text.append("   [pruned]");
            case TT_CUTOFF -> text.append("   [TT cutoff]");
            case NULL_CUTOFF -> text.append("   [null-move cutoff]");
            case FUTILITY -> text.append("   [futility skip]");
            case DRAW -> text.append("   [draw]");
            default -> { }
        }
        if (node.reduced) text.append("   [late-move reduction]");
        if (node.cutoff) {
            text.append("   [beta cutoff]");
        }
        if (node.best) {
            text.append("   <= best");
        }
        TreeItem<String> item = new TreeItem<>(text.toString());
        for (SearchResult.TreeNode child : node.children) {
            item.getChildren().add(treeItem(child, whitePerspective));
        }
        return item;
    }

    protected static TreeView<String> treeView(String id) {
        TreeView<String> tree = new TreeView<>();
        tree.setId(id);
        tree.setPrefHeight(300);
        tree.setMinHeight(200);
        return tree;
    }

    protected static void showTree(TreeView<String> view, SearchResult result) {
        if (result.tree == null) {
            view.setRoot(null);
            return;
        }
        TreeItem<String> root = treeItem(result.tree, true);
        root.setExpanded(true);
        view.setRoot(root);
    }

    protected void showPv(SearchResult result) {
        List<BoardCanvas.Arrow> arrows = new ArrayList<>();
        Color[] colors = {Color.rgb(30, 110, 220, 0.8), Color.rgb(220, 60, 60, 0.55), Color.rgb(30, 110, 220, 0.4)};
        for (int i = 0; i < Math.min(3, result.pv.length); i++) {
            int move = result.pv[i];
            if (move != Move.NONE) {
                arrows.add(new BoardCanvas.Arrow(Move.from(move), Move.to(move), colors[i], 0.12 - i * 0.025));
            }
        }
        board.showArrows(arrows);
    }

    @Override
    public void close() {
        board.close();
    }
}
