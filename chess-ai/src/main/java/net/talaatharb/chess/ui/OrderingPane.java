package net.talaatharb.chess.ui;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javafx.scene.chart.BarChart;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.core.MoveList;
import net.talaatharb.chess.core.Piece;
import net.talaatharb.chess.core.San;
import net.talaatharb.chess.engine.MaterialEvaluator;
import net.talaatharb.chess.engine.MoveOrdering;
import net.talaatharb.chess.engine.Search;
import net.talaatharb.chess.engine.SearchConfig;
import net.talaatharb.chess.engine.SearchResult;
import net.talaatharb.chess.engine.MatchRunner;

/** Technique 3: captures first / MVV-LVA ordering and its effect on alpha-beta cutoffs. */
final class OrderingPane extends TechniquePane<OrderingPane.Result> {
    record Result(SearchResult search, Map<SearchConfig.Ordering, SearchResult> comparison, List<List<String>> order) {}

    private final ComboBox<SearchConfig.Ordering> ordering = Ui.combo("ordering-scheme", SearchConfig.Ordering.MVV_LVA,
            SearchConfig.Ordering.values());
    private final Spinner<Integer> depth = Ui.integer("ordering-depth", 1, 5, 4);
    private final TableView<List<String>> order = Ui.table("ordering-table", "#", "Move", "Victim", "Attacker",
            "Ordering score");
    private final BarChart<String, Number> nodes = Ui.barChart("ordering-nodes", "Nodes searched per ordering",
            "nodes");
    private final BarChart<String, Number> cutoffs = Ui.barChart("ordering-cutoffs",
            "Beta cutoffs caused by the first move tried", "% of cutoffs");

    OrderingPane() {
        super("ordering", "3. Move ordering: captures first (MVV-LVA)",
                "Search engines prune a branch as soon as one move refutes it (a beta cutoff), so trying the "
                        + "best moves first saves a lot of work. MVV-LVA (Most Valuable Victim - Least Valuable "
                        + "Attacker) puts captures first, ordering them so that capturing a queen with a pawn comes "
                        + "before capturing a pawn with a queen. The engine here is a fixed-depth alpha-beta search "
                        + "on material; every ordering finds the same score, only the node count changes.");
        build(Ui.controls(Ui.labeled("Ordering", ordering), Ui.labeled("Depth (plies)", depth)),
                Ui.section("Root moves in the order they are searched"), order, nodes, cutoffs);
    }

    private static SearchResult search(Board position, SearchConfig.Ordering scheme, int depth, BooleanSupplier stop) {
        SearchConfig config = new SearchConfig().algorithm(SearchConfig.Algorithm.ALPHA_BETA).depth(depth)
                .ordering(scheme).hashMoveFirst(false);
        return new Search(config, new MaterialEvaluator(), null).run(position, stop, null);
    }

    @Override
    MatchRunner.Player matchPlayer() {
        return MatchEngines.search("Move ordering", new SearchConfig().depth(depth.getValue())
                .ordering(ordering.getValue()).hashMoveFirst(false), new MaterialEvaluator(), 0);
    }

    @Override
    protected Result think(Board position, BooleanSupplier stop) {
        int plies = depth.getValue();
        SearchConfig.Ordering selected = ordering.getValue();
        Map<SearchConfig.Ordering, SearchResult> comparison = new EnumMap<>(SearchConfig.Ordering.class);
        for (SearchConfig.Ordering scheme : SearchConfig.Ordering.values()) {
            if (!stop.getAsBoolean()) {
                comparison.put(scheme, search(position, scheme, plies, stop));
            }
        }
        SearchResult chosen = comparison.containsKey(selected) ? comparison.get(selected)
                : search(position, selected, 1, () -> false);
        Board copy = position.copy();
        MoveList moves = copy.legalMoves();
        MoveOrdering.sort(copy, moves, selected);
        List<List<String>> rows = new ArrayList<>();
        for (int i = 0; i < moves.size(); i++) {
            int move = moves.get(i);
            int victim = Move.isEnPassant(move) ? Piece.PAWN : Piece.type(copy.piece(Move.to(move)));
            int attacker = Piece.type(copy.piece(Move.from(move)));
            rows.add(List.of(String.valueOf(i + 1), San.of(copy, move),
                    Move.isCapture(move) ? Piece.name(victim) : "", Piece.name(attacker),
                    String.valueOf(MoveOrdering.score(copy, move, selected))));
        }
        return new Result(chosen, comparison, rows);
    }

    @Override
    protected int moveOf(Result result) {
        return result.search().bestMove;
    }

    @Override
    protected void show(Result result, Board position) {
        order.getItems().setAll(result.order());
        Map<String, Number> nodeCounts = new LinkedHashMap<>();
        Map<String, Number> firstMove = new LinkedHashMap<>();
        result.comparison().forEach((scheme, search) -> {
            nodeCounts.put(scheme.toString(), search.nodes);
            firstMove.put(scheme.toString(), search.firstMoveCutoffRate() * 100);
        });
        Ui.setBars(nodes, Ui.series("depth " + depth.getValue(), nodeCounts));
        Ui.setBars(cutoffs, Ui.series("first-move cutoffs", firstMove));
        showPv(result.search());
        status.setText(stats(result.search()));
    }
}
