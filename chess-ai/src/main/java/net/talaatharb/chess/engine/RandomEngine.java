package net.talaatharb.chess.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.core.MoveList;
import net.talaatharb.chess.core.Piece;
import net.talaatharb.chess.core.San;

/** Uniformly random legal move: the baseline that exercises move generation and turn handling. */
public final class RandomEngine {
    public record Choice(int move, String san, int pieceType) {}

    public record Result(int move, String san, List<Choice> legalMoves, int[] movesByPiece) {
        public double probability() {
            return legalMoves.isEmpty() ? 0 : 1.0 / legalMoves.size();
        }
    }

    private final SplittableRandom random;

    public RandomEngine(long seed) {
        random = new SplittableRandom(seed);
    }

    public Result choose(Board position) {
        Board board = position.copy();
        MoveList moves = board.legalMoves();
        List<Choice> choices = new ArrayList<>();
        int[] byPiece = new int[7];
        for (int i = 0; i < moves.size(); i++) {
            int move = moves.get(i);
            int type = Piece.type(board.piece(Move.from(move)));
            byPiece[type]++;
            choices.add(new Choice(move, San.of(board, move), type));
        }
        if (choices.isEmpty()) {
            return new Result(Move.NONE, "--", choices, byPiece);
        }
        Choice chosen = choices.get(random.nextInt(choices.size()));
        return new Result(chosen.move(), chosen.san(), choices, byPiece);
    }
}
