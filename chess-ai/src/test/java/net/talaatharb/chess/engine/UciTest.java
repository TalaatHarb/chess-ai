package net.talaatharb.chess.engine;

import static org.junit.jupiter.api.Assertions.*;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.concurrent.TimeUnit;
import net.talaatharb.chess.core.Board;
import org.junit.jupiter.api.Test;

class UciTest {
    private static String await(StringWriter output, String marker) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (!output.toString().contains(marker)) {
            assertTrue(System.nanoTime() < deadline, output::toString);
            Thread.sleep(10);
        }
        return output.toString();
    }

    @Test
    void exposesFinalSearchFeaturesAndRunsParallelAnalysis() throws Exception {
        StringWriter output = new StringWriter();
        try (Uci uci = new Uci(new PrintWriter(output))) {
            uci.command("uci");
            for (String option : new String[] {"LMR", "Futility", "SEEOrdering", "SEEPruning", "CheckExtensions",
                    "MateDistance"}) {
                assertTrue(output.toString().contains("option name " + option + " type check default false"));
                uci.command("setoption name " + option + " value true");
            }
            uci.command("setoption name Threads value 2");
            uci.command("go depth 3");
            String transcript = await(output, "bestmove ");
            assertFalse(transcript.contains("error"), transcript);
            assertTrue(transcript.contains("info string worker 0"));
            assertTrue(transcript.contains("info string worker 1"));
            String move = transcript.lines().filter(line -> line.startsWith("bestmove ")).findFirst().orElseThrow()
                    .substring(9);
            assertTrue(Board.startPosition().isLegal(Board.startPosition().parseUci(move)));
        }
    }

    @Test
    void handshakeOptionsPositionAndDepthSearch() throws Exception {
        StringWriter output = new StringWriter();
        try (Uci uci = new Uci(new PrintWriter(output))) {
            uci.command("uci");
            assertTrue(output.toString().contains("uciok"));
            uci.command("setoption name Hash value 1");
            uci.command("setoption name Evaluation value PST");
            uci.command("position startpos moves e2e4 e7e5");
            uci.command("go depth 3");
            uci.command("isready");
            String transcript = await(output, "bestmove ");
            assertTrue(transcript.contains("readyok"));
            assertTrue(transcript.contains("info depth 3"));
            String move = transcript.lines().filter(line -> line.startsWith("bestmove ")).findFirst().orElseThrow()
                    .substring(9);
            Board board = Board.startPosition();
            for (String played : new String[] {"e2e4", "e7e5"}) board.makeMove(board.parseUci(played));
            assertTrue(board.isLegal(board.parseUci(move)));
        }
    }

    @Test
    void infiniteWaitsForStopEvenWhenAlreadyMated() throws Exception {
        StringWriter output = new StringWriter();
        try (Uci uci = new Uci(new PrintWriter(output))) {
            uci.command("position fen 7k/6Q1/6K1/8/8/8/8/8 b - - 0 1");
            uci.command("go infinite");
            uci.command("isready");
            Thread.sleep(100);
            assertFalse(output.toString().contains("bestmove"));
            uci.command("stop");
            assertTrue(await(output, "bestmove 0000").contains("readyok"));
        }
    }

    @Test
    void invalidInputIsExplicitAndDoesNotReplaceThePosition() throws Exception {
        StringWriter output = new StringWriter();
        try (Uci uci = new Uci(new PrintWriter(output))) {
            uci.command("position startpos moves e2e5");
            uci.command("setoption name PVS value maybe");
            uci.command("go nodes 10");
            assertEquals(3, output.toString().lines().filter(line -> line.startsWith("info string error:")).count());
            uci.command("go movetime 100");
            String transcript = await(output, "bestmove ");
            String move = transcript.lines().filter(line -> line.startsWith("bestmove ")).findFirst().orElseThrow()
                    .substring(9);
            assertTrue(Board.startPosition().isLegal(Board.startPosition().parseUci(move)));
            assertFalse(uci.command("quit"));
        }
    }

    @Test
    void replacesInFlightSearchWithoutPublishingItsStaleResult() throws Exception {
        StringWriter output = new StringWriter();
        try (Uci uci = new Uci(new PrintWriter(output))) {
            uci.command("go infinite");
            uci.command("isready");
            assertTrue(output.toString().contains("readyok"));
            uci.command("position fen 7k/6Q1/6K1/8/8/8/8/8 b - - 0 1");
            uci.command("go depth 2");
            String transcript = await(output, "bestmove 0000");
            assertEquals(1, transcript.lines().filter(line -> line.startsWith("bestmove ")).count());
        }
    }
}
