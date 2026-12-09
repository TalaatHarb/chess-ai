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
    private boolean killerMoves;
    private boolean historyHeuristic;
    private boolean principalVariationSearch;
    private boolean aspirationWindows;
    private boolean nullMovePruning;
    private boolean lateMoveReductions;
    private boolean futilityPruning;
    private boolean seeOrdering;
    private boolean seePruning;
    private boolean checkExtensions;
    private boolean mateDistancePruning;
    private int aspirationWindow = 25;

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

    public boolean killerMoves() {
        return killerMoves;
    }

    public SearchConfig killerMoves(boolean value) {
        killerMoves = value;
        return this;
    }

    /** Orders quiet moves by depth-weighted cutoff history, not game repetition history. */
    public boolean historyHeuristic() {
        return historyHeuristic;
    }

    public SearchConfig historyHeuristic(boolean value) {
        historyHeuristic = value;
        return this;
    }

    public boolean principalVariationSearch() {
        return principalVariationSearch;
    }

    public SearchConfig principalVariationSearch(boolean value) {
        principalVariationSearch = value;
        return this;
    }

    public boolean aspirationWindows() {
        return aspirationWindows;
    }

    public SearchConfig aspirationWindows(boolean value) {
        aspirationWindows = value;
        return this;
    }

    /** Initial half-width in centipawns around the preceding completed iteration's score. */
    public int aspirationWindow() {
        return aspirationWindow;
    }

    /** Enables selective null-move pruning; unlike alpha-beta it may mis-evaluate zugzwang. */
    public boolean nullMovePruning() {
        return nullMovePruning;
    }

    public SearchConfig nullMovePruning(boolean value) {
        nullMovePruning = value;
        return this;
    }

    public SearchConfig aspirationWindow(int value) {
        if (value < 1 || value > 10_000) throw new IllegalArgumentException("Aspiration window must be 1..10000 cp");
        aspirationWindow = value;
        return this;
    }

    public boolean lateMoveReductions() { return lateMoveReductions; }
    public SearchConfig lateMoveReductions(boolean value) { lateMoveReductions = value; return this; }
    public boolean futilityPruning() { return futilityPruning; }
    public SearchConfig futilityPruning(boolean value) { futilityPruning = value; return this; }
    public boolean seeOrdering() { return seeOrdering; }
    public SearchConfig seeOrdering(boolean value) { seeOrdering = value; return this; }
    public boolean seePruning() { return seePruning; }
    public SearchConfig seePruning(boolean value) { seePruning = value; return this; }
    public boolean checkExtensions() { return checkExtensions; }
    public SearchConfig checkExtensions(boolean value) { checkExtensions = value; return this; }
    public boolean mateDistancePruning() { return mateDistancePruning; }
    public SearchConfig mateDistancePruning(boolean value) { mateDistancePruning = value; return this; }

    public SearchConfig copy() {
        return new SearchConfig().algorithm(algorithm).depth(depth).ordering(ordering)
                .iterativeDeepening(iterativeDeepening).timeLimitMs(timeLimitMs).quiescence(quiescence)
                .historyAware(historyAware).contempt(contempt).hashMoveFirst(hashMoveFirst).treePlies(treePlies)
                .exactRootScores(exactRootScores).killerMoves(killerMoves).historyHeuristic(historyHeuristic)
                .principalVariationSearch(principalVariationSearch).aspirationWindows(aspirationWindows)
                .aspirationWindow(aspirationWindow).nullMovePruning(nullMovePruning)
                .lateMoveReductions(lateMoveReductions).futilityPruning(futilityPruning)
                .seeOrdering(seeOrdering).seePruning(seePruning).checkExtensions(checkExtensions)
                .mateDistancePruning(mateDistancePruning);
    }
}
