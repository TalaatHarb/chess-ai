package net.talaatharb.chess.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;
import net.talaatharb.chess.core.MoveList;
import net.talaatharb.chess.core.Piece;
import net.talaatharb.chess.core.San;

/**
 * A single, switchable game-tree search used by every search-based tab. Turning features on in
 * {@link SearchConfig} walks the progression minimax -> negamax -> alpha-beta -> move ordering ->
 * iterative deepening -> quiescence -> transposition table -> history-aware draw detection.
 */
public final class Search {
    public static final int INF = 1_000_000;
    public static final int MATE = 100_000;
    public static final int MAX_PLY = 128;
    private static final int NO_DRAW = Integer.MIN_VALUE;

    private final SearchConfig config;
    private final Evaluator evaluator;
    private final TranspositionTable tt;
    private final QuietMoveHeuristics quietOrdering;
    private final MoveList[] lists = new MoveList[MAX_PLY + 2];
    private final int[][] pv = new int[MAX_PLY + 2][MAX_PLY + 2];
    private final int[] pvLength = new int[MAX_PLY + 2];
    private final int[] extensionsUsed = new int[MAX_PLY + 2];
    private final int rootRotation;

    private Board board;
    private int rootSide;
    private int rootPly;
    private BooleanSupplier stopRequested;
    private long deadline;
    private boolean abortAllowed;
    private boolean aborted;
    private long nodes;
    private long quiescenceNodes;
    private long leafEvaluations;
    private long betaCutoffs;
    private long firstMoveCutoffs;
    private long quietCutoffs;
    private long killerCutoffs;
    private long historyCutoffs;
    private long scoutSearches;
    private long pvsResearches;
    private long aspirationFailLows;
    private long aspirationFailHighs;
    private long nullMoveAttempts;
    private long nullMoveCutoffs;
    private long nullMoveNodes;
    private boolean inNullSearch;
    private long reductions;
    private long reductionResearches;
    private long futilitySkips;
    private long seeEvaluations;
    private long seeSkips;
    private long checkExtensionCount;
    private long mateDistanceCutoffs;
    private final List<SearchResult.WindowAttempt> windows = new ArrayList<>();
    private long repetitionDraws;
    private long fiftyMoveDraws;
    private int selectiveDepth;

    private record RootOutcome(int bestMove, int score, List<SearchResult.RootMove> moves,
            SearchResult.TreeNode tree) {}

    public Search(SearchConfig config, Evaluator evaluator, TranspositionTable tt) {
        this(config, evaluator, tt, 0);
    }

    Search(SearchConfig config, Evaluator evaluator, TranspositionTable tt, int rootRotation) {
        this.config = config;
        this.evaluator = evaluator;
        this.tt = tt;
        this.rootRotation = rootRotation;
        quietOrdering = new QuietMoveHeuristics(config.killerMoves(), config.historyHeuristic());
        for (int i = 0; i < lists.length; i++) {
            lists[i] = new MoveList();
        }
    }

    public SearchResult run(Board position) {
        return run(position, () -> false, null);
    }

    public SearchResult run(Board position, BooleanSupplier stop, Consumer<SearchResult.Iteration> listener) {
        long start = System.nanoTime();
        board = position.copy();
        rootSide = board.sideToMove();
        rootPly = board.historySize();
        stopRequested = stop;
        evaluator.reset(board);
        if (tt != null) {
            tt.resetStats();
        }
        SearchResult result = new SearchResult();
        MoveList rootMoves = board.legalMoves();
        if (rootMoves.size() == 0) {
            result.score = board.inCheck() ? -MATE : 0;
            return finish(result, start, position);
        }
        if (rootRotation > 0) {
            int[] original = rootMoves.toArray();
            for (int i = 0; i < original.length; i++) {
                rootMoves.set(i, original[(i + rootRotation) % original.length]);
            }
        }
        boolean timed = config.iterativeDeepening() && config.timeLimitMs() > 0;
        deadline = timed ? start + config.timeLimitMs() * 1_000_000L : Long.MAX_VALUE;
        int firstDepth = config.iterativeDeepening() ? 1 : config.depth();
        int previousBest = 0;
        for (int depth = firstDepth; depth <= config.depth(); depth++) {
            abortAllowed = depth > firstDepth;
            RootOutcome outcome = searchIteration(rootMoves, depth, previousBest, result.score);
            if (aborted) {
                break;
            }
            previousBest = outcome.bestMove;
            result.bestMove = outcome.bestMove;
            result.score = outcome.score;
            result.depth = depth;
            result.rootMoves = outcome.moves;
            result.tree = outcome.tree;
            result.pv = java.util.Arrays.copyOf(pv[0], pvLength[0]);
            long elapsed = (System.nanoTime() - start) / 1_000_000;
            SearchResult.Iteration iteration = new SearchResult.Iteration(depth, outcome.score, outcome.bestMove,
                    San.of(board, outcome.bestMove), nodes, elapsed, selectiveDepth, San.line(board, result.pv));
            result.iterations.add(iteration);
            if (listener != null) {
                listener.accept(iteration);
            }
            if (timed && elapsed * 2 > config.timeLimitMs()) {
                break;
            }
            if (SearchResult.isMate(outcome.score) && outcome.score > 0) {
                break;
            }
        }
        if (result.bestMove == 0) {
            result.bestMove = rootMoves.get(0);
        }
        return finish(result, start, position);
    }

    private SearchResult finish(SearchResult result, long start, Board position) {
        result.aborted = aborted;
        result.nodes = nodes;
        result.quiescenceNodes = quiescenceNodes;
        result.leafEvaluations = leafEvaluations;
        result.betaCutoffs = betaCutoffs;
        result.firstMoveCutoffs = firstMoveCutoffs;
        result.quietCutoffs = quietCutoffs;
        result.killerCutoffs = killerCutoffs;
        result.historyCutoffs = historyCutoffs;
        result.scoutSearches = scoutSearches;
        result.pvsResearches = pvsResearches;
        result.aspirationFailLows = aspirationFailLows;
        result.aspirationFailHighs = aspirationFailHighs;
        result.nullMoveAttempts = nullMoveAttempts;
        result.nullMoveCutoffs = nullMoveCutoffs;
        result.nullMoveNodes = nullMoveNodes;
        result.reductions = reductions;
        result.reductionResearches = reductionResearches;
        result.futilitySkips = futilitySkips;
        result.seeEvaluations = seeEvaluations;
        result.seeSkips = seeSkips;
        result.checkExtensions = checkExtensionCount;
        result.mateDistanceCutoffs = mateDistanceCutoffs;
        result.windows = List.copyOf(windows);
        result.killers = quietOrdering.killerSnapshot();
        result.history = quietOrdering.historySnapshot();
        result.repetitionDraws = repetitionDraws;
        result.fiftyMoveDraws = fiftyMoveDraws;
        result.selectiveDepth = selectiveDepth;
        result.timeMs = (System.nanoTime() - start) / 1_000_000;
        result.tt = tt == null ? null : tt.stats().copy();
        Board copy = position.copy();
        if (result.bestMove != 0) {
            result.bestSan = San.of(copy, result.bestMove);
            result.pvSan = San.line(copy, result.pv);
        }
        return result;
    }

    private RootOutcome searchIteration(MoveList moves, int depth, int previousBest, int previousScore) {
        boolean aspire = config.aspirationWindows() && config.iterativeDeepening() && depth > 1
                && config.algorithm() == SearchConfig.Algorithm.ALPHA_BETA && !config.exactRootScores()
                && !SearchResult.isMate(previousScore);
        int width = aspire ? config.aspirationWindow() : INF;
        int candidate = previousBest;
        while (true) {
            int alpha = width == INF ? -INF : Math.max(-INF, previousScore - width);
            int beta = width == INF ? INF : Math.min(INF, previousScore + width);
            long before = nodes;
            RootOutcome outcome = searchRoot(moves, depth, candidate, alpha, beta);
            windows.add(new SearchResult.WindowAttempt(depth, alpha, beta, outcome.score, nodes - before, aborted));
            if (aborted || !aspire || (outcome.score > alpha && outcome.score < beta)) {
                return outcome;
            }
            if (outcome.score <= alpha) {
                aspirationFailLows++;
            } else {
                aspirationFailHighs++;
            }
            if (stopRequested.getAsBoolean() || (abortAllowed && System.nanoTime() >= deadline)) {
                aborted = true;
                return outcome;
            }
            width = Math.min(INF, width * 2);
            candidate = outcome.bestMove;
        }
    }

    private RootOutcome searchRoot(MoveList moves, int depth, int previousBest, int initialAlpha, int beta) {
        extensionsUsed[0] = 0;
        if (config.checkExtensions() && board.inCheck() && config.algorithm() == SearchConfig.Algorithm.ALPHA_BETA) {
            depth++;
            extensionsUsed[0] = 1;
            checkExtensionCount++;
        }
        for (int i = 0; i < moves.size(); i++) {
            int move = moves.get(i);
            moves.setScore(i, config.hashMoveFirst() && move == previousBest ? 1_000_000
                    : orderingScore(move, 0));
        }
        for (int i = 0; i < moves.size(); i++) {
            moves.pickBest(i);
        }
        SearchResult.TreeNode tree = config.treePlies() > 0 ? new SearchResult.TreeNode("Root") : null;
        List<SearchResult.RootMove> scores = new ArrayList<>();
        int alpha = initialAlpha;
        int best = -INF;
        int bestMove = 0;
        SearchResult.TreeNode bestChild = null;
        pvLength[0] = 0;
        for (int i = 0; i < moves.size(); i++) {
            int move = moves.get(i);
            String san = San.of(board, move);
            SearchResult.TreeNode child = tree == null ? null : tree.child(san);
            long before = nodes;
            int moveAlpha = config.exactRootScores() ? -INF : alpha;
            board.makeMove(move);
            evaluator.afterMake(board);
            int score = switch (config.algorithm()) {
                case MINIMAX -> {
                    int white = minimax(depth - 1, 1, child);
                    yield rootSide == Piece.WHITE ? white : -white;
                }
                case NEGAMAX -> -negamax(depth - 1, 1, child);
                case ALPHA_BETA -> searchChild(depth - 1, moveAlpha, beta, 1, child,
                        i > 0 && !config.exactRootScores());
            };
            board.unmakeMove();
            evaluator.afterUnmake();
            if (aborted) {
                break;
            }
            boolean exact = config.algorithm() != SearchConfig.Algorithm.ALPHA_BETA || config.exactRootScores()
                    || (score > moveAlpha && score < beta);
            scores.add(new SearchResult.RootMove(move, san, score, exact, nodes - before));
            if (child != null) {
                child.whiteScore = rootSide == Piece.WHITE ? score : -score;
                child.nodes = nodes - before;
            }
            if (score > best) {
                best = score;
                bestMove = move;
                bestChild = child;
                updatePv(0, move);
            }
            if (score > alpha) {
                alpha = score;
            }
            if (config.algorithm() == SearchConfig.Algorithm.ALPHA_BETA && alpha >= beta) {
                if (child != null) child.cutoff = true;
                break;
            }
        }
        if (bestChild != null) {
            bestChild.best = true;
        }
        return new RootOutcome(bestMove, best, scores, tree);
    }

    private int searchChild(int depth, int alpha, int beta, int ply, SearchResult.TreeNode node, boolean scout) {
        if (config.principalVariationSearch() && scout && beta - alpha > 1) {
            scoutSearches++;
            int score = -alphaBeta(depth, -alpha - 1, -alpha, ply, node);
            if (aborted || score <= alpha || score >= beta) {
                return score;
            }
            pvsResearches++;
            if (node != null) {
                node.children.clear();
                node.kind = SearchResult.TreeNode.Kind.SEARCHED;
                node.best = false;
                node.cutoff = false;
            }
        }
        return -alphaBeta(depth, -beta, -alpha, ply, node);
    }

    /** Textbook minimax: white maximizes, black minimizes, scores always from white's view. */
    private int minimax(int depth, int ply, SearchResult.TreeNode node) {
        pvLength[ply] = ply;
        nodes++;
        if (shouldStop()) return 0;
        selectiveDepth = Math.max(selectiveDepth, ply);
        if (config.historyAware()) {
            int draw = drawCheck(ply);
            if (draw != NO_DRAW) return white(markDraw(node, draw));
        }
        if (depth <= 0 || ply >= MAX_PLY) {
            leafEvaluations++;
            return white(evaluator.evaluate(board));
        }
        boolean maximizing = board.sideToMove() == Piece.WHITE;
        int best = maximizing ? -INF : INF;
        int legal = 0;
        boolean recording = node != null && ply < config.treePlies();
        SearchResult.TreeNode bestChild = null;
        MoveList moves = lists[ply];
        board.generate(moves, false);
        for (int i = 0; i < moves.size(); i++) {
            int move = moves.get(i);
            String san = recording ? San.of(board, move) : null;
            board.makeMove(move);
            if (board.leftKingInCheck()) {
                board.unmakeMove();
                continue;
            }
            legal++;
            evaluator.afterMake(board);
            SearchResult.TreeNode child = recording ? node.child(san) : null;
            long before = nodes;
            int value = minimax(depth - 1, ply + 1, child);
            board.unmakeMove();
            evaluator.afterUnmake();
            if (aborted) return 0;
            if (child != null) {
                child.whiteScore = value;
                child.nodes = nodes - before;
            }
            if (maximizing ? value > best : value < best) {
                best = value;
                bestChild = child;
                updatePv(ply, move);
            }
        }
        if (legal == 0) {
            return white(board.inCheck() ? -(MATE - ply) : drawScore(ply));
        }
        if (bestChild != null) bestChild.best = true;
        return best;
    }

    /** Negamax: one maximizing routine, score from the side to move's view, negated per ply. */
    private int negamax(int depth, int ply, SearchResult.TreeNode node) {
        pvLength[ply] = ply;
        nodes++;
        if (shouldStop()) return 0;
        selectiveDepth = Math.max(selectiveDepth, ply);
        if (config.historyAware()) {
            int draw = drawCheck(ply);
            if (draw != NO_DRAW) return markDraw(node, draw);
        }
        if (depth <= 0 || ply >= MAX_PLY) {
            leafEvaluations++;
            return evaluator.evaluate(board);
        }
        int best = -INF;
        int legal = 0;
        boolean recording = node != null && ply < config.treePlies();
        SearchResult.TreeNode bestChild = null;
        MoveList moves = lists[ply];
        board.generate(moves, false);
        for (int i = 0; i < moves.size(); i++) {
            int move = moves.get(i);
            String san = recording ? San.of(board, move) : null;
            board.makeMove(move);
            if (board.leftKingInCheck()) {
                board.unmakeMove();
                continue;
            }
            legal++;
            evaluator.afterMake(board);
            SearchResult.TreeNode child = recording ? node.child(san) : null;
            long before = nodes;
            int value = -negamax(depth - 1, ply + 1, child);
            board.unmakeMove();
            evaluator.afterUnmake();
            if (aborted) return 0;
            if (child != null) {
                child.whiteScore = white(value);
                child.nodes = nodes - before;
            }
            if (value > best) {
                best = value;
                bestChild = child;
                updatePv(ply, move);
            }
        }
        if (legal == 0) {
            return board.inCheck() ? -(MATE - ply) : drawScore(ply);
        }
        if (bestChild != null) bestChild.best = true;
        return best;
    }

    /** Fail-soft negamax alpha-beta with optional TT, quiescence and draw detection. */
    private int alphaBeta(int depth, int alpha, int beta, int ply, SearchResult.TreeNode node) {
        pvLength[ply] = ply;
        extensionsUsed[ply] = extensionsUsed[ply - 1];
        selectiveDepth = Math.max(selectiveDepth, ply);
        if (config.historyAware() && !inNullSearch) {
            int draw = drawCheck(ply);
            if (draw != NO_DRAW) {
                nodes++;
                return markDraw(node, draw);
            }
        }
        boolean inCheck = board.inCheck();
        if (config.checkExtensions() && inCheck && extensionsUsed[ply] < 2 && ply < MAX_PLY) {
            depth++;
            extensionsUsed[ply]++;
            checkExtensionCount++;
        }
        if (config.mateDistancePruning()) {
            alpha = Math.max(alpha, -MATE + ply);
            beta = Math.min(beta, MATE - ply);
            if (alpha >= beta) {
                nodes++;
                mateDistanceCutoffs++;
                return alpha;
            }
        }
        if (depth <= 0 && config.quiescence()) {
            return quiesce(alpha, beta, ply);
        }
        nodes++;
        if (shouldStop()) return 0;
        if (depth <= 0 || ply >= MAX_PLY) {
            leafEvaluations++;
            return evaluator.evaluate(board);
        }
        int hashMove = 0;
        if (tt != null && !inNullSearch && !config.checkExtensions()) {
            TranspositionTable.Entry entry = tt.lookup(board.key());
            if (entry != null) {
                hashMove = entry.move();
                if (entry.depth() >= depth) {
                    if (config.historyAware() && board.halfmoveClock() + entry.depth() >= 100) {
                        // The cached score was computed with a different fifty-move counter.
                        tt.stats().drawGuardSkips++;
                    } else {
                        int score = fromTt(entry.score(), ply);
                        int bound = entry.bound();
                        if (bound == TranspositionTable.EXACT
                                || (bound == TranspositionTable.LOWER && score >= beta)
                                || (bound == TranspositionTable.UPPER && score <= alpha)) {
                            tt.stats().cutoffs++;
                            if (node != null) node.kind = SearchResult.TreeNode.Kind.TT_CUTOFF;
                            if (hashMove != 0) {
                                pv[ply][ply] = hashMove;
                                pvLength[ply] = ply + 1;
                            }
                            return score;
                        }
                    }
                }
            }
        }
        if (canTryNullMove(depth, alpha, beta, ply)) {
            Board original = board;
            board = original.nullMovePosition();
            evaluator.afterMake(board);
            inNullSearch = true;
            nullMoveAttempts++;
            long before = nodes;
            int nullScore;
            try {
                nullScore = -alphaBeta(depth - 3, -beta, -beta + 1, ply + 1, null);
            } finally {
                inNullSearch = false;
                board = original;
                evaluator.afterUnmake();
            }
            nullMoveNodes += nodes - before;
            if (aborted) return 0;
            if (nullScore >= beta) {
                nullMoveCutoffs++;
                if (node != null) node.kind = SearchResult.TreeNode.Kind.NULL_CUTOFF;
                return beta;
            }
        }
        MoveList moves = lists[ply];
        board.generate(moves, false);
        if (hashMove != 0 && !moves.contains(hashMove)) {
            // A different position produced this entry (true 64-bit collision): never play its move.
            tt.stats().rejectedMoves++;
            hashMove = 0;
        }
        for (int i = 0; i < moves.size(); i++) {
            int move = moves.get(i);
            moves.setScore(i, config.hashMoveFirst() && move == hashMove && hashMove != 0 ? 1_000_000
                    : orderingScore(move, ply));
        }
        int originalAlpha = alpha;
        int best = -INF;
        int bestMove = 0;
        int legal = 0;
        int searched = 0;
        Integer staticScore = null;
        if (config.futilityPruning() && depth <= 2 && !inCheck && beta - alpha == 1
                && !SearchResult.isMate(alpha) && !SearchResult.isMate(beta)) {
            leafEvaluations++;
            staticScore = evaluator.evaluate(board);
        }
        boolean recording = node != null && ply < config.treePlies();
        SearchResult.TreeNode bestChild = null;
        for (int i = 0; i < moves.size(); i++) {
            moves.pickBest(i);
            int move = moves.get(i);
            String san = recording ? San.of(board, move) : null;
            board.makeMove(move);
            if (board.leftKingInCheck()) {
                board.unmakeMove();
                continue;
            }
            legal++;
            SearchResult.TreeNode child = recording ? node.child(san) : null;
            boolean givesCheck = board.inCheck();
            boolean quiet = !Move.isTactical(move) && !givesCheck && !inCheck;
            if (staticScore != null && quiet && searched > 0 && staticScore + depth * 150 <= alpha) {
                futilitySkips++;
                if (child != null) child.kind = SearchResult.TreeNode.Kind.FUTILITY;
                board.unmakeMove();
                continue;
            }
            evaluator.afterMake(board);
            long before = nodes;
            int score;
            if (config.lateMoveReductions() && depth >= 3 && legal > 3 && quiet && beta - alpha == 1
                    && move != hashMove && !quietOrdering.isKiller(ply, move)) {
                reductions++;
                if (child != null) child.reduced = true;
                score = -alphaBeta(depth - 2, -alpha - 1, -alpha, ply + 1, child);
                if (!aborted && score > alpha) {
                    reductionResearches++;
                    if (child != null) child.children.clear();
                    score = searchChild(depth - 1, alpha, beta, ply + 1, child, true);
                }
            } else {
                score = searchChild(depth - 1, alpha, beta, ply + 1, child, searched > 0);
            }
            board.unmakeMove();
            evaluator.afterUnmake();
            searched++;
            if (aborted) return 0;
            if (child != null) {
                child.whiteScore = white(score);
                child.nodes = nodes - before;
            }
            if (score > best) {
                best = score;
                bestMove = move;
                bestChild = child;
                if (score > alpha) {
                    alpha = score;
                    updatePv(ply, move);
                    if (alpha >= beta) {
                        betaCutoffs++;
                        if (legal == 1) firstMoveCutoffs++;
                        if (!Move.isTactical(move)) {
                            quietCutoffs++;
                            if (quietOrdering.isKiller(ply, move)) killerCutoffs++;
                            if (quietOrdering.historyScore(board.sideToMove(), move) > 0) historyCutoffs++;
                            quietOrdering.recordCutoff(board.sideToMove(), move, depth, ply);
                        }
                        if (child != null) child.cutoff = true;
                        if (recording) addPruned(node, moves, i + 1);
                        break;
                    }
                }
            }
        }
        if (legal == 0) {
            return board.inCheck() ? -(MATE - ply) : drawScore(ply);
        }
        if (bestChild != null) bestChild.best = true;
        if (tt != null && !inNullSearch && !config.checkExtensions()) {
            int bound = best <= originalAlpha ? TranspositionTable.UPPER
                    : best >= beta ? TranspositionTable.LOWER : TranspositionTable.EXACT;
            tt.store(board.key(), bound == TranspositionTable.UPPER ? 0 : bestMove, toTt(best, ply), depth, bound);
        }
        return best;
    }

    private int orderingScore(int move, int ply) {
        if (config.seeOrdering() && Move.isTactical(move) && board.isLegal(move)) {
            seeEvaluations++;
            int exchange = StaticExchange.evaluate(board, move);
            return exchange >= 0 ? 200_000 + Math.min(exchange, 10_000) : -100_000 + exchange;
        }
        return quietOrdering.score(board, move, config.ordering(), ply);
    }

    private boolean canTryNullMove(int depth, int alpha, int beta, int ply) {
        if (!config.nullMovePruning() || inNullSearch || depth < 3 || ply >= MAX_PLY - 1
                || beta - alpha != 1 || SearchResult.isMate(beta) || board.inCheck()
                || (config.historyAware() && board.halfmoveClock() + depth >= 100)) {
            return false;
        }
        int nonPawnValue = 0;
        for (int square = 0; square < 64; square++) {
            int piece = board.piece(square);
            if (piece == Piece.EMPTY || Piece.color(piece) != board.sideToMove()) continue;
            int type = Piece.type(piece);
            if (type == Piece.KNIGHT || type == Piece.BISHOP) nonPawnValue += 3;
            else if (type == Piece.ROOK) nonPawnValue += 5;
            else if (type == Piece.QUEEN) nonPawnValue += 9;
        }
        // Avoid pawn-only and single-minor endgames, where zugzwang is particularly common.
        if (nonPawnValue < 5) return false;
        leafEvaluations++;
        if (evaluator.evaluate(board) < beta) return false;
        return board.legalMoves().size() != 0;
    }

    /** Searches captures and promotions (all evasions when in check) until the position is quiet. */
    private int quiesce(int alpha, int beta, int ply) {
        pvLength[ply] = ply;
        nodes++;
        quiescenceNodes++;
        if (shouldStop()) return 0;
        selectiveDepth = Math.max(selectiveDepth, ply);
        if (config.mateDistancePruning()) {
            alpha = Math.max(alpha, -MATE + ply);
            beta = Math.min(beta, MATE - ply);
            if (alpha >= beta) {
                mateDistanceCutoffs++;
                return alpha;
            }
        }
        boolean inCheck = board.inCheck();
        int best = -INF;
        if (!inCheck || ply >= MAX_PLY) {
            leafEvaluations++;
            int standPat = evaluator.evaluate(board);
            if (standPat >= beta || ply >= MAX_PLY) return standPat;
            if (standPat > alpha) alpha = standPat;
            best = standPat;
        }
        MoveList moves = lists[ply];
        board.generate(moves, !inCheck);
        for (int i = 0; i < moves.size(); i++) {
            moves.setScore(i, config.seeOrdering() ? orderingScore(moves.get(i), ply)
                    : MoveOrdering.mvvLva(board, moves.get(i)));
        }
        int legal = 0;
        for (int i = 0; i < moves.size(); i++) {
            moves.pickBest(i);
            int move = moves.get(i);
            boolean losingExchange = false;
            if (config.seePruning() && !inCheck && Move.isCapture(move) && Move.promotion(move) == 0
                    && board.isLegal(move)) {
                seeEvaluations++;
                losingExchange = StaticExchange.evaluate(board, move) < 0;
            }
            board.makeMove(move);
            if (board.leftKingInCheck()) {
                board.unmakeMove();
                continue;
            }
            legal++;
            if (losingExchange && !board.inCheck()) {
                seeSkips++;
                board.unmakeMove();
                continue;
            }
            evaluator.afterMake(board);
            int score = -quiesce(-beta, -alpha, ply + 1);
            board.unmakeMove();
            evaluator.afterUnmake();
            if (aborted) return 0;
            if (score > best) {
                best = score;
                if (score > alpha) {
                    alpha = score;
                    updatePv(ply, move);
                    if (alpha >= beta) {
                        betaCutoffs++;
                        if (legal == 1) firstMoveCutoffs++;
                        break;
                    }
                }
            }
        }
        if (inCheck && legal == 0) {
            return -(MATE - ply);
        }
        return best;
    }

    private void addPruned(SearchResult.TreeNode node, MoveList moves, int from) {
        for (int j = from; j < moves.size(); j++) {
            int move = moves.get(j);
            board.makeMove(move);
            boolean illegal = board.leftKingInCheck();
            board.unmakeMove();
            if (!illegal) {
                node.child(San.of(board, move)).kind = SearchResult.TreeNode.Kind.PRUNED;
            }
        }
    }

    /**
     * Fifty-move rule, a repetition inside the search path (twofold is enough: the side could repeat
     * again), or a third occurrence counting positions from the game before the root.
     */
    private int drawCheck(int ply) {
        if (board.halfmoveClock() >= 100) {
            fiftyMoveDraws++;
            return drawScore(ply);
        }
        int size = board.historySize();
        long key = board.key();
        int limit = Math.max(0, size - board.halfmoveClock());
        int earlier = 0;
        for (int i = size - 2; i >= limit; i -= 2) {
            if (board.historyKey(i) == key) {
                if (i >= rootPly || ++earlier >= 2) {
                    repetitionDraws++;
                    return drawScore(ply);
                }
            }
        }
        return NO_DRAW;
    }

    private int markDraw(SearchResult.TreeNode node, int score) {
        if (node != null) node.kind = SearchResult.TreeNode.Kind.DRAW;
        return score;
    }

    /** Contempt: the root side scores a draw as slightly bad (or good when negative). */
    private int drawScore(int ply) {
        return board.sideToMove() == rootSide ? -config.contempt() : config.contempt();
    }

    private int white(int sideToMoveScore) {
        return board.sideToMove() == Piece.WHITE ? sideToMoveScore : -sideToMoveScore;
    }

    private void updatePv(int ply, int move) {
        pv[ply][ply] = move;
        int length = Math.max(pvLength[ply + 1], ply + 1);
        for (int i = ply + 1; i < length; i++) {
            pv[ply][i] = pv[ply + 1][i];
        }
        pvLength[ply] = length;
    }

    private boolean shouldStop() {
        if (!aborted && (nodes & 1023) == 0) {
            if (stopRequested.getAsBoolean() || (abortAllowed && System.nanoTime() > deadline)) {
                aborted = true;
            }
        }
        return aborted;
    }

    /** Mate scores are stored relative to the node so they stay correct at other plies. */
    private static int toTt(int score, int ply) {
        if (score >= MATE - MAX_PLY) return score + ply;
        if (score <= -(MATE - MAX_PLY)) return score - ply;
        return score;
    }

    private static int fromTt(int score, int ply) {
        if (score >= MATE - MAX_PLY) return score - ply;
        if (score <= -(MATE - MAX_PLY)) return score + ply;
        return score;
    }
}
