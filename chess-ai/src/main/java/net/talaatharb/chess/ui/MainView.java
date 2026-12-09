package net.talaatharb.chess.ui;

import java.util.ArrayList;
import java.util.List;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Side;
import javafx.scene.Group;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

/** Vertical tabs, one per technique, ordered from the simplest to the most advanced. */
public final class MainView extends BorderPane implements AutoCloseable {
    private static final double TAB_LENGTH = 250;
    private static final double TAB_THICKNESS = 46;
    private final TabPane tabs = new TabPane();
    private final List<TechniquePane<?>> panes = new ArrayList<>();
    private final List<String> names = new ArrayList<>();
    private MatchPane matches;
    private Stage matchWindow;

    public MainView() {
        Label title = new Label("CHESS AI EXPLORER  /  From random moves to neural networks");
        title.setFont(Font.font("System", FontWeight.BOLD, 18));
        title.setPadding(new Insets(14, 22, 14, 22));
        HBox header = new HBox(12, title, Ui.button("open-matches", "Engine matches", this::openMatches));
        header.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(title, Priority.ALWAYS);
        setTop(header);
        tabs.setId("technique-tabs");
        tabs.getStylesheets().add(MainView.class.getResource("tabs.css").toExternalForm());
        tabs.setSide(Side.LEFT);
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.setRotateGraphic(true);
        tabs.setTabMinHeight(TAB_LENGTH);
        tabs.setTabMaxHeight(TAB_LENGTH);
        tabs.setTabMinWidth(TAB_THICKNESS);
        tabs.setTabMaxWidth(TAB_THICKNESS);
        add("Easy", "Random moves", new RandomPane());
        add("Easy", "Material counting", new MaterialPane());
        add("Easy", "Move ordering (MVV-LVA)", new OrderingPane());
        add("Easy", "Piece-square tables", new PstPane());
        add("Moderate", "Minimax & negamax", new MinimaxPane());
        add("Moderate", "Alpha-beta pruning", new AlphaBetaPane());
        add("Moderate", "Iterative deepening", new IterativePane());
        add("Moderate", "Quiescence search", new QuiescencePane());
        add("Hard", "Killer moves & history", new HeuristicsPane());
        add("Hard", "PVS & aspiration windows", new PvsPane());
        add("Hard", "Null-move pruning", new NullMovePane());
        add("Hard", "LMR, futility & extensions", new RefinementsPane());
        add("Hard", "Static exchange evaluation", new SeePane());
        add("Hard", "Transposition table", new TranspositionPane());
        add("Hard", "Draws & repetition", new DrawsPane());
        add("Hard", "Lazy SMP parallel search", new SmpPane());
        add("Hard", "Tapered evaluation", new TaperedPane());
        add("Hard", "Neural network (NNUE)", new NnuePane());
        setCenter(tabs);
        Label footer = new Label("Every tab is playable as White or Black. Original Java engine code  |  JavaFX "
                + "charts and canvas visualisations");
        footer.setPadding(new Insets(8, 22, 8, 22));
        setBottom(footer);
    }

    private void add(String tier, String name, TechniquePane<?> pane) {
        int number = panes.size() + 1;
        Label tierLabel = new Label(tier.toUpperCase());
        tierLabel.setFont(Font.font("System", FontWeight.BOLD, 9));
        tierLabel.setStyle("-fx-text-fill: " + switch (tier) {
            case "Easy" -> "#2e8b57";
            case "Moderate" -> "#b8860b";
            default -> "#b22222";
        } + ";");
        Label nameLabel = new Label(number + ". " + name);
        VBox text = new VBox(0, tierLabel, nameLabel);
        text.setAlignment(Pos.CENTER_LEFT);
        text.setPrefWidth(TAB_LENGTH - 20);
        text.setRotate(90);
        StackPane graphic = new StackPane(new Group(text));
        graphic.setPrefSize(TAB_THICKNESS - 8, TAB_LENGTH - 20);
        Tab tab = new Tab();
        tab.setText(number + ". " + name);
        tab.setId("tab-" + pane.prefix());
        tab.setGraphic(graphic);
        tab.setContent(pane);
        tabs.getTabs().add(tab);
        panes.add(pane);
        names.add(name);
    }

    MatchPane matches() {
        if (matches == null) matches = new MatchPane(List.copyOf(panes), List.copyOf(names));
        return matches;
    }

    private void openMatches() {
        if (matchWindow == null) {
            matchWindow = new Stage();
            matchWindow.initOwner(getScene().getWindow());
            matchWindow.setTitle("Chess AI Explorer - Engine matches");
            matchWindow.setScene(new Scene(matches(), 1400, 900));
            matchWindow.setMaximized(true);
            matchWindow.setOnHidden(event -> matches.cancel());
        }
        matchWindow.show();
        matchWindow.toFront();
    }

    public TabPane tabs() {
        return tabs;
    }

    List<TechniquePane<?>> panes() {
        return List.copyOf(panes);
    }

    @Override
    public void close() {
        if (matches != null) matches.close();
        if (matchWindow != null) matchWindow.close();
        panes.forEach(TechniquePane::close);
    }
}
