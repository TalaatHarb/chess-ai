package net.talaatharb.chess.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.FileChooser;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.GameStatus;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.core.Piece;
import net.talaatharb.chess.core.San;
import net.talaatharb.chess.core.Pgn;
import net.talaatharb.chess.core.OpeningCatalog;

/**
 * Reusable, self-contained playable chess board: the human plays one colour, a pluggable {@link Engine} the
 * other. Engine work runs on a private background thread and can be stopped or cancelled at any time.
 */
public final class ChessBoardPane extends VBox implements AutoCloseable {
    /** Chooses a move for the side to move; called on a background thread with a private copy of the board. */
    @FunctionalInterface
    public interface Engine {
        int bestMove(Board position, BooleanSupplier stop);
    }

    private static final Logger LOG = Logger.getLogger(ChessBoardPane.class.getName());
    private final ExecutorService executor;
    private final AtomicLong generation = new AtomicLong();
    private final ReadOnlyBooleanWrapper thinking = new ReadOnlyBooleanWrapper(false);
    private final ReadOnlyBooleanWrapper reviewing = new ReadOnlyBooleanWrapper(false);
    private final ReadOnlyBooleanWrapper readOnly = new ReadOnlyBooleanWrapper(false);
    private final List<Runnable> positionListeners = new ArrayList<>();
    private final List<String> sanMoves = new ArrayList<>();
    private final List<Integer> moves = new ArrayList<>();
    private final List<Pgn.Annotation> annotations = new ArrayList<>();
    private List<String> leadingComments = List.of();
    private final BoardCanvas canvas = new BoardCanvas();
    private final Label status = new Label();
    private final Label opening = new Label();
    private final TextArea moveList = new TextArea();
    private final TextField fen = new TextField();
    private final Label reviewPosition = new Label();
    private final Button first;
    private final Button previous;
    private final Button next;
    private final Button last;
    private final CheckBox autoReply;
    private final String prefix;
    private AtomicBoolean stopFlag = new AtomicBoolean();
    private Board board = Board.startPosition();
    private Board start = Board.startPosition();
    private int humanColor = Piece.WHITE;
    private int currentPly;
    private Map<String, String> pgnTags = Map.of();
    private String pgnResult = "*";
    private Engine engine;

    public ChessBoardPane(String prefix) {
        super(8);
        this.prefix = prefix;
        executor = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, prefix + "-engine");
            thread.setDaemon(true);
            return thread;
        });
        setPadding(new Insets(12));
        canvas.setId(prefix + "-board");
        canvas.setOnMove(this::humanMove);
        VBox.setVgrow(canvas, Priority.ALWAYS);
        status.setId(prefix + "-game-status");
        status.setFont(Font.font("System", FontWeight.BOLD, 14));
        status.setWrapText(true);
        opening.setId(prefix + "-opening");
        opening.setWrapText(true);
        Button white = Ui.button(prefix + "-new-white", "New game as White", () -> newGame(Piece.WHITE));
        Button black = Ui.button(prefix + "-new-black", "New game as Black", () -> newGame(Piece.BLACK));
        white.disableProperty().bind(readOnly);
        black.disableProperty().bind(readOnly);
        Button flip = Ui.button(prefix + "-flip", "Flip", () -> canvas.setFlipped(!canvas.isFlipped()));
        Button undo = Ui.button(prefix + "-undo", "Undo", this::undo);
        Button engineMove = Ui.button(prefix + "-engine-move", "Engine move", this::engineMove);
        Button stop = Ui.button(prefix + "-stop", "Stop", () -> stopFlag.set(true));
        autoReply = Ui.check(prefix + "-auto-reply", "Engine replies", true);
        autoReply.selectedProperty().addListener((o, was, now) -> maybeEngineMove());
        stop.disableProperty().bind(thinking.not());
        engineMove.disableProperty().bind(thinking.or(reviewing).or(readOnly));
        undo.disableProperty().bind(thinking.or(reviewing).or(readOnly));
        autoReply.disableProperty().bind(readOnly);
        FlowPane buttons = new FlowPane(8, 8, white, black, flip, undo, engineMove, stop, autoReply);
        first = Ui.button(prefix + "-first", "Start", () -> goToPly(0));
        previous = Ui.button(prefix + "-previous", "Back", () -> goToPly(currentPly - 1));
        next = Ui.button(prefix + "-next", "Forward", () -> goToPly(currentPly + 1));
        last = Ui.button(prefix + "-last", "End", () -> goToPly(moves.size()));
        reviewPosition.setId(prefix + "-review-position");
        FlowPane navigation = new FlowPane(8, 8, first, previous, next, last, reviewPosition);
        Button importPgn = Ui.button(prefix + "-import-pgn", "Import PGN", this::importPgnFile);
        importPgn.disableProperty().bind(readOnly);
        Button exportPgn = Ui.button(prefix + "-export-pgn", "Export PGN", this::exportPgnFile);
        Button annotate = Ui.button(prefix + "-annotate", "Annotate position", this::annotatePosition);
        annotate.disableProperty().bind(thinking);
        navigation.getChildren().addAll(importPgn, exportPgn, annotate);
        fen.setId(prefix + "-fen");
        fen.setPromptText("FEN");
        HBox.setHgrow(fen, Priority.ALWAYS);
        Button load = Ui.button(prefix + "-load-fen", "Load FEN", () -> loadFen(fen.getText()));
        load.disableProperty().bind(readOnly);
        fen.editableProperty().bind(readOnly.not());
        HBox fenRow = new HBox(8, fen, load);
        moveList.setId(prefix + "-moves");
        moveList.setEditable(false);
        moveList.setWrapText(true);
        moveList.setPrefRowCount(3);
        moveList.setMinHeight(60);
        getChildren().addAll(status, opening, canvas, buttons, navigation, fenRow, moveList);
        setMinWidth(320);
        refresh();
    }

    public void setEngine(Engine engine) {
        this.engine = engine;
    }

    public void setReadOnly(boolean value) {
        readOnly.set(value);
        refresh();
    }

    public ReadOnlyBooleanProperty thinkingProperty() {
        return thinking.getReadOnlyProperty();
    }

    public boolean isThinking() {
        return thinking.get();
    }

    /** A private copy of the current position (including history, so repetitions are preserved). */
    public Board position() {
        return board.copy();
    }

    public int humanColor() {
        return humanColor;
    }

    public List<String> sanMoves() {
        return List.copyOf(sanMoves);
    }

    public int currentPly() {
        return currentPly;
    }

    private record ComputationStop(AtomicBoolean flag, AtomicLong generation, long id) implements BooleanSupplier {
        @Override
        public boolean getAsBoolean() {
            return flag.get() || generation.get() != id;
        }
    }

    boolean isCurrentComputation(BooleanSupplier stop) {
        return stop instanceof ComputationStop computation && generation.get() == computation.id();
    }

    public void addPositionListener(Runnable listener) {
        positionListeners.add(listener);
    }

    BoardCanvas canvas() {
        return canvas;
    }

    public void showMoveArrow(int move, Color color) {
        showArrows(move == Move.NONE ? List.of() : List.of(new BoardCanvas.Arrow(Move.from(move), Move.to(move), color, 0.12)));
    }

    void showArrows(List<BoardCanvas.Arrow> arrows) {
        canvas.setArrows(arrows);
    }

    public void newGame(int color) {
        cancel();
        humanColor = color;
        setPosition(Board.startPosition());
        canvas.setFlipped(color == Piece.BLACK);
        maybeEngineMove();
    }

    public void loadFen(String text) {
        try {
            Board loaded = Board.fromFen(text.trim());
            cancel();
            humanColor = loaded.sideToMove();
            setPosition(loaded);
            canvas.setFlipped(humanColor == Piece.BLACK);
        } catch (RuntimeException error) {
            status.setText("Invalid FEN: " + error.getMessage());
        }
    }

    /** Loads a FEN and replays UCI moves so the game history (and repetitions) are part of the position. */
    public void loadLine(String fenText, String... uciMoves) {
        Board loaded = Board.fromFen(fenText);
        List<Integer> loadedMoves = new ArrayList<>();
        List<String> loadedSan = new ArrayList<>();
        Board initial = loaded.copy();
        for (String uci : uciMoves) {
            int move = loaded.parseUci(uci);
            loadedSan.add(San.of(loaded, move));
            loadedMoves.add(move);
            loaded.makeMove(move);
        }
        cancel();
        start = initial;
        board = loaded;
        sanMoves.clear();
        sanMoves.addAll(loadedSan);
        moves.clear();
        moves.addAll(loadedMoves);
        annotations.clear();
        annotations.addAll(java.util.Collections.nCopies(moves.size(), Pgn.Annotation.EMPTY));
        leadingComments = List.of();
        currentPly = moves.size();
        pgnTags = Map.of();
        pgnResult = "*";
        humanColor = board.sideToMove();
        canvas.setFlipped(humanColor == Piece.BLACK);
        canvas.setBoard(board);
        canvas.setArrows(List.of());
        refresh();
    }

    public void importPgn(String text) {
        importGame(Pgn.parse(text));
    }

    public void importPgn(String text, int gameIndex) {
        List<Pgn.Game> games = Pgn.parseAll(text);
        if (gameIndex < 0 || gameIndex >= games.size()) throw new IllegalArgumentException("Invalid PGN game index");
        importGame(games.get(gameIndex));
    }

    public void importGame(Pgn.Game game) {
        loadLine(game.fen(), game.moves().stream().map(Move::toUci).toArray(String[]::new));
        pgnTags = game.tags();
        pgnResult = game.result();
        annotations.clear();
        annotations.addAll(game.annotations());
        leadingComments = game.leadingComments();
        goToPly(0);
    }

    public void annotateCurrentPosition(String comment) {
        if (comment.contains("{") || comment.contains("}")) throw new IllegalArgumentException("Comments cannot contain braces");
        List<String> comments = comment.isBlank() ? List.of() : List.of(comment);
        if (currentPly == 0) leadingComments = comments;
        else annotations.set(currentPly - 1, new Pgn.Annotation(comments, annotations.get(currentPly - 1).nags()));
    }

    private void annotatePosition() {
        List<String> existing = currentPly == 0 ? leadingComments : annotations.get(currentPly - 1).comments();
        TextInputDialog dialog = new TextInputDialog(String.join("\n", existing));
        dialog.initOwner(getScene().getWindow());
        dialog.setTitle("Annotate position");
        dialog.setHeaderText("Comment after ply " + currentPly + " (blank removes comments)");
        dialog.showAndWait().ifPresent(comment -> {
            try {
                annotateCurrentPosition(comment);
                status.setText("Saved position annotation for PGN export");
            } catch (IllegalArgumentException error) {
                LOG.log(Level.WARNING, "Invalid position annotation", error);
                status.setText("Annotation error: " + error.getMessage());
            }
        });
    }

    /** Exports the entire recorded game, not only the currently reviewed prefix. */
    public String exportPgn() {
        Board end = start.copy();
        for (int move : moves) end.makeMove(move);
        String result = pgnResult.equals("*") ? Pgn.result(end) : pgnResult;
        return Pgn.write(new Pgn.Game(start.toFen(), moves, pgnTags, result, annotations, leadingComments));
    }

    private FileChooser pgnChooser(String title) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PGN games", "*.pgn"));
        return chooser;
    }

    private void importPgnFile() {
        File file = pgnChooser("Import a PGN game").showOpenDialog(getScene().getWindow());
        if (file == null) return;
        try {
            List<Pgn.Game> games = Pgn.parseAll(Files.readString(file.toPath(), StandardCharsets.UTF_8));
            Pgn.Game selected = PgnGameChooser.choose(games, getScene().getWindow());
            if (selected != null) importGame(selected);
        } catch (IOException | IllegalArgumentException error) {
            LOG.log(Level.WARNING, "PGN import failed", error);
            status.setText("PGN import error: " + error.getMessage());
        }
    }

    private void exportPgnFile() {
        FileChooser chooser = pgnChooser("Export the recorded game");
        chooser.setInitialFileName("chess-ai.pgn");
        File file = chooser.showSaveDialog(getScene().getWindow());
        if (file == null) return;
        try {
            Files.writeString(file.toPath(), exportPgn(), StandardCharsets.UTF_8);
            status.setText("Exported PGN: " + file.getName());
        } catch (IOException | IllegalArgumentException error) {
            LOG.log(Level.WARNING, "PGN export failed", error);
            status.setText("PGN export error: " + error.getMessage());
        }
    }

    private void setPosition(Board position) {
        start = position.copy();
        board = position;
        sanMoves.clear();
        moves.clear();
        annotations.clear();
        leadingComments = List.of();
        currentPly = 0;
        pgnTags = Map.of();
        pgnResult = "*";
        canvas.setBoard(board);
        canvas.setArrows(List.of());
        refresh();
    }

    public void undo() {
        if (currentPly != moves.size()) {
            return;
        }
        cancel();
        pgnResult = "*";
        if (sanMoves.isEmpty()) {
            return;
        }
        do {
            board.unmakeMove();
            sanMoves.removeLast();
            moves.removeLast();
            annotations.removeLast();
            currentPly--;
        } while (!sanMoves.isEmpty() && board.sideToMove() != humanColor);
        canvas.setBoard(board);
        canvas.setArrows(List.of());
        refresh();
    }

    /** Reviews a recorded position without deleting moves or triggering an engine reply. */
    public void goToPly(int ply) {
        if (ply < 0 || ply > moves.size()) {
            throw new IllegalArgumentException("Ply must be between 0 and " + moves.size());
        }
        cancel();
        while (currentPly > ply) {
            board.unmakeMove();
            currentPly--;
        }
        while (currentPly < ply) {
            board.makeMove(moves.get(currentPly++));
        }
        canvas.setBoard(board);
        canvas.setArrows(List.of());
        refresh();
    }

    /** Lets the engine play for the side to move (even if that is the human's side). */
    public void engineMove() {
        if (readOnly.get() || engine == null || thinking.get() || currentPly != moves.size() || board.status().finished()) {
            return;
        }
        Board snapshot = board.copy();
        Engine current = engine;
        compute(stop -> current.bestMove(snapshot, stop), move -> {
            if (move != Move.NONE && board.isLegal(move)) {
                play(move);
            }
        });
    }

    /**
     * Runs work on the engine thread. The result is delivered on the FX thread unless the position changed or
     * the work was cancelled in the meantime. The stop supplier turns true when Stop is pressed.
     */
    public <T> void compute(Function<BooleanSupplier, T> work, Consumer<T> done) {
        long id = generation.incrementAndGet();
        AtomicBoolean flag = new AtomicBoolean();
        stopFlag = flag;
        thinking.set(true);
        refresh();
        BooleanSupplier stop = new ComputationStop(flag, generation, id);
        executor.submit(() -> {
            try {
                T result = work.apply(stop);
                Platform.runLater(() -> {
                    if (generation.get() == id) {
                        thinking.set(false);
                        refresh();
                        done.accept(result);
                    }
                });
            } catch (Throwable error) {
                LOG.log(Level.WARNING, "Engine computation failed", error);
                Platform.runLater(() -> {
                    if (generation.get() == id) {
                        thinking.set(false);
                        refresh();
                        status.setText("Engine error: " + (error.getMessage() == null
                                ? error.getClass().getSimpleName() : error.getMessage()));
                    }
                });
            }
        });
    }

    /** Stops the current computation and discards its result. */
    public void cancel() {
        generation.incrementAndGet();
        stopFlag.set(true);
        thinking.set(false);
    }

    private void humanMove(int move) {
        if (readOnly.get() || thinking.get() || currentPly != moves.size() || !board.isLegal(move)) {
            return;
        }
        play(move);
    }

    private void play(int move) {
        pgnResult = "*";
        sanMoves.add(San.of(board, move));
        moves.add(move);
        annotations.add(Pgn.Annotation.EMPTY);
        board.makeMove(move);
        currentPly++;
        canvas.setBoard(board);
        canvas.setArrows(List.of());
        refresh();
        maybeEngineMove();
    }

    private void maybeEngineMove() {
        if (currentPly == moves.size() && autoReply.isSelected() && board.sideToMove() != humanColor && !thinking.get()
                && !board.status().finished()) {
            engineMove();
        }
    }

    private void refresh() {
        reviewing.set(currentPly != moves.size());
        first.setDisable(currentPly == 0);
        previous.setDisable(currentPly == 0);
        next.setDisable(currentPly == moves.size());
        last.setDisable(currentPly == moves.size());
        reviewPosition.setText("Position " + currentPly + " / " + moves.size());
        opening.setText(OpeningCatalog.identify(board).map(match -> {
            String name = match.opening().eco() + " - " + match.opening().name();
            return match.pliesAgo() == 0 ? "Opening: " + name : "Last known opening: " + name
                    + " (" + match.pliesAgo() + (match.pliesAgo() == 1 ? " ply ago)" : " plies ago)");
        }).orElse("Opening: not identified"));
        GameStatus gameStatus = board.status();
        String side = board.sideToMove() == Piece.WHITE ? "White" : "Black";
        if (reviewing.get() && !thinking.get()) {
            status.setText("Reviewing: " + side + " to move - Analyze position, or return to End to play");
        } else if (gameStatus.finished()) {
            status.setText(gameStatus.description());
        } else if (thinking.get()) {
            status.setText("Engine is thinking for " + side + "...");
        } else {
            String who = board.sideToMove() == humanColor ? "your move" : "engine's move";
            status.setText(side + " to move (" + who + ")" + (board.inCheck() ? " - check!" : ""));
        }
        canvas.setInteractive(!readOnly.get() && !reviewing.get() && !thinking.get() && !gameStatus.finished()
                && board.sideToMove() == humanColor);
        fen.setText(board.toFen());
        moveList.setText(movesText());
        positionListeners.forEach(Runnable::run);
    }

    private String movesText() {
        StringBuilder text = new StringBuilder();
        int number = start.fullmoveNumber();
        boolean white = start.sideToMove() == Piece.WHITE;
        for (int i = 0; i < sanMoves.size(); i++) {
            if (white) {
                text.append(number).append(". ");
            } else if (i == 0) {
                text.append(number).append("... ");
            }
            text.append(sanMoves.get(i)).append(' ');
            if (!white) {
                number++;
            }
            white = !white;
        }
        return text.toString().trim();
    }

    String prefix() {
        return prefix;
    }

    @Override
    public void close() {
        cancel();
        executor.shutdownNow();
    }
}
