package net.talaatharb.chess.engine;

import net.talaatharb.chess.core.Board;

/**
 * Evaluates with an {@link NnueNetwork}, keeping one accumulator pair per search ply. Making a move
 * only adds/subtracts the weight rows of the 2-4 changed features instead of recomputing all pieces.
 */
public final class NnueEvaluator implements Evaluator {
    private static final int STACK = Search.MAX_PLY + 4;
    private final NnueNetwork network;
    private final float[][][] stack;
    private final long[] keys = new long[STACK];
    private int top;
    private boolean valid;
    private long refreshes;
    private long incrementalUpdates;
    private long evaluations;

    public NnueEvaluator(NnueNetwork network) {
        this.network = network;
        stack = new float[STACK][2][network.hidden()];
    }

    public NnueNetwork network() {
        return network;
    }

    public long refreshes() {
        return refreshes;
    }

    public long incrementalUpdates() {
        return incrementalUpdates;
    }

    public long evaluations() {
        return evaluations;
    }

    @Override
    public void reset(Board board) {
        top = 0;
        refresh(board);
    }

    private void refresh(Board board) {
        network.refresh(board, 0, stack[top][0]);
        network.refresh(board, 1, stack[top][1]);
        keys[top] = board.key();
        valid = true;
        refreshes++;
    }

    @Override
    public void afterMake(Board board) {
        if (top + 1 >= STACK) {
            valid = false;
            top++;
            return;
        }
        float[][] from = stack[top];
        float[][] to = stack[++top];
        System.arraycopy(from[0], 0, to[0], 0, from[0].length);
        System.arraycopy(from[1], 0, to[1], 0, from[1].length);
        for (int i = 0; i < board.changeCount(); i++) {
            int piece = board.changePiece(i);
            int square = board.changeSquare(i);
            float sign = board.changeAdded(i) ? 1f : -1f;
            network.add(to[0], NnueNetwork.feature(0, piece, square), sign);
            network.add(to[1], NnueNetwork.feature(1, piece, square), sign);
        }
        keys[top] = board.key();
        incrementalUpdates++;
    }

    @Override
    public void afterUnmake() {
        top--;
    }

    @Override
    public int evaluate(Board board) {
        if (top >= STACK) {
            return fullEvaluation(board);
        }
        if (!valid || keys[top] != board.key()) {
            refresh(board);
        }
        evaluations++;
        int side = board.sideToMove();
        return toCentipawns(network.forward(stack[top][side], stack[top][side ^ 1]));
    }

    /** Evaluation from scratch without touching the accumulator stack. */
    public int fullEvaluation(Board board) {
        float[] own = new float[network.hidden()];
        float[] other = new float[network.hidden()];
        network.refresh(board, board.sideToMove(), own);
        network.refresh(board, board.sideToMove() ^ 1, other);
        return toCentipawns(network.forward(own, other));
    }

    /** Current accumulator of the side to move after clipped ReLU (for visualization). */
    public float[] activations(Board board) {
        float[] own = new float[network.hidden()];
        network.refresh(board, board.sideToMove(), own);
        for (int i = 0; i < own.length; i++) {
            own[i] = NnueNetwork.clippedRelu(own[i]);
        }
        return own;
    }

    static int toCentipawns(float logit) {
        return Math.round(Math.max(-30f, Math.min(30f, logit)) * NnueNetwork.SCALE);
    }

    @Override
    public String name() {
        return "NNUE";
    }

    @Override
    public Evaluator fork() {
        return new NnueEvaluator(network);
    }
}
