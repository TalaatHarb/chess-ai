package net.talaatharb.chess.ui;

import java.util.ArrayList;
import java.util.List;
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
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.GameStatus;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.core.Piece;
import net.talaatharb.chess.core.San;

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
    private final List<Runnable> positionListeners = new ArrayList<>();
    private final List<String> sanMoves = new ArrayList<>();
    private final BoardCanvas canvas = new BoardCanvas();
    private final Label status = new Label();
    private final TextArea moveList = new TextArea();
    private final TextField fen = new TextField();
    private final CheckBox autoReply;
    private final String prefix;
    private AtomicBoolean stopFlag = new AtomicBoolean();
    private Board board = Board.startPosition();
    private Board start = Board.startPosition();
    private int humanColor = Piece.WHITE;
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
        Button white = Ui.button(prefix + "-new-white", "New game as White", () -> newGame(Piece.WHITE));
        Button black = Ui.button(prefix + "-new-black", "New game as Black", () -> newGame(Piece.BLACK));
        Button flip = Ui.button(prefix + "-flip", "Flip", () -> canvas.setFlipped(!canvas.isFlipped()));
        Button undo = Ui.button(prefix + "-undo", "Undo", this::undo);
        Button engineMove = Ui.button(prefix + "-engine-move", "Engine move", this::engineMove);
        Button stop = Ui.button(prefix + "-stop", "Stop", () -> stopFlag.set(true));
        autoReply = Ui.check(prefix + "-auto-reply", "Engine replies", true);
        autoReply.selectedProperty().addListener((o, was, now) -> maybeEngineMove());
        stop.disableProperty().bind(thinking.not());
        engineMove.disableProperty().bind(thinking);
        undo.disableProperty().bind(thinking);
        FlowPane buttons = new FlowPane(8, 8, white, black, flip, undo, engineMove, stop, autoReply);
        fen.setId(prefix + "-fen");
        fen.setPromptText("FEN");
        HBox.setHgrow(fen, Priority.ALWAYS);
        Button load = Ui.button(prefix + "-load-fen", "Load FEN", () -> loadFen(fen.getText()));
        HBox fenRow = new HBox(8, fen, load);
        moveList.setId(prefix + "-moves");
        moveList.setEditable(false);
        moveList.setWrapText(true);
        moveList.setPrefRowCount(3);
        moveList.setMinHeight(60);
        getChildren().addAll(status, canvas, buttons, fenRow, moveList);
        setMinWidth(320);
        refresh();
    }

    public void setEngine(Engine engine) {
        this.engine = engine;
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
        cancel();
        start = loaded.copy();
        board = loaded;
        sanMoves.clear();
        for (String uci : uciMoves) {
            int move = board.parseUci(uci);
            sanMoves.add(San.of(board, move));
            board.makeMove(move);
        }
        humanColor = board.sideToMove();
        canvas.setFlipped(humanColor == Piece.BLACK);
        canvas.setBoard(board);
        canvas.setArrows(List.of());
        refresh();
    }

    private void setPosition(Board position) {
        start = position.copy();
        board = position;
        sanMoves.clear();
        canvas.setBoard(board);
        canvas.setArrows(List.of());
        refresh();
    }

    public void undo() {
        cancel();
        if (sanMoves.isEmpty()) {
            return;
        }
        do {
            board.unmakeMove();
            sanMoves.removeLast();
        } while (!sanMoves.isEmpty() && board.sideToMove() != humanColor);
        canvas.setBoard(board);
        canvas.setArrows(List.of());
        refresh();
    }

    /** Lets the engine play for the side to move (even if that is the human's side). */
    public void engineMove() {
        if (engine == null || thinking.get() || board.status().finished()) {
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
        BooleanSupplier stop = () -> flag.get() || generation.get() != id;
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
        if (thinking.get() || !board.isLegal(move)) {
            return;
        }
        play(move);
    }

    private void play(int move) {
        sanMoves.add(San.of(board, move));
        board.makeMove(move);
        canvas.setBoard(board);
        canvas.setArrows(List.of());
        refresh();
        maybeEngineMove();
    }

    private void maybeEngineMove() {
        if (autoReply.isSelected() && board.sideToMove() != humanColor && !thinking.get()
                && !board.status().finished()) {
            engineMove();
        }
    }

    private void refresh() {
        GameStatus gameStatus = board.status();
        String side = board.sideToMove() == Piece.WHITE ? "White" : "Black";
        if (gameStatus.finished()) {
            status.setText(gameStatus.description());
        } else if (thinking.get()) {
            status.setText("Engine is thinking for " + side + "...");
        } else {
            String who = board.sideToMove() == humanColor ? "your move" : "engine's move";
            status.setText(side + " to move (" + who + ")" + (board.inCheck() ? " - check!" : ""));
        }
        canvas.setInteractive(!thinking.get() && !gameStatus.finished() && board.sideToMove() == humanColor);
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
