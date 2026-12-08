package net.talaatharb.chess;

import javafx.application.Application;
import net.talaatharb.chess.ui.ChessAiApplication;

public final class ChessAiLauncher {
    private ChessAiLauncher() {}

    public static void main(String[] args) {
        Application.launch(ChessAiApplication.class, args);
    }
}
