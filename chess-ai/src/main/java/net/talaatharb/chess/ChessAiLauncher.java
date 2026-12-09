package net.talaatharb.chess;

import javafx.application.Application;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import net.talaatharb.chess.engine.Uci;
import net.talaatharb.chess.ui.ChessAiApplication;

public final class ChessAiLauncher {
    private ChessAiLauncher() {}

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--uci")) {
            try (Uci uci = new Uci(new PrintWriter(System.out, true))) {
                uci.run(new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)));
            } catch (IOException error) {
                System.err.println("UCI input error: " + error.getMessage());
            }
            return;
        }
        Application.launch(ChessAiApplication.class, args);
    }
}
