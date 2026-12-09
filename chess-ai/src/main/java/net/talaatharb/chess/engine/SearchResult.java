package net.talaatharb.chess.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Everything a search learned; scores are centipawns from the root side to move's view. */
public final class SearchResult {
    public record RootMove(int move, String san, int score, boolean exact, long nodes) {}

    public record Iteration(int depth, int score, int bestMove, String bestSan, long nodes, long timeMs,
            int selectiveDepth, String pv) {}

    public record KillerMoves(int ply, int first, int second) {}

    public record HistoryMove(int color, int from, int to, int score) {}

    public record WindowAttempt(int depth, int alpha, int beta, int score, long nodes, boolean aborted) {}
    public record Worker(int index, int depth, int score, String bestMove, long nodes, boolean aborted) {}

    /** Recorded node of the first plies of the tree; {@code whiteScore} is from white's view. */
    public static final class TreeNode {
        public enum Kind { SEARCHED, PRUNED, TT_CUTOFF, NULL_CUTOFF, FUTILITY, DRAW }

        public final String san;
        public final List<TreeNode> children = new ArrayList<>();
        public Integer whiteScore;
        public Kind kind = Kind.SEARCHED;
        public boolean best;
        public boolean cutoff;
        public long nodes;
        public boolean reduced;

        public TreeNode(String san) {
            this.san = san;
        }

        public TreeNode child(String childSan) {
            TreeNode node = new TreeNode(childSan);
            children.add(node);
            return node;
        }
    }

    public int bestMove;
    public String bestSan = "--";
    public int score;
    public int depth;
    public int selectiveDepth;
    public long nodes;
    public long quiescenceNodes;
    public long leafEvaluations;
    public long betaCutoffs;
    public long firstMoveCutoffs;
    public long quietCutoffs;
    public long killerCutoffs;
    public long historyCutoffs;
    public long scoutSearches;
    public long pvsResearches;
    public long aspirationFailLows;
    public long aspirationFailHighs;
    public long nullMoveAttempts;
    public long nullMoveCutoffs;
    public long nullMoveNodes;
    public long reductions;
    public long reductionResearches;
    public long futilitySkips;
    public long seeEvaluations;
    public long seeSkips;
    public long checkExtensions;
    public long mateDistanceCutoffs;
    public List<Worker> workers = List.of();
    public long totalWorkerNodes;
    public long repetitionDraws;
    public long fiftyMoveDraws;
    public long timeMs;
    public boolean aborted;
    public int[] pv = new int[0];
    public String pvSan = "";
    public List<RootMove> rootMoves = new ArrayList<>();
    public List<Iteration> iterations = new ArrayList<>();
    public TreeNode tree;
    public TranspositionTable.Stats tt;
    public List<KillerMoves> killers = List.of();
    public List<HistoryMove> history = List.of();
    public List<WindowAttempt> windows = List.of();

    public double firstMoveCutoffRate() {
        return betaCutoffs == 0 ? 0 : (double) firstMoveCutoffs / betaCutoffs;
    }

    public long nodesPerSecond() {
        return timeMs == 0 ? nodes * 1000 : nodes * 1000 / timeMs;
    }

    public static boolean isMate(int score) {
        return Math.abs(score) >= Search.MATE - Search.MAX_PLY;
    }

    /** "+0.35" in pawns, or "#3" / "#-2" for mates (in moves). */
    public static String format(int score) {
        if (isMate(score)) {
            int plies = Search.MATE - Math.abs(score);
            int moves = (plies + 1) / 2;
            return score > 0 ? "#" + moves : "#-" + moves;
        }
        return String.format(Locale.ROOT, "%+.2f", score / 100.0);
    }
}
