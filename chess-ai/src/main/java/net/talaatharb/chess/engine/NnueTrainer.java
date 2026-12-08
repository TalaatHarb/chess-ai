package net.talaatharb.chess.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.MoveList;
import net.talaatharb.chess.core.Piece;

/**
 * Trains an {@link NnueNetwork} by distillation: positions come from noisy self-play and each label
 * is the quiescence score of a teacher evaluator. Loss is the squared error between sigmoid(cp/400)
 * of prediction and teacher, optimized with plain per-sample SGD over sparse features.
 */
public final class NnueTrainer {
    public record Config(int hidden, int positions, int epochs, double learningRate, long seed) {
        public static final Config DEFAULT = new Config(64, 20000, 8, 0.6, 1);
    }

    public record Sample(int[] ownFeatures, int[] otherFeatures, int teacherCp) {}

    public record Epoch(int epoch, double trainLoss, double validationLoss) {}

    /** {@code validation} holds (teacher cp, network cp) pairs from held-out positions. */
    public record Result(NnueNetwork network, List<Epoch> epochs, List<int[]> validation, double baselineLoss,
            int trainingSamples, long generationMs, long trainingMs) {}

    private NnueTrainer() {}

    public static Result train(Config config, Evaluator teacher, BooleanSupplier cancel, Consumer<Epoch> progress) {
        long start = System.nanoTime();
        List<Sample> samples = generate(config.positions(), config.seed(), teacher, cancel);
        long generated = System.nanoTime();
        SplittableRandom random = new SplittableRandom(config.seed() * 31 + 7);
        shuffle(samples, random);
        int validationSize = Math.max(1, samples.size() / 10);
        List<Sample> validation = samples.subList(0, validationSize);
        List<Sample> training = new ArrayList<>(samples.subList(validationSize, samples.size()));
        double mean = training.stream().mapToDouble(s -> target(s.teacherCp())).average().orElse(0.5);
        double baseline = validation.stream().mapToDouble(s -> square(target(s.teacherCp()) - mean)).average()
                .orElse(0);
        NnueNetwork network = new NnueNetwork(config.hidden(), config.seed());
        List<Epoch> epochs = new ArrayList<>();
        float[] own = new float[config.hidden()];
        float[] other = new float[config.hidden()];
        float[] gradOwn = new float[config.hidden()];
        float[] gradOther = new float[config.hidden()];
        for (int epoch = 1; epoch <= config.epochs() && !cancel.getAsBoolean(); epoch++) {
            shuffle(training, random);
            float rate = (float) (config.learningRate() * (1 - 0.6 * (epoch - 1) / Math.max(1, config.epochs())));
            double loss = 0;
            for (Sample sample : training) {
                loss += step(network, sample, rate, own, other, gradOwn, gradOther);
            }
            double validationLoss = 0;
            for (Sample sample : validation) {
                validationLoss += square(sigmoid(predict(network, sample, own, other)) - target(sample.teacherCp()));
            }
            Epoch record = new Epoch(epoch, loss / Math.max(1, training.size()), validationLoss / validation.size());
            epochs.add(record);
            if (progress != null) progress.accept(record);
        }
        List<int[]> pairs = new ArrayList<>();
        for (int i = 0; i < Math.min(400, validation.size()); i++) {
            Sample sample = validation.get(i);
            pairs.add(new int[] {sample.teacherCp(), NnueEvaluator.toCentipawns(predict(network, sample, own, other))});
        }
        long end = System.nanoTime();
        return new Result(network, epochs, pairs, baseline, training.size(), (generated - start) / 1_000_000,
                (end - generated) / 1_000_000);
    }

    private static double step(NnueNetwork net, Sample sample, float rate, float[] own, float[] other,
            float[] gradOwn, float[] gradOther) {
        int hidden = net.hidden();
        float logit = predict(net, sample, own, other);
        float p = (float) sigmoid(logit);
        float t = (float) target(sample.teacherCp());
        float g = 2 * (p - t) * p * (1 - p);
        for (int j = 0; j < hidden; j++) {
            float a = NnueNetwork.clippedRelu(own[j]);
            float b = NnueNetwork.clippedRelu(other[j]);
            gradOwn[j] = own[j] > 0 && own[j] < 1 ? g * net.outputWeights[j] : 0;
            gradOther[j] = other[j] > 0 && other[j] < 1 ? g * net.outputWeights[hidden + j] : 0;
            net.outputWeights[j] -= rate * g * a;
            net.outputWeights[hidden + j] -= rate * g * b;
            net.hiddenBias[j] -= rate * (gradOwn[j] + gradOther[j]);
        }
        net.outputBias -= rate * g;
        for (int feature : sample.ownFeatures()) {
            int row = feature * hidden;
            for (int j = 0; j < hidden; j++) net.inputWeights[row + j] -= rate * gradOwn[j];
        }
        for (int feature : sample.otherFeatures()) {
            int row = feature * hidden;
            for (int j = 0; j < hidden; j++) net.inputWeights[row + j] -= rate * gradOther[j];
        }
        return square(p - t);
    }

    private static float predict(NnueNetwork net, Sample sample, float[] own, float[] other) {
        System.arraycopy(net.hiddenBias, 0, own, 0, net.hidden());
        System.arraycopy(net.hiddenBias, 0, other, 0, net.hidden());
        for (int feature : sample.ownFeatures()) net.add(own, feature, 1f);
        for (int feature : sample.otherFeatures()) net.add(other, feature, 1f);
        return net.forward(own, other);
    }

    /** Noisy greedy self-play positions labelled by the teacher's quiescence score. */
    public static List<Sample> generate(int count, long seed, Evaluator teacher, BooleanSupplier cancel) {
        SplittableRandom random = new SplittableRandom(seed);
        Evaluator quick = new PstEvaluator();
        List<Sample> samples = new ArrayList<>(count);
        while (samples.size() < count && !cancel.getAsBoolean()) {
            Board board = Board.startPosition();
            for (int ply = 0; ply < 160 && samples.size() < count; ply++) {
                MoveList moves = board.legalMoves();
                if (moves.size() == 0 || board.halfmoveClock() >= 100 || board.insufficientMaterial()) break;
                if (ply >= 4 && !board.inCheck() && random.nextDouble() < 0.3) {
                    int[] budget = {3000};
                    int label = quiesce(board, teacher, -Search.INF, Search.INF, budget, 0);
                    samples.add(sample(board, Math.max(-3000, Math.min(3000, label))));
                }
                int chosen;
                if (random.nextDouble() < 0.25) {
                    chosen = moves.get(random.nextInt(moves.size()));
                } else {
                    chosen = moves.get(0);
                    int best = Integer.MIN_VALUE;
                    for (int i = 0; i < moves.size(); i++) {
                        board.makeMove(moves.get(i));
                        int score = -quick.evaluate(board) + random.nextInt(81) - 40;
                        board.unmakeMove();
                        if (score > best) {
                            best = score;
                            chosen = moves.get(i);
                        }
                    }
                }
                board.makeMove(chosen);
            }
        }
        return samples;
    }

    public static Sample sample(Board board, int teacherCp) {
        int side = board.sideToMove();
        int[] own = new int[32];
        int[] other = new int[32];
        int count = 0;
        for (int square = 0; square < 64; square++) {
            int piece = board.piece(square);
            if (piece != Piece.EMPTY && count < 32) {
                own[count] = NnueNetwork.feature(side, piece, square);
                other[count++] = NnueNetwork.feature(side ^ 1, piece, square);
            }
        }
        return new Sample(java.util.Arrays.copyOf(own, count), java.util.Arrays.copyOf(other, count), teacherCp);
    }

    private static int quiesce(Board board, Evaluator teacher, int alpha, int beta, int[] budget, int depth) {
        int standPat = teacher.evaluate(board);
        if (--budget[0] <= 0 || depth >= 10 || standPat >= beta) return standPat;
        alpha = Math.max(alpha, standPat);
        MoveList moves = new MoveList();
        board.generate(moves, true);
        for (int i = 0; i < moves.size(); i++) moves.setScore(i, MoveOrdering.mvvLva(board, moves.get(i)));
        for (int i = 0; i < moves.size(); i++) {
            moves.pickBest(i);
            board.makeMove(moves.get(i));
            if (!board.leftKingInCheck()) {
                int score = -quiesce(board, teacher, -beta, -alpha, budget, depth + 1);
                if (score >= beta) {
                    board.unmakeMove();
                    return score;
                }
                alpha = Math.max(alpha, score);
            }
            board.unmakeMove();
        }
        return alpha;
    }

    static double target(int centipawns) {
        return sigmoid(centipawns / NnueNetwork.SCALE);
    }

    static double sigmoid(double x) {
        return 1 / (1 + Math.exp(-x));
    }

    private static double square(double x) {
        return x * x;
    }

    private static <T> void shuffle(List<T> list, SplittableRandom random) {
        for (int i = list.size() - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            T tmp = list.get(i);
            list.set(i, list.get(j));
            list.set(j, tmp);
        }
    }
}
