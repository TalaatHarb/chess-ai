package net.talaatharb.chess.ui;

import java.util.List;
import javafx.scene.control.ChoiceDialog;
import javafx.stage.Window;
import net.talaatharb.chess.core.Pgn;

final class PgnGameChooser {
    private record Choice(int number, Pgn.Game game) {
        @Override
        public String toString() {
            return number + ". " + game.tags().getOrDefault("White", "?") + " - "
                    + game.tags().getOrDefault("Black", "?") + " | " + game.result() + " | "
                    + game.tags().getOrDefault("Event", "?") + " | " + game.tags().getOrDefault("Date", "?")
                    + " | " + game.moves().size() + " plies";
        }
    }

    private PgnGameChooser() {}

    static Pgn.Game choose(List<Pgn.Game> games, Window owner) {
        if (games.size() == 1) return games.getFirst();
        List<Choice> choices = java.util.stream.IntStream.range(0, games.size())
                .mapToObj(i -> new Choice(i + 1, games.get(i))).toList();
        ChoiceDialog<Choice> dialog = new ChoiceDialog<>(choices.getFirst(), choices);
        dialog.initOwner(owner);
        dialog.setTitle("Select PGN game");
        dialog.setHeaderText(games.size() + " games; choose one to review");
        return dialog.showAndWait().map(Choice::game).orElse(null);
    }
}
