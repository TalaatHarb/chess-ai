package net.talaatharb.chess.ui;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.ScatterChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.layout.VBox;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.engine.NnueEvaluator;
import net.talaatharb.chess.engine.NnueNetwork;
import net.talaatharb.chess.engine.NnueTrainer;
import net.talaatharb.chess.engine.Search;
import net.talaatharb.chess.engine.SearchConfig;
import net.talaatharb.chess.engine.SearchResult;
import net.talaatharb.chess.engine.TaperedEvaluator;
import net.talaatharb.chess.engine.TranspositionTable;
import net.talaatharb.chess.engine.MatchRunner;

/** Technique 12: an efficiently updatable neural network evaluation trained by distilling the tapered evaluator. */
final class NnuePane extends TechniquePane<NnuePane.Result> {
    record Result(SearchResult search, NnueTrainer.Result training, long incremental, long refreshes) {}

    private static final String[] PIECES = {"own Pawn", "own Knight", "own Bishop", "own Rook", "own Queen",
            "own King", "enemy Pawn", "enemy Knight", "enemy Bishop", "enemy Rook", "enemy Queen", "enemy King"};
    private final Spinner<Integer> hidden = Ui.integer("nnue-hidden", 4, 256, NnueTrainer.Config.DEFAULT.hidden());
    private final Spinner<Integer> positions = Ui.integer("nnue-positions", 500, 200_000,
            NnueTrainer.Config.DEFAULT.positions());
    private final Spinner<Integer> epochs = Ui.integer("nnue-epochs", 1, 50, NnueTrainer.Config.DEFAULT.epochs());
    private final Spinner<Double> rate = Ui.decimal("nnue-rate", 0.01, 5, NnueTrainer.Config.DEFAULT.learningRate(),
            0.05);
    private final Spinner<Integer> depth = Ui.integer("nnue-depth", 1, 30, 10);
    private final Spinner<Integer> time = Ui.integer("nnue-time", 100, 20_000, 1500);
    private final Button train = Ui.button("nnue-train", "Train network", this::trainNow);
    private final Spinner<Integer> neuron = Ui.integer("nnue-neuron", 0, 255, 0);
    private final ComboBox<String> piece = Ui.combo("nnue-piece", "own Knight", PIECES);
    private final Label info = Ui.value("nnue-info");
    private final LineChart<Number, Number> loss = Ui.lineChart("nnue-loss", "Training loss (sigmoid MSE)", "epoch",
            "loss");
    private final ScatterChart<Number, Number> fit;
    private final SquareHeatmap weights = new SquareHeatmap("nnue-weights", 300);
    private final BarChart<String, Number> activations = Ui.barChart("nnue-activations",
            "Hidden-layer activations for the side to move (clipped ReLU)", "activation");
    private volatile NnueNetwork network;
    private NnueTrainer.Result lastTraining;

    NnuePane() {
        super("nnue", "18. Neural network evaluation (NNUE)",
                "NNUE replaces the hand-written evaluation with a small network. The input is 768 one-hot "
                        + "features (6 piece types x 2 colours x 64 squares), seen from each side's perspective. "
                        + "The first layer is just a sum of the weight columns of the active features - the "
                        + "accumulator - so a move only adds and subtracts a few columns instead of recomputing "
                        + "everything (efficiently updatable). The output layer reads both accumulators after a "
                        + "clipped ReLU. Here the net is trained in seconds by distilling the tapered evaluator's "
                        + "quiescence scores on self-play positions; real engines train on billions of positions "
                        + "and quantise to int8/int16 for speed. The first analysis trains a default network.");
        NumberAxis x = new NumberAxis();
        x.setLabel("teacher (tapered eval + quiescence), cp");
        NumberAxis y = new NumberAxis();
        y.setLabel("network, cp");
        fit = new ScatterChart<>(x, y);
        fit.setId("nnue-fit");
        fit.setTitle("Held-out positions: network vs teacher");
        fit.setAnimated(false);
        fit.setPrefHeight(300);
        train.disableProperty().bind(board.thinkingProperty());
        neuron.valueProperty().addListener((o, a, b) -> updateNetworkViews());
        piece.valueProperty().addListener((o, a, b) -> updateNetworkViews());
        board.addPositionListener(this::updateNetworkViews);
        build(new VBox(10,
                        Ui.controls(Ui.labeled("Hidden neurons", hidden), Ui.labeled("Positions", positions),
                                Ui.labeled("Epochs", epochs), Ui.labeled("Learning rate", rate), train),
                        Ui.controls(Ui.labeled("Search max depth", depth), Ui.labeled("Time (ms)", time))),
                info, loss, fit, Ui.section("Input weights of one hidden neuron"),
                Ui.controls(Ui.labeled("Neuron", neuron), Ui.labeled("Feature plane", piece)), weights, activations);
    }

    private NnueTrainer.Config config() {
        return new NnueTrainer.Config(hidden.getValue(), positions.getValue(), epochs.getValue(), rate.getValue(), 1);
    }

    private NnueTrainer.Result trainNetwork(NnueTrainer.Config config, BooleanSupplier stop) {
        Platform.runLater(() -> {
            if (!board.isCurrentComputation(stop)) {
                return;
            }
            loss.getData().clear();
            XYChart.Series<Number, Number> live = new XYChart.Series<>();
            live.setName("validation (live)");
            loss.getData().add(live);
            status.setText("Training: generating positions and teacher labels...");
        });
        NnueTrainer.Result result = NnueTrainer.train(config, new TaperedEvaluator(), stop,
                epoch -> Platform.runLater(() -> {
                    if (!board.isCurrentComputation(stop)) {
                        return;
                    }
                    if (!loss.getData().isEmpty()) {
                        loss.getData().getFirst().getData().add(new XYChart.Data<>(epoch.epoch(), epoch.validationLoss()));
                    }
                    status.setText("Training: epoch " + epoch.epoch() + " validation loss "
                            + String.format("%.4f", epoch.validationLoss()));
                }));
        network = result.network();
        return result;
    }

    private void trainNow() {
        NnueTrainer.Config config = config();
        board.compute(stop -> trainNetwork(config, stop), this::showTraining);
    }

    private void showTraining(NnueTrainer.Result result) {
        lastTraining = result;
        XYChart.Series<Number, Number> trainSeries = new XYChart.Series<>();
        trainSeries.setName("training");
        XYChart.Series<Number, Number> validationSeries = new XYChart.Series<>();
        validationSeries.setName("validation");
        XYChart.Series<Number, Number> baseline = new XYChart.Series<>();
        baseline.setName("baseline (predict the mean)");
        for (NnueTrainer.Epoch epoch : result.epochs()) {
            trainSeries.getData().add(new XYChart.Data<>(epoch.epoch(), epoch.trainLoss()));
            validationSeries.getData().add(new XYChart.Data<>(epoch.epoch(), epoch.validationLoss()));
        }
        if (!result.epochs().isEmpty()) {
            baseline.getData().add(new XYChart.Data<>(1, result.baselineLoss()));
            baseline.getData().add(new XYChart.Data<>(result.epochs().size(), result.baselineLoss()));
        }
        loss.getData().setAll(List.of(trainSeries, validationSeries, baseline));
        XYChart.Series<Number, Number> points = new XYChart.Series<>();
        points.setName("position");
        for (int[] pair : result.validation()) {
            points.getData().add(new XYChart.Data<>(clamp(pair[0]), clamp(pair[1])));
        }
        fit.getData().setAll(List.of(points));
        status.setText(String.format("Trained on %s positions: generation %d ms, training %d ms",
                Ui.number(result.trainingSamples()), result.generationMs(), result.trainingMs()));
        updateNetworkViews();
    }

    private static int clamp(int cp) {
        return Math.max(-1500, Math.min(1500, cp));
    }

    private void updateNetworkViews() {
        NnueNetwork current = network;
        if (current == null) {
            info.setText("No network yet: press Train network or Analyze position.");
            return;
        }
        int index = Math.min(neuron.getValue(), current.hidden() - 1);
        int plane = piece.getSelectionModel().getSelectedIndex();
        float[] w = current.neuronWeights(index, plane / 6, plane % 6 + 1);
        double[] values = new double[64];
        for (int i = 0; i < 64; i++) {
            values[i] = w[i] * 100;
        }
        weights.setValues(values, "%.0f");
        Board position = board.position();
        NnueEvaluator evaluator = new NnueEvaluator(current);
        float[] act = evaluator.activations(position);
        Map<String, Number> bars = new LinkedHashMap<>();
        for (int i = 0; i < act.length; i++) {
            bars.put(String.valueOf(i), act[i]);
        }
        Ui.setBars(activations, Ui.series("neuron", bars));
        int net = evaluator.fullEvaluation(position);
        int teacher = new TaperedEvaluator().evaluate(position);
        info.setText(String.format("%d hidden neurons, %s parameters. Static eval (side to move): network %+.2f, "
                        + "teacher %+.2f.%s", current.hidden(), Ui.number(current.parameterCount()), net / 100.0,
                teacher / 100.0, lastTraining == null ? "" : String.format(" Final validation loss %.4f vs baseline %.4f",
                        lastTraining.epochs().isEmpty() ? Double.NaN : lastTraining.epochs().getLast().validationLoss(),
                        lastTraining.baselineLoss())));
    }

    @Override
    MatchRunner.Player matchPlayer() {
        NnueNetwork trained = network;
        if (trained == null) throw new IllegalArgumentException("Train or analyze the NNUE tab before matching it");
        return MatchEngines.search("Neural network (NNUE)", new SearchConfig().iterativeDeepening(true)
                .depth(depth.getValue()).timeLimitMs(time.getValue()).quiescence(true).historyAware(true),
                new NnueEvaluator(trained), 18);
    }

    @Override
    protected Result think(Board position, BooleanSupplier stop) {
        NnueTrainer.Result training = null;
        if (network == null) {
            training = trainNetwork(config(), stop);
        }
        NnueEvaluator evaluator = new NnueEvaluator(network);
        SearchConfig config = new SearchConfig().iterativeDeepening(true).depth(depth.getValue())
                .timeLimitMs(time.getValue()).ordering(SearchConfig.Ordering.MVV_LVA).quiescence(true)
                .hashMoveFirst(true).historyAware(true);
        SearchResult search = new Search(config, evaluator, new TranspositionTable(18)).run(position, stop, null);
        return new Result(search, training, evaluator.incrementalUpdates(), evaluator.refreshes());
    }

    @Override
    protected int moveOf(Result result) {
        return result.search().bestMove;
    }

    @Override
    protected void show(Result result, Board position) {
        if (result.training() != null) {
            showTraining(result.training());
        } else {
            updateNetworkViews();
        }
        showPv(result.search());
        status.setText(stats(result.search()) + String.format("%naccumulator: %s incremental updates, %s full refreshes",
                Ui.number(result.incremental()), Ui.number(result.refreshes())));
    }
}
