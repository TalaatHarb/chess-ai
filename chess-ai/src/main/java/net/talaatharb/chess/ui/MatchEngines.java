package net.talaatharb.chess.ui;

import net.talaatharb.chess.engine.Evaluator;
import net.talaatharb.chess.engine.LazySmp;
import net.talaatharb.chess.engine.MatchRunner;
import net.talaatharb.chess.engine.Search;
import net.talaatharb.chess.engine.SearchConfig;
import net.talaatharb.chess.engine.TranspositionTable;

/** Captures tab settings on the FX thread without running comparison charts or modifying tab caches. */
final class MatchEngines {
    private MatchEngines() {}

    static MatchRunner.Player search(String name, SearchConfig config, Evaluator evaluator, int bits) {
        return search(name, config, evaluator, bits, 1);
    }

    static MatchRunner.Player search(String name, SearchConfig config, Evaluator evaluator, int bits, int threads) {
        SearchConfig snapshot = config.copy().treePlies(0);
        String settings = evaluator.name() + "; " + snapshot.algorithm() + "; depth " + snapshot.depth()
                + "; time " + snapshot.timeLimitMs() + " ms; ordering " + snapshot.ordering()
                + "; threads " + threads + "; TT bits " + bits
                + "; iterative " + snapshot.iterativeDeepening() + "; quiescence " + snapshot.quiescence()
                + "; draws " + snapshot.historyAware() + "; contempt " + snapshot.contempt()
                + "; PV/hash first " + snapshot.hashMoveFirst() + "; exact roots " + snapshot.exactRootScores()
                + "; killers " + snapshot.killerMoves() + "; history " + snapshot.historyHeuristic()
                + "; PVS " + snapshot.principalVariationSearch() + "; aspiration " + snapshot.aspirationWindows()
                + "; aspiration cp " + snapshot.aspirationWindow() + "; null " + snapshot.nullMovePruning()
                + "; LMR " + snapshot.lateMoveReductions() + "; futility " + snapshot.futilityPruning()
                + "; SEE ordering " + snapshot.seeOrdering() + "; SEE pruning " + snapshot.seePruning()
                + "; check extensions " + snapshot.checkExtensions() + "; mate bounds " + snapshot.mateDistancePruning();
        return new MatchRunner.Player(name, settings, () -> {
            Evaluator independent = evaluator.fork();
            TranspositionTable table = bits == 0 ? null : new TranspositionTable(bits);
            return (position, stop) -> MatchRunner.Decision.from(threads == 1
                    ? new Search(snapshot.copy(), independent, table).run(position, stop, null)
                    : LazySmp.run(position, snapshot.copy(), independent, table, threads, stop, null));
        });
    }
}
