package net.talaatharb.chess.engine;

/** Feature switches for {@link Search}; each tab enables the techniques it demonstrates. */
public final class SearchConfig {
    public enum Algorithm {
        MINIMAX("Minimax"), NEGAMAX("Negamax"), ALPHA_BETA("Alpha-beta");

        private final String label;

        Algorithm(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum Ordering {
        NONE("Generation order"), CAPTURES_FIRST("Captures first"), MVV_LVA("MVV-LVA");

        private final String label;

        Ordering(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private Algorithm algorithm = Algorithm.ALPHA_BETA;
    private int depth = 3;
    private Ordering ordering = Ordering.MVV_LVA;
    private boolean iterativeDeepening;
    private long timeLimitMs;
    private boolean quiescence;
    private boolean historyAware;
    private int contempt;
    private boolean hashMoveFirst = true;
    private int treePlies;
    private boolean exactRootScores;

    public Algorithm algorithm() {
        return algorithm;
    }

    public SearchConfig algorithm(Algorithm value) {
        algorithm = value;
        return this;
    }

    public int depth() {
        return depth;
    }

    public SearchConfig depth(int value) {
        if (value < 1 || value > 64) throw new IllegalArgumentException("Depth must be 1..64");
        depth = value;
        return this;
    }

    public Ordering ordering() {
        return ordering;
    }

    public SearchConfig ordering(Ordering value) {
        ordering = value;
        return this;
    }

    public boolean iterativeDeepening() {
        return iterativeDeepening;
    }

    public SearchConfig iterativeDeepening(boolean value) {
        iterativeDeepening = value;
        return this;
    }

    /** Soft time budget for iterative deepening; 0 means unlimited. */
    public long timeLimitMs() {
        return timeLimitMs;
    }

    public SearchConfig timeLimitMs(long value) {
        timeLimitMs = value;
        return this;
    }

    public boolean quiescence() {
        return quiescence;
    }

    public SearchConfig quiescence(boolean value) {
        quiescence = value;
        return this;
    }

    /** Detect repetitions (game history + search path) and the fifty-move rule inside the search. */
    public boolean historyAware() {
        return historyAware;
    }

    public SearchConfig historyAware(boolean value) {
        historyAware = value;
        return this;
    }

    /** Centipawns the engine is willing to give up to avoid a draw (positive = dislikes draws). */
    public int contempt() {
        return contempt;
    }

    public SearchConfig contempt(int value) {
        contempt = value;
        return this;
    }

    /** Try the previous iteration's best move / the transposition-table move first. */
    public boolean hashMoveFirst() {
        return hashMoveFirst;
    }

    public SearchConfig hashMoveFirst(boolean value) {
        hashMoveFirst = value;
        return this;
    }

    /** Number of plies of the search tree to record for visualization (0 = none). */
    public int treePlies() {
        return treePlies;
    }

    public SearchConfig treePlies(int value) {
        treePlies = value;
        return this;
    }

    /** Search every root move with a full window so each reported root score is exact (slower). */
    public boolean exactRootScores() {
        return exactRootScores;
    }

    public SearchConfig exactRootScores(boolean value) {
        exactRootScores = value;
        return this;
    }
}
