package net.talaatharb.chess.ui;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

/** Small factory helpers that keep the technique panes short and consistent. */
final class Ui {
    private Ui() {}

    static Label heading(String text) {
        Label label = new Label(text);
        label.setFont(Font.font("System", FontWeight.BOLD, 22));
        return label;
    }

    static Label section(String text) {
        Label label = new Label(text);
        label.setFont(Font.font("System", FontWeight.BOLD, 14));
        label.setPadding(new Insets(6, 0, 0, 0));
        return label;
    }

    static Label text(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        return label;
    }

    static Label value(String id) {
        Label label = new Label("-");
        label.setId(id);
        label.setWrapText(true);
        label.setFont(Font.font("Monospaced", 13));
        return label;
    }

    static HBox controls(Node... nodes) {
        HBox box = new HBox(10, nodes);
        box.setAlignment(Pos.BOTTOM_LEFT);
        box.setFillHeight(false);
        box.getStyleClass().add("control-row");
        return box;
    }

    static VBox labeled(String text, Node control) {
        return new VBox(4, new Label(text), control);
    }

    static Spinner<Integer> integer(String id, int min, int max, int value) {
        Spinner<Integer> spinner = new Spinner<>(min, max, value);
        spinner.setId(id);
        spinner.setEditable(true);
        spinner.setPrefWidth(95);
        return spinner;
    }

    static Spinner<Double> decimal(String id, double min, double max, double value, double step) {
        Spinner<Double> spinner = new Spinner<>(min, max, value, step);
        spinner.setId(id);
        spinner.setEditable(true);
        spinner.setPrefWidth(95);
        return spinner;
    }

    static CheckBox check(String id, String text, boolean selected) {
        CheckBox box = new CheckBox(text);
        box.setId(id);
        box.setSelected(selected);
        return box;
    }

    @SafeVarargs
    static <T> ComboBox<T> combo(String id, T selected, T... values) {
        ComboBox<T> combo = new ComboBox<>(FXCollections.observableArrayList(values));
        combo.setId(id);
        combo.getSelectionModel().select(selected);
        return combo;
    }

    static Button button(String id, String text, Runnable action) {
        Button button = new Button(text);
        button.setId(id);
        button.setOnAction(event -> action.run());
        return button;
    }

    static BarChart<String, Number> barChart(String id, String title, String yLabel) {
        CategoryAxis x = new CategoryAxis();
        NumberAxis y = new NumberAxis();
        y.setLabel(yLabel);
        BarChart<String, Number> chart = new BarChart<>(x, y);
        chart.setId(id);
        chart.setTitle(title);
        chart.setAnimated(false);
        chart.setPrefHeight(270);
        chart.setMinHeight(220);
        return chart;
    }

    static LineChart<Number, Number> lineChart(String id, String title, String xLabel, String yLabel) {
        NumberAxis x = new NumberAxis();
        x.setLabel(xLabel);
        x.setForceZeroInRange(false);
        NumberAxis y = new NumberAxis();
        y.setLabel(yLabel);
        y.setForceZeroInRange(false);
        LineChart<Number, Number> chart = new LineChart<>(x, y);
        chart.setId(id);
        chart.setTitle(title);
        chart.setAnimated(false);
        chart.setPrefHeight(270);
        chart.setMinHeight(220);
        return chart;
    }

    static XYChart.Series<String, Number> series(String name, Map<String, ? extends Number> values) {
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        series.setName(name);
        values.forEach((key, value) -> series.getData().add(new XYChart.Data<>(key, value)));
        return series;
    }

    @SafeVarargs
    static void setBars(BarChart<String, Number> chart, XYChart.Series<String, Number>... series) {
        chart.getData().setAll(series);
    }

    static TableView<List<String>> table(String id, String... columns) {
        TableView<List<String>> table = new TableView<>();
        table.setId(id);
        for (int i = 0; i < columns.length; i++) {
            int index = i;
            TableColumn<List<String>, String> column = new TableColumn<>(columns[i]);
            column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(
                    index < cell.getValue().size() ? cell.getValue().get(index) : ""));
            column.setSortable(false);
            table.getColumns().add(column);
        }
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPrefHeight(230);
        table.setMinHeight(150);
        return table;
    }

    static String number(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    static String percent(double fraction) {
        return String.format(Locale.ROOT, "%.1f%%", fraction * 100);
    }

    static double log10(long value) {
        return Math.log10(Math.max(1, value));
    }
}
