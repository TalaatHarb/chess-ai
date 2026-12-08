package net.talaatharb.chess.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.MoveList;
import net.talaatharb.chess.core.San;

/**
 * Greedy material player: score = material gained by the move minus the most material the opponent
 * can win with an immediate reply (when replies are considered). Ties are broken randomly.
 */
public final class MaterialEngine {
    public static final int MATE_BONUS = 10_000;

    /** Values are in centipawns from the mover's point of view. */
    public record Option(int move, String san, int gain, int risk, int net, String reply) {}

    public record Result(int move, String san, List<Option> options, int whiteMaterial, int blackMaterial) {}

    private final SplittableRandom random;
    private final boolean considerReplies;

    public MaterialEngine(boolean considerReplies, long seed) {
        this.considerReplies = considerReplies;
        random = new SplittableRandom(seed);
    }

    public Result choose(Board position) {
        Board board = position.copy();
        int side = board.sideToMove();
        int before = MaterialEvaluator.total(board, side) - MaterialEvaluator.total(board, side ^ 1);
        MoveList moves = board.legalMoves();
        List<Option> options = new ArrayList<>();
        for (int i = 0; i < moves.size(); i++) {
            int move = moves.get(i);
            String san = San.of(board, move);
            board.makeMove(move);
            int gain = MaterialEvaluator.total(board, side) - MaterialEvaluator.total(board, side ^ 1) - before;
            int risk = 0;
            String reply = "";
            if (considerReplies) {
                MoveList replies = board.legalMoves();
                if (replies.size() == 0) {
                    boolean mate = board.inCheck();
                    risk = mate ? -MATE_BONUS : gain;
                    reply = mate ? "checkmate" : "stalemate";
                }
                int afterMove = MaterialEvaluator.total(board, side ^ 1) - MaterialEvaluator.total(board, side);
                for (int r = 0; r < replies.size(); r++) {
                    int answer = replies.get(r);
                    board.makeMove(answer);
                    int won = MaterialEvaluator.total(board, side ^ 1) - MaterialEvaluator.total(board, side) - afterMove;
                    board.unmakeMove();
                    if (won > risk) {
                        risk = won;
                        reply = San.of(board, answer);
                    }
                }
            }
            board.unmakeMove();
            options.add(new Option(move, san, gain, risk, gain - risk, reply));
        }
        if (options.isEmpty()) {
            return new Result(0, "--", options, MaterialEvaluator.total(board, 0), MaterialEvaluator.total(board, 1));
        }
        int best = options.stream().mapToInt(Option::net).max().orElseThrow();
        List<Option> top = options.stream().filter(o -> o.net() == best).toList();
        Option chosen = top.get(random.nextInt(top.size()));
        options.sort(Comparator.comparingInt(Option::net).reversed());
        return new Result(chosen.move(), chosen.san(), options, MaterialEvaluator.total(board, 0),
                MaterialEvaluator.total(board, 1));
    }
}
