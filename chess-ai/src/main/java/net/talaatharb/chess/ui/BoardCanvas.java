package net.talaatharb.chess.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.core.MoveList;
import net.talaatharb.chess.core.Piece;

/** Resizable canvas that renders a {@link Board} and turns clicks or drags into legal moves. */
final class BoardCanvas extends Region {
    record Arrow(int from, int to, Color color, double width) {}

    private static final Color LIGHT = Color.web("#efd9b4");
    private static final Color DARK = Color.web("#b58863");
    private final Canvas canvas = new Canvas();
    private final List<Arrow> arrows = new ArrayList<>();
    private Board board = Board.startPosition();
    private boolean flipped;
    private boolean interactive = true;
    private int selected = -1;
    private int dragX = -1;
    private int dragY = -1;
    private boolean dragging;
    private IntConsumer onMove = move -> { };
    private ContextMenu promotionMenu;

    BoardCanvas() {
        getChildren().add(canvas);
        setMinSize(280, 280);
        setPrefSize(560, 560);
        canvas.setOnMousePressed(this::pressed);
        canvas.setOnMouseDragged(this::dragged);
        canvas.setOnMouseReleased(this::released);
    }

    void setBoard(Board board) {
        this.board = board;
        selected = -1;
        dragging = false;
        redraw();
    }

    void setOnMove(IntConsumer onMove) {
        this.onMove = onMove;
    }

    void setInteractive(boolean interactive) {
        this.interactive = interactive;
        if (!interactive) {
            selected = -1;
            dragging = false;
        }
        redraw();
    }

    boolean isFlipped() {
        return flipped;
    }

    void setFlipped(boolean flipped) {
        this.flipped = flipped;
        redraw();
    }

    void setArrows(List<Arrow> values) {
        arrows.clear();
        arrows.addAll(values);
        redraw();
    }

    List<Arrow> arrows() {
        return List.copyOf(arrows);
    }

    @Override
    protected void layoutChildren() {
        double size = Math.floor(Math.min(getWidth(), getHeight()));
        canvas.setWidth(size);
        canvas.setHeight(size);
        canvas.relocate(Math.floor((getWidth() - size) / 2), Math.floor((getHeight() - size) / 2));
        redraw();
    }

    @Override
    protected double computePrefHeight(double width) {
        return width > 0 ? width : 560;
    }

    private double cell() {
        return canvas.getWidth() / 8;
    }

    private double fileX(int square) {
        int file = square & 7;
        return (flipped ? 7 - file : file) * cell();
    }

    private double rankY(int square) {
        int rank = square >> 3;
        return (flipped ? rank : 7 - rank) * cell();
    }

    private int squareAt(double x, double y) {
        double cell = cell();
        if (cell <= 0 || x < 0 || y < 0 || x >= cell * 8 || y >= cell * 8) {
            return -1;
        }
        int column = (int) (x / cell);
        int row = (int) (y / cell);
        int file = flipped ? 7 - column : column;
        int rank = flipped ? row : 7 - row;
        return rank * 8 + file;
    }

    void redraw() {
        GraphicsContext g = canvas.getGraphicsContext2D();
        double cell = cell();
        g.clearRect(0, 0, canvas.getWidth(), canvas.getHeight());
        if (cell <= 0) {
            return;
        }
        int last = board.lastMove();
        int checkedKing = board.inCheck() ? board.kingSquare(board.sideToMove()) : -1;
        g.setFont(Font.font("System", FontWeight.BOLD, Math.max(9, cell * 0.16)));
        for (int square = 0; square < 64; square++) {
            double x = fileX(square);
            double y = rankY(square);
            boolean light = ((square >> 3) + (square & 7)) % 2 == 1;
            g.setFill(light ? LIGHT : DARK);
            g.fillRect(x, y, cell, cell);
            if (last != Move.NONE && (square == Move.from(last) || square == Move.to(last))) {
                g.setFill(Color.rgb(230, 210, 40, 0.45));
                g.fillRect(x, y, cell, cell);
            }
            if (square == selected) {
                g.setFill(Color.rgb(40, 120, 60, 0.55));
                g.fillRect(x, y, cell, cell);
            }
            if (square == checkedKing) {
                g.setFill(Color.rgb(220, 30, 30, 0.6));
                g.fillOval(x + cell * 0.04, y + cell * 0.04, cell * 0.92, cell * 0.92);
            }
            g.setFill(light ? DARK : LIGHT);
            boolean leftEdge = flipped ? (square & 7) == 7 : (square & 7) == 0;
            boolean bottomEdge = flipped ? (square >> 3) == 7 : (square >> 3) == 0;
            if (leftEdge) {
                g.fillText(String.valueOf((square >> 3) + 1), x + cell * 0.04, y + cell * 0.2);
            }
            if (bottomEdge) {
                g.fillText(String.valueOf((char) ('a' + (square & 7))), x + cell * 0.82, y + cell * 0.95);
            }
        }
        if (selected >= 0) {
            g.setFill(Color.rgb(20, 70, 30, 0.45));
            for (int target : targets(selected)) {
                double x = fileX(target);
                double y = rankY(target);
                if (board.piece(target) != Piece.EMPTY) {
                    g.setStroke(Color.rgb(20, 70, 30, 0.6));
                    g.setLineWidth(cell * 0.08);
                    g.strokeOval(x + cell * 0.06, y + cell * 0.06, cell * 0.88, cell * 0.88);
                } else {
                    g.fillOval(x + cell * 0.36, y + cell * 0.36, cell * 0.28, cell * 0.28);
                }
            }
        }
        for (int square = 0; square < 64; square++) {
            if (dragging && square == selected) {
                continue;
            }
            PiecePainter.draw(g, board.piece(square), fileX(square), rankY(square), cell);
        }
        for (Arrow arrow : arrows) {
            drawArrow(g, arrow);
        }
        if (dragging && selected >= 0) {
            PiecePainter.draw(g, board.piece(selected), dragX - cell / 2, dragY - cell / 2, cell);
        }
    }

    private void drawArrow(GraphicsContext g, Arrow arrow) {
        double cell = cell();
        double x1 = fileX(arrow.from()) + cell / 2;
        double y1 = rankY(arrow.from()) + cell / 2;
        double x2 = fileX(arrow.to()) + cell / 2;
        double y2 = rankY(arrow.to()) + cell / 2;
        double angle = Math.atan2(y2 - y1, x2 - x1);
        double width = cell * arrow.width();
        double head = Math.max(width * 2.4, cell * 0.22);
        double endX = x2 - Math.cos(angle) * head * 0.8;
        double endY = y2 - Math.sin(angle) * head * 0.8;
        g.setStroke(arrow.color());
        g.setFill(arrow.color());
        g.setLineWidth(width);
        g.strokeLine(x1, y1, endX, endY);
        g.fillPolygon(
                new double[] {x2, x2 - head * Math.cos(angle - 0.45), x2 - head * Math.cos(angle + 0.45)},
                new double[] {y2, y2 - head * Math.sin(angle - 0.45), y2 - head * Math.sin(angle + 0.45)}, 3);
    }

    private List<Integer> targets(int from) {
        List<Integer> result = new ArrayList<>();
        MoveList moves = board.legalMoves();
        for (int i = 0; i < moves.size(); i++) {
            int move = moves.get(i);
            if (Move.from(move) == from && !result.contains(Move.to(move))) {
                result.add(Move.to(move));
            }
        }
        return result;
    }

    private boolean movable(int square) {
        int piece = square < 0 ? Piece.EMPTY : board.piece(square);
        return piece != Piece.EMPTY && Piece.color(piece) == board.sideToMove() && !targets(square).isEmpty();
    }

    private void pressed(MouseEvent event) {
        if (!interactive || event.getButton() != MouseButton.PRIMARY) {
            return;
        }
        int square = squareAt(event.getX(), event.getY());
        if (selected >= 0 && targets(selected).contains(square)) {
            play(selected, square, event);
            return;
        }
        if (movable(square)) {
            selected = square;
            dragging = true;
            dragX = (int) event.getX();
            dragY = (int) event.getY();
        } else {
            selected = -1;
        }
        redraw();
    }

    private void dragged(MouseEvent event) {
        if (dragging) {
            dragX = (int) event.getX();
            dragY = (int) event.getY();
            redraw();
        }
    }

    private void released(MouseEvent event) {
        if (!dragging) {
            return;
        }
        dragging = false;
        int square = squareAt(event.getX(), event.getY());
        if (selected >= 0 && square != selected && targets(selected).contains(square)) {
            play(selected, square, event);
        } else {
            redraw();
        }
    }

    private void play(int from, int to, MouseEvent event) {
        List<Integer> candidates = new ArrayList<>();
        MoveList moves = board.legalMoves();
        for (int i = 0; i < moves.size(); i++) {
            if (Move.from(moves.get(i)) == from && Move.to(moves.get(i)) == to) {
                candidates.add(moves.get(i));
            }
        }
        selected = -1;
        dragging = false;
        redraw();
        if (candidates.size() == 1) {
            onMove.accept(candidates.getFirst());
            return;
        }
        if (promotionMenu != null) {
            promotionMenu.hide();
        }
        promotionMenu = new ContextMenu();
        for (int type : new int[] {Piece.QUEEN, Piece.ROOK, Piece.BISHOP, Piece.KNIGHT}) {
            candidates.stream().filter(m -> Move.promotion(m) == type).findFirst().ifPresent(move -> {
                MenuItem item = new MenuItem("Promote to " + Piece.name(type));
                item.setOnAction(e -> onMove.accept(move));
                promotionMenu.getItems().add(item);
            });
        }
        promotionMenu.show(canvas, event.getScreenX(), event.getScreenY());
    }

    /** Plays a move through the same path as the mouse; used by tests and keyboard-free automation. */
    void simulateMove(int from, int to) {
        if (interactive && targets(from).contains(to)) {
            MoveList moves = board.legalMoves();
            for (int i = 0; i < moves.size(); i++) {
                int move = moves.get(i);
                if (Move.from(move) == from && Move.to(move) == to
                        && (Move.promotion(move) == 0 || Move.promotion(move) == Piece.QUEEN)) {
                    onMove.accept(move);
                    return;
                }
            }
        }
    }
}
