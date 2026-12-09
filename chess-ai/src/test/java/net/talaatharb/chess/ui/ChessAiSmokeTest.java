package net.talaatharb.chess.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javax.imageio.ImageIO;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicBoolean;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TreeView;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Pgn;
import net.talaatharb.chess.engine.MatchRunner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

@EnabledIfSystemProperty(named = "javafx.smoke", matches = "true")
class ChessAiSmokeTest {
    private static final String[] PREFIXES = {"random", "material", "ordering", "pst", "minimax", "alphabeta",
            "iterative", "quiescence", "heuristics", "pvs", "null", "refinements", "see", "tt", "draws", "smp",
            "tapered", "nnue"};

    @Test
    void everyTabAnalyzesAndPlays() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        AtomicReference<Throwable> uncaught = new AtomicReference<>();
        Platform.startup(() -> {
            Platform.setImplicitExit(false);
            Thread.currentThread().setUncaughtExceptionHandler((thread, error) -> uncaught.set(error));
            started.countDown();
        });
        assertTrue(started.await(15, TimeUnit.SECONDS));
        AtomicReference<MainView> view = new AtomicReference<>();
        AtomicReference<Stage> stage = new AtomicReference<>();
        try {
            fx(() -> {
                stage.set(new Stage());
                new ChessAiApplication().start(stage.get());
                view.set((MainView) stage.get().getScene().getRoot());
                // Maximization is a window-manager request, not a portable startup guarantee.
                assertTrue(stage.get().isShowing(), "Application window must be showing");
                assertEquals(PREFIXES.length, view.get().tabs().getTabs().size());
                return null;
            });
            tabOverflow(view.get());
            for (int i = 0; i < PREFIXES.length; i++) {
                int index = i;
                String prefix = PREFIXES[i];
                fx(() -> {
                    view.get().tabs().getSelectionModel().select(index);
                    view.get().applyCss();
                    view.get().layout();
                    Node content = content(view.get(), index);
                    assertEquals("tab-" + prefix, view.get().tabs().getTabs().get(index).getId());
                    assertNotNull(content.lookup("#" + prefix + "-board"), prefix);
                    assertTrue(content.lookup("#" + prefix + "-board").getLayoutBounds().getWidth() > 250, prefix);
                    assertControlAlignment(content);
                    if (prefix.equals("refinements")) {
                        ((Button) content.lookup("#refinements-middlegame")).fire();
                    } else if (prefix.equals("see")) {
                        ((Button) content.lookup("#see-exchange-position")).fire();
                    }
                    Button analyze = (Button) content.lookup("#" + prefix + "-analyze");
                    assertNotNull(analyze, prefix);
                    analyze.fire();
                    return null;
                });
                awaitIdle(view.get(), index, prefix);
                fx(() -> {
                    Node content = content(view.get(), index);
                    String status = ((Label) content.lookup("#" + prefix + "-status")).getText();
                    assertFalse(status.contains("error"), prefix + ": " + status);
                    assertTrue(hasData(content), "No visualisation data in " + prefix);
                    if (prefix.equals("see")) {
                        TableView<?> table = (TableView<?>) content.lookup("#see-exchanges");
                        assertTrue(table.getItems().contains(List.of("Qxd5", "-800", "losing")));
                    } else if (prefix.equals("smp")) {
                        assertEquals(2, ((TableView<?>) content.lookup("#smp-workers")).getItems().size());
                    } else if (prefix.equals("refinements")) {
                        assertEquals(2, ((TableView<?>) content.lookup("#refinements-comparison")).getItems().size());
                    }
                    assertTrue(Window.getWindows().stream().noneMatch(w -> w != stage.get() && w.isShowing()),
                            "Unexpected dialog in " + prefix);
                    WritableImage image = view.get().snapshot(null, null);
                    assertNotNull(image);
                    saveScreenshot(image, String.format("%02d-%s.png", index + 1, prefix));
                    return null;
                });
            }
            playAgainstEngine(view.get());
            reviewGame(view.get());
            heuristicOrdering(view.get());
            pvsAndAspiration(view.get());
            nullMovePruning(view.get());
            finalSearchTabsPlayAndReview(view.get());
            pgnInterchange(view.get());
            drawAwareness(view.get());
            annotatedCollections(view.get());
            openingReview(view.get());
            engineMatches(view.get());
            assertNull(uncaught.get(), () -> "Uncaught JavaFX error: " + uncaught.get());
        } finally {
            fx(() -> {
                if (view.get() != null) {
                    view.get().close();
                }
                if (stage.get() != null) {
                    stage.get().close();
                }
                Platform.exit();
                return null;
            });
        }
    }

    /** Saves README screenshots when run with {@code -Dchess.screenshots=<directory>}. */
    private static void saveScreenshot(WritableImage image, String name) throws Exception {
        String directory = System.getProperty("chess.screenshots");
        if (directory == null || directory.isBlank()) {
            return;
        }
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        BufferedImage buffered = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        PixelReader reader = image.getPixelReader();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                buffered.setRGB(x, y, reader.getArgb(x, y));
            }
        }
        Path folder = Files.createDirectories(Path.of(directory));
        ImageIO.write(buffered, "png", folder.resolve(name).toFile());
    }

    private static void tabOverflow(MainView view) throws Exception {
        fx(() -> {
            view.applyCss();
            view.layout();
            Node button = view.tabs().lookup(".tab-down-button");
            assertNotNull(button, "Overflow selector must exist");
            button.fireEvent(new MouseEvent(MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0, MouseButton.PRIMARY, 1,
                    false, false, false, false, false, false, false, false, false, true, null));
            return null;
        });
        fx(() -> {
            ContextMenu menu = Window.getWindows().stream().filter(window -> window instanceof ContextMenu
                    && window.isShowing()).map(ContextMenu.class::cast).findFirst().orElseThrow();
            try {
                assertEquals(PREFIXES.length, menu.getItems().size());
                for (int i = 0; i < menu.getItems().size(); i++) {
                    assertFalse(menu.getItems().get(i).getText().isBlank());
                    assertEquals(view.tabs().getTabs().get(i).getText(), menu.getItems().get(i).getText());
                }
                assertTrue(((RadioMenuItem) menu.getItems().getFirst()).isSelected());
                menu.getItems().getLast().fire();
                assertEquals(PREFIXES.length - 1, view.tabs().getSelectionModel().getSelectedIndex());
                for (Node node : view.tabs().lookupAll(".tab-label")) {
                    assertEquals(ContentDisplay.GRAPHIC_ONLY, ((Label) node).getContentDisplay(),
                            "Header must not duplicate the custom graphic text");
                }
            } finally {
                menu.hide();
                view.tabs().getSelectionModel().selectFirst();
            }
            return null;
        });
    }

    private static void playAgainstEngine(MainView view) throws Exception {
        int index = List.of(PREFIXES).indexOf("pst");
        ChessBoardPane board = fx(() -> {
            view.tabs().getSelectionModel().select(index);
            ChessBoardPane pane = view.panes().get(index).board();
            ((Button) content(view, index).lookup("#pst-new-black")).fire();
            return pane;
        });
        awaitIdle(view, index, "pst");
        fx(() -> {
            assertEquals(1, board.sanMoves().size(), "Engine should open as White");
            assertEquals(1, board.position().sideToMove());
            board.canvas().simulateMove(Move.parseSquare("e7"), Move.parseSquare("e5"));
            return null;
        });
        awaitIdle(view, index, "pst");
        fx(() -> {
            assertEquals(3, board.sanMoves().size(), board.sanMoves().toString());
            assertEquals("e5", board.sanMoves().get(1));
            ((Button) content(view, index).lookup("#pst-undo")).fire();
            assertEquals(1, board.sanMoves().size());
            return null;
        });
    }

    private static void annotatedCollections(MainView view) throws Exception {
        int index = List.of(PREFIXES).indexOf("pst");
        fx(() -> {
            ChessBoardPane board = view.panes().get(index).board();
            String collection = "1.e4 {first} e5 *\n1.d4! {second} d5 *";
            board.importPgn(collection, 1);
            assertEquals("d4", board.sanMoves().getFirst());
            board.annotateCurrentPosition("start note");
            board.goToPly(1);
            board.annotateCurrentPosition("edited move");
            board.goToPly(2);
            Pgn.Game exported = Pgn.parse(board.exportPgn());
            assertEquals(List.of("start note"), exported.leadingComments());
            assertEquals(List.of("edited move"), exported.annotations().getFirst().comments());
            assertEquals(List.of(1), exported.annotations().getFirst().nags());
            String before = board.exportPgn();
            assertThrows(IllegalArgumentException.class, () -> board.importPgn(collection, 10));
            assertThrows(IllegalArgumentException.class, () -> board.importPgn("1.e4 *\n1.e5 *", 0));
            assertEquals(before, board.exportPgn(), "Invalid collection selection must not mutate the game");
            board.goToPly(0);
            assertEquals(exported.annotations(), Pgn.parse(board.exportPgn()).annotations());
            return null;
        });
    }

    private static void engineMatches(MainView view) throws Exception {
        List<MatchRunner.Player> engines = fx(() -> view.panes().stream().map(TechniquePane::matchPlayer).toList());
        for (MatchRunner.Player engine : engines) {
            Board position = Board.fromFen("6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1");
            MatchRunner.Decision decision = engine.newGame().get().choose(position, () -> false);
            assertTrue(position.isLegal(decision.move()), engine.name());
        }
        MatchPane match = fx(() -> {
            ((Button) view.lookup("#open-matches")).fire();
            MatchPane pane = view.matches();
            pane.applyCss();
            pane.layout();
            ((ComboBox<?>) pane.lookup("#match-a")).getSelectionModel().select(3);
            ((ComboBox<?>) pane.lookup("#match-b")).getSelectionModel().select(1);
            integer(pane, "match-count", 2);
            integer(pane, "match-max-plies", 20);
            ((TextField) pane.lookup("#match-start-fen")).setText("6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1");
            pane.startMatch();
            assertTrue(pane.isRunning());
            assertTrue(pane.lookup("#match-start").isDisabled());
            return pane;
        });
        awaitMatch(match);
        fx(() -> {
            assertFalse(((Label) match.lookup("#match-status")).getText().contains("error"));
            assertEquals(2, match.result().games().size());
            assertEquals(2, ((TableView<?>) match.lookup("#match-games")).getItems().size());
            assertEquals(0, match.result().elo().orElseThrow().difference());
            match.selectGame(0);
            assertEquals(0, match.review().currentPly());
            match.review().goToPly(1);
            match.review().annotateCurrentPosition("reviewed mate");
            match.selectGame(1);
            List<Pgn.Game> games = Pgn.parseAll(match.exportAllPgn());
            assertEquals(2, games.size());
            assertEquals(List.of("reviewed mate"), games.getFirst().annotations().getFirst().comments());
            assertEquals("Material counting", Pgn.parse(match.exportSelectedPgn()).tags().get("White"));
            assertTrue(match.review().lookup("#match-review-engine-move").isDisabled());
            assertTrue(match.review().lookup("#match-review-new-white").isDisabled());
            @SuppressWarnings("unchecked")
            ComboBox<Object> openings = (ComboBox<Object>) match.lookup("#match-opening");
            Object italian = openings.getItems().stream().filter(item -> item.toString().contains("Italian Game"))
                    .findFirst().orElseThrow();
            openings.getSelectionModel().select(italian);
            assertTrue(((Label) match.lookup("#match-opening-line")).getText().contains("Bc4"));
            assertNotEquals(Board.START_FEN, ((TextField) match.lookup("#match-start-fen")).getText());
            integer(match, "match-count", 1);
            integer(match, "match-max-plies", 1);
            match.startMatch();
            assertTrue(match.isRunning());
            return null;
        });
        awaitMatch(match);
        fx(() -> {
            Pgn.Game game = Pgn.parse(match.exportSelectedPgn());
            assertEquals(6, game.moves().size());
            assertEquals("C50", game.tags().get("ECO"));
            assertEquals("Italian Game", game.tags().get("Opening"));
            assertEquals(Board.START_FEN, game.fen());
            match.review().goToPly(5);
            assertTrue(((Label) match.lookup("#match-review-opening")).getText().contains("Italian Game"));
            saveScreenshot(match.snapshot(null, null), "engine-matches.png");
            @SuppressWarnings("unchecked")
            ComboBox<Object> openings = (ComboBox<Object>) match.lookup("#match-opening");
            ((TextField) match.lookup("#match-start-fen")).setText(Board.START_FEN);
            assertEquals(0, openings.getSelectionModel().getSelectedIndex());
            integer(match, "match-count", 1000);
            integer(match, "match-max-plies", 1000);
            ((TextField) match.lookup("#match-start-fen")).setText(Board.START_FEN);
            match.startMatch();
            ((Button) match.lookup("#match-stop")).fire();
            return null;
        });
        awaitMatch(match);
        fx(() -> {
            assertTrue(match.result().stopped());
            assertTrue(match.result().elo().isEmpty());
            ((Stage) match.getScene().getWindow()).hide();
            return null;
        });
    }

    private static void openingReview(MainView view) throws Exception {
        int index = List.of(PREFIXES).indexOf("pst");
        fx(() -> {
            ChessBoardPane board = view.panes().get(index).board();
            board.loadLine(Board.START_FEN, "e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "g8f6");
            Label opening = (Label) board.lookup("#pst-opening");
            assertTrue(opening.getText().contains("Last known opening: C50 - Italian Game"));
            board.goToPly(5);
            assertEquals("Opening: C50 - Italian Game", opening.getText());
            board.goToPly(1);
            assertEquals("Opening: B00 - King's Pawn Opening", opening.getText());
            board.goToPly(0);
            assertEquals("Opening: not identified", opening.getText());
            board.loadFen("rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2");
            assertEquals("Opening: C20 - King's Pawn Game", opening.getText());
            return null;
        });
    }

    @SuppressWarnings("unchecked")
    private static void integer(Node root, String id, int value) {
        ((Spinner<Integer>) root.lookup("#" + id)).getValueFactory().setValue(value);
    }

    private static void awaitMatch(MatchPane match) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (fx(match::isRunning)) {
            assertTrue(System.nanoTime() < end, "Match did not finish");
            Thread.sleep(20);
        }
    }

    private static void finalSearchTabsPlayAndReview(MainView view) throws Exception {
        for (String prefix : new String[] {"refinements", "see", "smp"}) {
            int index = List.of(PREFIXES).indexOf(prefix);
            fx(() -> {
                view.tabs().getSelectionModel().select(index);
                ((Button) content(view, index).lookup("#" + prefix + "-new-black")).fire();
                return null;
            });
            awaitIdle(view, index, prefix);
            fx(() -> {
                ChessBoardPane board = view.panes().get(index).board();
                assertEquals(1, board.currentPly(), "New search technique must open as White: " + prefix);
                assertEquals(1, board.position().sideToMove());
                ((Button) content(view, index).lookup("#" + prefix + "-first")).fire();
                ((Button) content(view, index).lookup("#" + prefix + "-analyze")).fire();
                return null;
            });
            awaitIdle(view, index, prefix);
            fx(() -> {
                ChessBoardPane board = view.panes().get(index).board();
                assertEquals(0, board.currentPly(), "Analyzing historical positions must not play: " + prefix);
                assertEquals(1, board.sanMoves().size());
                assertFalse(((Label) content(view, index).lookup("#" + prefix + "-status")).getText().contains("error"));
                return null;
            });
        }
    }

    private static void drawAwareness(MainView view) throws Exception {
        int index = List.of(PREFIXES).indexOf("draws");
        fx(() -> {
            view.tabs().getSelectionModel().select(index);
            Node content = content(view, index);
            ((Button) content.lookup("#draws-repetition")).fire();
            ((Button) content.lookup("#draws-analyze")).fire();
            return null;
        });
        awaitIdle(view, index, "draws");
        fx(() -> {
            @SuppressWarnings("unchecked")
            BarChart<String, Number> chart = (BarChart<String, Number>) content(view, index).lookup("#draws-scores");
            XYChart.Data<String, Number> repeat = chart.getData().getFirst().getData().stream()
                    .filter(d -> d.getXValue().startsWith("Qc1")).findFirst().orElseThrow();
            assertEquals(0.0, repeat.getYValue().doubleValue(), 1e-9, "Repeating must score as a draw");
            assertNotEquals("Qc1", chart.getData().getFirst().getData().getFirst().getXValue().replace("*", ""));
            TableView<?> history = (TableView<?>) content(view, index).lookup("#draws-history");
            assertEquals(7, history.getItems().size());
            return null;
        });
    }

    private static void reviewGame(MainView view) throws Exception {
        int index = List.of(PREFIXES).indexOf("pst");
        String fen = "7k/8/8/8/8/8/8/2Q3K1 w - - 0 1";
        String[] line = {"c1d1", "h8g8", "d1c1", "g8h8", "c1d1", "h8g8", "d1c1", "g8h8"};
        ChessBoardPane pane = fx(() -> {
            view.tabs().getSelectionModel().select(index);
            ChessBoardPane board = view.panes().get(index).board();
            board.loadLine(fen, line);
            assertEquals(2, board.position().repetitionCount());
            ((Button) content(view, index).lookup("#pst-first")).fire();
            assertEquals(fen, board.position().toFen());
            assertEquals(line.length, board.sanMoves().size(), "Review must retain the full game");
            assertTrue(content(view, index).lookup("#pst-previous").isDisabled());
            assertTrue(content(view, index).lookup("#pst-engine-move").isDisabled());
            board.canvas().simulateMove(Move.parseSquare("c1"), Move.parseSquare("d1"));
            board.engineMove();
            assertEquals(0, board.currentPly(), "Review must not play moves");
            ((Button) content(view, index).lookup("#pst-analyze")).fire();
            return board;
        });
        awaitIdle(view, index, "pst");
        fx(() -> {
            assertEquals(0, pane.currentPly(), "Analyzing must not advance the game");
            Board expected = Board.fromFen(fen);
            for (String uci : line) {
                expected.makeMove(expected.parseUci(uci));
                ((Button) content(view, index).lookup("#pst-next")).fire();
                assertEquals(expected.toFen(), pane.position().toFen());
                assertEquals(expected.historySize(), pane.position().historySize());
                assertEquals(expected.repetitionCount(), pane.position().repetitionCount());
                assertFalse(pane.isThinking(), "Navigation must not trigger engine replies");
            }
            assertTrue(content(view, index).lookup("#pst-next").isDisabled());
            ((Button) content(view, index).lookup("#pst-previous")).fire();
            expected.unmakeMove();
            assertEquals(expected.toFen(), pane.position().toFen());
            ((Button) content(view, index).lookup("#pst-last")).fire();
            assertEquals(2, pane.position().repetitionCount());
            assertEquals(line.length, pane.sanMoves().size());
            pane.loadFen("7k/8/8/8/8/8/8/2Q3K1 b - - 17 90");
            assertEquals(0, pane.currentPly());
            assertTrue(pane.sanMoves().isEmpty());
            assertTrue(content(view, index).lookup("#pst-first").isDisabled());
            assertTrue(content(view, index).lookup("#pst-last").isDisabled());
            pane.loadLine(Board.startPosition().toFen(), "e2e4", "e7e5");
            ((Button) content(view, index).lookup("#pst-previous")).fire();
            javafx.scene.control.CheckBox replies =
                    (javafx.scene.control.CheckBox) content(view, index).lookup("#pst-auto-reply");
            replies.setSelected(false);
            replies.setSelected(true);
            assertFalse(pane.isThinking(), "Engine replies must remain paused while reviewing");
            ((Button) content(view, index).lookup("#pst-last")).fire();
            assertFalse(content(view, index).lookup("#pst-engine-move").isDisabled());
            pane.canvas().simulateMove(Move.parseSquare("g1"), Move.parseSquare("f3"));
            return null;
        });
        awaitIdle(view, index, "pst");
        fx(() -> {
            assertEquals(4, pane.currentPly(), "Play and automatic replies must resume at the end");
            assertEquals("Nf3", pane.sanMoves().get(2));
            assertEquals(4, pane.sanMoves().size());
            return null;
        });
        CountDownLatch engineStarted = new CountDownLatch(1);
        CountDownLatch releaseEngine = new CountDownLatch(1);
        AtomicBoolean barrierDelivered = new AtomicBoolean();
        fx(() -> {
            pane.setEngine((position, stop) -> {
                engineStarted.countDown();
                try {
                    if (!releaseEngine.await(15, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting for review navigation");
                    }
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted during review test", error);
                }
                return position.parseUci("a2a3");
            });
            pane.engineMove();
            return null;
        });
        try {
            assertTrue(engineStarted.await(15, TimeUnit.SECONDS));
            fx(() -> {
                ((Button) content(view, index).lookup("#pst-previous")).fire();
                assertEquals(3, pane.currentPly());
                assertFalse(pane.isThinking(), "Navigation must cancel an in-flight engine move");
                return null;
            });
        } finally {
            releaseEngine.countDown();
        }
        fx(() -> {
            pane.compute(stop -> 0, result -> barrierDelivered.set(true));
            return null;
        });
        awaitIdle(view, index, "pst");
        fx(() -> {
            assertTrue(barrierDelivered.get());
            assertEquals(3, pane.currentPly(), "Cancelled engine result must not change the reviewed position");
            assertEquals(4, pane.sanMoves().size(), "Cancelled engine result must not append a move");
            return null;
        });
    }

    private static void heuristicOrdering(MainView view) throws Exception {
        int index = List.of(PREFIXES).indexOf("heuristics");
        fx(() -> {
            view.tabs().getSelectionModel().select(index);
            ((Button) content(view, index).lookup("#heuristics-example")).fire();
            ((Button) content(view, index).lookup("#heuristics-analyze")).fire();
            return null;
        });
        awaitIdle(view, index, "heuristics");
        fx(() -> {
            @SuppressWarnings("unchecked")
            TableView<List<String>> comparison =
                    (TableView<List<String>>) content(view, index).lookup("#heuristics-comparison");
            assertEquals(4, comparison.getItems().size());
            assertTrue(comparison.getItems().stream().allMatch(row -> row.getLast().equals("yes")),
                    "All quiet-move ordering variants must agree on the score");
            assertFalse(((TableView<?>) content(view, index).lookup("#heuristics-killers")).getItems().isEmpty());
            assertFalse(((TableView<?>) content(view, index).lookup("#heuristics-history")).getItems().isEmpty());
            saveScreenshot(view.snapshot(null, null), "09-heuristics.png");
            ((Button) content(view, index).lookup("#heuristics-new-black")).fire();
            return null;
        });
        awaitIdle(view, index, "heuristics");
        fx(() -> {
            ChessBoardPane board = view.panes().get(index).board();
            assertEquals(1, board.sanMoves().size(), "Heuristic engine must open as White");
            assertEquals(1, board.position().sideToMove());
            return null;
        });
    }

    private static Node content(MainView view, int index) {
        return view.tabs().getTabs().get(index).getContent();
    }

    private static void pvsAndAspiration(MainView view) throws Exception {
        int index = List.of(PREFIXES).indexOf("pvs");
        fx(() -> {
            view.tabs().getSelectionModel().select(index);
            ((Button) content(view, index).lookup("#pvs-example")).fire();
            ((Button) content(view, index).lookup("#pvs-analyze")).fire();
            return null;
        });
        awaitIdle(view, index, "pvs");
        fx(() -> {
            @SuppressWarnings("unchecked")
            TableView<List<String>> comparison =
                    (TableView<List<String>>) content(view, index).lookup("#pvs-comparison");
            assertEquals(4, comparison.getItems().size());
            assertTrue(comparison.getItems().stream().allMatch(row -> row.getLast().equals("yes")));
            @SuppressWarnings("unchecked")
            TableView<List<String>> windows = (TableView<List<String>>) content(view, index).lookup("#pvs-windows");
            assertTrue(windows.getItems().stream().anyMatch(row -> row.get(4).equals("fail-low")));
            assertTrue(windows.getItems().stream().anyMatch(row -> row.get(4).equals("fail-high")));
            assertEquals("exact", windows.getItems().getLast().get(4));
            assertEquals("4", windows.getItems().getLast().getFirst());
            saveScreenshot(view.snapshot(null, null), "10-pvs.png");
            ((Button) content(view, index).lookup("#pvs-new-black")).fire();
            return null;
        });
        awaitIdle(view, index, "pvs");
        fx(() -> {
            ChessBoardPane board = view.panes().get(index).board();
            assertEquals(1, board.sanMoves().size(), "PVS engine must open as White");
            board.canvas().simulateMove(Move.parseSquare("e7"), Move.parseSquare("e5"));
            return null;
        });
        awaitIdle(view, index, "pvs");
        fx(() -> {
            assertEquals(3, view.panes().get(index).board().sanMoves().size(), "PVS engine must reply to Black");
            return null;
        });
    }

    private static void nullMovePruning(MainView view) throws Exception {
        int index = List.of(PREFIXES).indexOf("null");
        fx(() -> {
            view.tabs().getSelectionModel().select(index);
            ((Button) content(view, index).lookup("#null-middlegame")).fire();
            ((Button) content(view, index).lookup("#null-analyze")).fire();
            return null;
        });
        awaitIdle(view, index, "null");
        fx(() -> {
            @SuppressWarnings("unchecked")
            TableView<List<String>> table = (TableView<List<String>>) content(view, index).lookup("#null-comparison");
            assertEquals(2, table.getItems().size());
            assertNotEquals("0", table.getItems().getLast().get(4), "Middlegame must probe null moves");
            assertNotEquals("0", table.getItems().getLast().get(5), "Middlegame must show null cutoffs");
            saveScreenshot(view.snapshot(null, null), "11-null.png");
            ((Button) content(view, index).lookup("#null-endgame")).fire();
            ((Button) content(view, index).lookup("#null-analyze")).fire();
            return null;
        });
        awaitIdle(view, index, "null");
        fx(() -> {
            @SuppressWarnings("unchecked")
            TableView<List<String>> table = (TableView<List<String>>) content(view, index).lookup("#null-comparison");
            assertEquals("0", table.getItems().getLast().get(4), "Pawn endgames must avoid null moves");
            ((Button) content(view, index).lookup("#null-new-black")).fire();
            return null;
        });
        awaitIdle(view, index, "null");
        fx(() -> {
            assertEquals(1, view.panes().get(index).board().sanMoves().size(), "Null-move engine must play as White");
            return null;
        });
    }

    private static void pgnInterchange(MainView view) throws Exception {
        int index = List.of(PREFIXES).indexOf("pst");
        fx(() -> {
            view.tabs().getSelectionModel().select(index);
            ChessBoardPane board = view.panes().get(index).board();
            assertNotNull(content(view, index).lookup("#pst-import-pgn"));
            assertNotNull(content(view, index).lookup("#pst-export-pgn"));
            String pgn = "[Event \"Review test\"]\n[Result \"1/2-1/2\"]\n"
                    + "1.Nf3 Nf6 2.Ng1 Ng8 3.Nf3 Nf6 4.Ng1 Ng8 1/2-1/2";
            board.importPgn(pgn);
            assertEquals(0, board.currentPly(), "Imported games open at the beginning for review");
            assertEquals(8, board.sanMoves().size());
            assertFalse(board.isThinking());
            Pgn.Game exported = Pgn.parse(board.exportPgn());
            assertEquals(8, exported.moves().size(), "Export while reviewing must include the whole game");
            assertEquals("Review test", exported.tags().get("Event"));
            assertEquals("1/2-1/2", exported.result());
            board.goToPly(8);
            assertEquals(2, board.position().repetitionCount());
            String before = board.exportPgn();
            assertThrows(IllegalArgumentException.class, () -> board.importPgn("1.e5 *"));
            assertEquals(before, board.exportPgn(), "Invalid PGN must not destroy the recorded game");
            return null;
        });
    }

    private static void awaitIdle(MainView view, int index, String prefix) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(90);
        Thread.sleep(50);
        while (fx(() -> view.panes().get(index).board().isThinking())) {
            assertTrue(System.nanoTime() < deadline, "Timed out waiting for " + prefix);
            Thread.sleep(50);
        }
        fx(() -> null);
    }

    private static boolean hasData(Node content) {
        for (Node node : content.lookupAll(".chart")) {
            if (node instanceof XYChart<?, ?> chart && !chart.getData().isEmpty()
                    && !chart.getData().getFirst().getData().isEmpty()) {
                return true;
            }
        }
        for (Node node : content.lookupAll(".tree-view")) {
            if (node instanceof TreeView<?> tree && tree.getRoot() != null) {
                return true;
            }
        }
        return false;
    }

    private static void assertControlAlignment(Node content) {
        for (Node node : content.lookupAll(".control-row")) {
            HBox row = (HBox) node;
            Double bottom = null;
            for (Node child : row.getChildren()) {
                if (!child.isManaged() || child instanceof javafx.scene.control.CheckBox) {
                    continue;
                }
                Node control = child instanceof VBox labeled ? labeled.getChildren().getLast() : child;
                double y = control.localToScene(control.getBoundsInLocal()).getMaxY();
                if (bottom != null) {
                    assertEquals(bottom, y, 1.5, "Control bottoms must align within each control row");
                }
                bottom = y;
            }
        }
    }

    private static <T> T fx(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(30, TimeUnit.SECONDS);
    }
}
