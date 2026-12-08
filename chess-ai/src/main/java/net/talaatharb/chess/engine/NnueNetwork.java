package net.talaatharb.chess.engine;

import java.util.SplittableRandom;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Piece;

/**
 * A tiny NNUE-style network: 768 sparse inputs (own/enemy x piece type x square, seen from each
 * side's perspective) -> shared hidden layer (the "accumulator") -> clipped ReLU -> one output.
 * The output is a logit; multiplying by {@link #SCALE} gives centipawns.
 */
public final class NnueNetwork {
    public static final int INPUTS = 768;
    public static final float SCALE = 400f;

    private final int hidden;
    final float[] inputWeights;
    final float[] hiddenBias;
    final float[] outputWeights;
    float outputBias;

    public NnueNetwork(int hidden, long seed) {
        if (hidden < 1 || hidden > 1024) throw new IllegalArgumentException("Hidden size must be 1..1024");
        this.hidden = hidden;
        inputWeights = new float[INPUTS * hidden];
        hiddenBias = new float[hidden];
        outputWeights = new float[2 * hidden];
        SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < inputWeights.length; i++) {
            inputWeights[i] = (float) (gaussian(random) * 0.08);
        }
        for (int i = 0; i < hidden; i++) {
            hiddenBias[i] = 0.5f;
        }
        for (int i = 0; i < outputWeights.length; i++) {
            outputWeights[i] = (float) (gaussian(random) * 0.5 / Math.sqrt(hidden));
        }
    }

    private static double gaussian(SplittableRandom random) {
        double u = Math.max(1e-12, random.nextDouble());
        return Math.sqrt(-2 * Math.log(u)) * Math.cos(2 * Math.PI * random.nextDouble());
    }

    public int hidden() {
        return hidden;
    }

    /** Feature index of {@code piece} on {@code square} from {@code perspective}'s point of view. */
    public static int feature(int perspective, int piece, int square) {
        int relativeColor = Piece.color(piece) == perspective ? 0 : 1;
        int relativeSquare = perspective == Piece.WHITE ? square : square ^ 56;
        return (relativeColor * 6 + Piece.type(piece) - 1) * 64 + relativeSquare;
    }

    public void refresh(Board board, int perspective, float[] accumulator) {
        System.arraycopy(hiddenBias, 0, accumulator, 0, hidden);
        for (int square = 0; square < 64; square++) {
            int piece = board.piece(square);
            if (piece != Piece.EMPTY) {
                add(accumulator, feature(perspective, piece, square), 1f);
            }
        }
    }

    public void add(float[] accumulator, int feature, float sign) {
        int row = feature * hidden;
        for (int j = 0; j < hidden; j++) {
            accumulator[j] += sign * inputWeights[row + j];
        }
    }

    public static float clippedRelu(float x) {
        return x <= 0 ? 0 : Math.min(x, 1f);
    }

    /** Output logit for the side to move ({@code own}) and its opponent ({@code other}). */
    public float forward(float[] own, float[] other) {
        float sum = outputBias;
        for (int j = 0; j < hidden; j++) {
            sum += outputWeights[j] * clippedRelu(own[j]) + outputWeights[hidden + j] * clippedRelu(other[j]);
        }
        return sum;
    }

    /** Input weights of one hidden neuron for an (own = 0 / enemy = 1) piece type over the 64 squares. */
    public float[] neuronWeights(int neuron, int relativeColor, int type) {
        float[] weights = new float[64];
        for (int square = 0; square < 64; square++) {
            weights[square] = inputWeights[((relativeColor * 6 + type - 1) * 64 + square) * hidden + neuron];
        }
        return weights;
    }

    public int parameterCount() {
        return inputWeights.length + hiddenBias.length + outputWeights.length + 1;
    }
}
