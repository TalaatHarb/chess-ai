package net.talaatharb.chess.ui;

import java.util.Locale;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;

/** 8x8 diverging heat map (white's view, rank 8 at the top); green is positive, red negative. */
final class SquareHeatmap extends Canvas {
    private double[] values = new double[64];
    private String format = "%.0f";

    SquareHeatmap(String id, double size) {
        super(size, size);
        setId(id);
        redraw();
    }

    void setValues(double[] values, String format) {
        this.values = values.clone();
        this.format = format;
        redraw();
    }

    double[] values() {
        return values.clone();
    }

    private void redraw() {
        GraphicsContext g = getGraphicsContext2D();
        double cell = getWidth() / 8;
        double max = 1e-9;
        for (double value : values) {
            max = Math.max(max, Math.abs(value));
        }
        g.setFont(Font.font("System", Math.max(8, cell * 0.28)));
        g.setTextAlign(TextAlignment.CENTER);
        g.setTextBaseline(VPos.CENTER);
        for (int square = 0; square < 64; square++) {
            double x = (square & 7) * cell;
            double y = (7 - (square >> 3)) * cell;
            double t = values[square] / max;
            Color base = ((square >> 3) + (square & 7)) % 2 == 1 ? Color.web("#f4f4f4") : Color.web("#e2e2e2");
            Color tint = t >= 0 ? Color.web("#2e9e4f") : Color.web("#d33b3b");
            g.setFill(base.interpolate(tint, Math.min(1, Math.abs(t)) * 0.85));
            g.fillRect(x, y, cell, cell);
            g.setFill(Math.abs(t) > 0.6 ? Color.WHITE : Color.web("#222"));
            if (cell >= 22) {
                g.fillText(String.format(Locale.ROOT, format, values[square]), x + cell / 2, y + cell / 2);
            }
        }
        g.setStroke(Color.web("#777"));
        g.strokeRect(0, 0, getWidth(), getHeight());
    }
}
