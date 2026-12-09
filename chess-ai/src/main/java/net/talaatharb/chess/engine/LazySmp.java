package net.talaatharb.chess.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.talaatharb.chess.core.Board;
import net.talaatharb.chess.core.Move;

/** Independent searches share atomic TT entries; only the primary worker selects the played move. */
public final class LazySmp {
    private LazySmp() {}

    public static SearchResult run(Board position, SearchConfig config, Evaluator evaluator, TranspositionTable table,
            int threads, BooleanSupplier stop, Consumer<SearchResult.Iteration> listener) {
        if (threads < 1 || threads > 8) throw new IllegalArgumentException("Threads must be 1..8");
        if (threads == 1) return new Search(config.copy(), evaluator.fork(), table).run(position, stop, listener);
        if (table == null) throw new IllegalArgumentException("Lazy SMP requires a shared transposition table");
        ExecutorService pool = Executors.newFixedThreadPool(threads - 1, task -> {
            Thread worker = new Thread(task);
            worker.setName("chess-lazy-smp-" + worker.threadId());
            return worker;
        });
        AtomicBoolean helpersDone = new AtomicBoolean();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        List<Future<SearchResult>> futures = new ArrayList<>();
        long start = System.nanoTime();
        try {
            for (int i = 1; i < threads; i++) {
                int index = i;
                Evaluator independent = evaluator.fork();
                SearchConfig workerConfig = config.copy().treePlies(0);
                TranspositionTable shared = table.fork();
                futures.add(pool.submit(() -> {
                    try {
                        return new Search(workerConfig, independent, shared, index).run(
                                position, () -> helpersDone.get() || stop.getAsBoolean(), null);
                    } catch (RuntimeException | Error error) {
                        failure.compareAndSet(null, error);
                        helpersDone.set(true);
                        throw error;
                    }
                }));
            }
            SearchResult primary = new Search(config.copy(), evaluator.fork(), table).run(position,
                    () -> failure.get() != null || stop.getAsBoolean(), listener);
            helpersDone.set(true);
            List<SearchResult.Worker> workers = new ArrayList<>();
            workers.add(worker(0, primary));
            long total = primary.nodes;
            for (int i = 0; i < futures.size(); i++) {
                SearchResult helper = futures.get(i).get();
                workers.add(worker(i + 1, helper));
                total += helper.nodes;
            }
            primary.workers = List.copyOf(workers);
            primary.totalWorkerNodes = total;
            primary.timeMs = (System.nanoTime() - start) / 1_000_000;
            return primary;
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Lazy SMP interrupted", error);
        } catch (ExecutionException error) {
            throw new IllegalStateException("Lazy SMP worker failed", error.getCause());
        } finally {
            helpersDone.set(true);
            pool.shutdown();
            boolean interrupted = false;
            try {
                while (!pool.isTerminated()) {
                    try {
                        if (!pool.awaitTermination(1, TimeUnit.SECONDS)) pool.shutdownNow();
                    } catch (InterruptedException error) {
                        interrupted = true;
                        pool.shutdownNow();
                    }
                }
            } finally {
                if (interrupted) Thread.currentThread().interrupt();
            }
        }
    }

    private static SearchResult.Worker worker(int index, SearchResult result) {
        return new SearchResult.Worker(index, result.depth, result.score, Move.toUci(result.bestMove),
                result.nodes, result.aborted);
    }
}
