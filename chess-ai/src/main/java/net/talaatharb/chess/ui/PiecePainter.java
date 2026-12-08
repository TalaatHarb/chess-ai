package net.talaatharb.chess.ui;

import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineJoin;
import net.talaatharb.chess.core.Piece;

/** Draws simple vector piece silhouettes, so the board never depends on chess glyphs in system fonts. */
final class PiecePainter {
    private static final Color LIGHT_FILL = Color.web("#fbfaf4");
    private static final Color DARK_FILL = Color.web("#2a2a2a");
    private static final Color OUTLINE = Color.web("#151515");

    private PiecePainter() {}

    static void draw(GraphicsContext g, int piece, double x, double y, double size) {
        if (piece == Piece.EMPTY) {
            return;
        }
        boolean white = Piece.color(piece) == Piece.WHITE;
        Color fill = white ? LIGHT_FILL : DARK_FILL;
        Color detail = white ? OUTLINE : Color.web("#e6e6e6");
        g.save();
        g.translate(x, y);
        g.scale(size, size);
        g.setLineWidth(0.035);
        g.setLineJoin(StrokeLineJoin.ROUND);
        g.setFill(fill);
        g.setStroke(OUTLINE);
        switch (Piece.type(piece)) {
            case Piece.PAWN -> pawn(g);
            case Piece.KNIGHT -> knight(g, detail);
            case Piece.BISHOP -> bishop(g, detail);
            case Piece.ROOK -> rook(g, detail);
            case Piece.QUEEN -> queen(g);
            case Piece.KING -> king(g, detail);
            default -> { }
        }
        g.setFill(fill);
        g.setStroke(OUTLINE);
        shape(g, 0.22, 0.8, 0.78, 0.8, 0.8, 0.9, 0.2, 0.9);
        g.restore();
    }

    private static void pawn(GraphicsContext g) {
        shape(g, 0.38, 0.45, 0.62, 0.45, 0.7, 0.8, 0.3, 0.8);
        ellipse(g, 0.5, 0.46, 0.17, 0.045);
        ellipse(g, 0.5, 0.31, 0.12, 0.12);
    }

    private static void rook(GraphicsContext g, Color detail) {
        shape(g, 0.33, 0.36, 0.67, 0.36, 0.7, 0.8, 0.3, 0.8);
        shape(g, 0.26, 0.17, 0.35, 0.17, 0.35, 0.24, 0.45, 0.24, 0.45, 0.17, 0.55, 0.17, 0.55, 0.24, 0.65, 0.24,
                0.65, 0.17, 0.74, 0.17, 0.74, 0.37, 0.26, 0.37);
        g.setStroke(detail);
        g.setLineWidth(0.025);
        g.strokeLine(0.33, 0.7, 0.67, 0.7);
    }

    private static void knight(GraphicsContext g, Color detail) {
        shape(g, 0.3, 0.8, 0.33, 0.6, 0.47, 0.46, 0.33, 0.52, 0.24, 0.5, 0.2, 0.42, 0.36, 0.26, 0.4, 0.14, 0.47,
                0.21, 0.6, 0.21, 0.72, 0.34, 0.77, 0.55, 0.75, 0.8);
        g.setFill(detail);
        g.fillOval(0.39, 0.28, 0.06, 0.06);
        g.setStroke(detail);
        g.setLineWidth(0.025);
        g.strokeLine(0.62, 0.3, 0.7, 0.6);
    }

    private static void bishop(GraphicsContext g, Color detail) {
        shape(g, 0.4, 0.62, 0.6, 0.62, 0.67, 0.8, 0.33, 0.8);
        g.beginPath();
        g.moveTo(0.5, 0.17);
        g.quadraticCurveTo(0.8, 0.42, 0.63, 0.63);
        g.lineTo(0.37, 0.63);
        g.quadraticCurveTo(0.2, 0.42, 0.5, 0.17);
        g.closePath();
        g.fill();
        g.stroke();
        ellipse(g, 0.5, 0.13, 0.055, 0.055);
        g.setStroke(detail);
        g.setLineWidth(0.03);
        g.strokeLine(0.56, 0.3, 0.46, 0.44);
    }

    private static void queen(GraphicsContext g) {
        shape(g, 0.27, 0.72, 0.18, 0.3, 0.36, 0.5, 0.4, 0.2, 0.5, 0.47, 0.6, 0.2, 0.64, 0.5, 0.82, 0.3, 0.73, 0.72);
        double[][] balls = {{0.18, 0.28}, {0.4, 0.18}, {0.6, 0.18}, {0.82, 0.28}};
        for (double[] ball : balls) {
            ellipse(g, ball[0], ball[1], 0.05, 0.05);
        }
        shape(g, 0.27, 0.72, 0.73, 0.72, 0.75, 0.8, 0.25, 0.8);
    }

    private static void king(GraphicsContext g, Color detail) {
        g.beginPath();
        g.moveTo(0.3, 0.74);
        g.lineTo(0.2, 0.48);
        g.quadraticCurveTo(0.33, 0.3, 0.5, 0.44);
        g.quadraticCurveTo(0.67, 0.3, 0.8, 0.48);
        g.lineTo(0.7, 0.74);
        g.closePath();
        g.fill();
        g.stroke();
        shape(g, 0.46, 0.06, 0.54, 0.06, 0.54, 0.13, 0.61, 0.13, 0.61, 0.2, 0.54, 0.2, 0.54, 0.4, 0.46, 0.4, 0.46,
                0.2, 0.39, 0.2, 0.39, 0.13, 0.46, 0.13);
        shape(g, 0.3, 0.72, 0.7, 0.72, 0.73, 0.8, 0.27, 0.8);
        g.setStroke(detail);
        g.setLineWidth(0.025);
        g.strokeLine(0.5, 0.48, 0.5, 0.68);
    }

    private static void shape(GraphicsContext g, double... points) {
        g.beginPath();
        g.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) {
            g.lineTo(points[i], points[i + 1]);
        }
        g.closePath();
        g.fill();
        g.stroke();
    }

    private static void ellipse(GraphicsContext g, double cx, double cy, double rx, double ry) {
        g.fillOval(cx - rx, cy - ry, rx * 2, ry * 2);
        g.strokeOval(cx - rx, cy - ry, rx * 2, ry * 2);
    }
}
