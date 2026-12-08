package net.talaatharb.chess.engine;

import java.util.ArrayList;
import java.util.List;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;

/** Per-search quiet-move priorities, retained between iterative-deepening iterations. */
final class QuietMoveHeuristics {
    private static final int MAX_HISTORY = 16_384;
    private final boolean useKillers;
    private final boolean useHistory;
    private final int[][] killers = new int[Search.MAX_PLY + 1][2];
    private final int[][][] history = new int[2][64][64];

    QuietMoveHeuristics(boolean useKillers, boolean useHistory) {
        this.useKillers = useKillers;
        this.useHistory = useHistory;
    }

    int score(Board board, int move, SearchConfig.Ordering ordering, int ply) {
        int base = MoveOrdering.score(board, move, ordering);
        if (!useKillers && !useHistory) {
            return base;
        }
        if (Move.isTactical(move)) {
            return 100_000 + base;
        }
        int score = useHistory ? historyScore(board.sideToMove(), move) : 0;
        if (useKillers) {
            if (move == killers[ply][0]) {
                score += 80_000;
            } else if (move == killers[ply][1]) {
                score += 70_000;
            }
        }
        return score;
    }

    boolean isKiller(int ply, int move) {
        return useKillers && move != Move.NONE && (move == killers[ply][0] || move == killers[ply][1]);
    }

    int historyScore(int color, int move) {
        return useHistory ? history[color][Move.from(move)][Move.to(move)] : 0;
    }

    void recordCutoff(int color, int move, int depth, int ply) {
        if (Move.isTactical(move)) {
            return;
        }
        if (useKillers && killers[ply][0] != move) {
            killers[ply][1] = killers[ply][0];
            killers[ply][0] = move;
        }
        if (useHistory) {
            int from = Move.from(move);
            int to = Move.to(move);
            int bonus = Math.min(depth * depth, MAX_HISTORY / 2);
            int old = history[color][from][to];
            // History gravity rewards deeper refutations without unbounded scores.
            history[color][from][to] = old + bonus - old * bonus / MAX_HISTORY;
        }
    }

    List<SearchResult.KillerMoves> killerSnapshot() {
        List<SearchResult.KillerMoves> result = new ArrayList<>();
        for (int ply = 0; ply < killers.length; ply++) {
            if (killers[ply][0] != Move.NONE) {
                result.add(new SearchResult.KillerMoves(ply, killers[ply][0], killers[ply][1]));
            }
        }
        return List.copyOf(result);
    }

    List<SearchResult.HistoryMove> historySnapshot() {
        List<SearchResult.HistoryMove> result = new ArrayList<>();
        for (int color = 0; color < 2; color++) {
            for (int from = 0; from < 64; from++) {
                for (int to = 0; to < 64; to++) {
                    if (history[color][from][to] > 0) {
                        result.add(new SearchResult.HistoryMove(color, from, to, history[color][from][to]));
                    }
                }
            }
        }
        return List.copyOf(result);
    }
}
