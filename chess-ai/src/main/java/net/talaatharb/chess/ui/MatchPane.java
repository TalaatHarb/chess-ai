package net.talaatharb.chess.ui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Pgn;
import net.talaatharb.chess.core.OpeningCatalog;
import net.talaatharb.chess.engine.MatchRunner;

/** Match execution is independent of tab boards and their visualization computations. */
final class MatchPane extends BorderPane implements AutoCloseable {
    private record Choice(int index, String name, TechniquePane<?> pane) {
        @Override public String toString() { return (index + 1) + ". " + name; }
    }
    private record OpeningChoice(OpeningCatalog.Opening opening) {
        @Override public String toString() { return opening == null ? "Custom FEN / starting position" : opening.toString(); }
    }

    private static final Logger LOG = Logger.getLogger(MatchPane.class.getName());
    private final ChessBoardPane review = new ChessBoardPane("match-review");
    private final ComboBox<Choice> a;
    private final ComboBox<Choice> b;
    private final Spinner<Integer> count = Ui.integer("match-count", 1, 1000, 10);
    private final Spinner<Integer> maxPlies = Ui.integer("match-max-plies", 1, 1000, 200);
    private final TextField fen = new TextField(Board.START_FEN);
    private final ComboBox<OpeningChoice> openings = new ComboBox<>();
    private final Label openingLine = Ui.value("match-opening-line");
    private final Label status = Ui.value("match-status");
    private final Label standings = Ui.value("match-elo");
    private final Label settings = Ui.value("match-settings");
    private final ComboBox<String> selected = new ComboBox<>();
    private final TableView<List<String>> table = Ui.table("match-games", "Game", "White", "Black", "Result",
            "Termination", "Plies");
    private final ReadOnlyBooleanWrapper running = new ReadOnlyBooleanWrapper();
    private final ReadOnlyBooleanWrapper hasGames = new ReadOnlyBooleanWrapper();
    private final ExecutorService executor = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "chess-match-runner");
        thread.setDaemon(true);
        return thread;
    });
    private final List<Pgn.Game> games = new ArrayList<>();
    private AtomicBoolean stop = new AtomicBoolean();
    private long generation;
    private boolean updatingSelection;
    private boolean updatingOpening;
    private int selectedIndex = -1;
    private MatchRunner.Result result;

    MatchPane(List<TechniquePane<?>> panes, List<String> names) {
        List<Choice> choices = java.util.stream.IntStream.range(0, panes.size())
                .mapToObj(i -> new Choice(i, names.get(i), panes.get(i))).toList();
        a = Ui.combo("match-a", choices.get(0), choices.toArray(Choice[]::new));
        b = Ui.combo("match-b", choices.get(1), choices.toArray(Choice[]::new));
        fen.setId("match-start-fen");
        fen.setPrefColumnCount(40);
        openings.setId("match-opening");
        openings.setPrefWidth(400);
        openings.getItems().add(new OpeningChoice(null));
        OpeningCatalog.all().forEach(opening -> openings.getItems().add(new OpeningChoice(opening)));
        openings.getSelectionModel().selectFirst();
        openingLine.setText("Custom FEN has no preceding move history.");
        openingLine.setWrapText(true);
        openings.valueProperty().addListener((o, previous, choice) -> {
            if (choice == null || updatingOpening) return;
            if (choice.opening() == null) {
                openingLine.setText("Custom FEN has no preceding move history.");
            } else {
                updatingOpening = true;
                fen.setText(choice.opening().fen());
                updatingOpening = false;
                openingLine.setText("Opening line: " + choice.opening().pgn());
            }
        });
        fen.textProperty().addListener((o, previous, value) -> {
            if (!updatingOpening && openings.getValue() != null && openings.getValue().opening() != null
                    && !openings.getValue().opening().fen().equals(value.trim())) {
                openings.getSelectionModel().selectFirst();
            }
        });
        review.setReadOnly(true);
        selected.setId("match-selection");
        selected.setPrefWidth(480);
        selected.disableProperty().bind(running.or(hasGames.not()));
        selected.getSelectionModel().selectedIndexProperty().addListener((o, before, now) -> {
            if (!updatingSelection && now.intValue() >= 0) selectGame(now.intValue());
        });
        Button start = Ui.button("match-start", "Start match", this::startMatch);
        Button halt = Ui.button("match-stop", "Stop match", () -> stop.set(true));
        Button all = Ui.button("match-export-all", "Export all games", () -> exportFile(true));
        Button one = Ui.button("match-export-selected", "Export selected game", () -> exportFile(false));
        start.disableProperty().bind(running);
        halt.disableProperty().bind(running.not());
        all.disableProperty().bind(running.or(hasGames.not()));
        one.disableProperty().bind(running.or(hasGames.not()));
        for (javafx.scene.Node control : List.of(a, b, count, maxPlies, fen, openings)) control.disableProperty().bind(running);
        standings.setWrapText(true);
        status.setWrapText(true);
        settings.setWrapText(true);
        javafx.scene.control.TitledPane captured = new javafx.scene.control.TitledPane("Captured engine settings", settings);
        captured.setExpanded(false);
        VBox right = new VBox(10, Ui.heading("Engine-vs-engine matches"),
                Ui.text("Settings are captured from the selected tabs when Start is pressed. Colors alternate. "
                        + "Only naturally finished games count toward Elo; stopped and move-limited games remain *. "
                        + "The 95% score interval is approximate and assumes independent games: repeated starting "
                        + "positions and deterministic engines make this an educational estimate, not a rated result."),
                Ui.controls(Ui.labeled("Engine A", a), Ui.labeled("Engine B", b)),
                Ui.controls(Ui.labeled("Games", count), Ui.labeled("Max half-moves per game", maxPlies)),
                Ui.labeled("Opening preset", openings), openingLine, Ui.labeled("Starting FEN", fen),
                Ui.controls(start, halt), captured, status, standings, table,
                Ui.controls(Ui.labeled("Review game", selected)), Ui.controls(one, all));
        right.setPadding(new Insets(16));
        javafx.scene.control.SplitPane split = new javafx.scene.control.SplitPane(review,
                new javafx.scene.control.ScrollPane(right));
        ((javafx.scene.control.ScrollPane) split.getItems().get(1)).setFitToWidth(true);
        split.setDividerPositions(0.44);
        setCenter(split);
        status.setText("Ready. Configure engines in their tabs; NNUE must be trained first.");
        standings.setText("No finished games: Elo unavailable.");
    }

    void startMatch() {
        if (running.get()) return;
        try {
            if (a.getValue().index == b.getValue().index) throw new IllegalArgumentException("Select two different tabs");
            if (a.getValue().pane.board().isThinking() || b.getValue().pane.board().isThinking()) {
                throw new IllegalArgumentException("Stop the selected tabs' computations before matching");
            }
            OpeningCatalog.Opening preset = openings.getValue().opening();
            MatchRunner.Config config = preset == null
                    ? new MatchRunner.Config(count.getValue(), maxPlies.getValue(), fen.getText().trim())
                    : new MatchRunner.Config(count.getValue(), maxPlies.getValue(), Board.START_FEN, preset.moves());
            MatchRunner.Player playerA = a.getValue().pane.matchPlayer();
            MatchRunner.Player playerB = b.getValue().pane.matchPlayer();
            long id = ++generation;
            AtomicBoolean flag = new AtomicBoolean();
            stop = flag;
            games.clear();
            hasGames.set(false);
            selectedIndex = -1;
            selected.getItems().clear();
            table.getItems().clear();
            result = null;
            running.set(true);
            settings.setText("A: " + playerA.name() + " / " + playerA.settings()
                    + "\nB: " + playerB.name() + " / " + playerB.settings());
            standings.setText("No finished games: Elo unavailable.");
            status.setText("Match running...");
            AtomicReference<MatchRunner.Progress> latest = new AtomicReference<>();
            AtomicBoolean queued = new AtomicBoolean();
            executor.submit(() -> {
                try {
                    MatchRunner.Result completed = MatchRunner.run(playerA, playerB, config, flag::get,
                            progress -> {
                                latest.set(progress);
                                if (queued.compareAndSet(false, true)) Platform.runLater(() -> {
                                    queued.set(false);
                                    MatchRunner.Progress current = latest.getAndSet(null);
                                    if (generation == id && current != null) showProgress(current, config.games());
                                });
                            });
                    Platform.runLater(() -> {
                        if (generation != id) return;
                        result = completed;
                        running.set(false);
                        setGames(completed.games().stream().map(MatchRunner.Played::game).toList());
                        showElo(completed);
                        status.setText((completed.stopped() ? "Stopped" : "Match complete") + ": "
                                + completed.games().size() + " recorded games. Unfinished games are excluded from Elo.");
                    });
                } catch (RuntimeException | Error error) {
                    LOG.log(Level.WARNING, "Engine match failed", error);
                    Platform.runLater(() -> {
                        if (generation != id) return;
                        running.set(false);
                        setGames(List.copyOf(games));
                        status.setText("Match error: " + error.getMessage() + "; partial games remain unfinished.");
                    });
                }
            });
        } catch (IllegalArgumentException error) {
            LOG.log(Level.WARNING, "Invalid match configuration", error);
            status.setText("Match configuration error: " + error.getMessage());
        }
    }

    private void showProgress(MatchRunner.Progress progress, int planned) {
        games.clear();
        progress.games().forEach(played -> games.add(played.game()));
        if (games.size() < progress.gameNumber()) games.add(progress.current());
        hasGames.set(!games.isEmpty());
        rows();
        showElo(new MatchRunner.Result(progress.games(), false));
        status.setText("Game " + progress.gameNumber() + " / " + planned + "; ply " + progress.ply()
                + "; last move " + progress.lastMove());
        review.importGame(progress.current());
        review.goToPly(progress.ply());
    }

    private void setGames(List<Pgn.Game> loaded) {
        games.clear();
        games.addAll(loaded);
        hasGames.set(!games.isEmpty());
        selectedIndex = -1;
        updatingSelection = true;
        selected.getItems().setAll(java.util.stream.IntStream.range(0, games.size()).mapToObj(i -> {
            Pgn.Game game = games.get(i);
            return (i + 1) + ". " + game.tags().get("White") + " - " + game.tags().get("Black") + " | " + game.result();
        }).toList());
        if (!games.isEmpty()) selected.getSelectionModel().selectLast();
        updatingSelection = false;
        rows();
        if (!games.isEmpty()) selectGame(games.size() - 1);
    }

    private void rows() {
        table.getItems().setAll(java.util.stream.IntStream.range(0, games.size()).mapToObj(i -> {
            Pgn.Game game = games.get(i);
            return List.of(String.valueOf(i + 1), game.tags().get("White"), game.tags().get("Black"), game.result(),
                    game.tags().get("Termination"), String.valueOf(game.moves().size()));
        }).toList());
    }

    private void showElo(MatchRunner.Result result) {
        standings.setText(result.elo().map(estimate -> String.format(java.util.Locale.ROOT,
                "Engine A: %d W / %d D / %d L; score %.1f%%. Relative Elo A - B: %s; approximate 95%% interval [%s, %s].",
                estimate.wins(), estimate.draws(), estimate.losses(), 100 * estimate.score(),
                elo(estimate.difference()), elo(estimate.lower95()), elo(estimate.upper95())))
                .orElse("No finished games: Elo unavailable."));
    }

    private static String elo(double value) {
        if (Double.isInfinite(value)) return value > 0 ? "+infinity (unbounded)" : "-infinity (unbounded)";
        return String.format(java.util.Locale.ROOT, "%+.1f", value);
    }

    boolean isRunning() { return running.get(); }
    MatchRunner.Result result() { return result; }
    ChessBoardPane review() { return review; }

    void selectGame(int index) {
        if (running.get()) throw new IllegalStateException("Stop the match before reviewing games");
        if (index < 0 || index >= games.size()) throw new IllegalArgumentException("Invalid match game index");
        saveAnnotations();
        selectedIndex = index;
        review.importGame(games.get(index));
        updatingSelection = true;
        selected.getSelectionModel().select(index);
        updatingSelection = false;
    }

    private void saveAnnotations() {
        if (selectedIndex >= 0 && selectedIndex < games.size()) games.set(selectedIndex, Pgn.parse(review.exportPgn()));
    }

    String exportAllPgn() {
        if (running.get()) throw new IllegalStateException("Stop the match before exporting games");
        saveAnnotations();
        return Pgn.writeAll(games);
    }

    String exportSelectedPgn() {
        if (running.get() || selectedIndex < 0) throw new IllegalStateException("Select a recorded game first");
        saveAnnotations();
        return Pgn.write(games.get(selectedIndex));
    }

    private void exportFile(boolean all) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(all ? "Export match PGN collection" : "Export selected match game");
        chooser.setInitialFileName(all ? "chess-ai-match.pgn" : "chess-ai-match-game.pgn");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PGN games", "*.pgn"));
        java.io.File file = chooser.showSaveDialog(getScene().getWindow());
        if (file == null) return;
        try {
            Files.writeString(file.toPath(), all ? exportAllPgn() : exportSelectedPgn(), StandardCharsets.UTF_8);
            status.setText("Exported " + file.getName());
        } catch (IOException | RuntimeException error) {
            LOG.log(Level.WARNING, "Match PGN export failed", error);
            status.setText("Match export error: " + error.getMessage());
        }
    }

    void cancel() {
        stop.set(true);
        generation++;
        running.set(false);
        if (!games.isEmpty() && selectedIndex < 0) {
            setGames(List.copyOf(games));
            status.setText("Match cancelled. Recorded unfinished games are excluded from Elo.");
        }
    }

    @Override
    public void close() {
        cancel();
        executor.shutdownNow();
        review.close();
    }
}
