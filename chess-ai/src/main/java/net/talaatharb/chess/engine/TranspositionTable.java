package net.talaatharb.chess.engine;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fixed-size hash table indexed by the low bits of the Zobrist key. Each slot stores the full 64-bit
 * key so different positions sharing an index (index collisions) are detected instead of trusted.
 */
public final class TranspositionTable {
    public static final int EXACT = 0;
    public static final int LOWER = 1;
    public static final int UPPER = 2;

    private final int bits;
    private final int mask;
    private final long[] keys;
    private final int[] moves;
    private final int[] scores;
    private final byte[] depths;
    /** 0 = empty, otherwise 1 + bound flag. */
    private final byte[] states;
    private final AtomicInteger used;
    private final Object lock;

    public record Entry(int move, int score, int depth, int bound) {}

    /** Counters for the current search; reset by {@link #resetStats()}. */
    public static final class Stats {
        public long probes;
        public long hits;
        public long emptyMisses;
        public long keyMismatches;
        public long cutoffs;
        public long stores;
        public long overwrites;
        public long exactStores;
        public long lowerStores;
        public long upperStores;
        public long rejectedMoves;
        public long drawGuardSkips;

        public Stats copy() {
            Stats copy = new Stats();
            copy.probes = probes;
            copy.hits = hits;
            copy.emptyMisses = emptyMisses;
            copy.keyMismatches = keyMismatches;
            copy.cutoffs = cutoffs;
            copy.stores = stores;
            copy.overwrites = overwrites;
            copy.exactStores = exactStores;
            copy.lowerStores = lowerStores;
            copy.upperStores = upperStores;
            copy.rejectedMoves = rejectedMoves;
            copy.drawGuardSkips = drawGuardSkips;
            return copy;
        }
    }

    private Stats stats = new Stats();

    public TranspositionTable(int bits) {
        if (bits < 4 || bits > 24) {
            throw new IllegalArgumentException("Table size must be 2^4 .. 2^24 entries");
        }
        this.bits = bits;
        int size = 1 << bits;
        mask = size - 1;
        keys = new long[size];
        moves = new int[size];
        scores = new int[size];
        depths = new byte[size];
        states = new byte[size];
        used = new AtomicInteger();
        lock = new Object();
    }

    private TranspositionTable(TranspositionTable shared) {
        bits = shared.bits;
        mask = shared.mask;
        keys = shared.keys;
        moves = shared.moves;
        scores = shared.scores;
        depths = shared.depths;
        states = shared.states;
        used = shared.used;
        lock = shared.lock;
    }

    /** Shares entries, but keeps probe/store statistics local to the calling worker. */
    public TranspositionTable fork() {
        return new TranspositionTable(this);
    }

    /** Copies the entire entry under one lock so replacement cannot tear a probe's fields. */
    public Entry lookup(long key) {
        synchronized (lock) {
            int slot = probe(key);
            return slot < 0 ? null : new Entry(moves[slot], scores[slot], depths[slot], states[slot] - 1);
        }
    }

    public int bits() {
        return bits;
    }

    public int capacity() {
        return keys.length;
    }

    public int used() {
        return used.get();
    }

    public Stats stats() {
        return stats;
    }

    public void resetStats() {
        stats = new Stats();
    }

    public void clear() {
        synchronized (lock) {
            Arrays.fill(keys, 0);
            Arrays.fill(states, (byte) 0);
            used.set(0);
            resetStats();
        }
    }

    public int index(long key) {
        return (int) key & mask;
    }

    /** Returns the slot index when the full key matches, otherwise -1. */
    public int probe(long key) {
        synchronized (lock) {
            stats.probes++;
            int index = index(key);
            if (states[index] == 0) {
                stats.emptyMisses++;
                return -1;
            }
            if (keys[index] != key) {
                stats.keyMismatches++;
                return -1;
            }
            stats.hits++;
            return index;
        }
    }

    public int move(int slot) {
        return moves[slot];
    }

    public int score(int slot) {
        return scores[slot];
    }

    public int depth(int slot) {
        return depths[slot];
    }

    public int bound(int slot) {
        return states[slot] - 1;
    }

    /** Depth-preferred for the same position, always-replace for a different position. */
    public void store(long key, int move, int score, int depth, int bound) {
        synchronized (lock) {
            int index = index(key);
            if (states[index] == 0) {
                used.incrementAndGet();
            } else if (keys[index] != key) {
                stats.overwrites++;
            } else if (depths[index] > depth && bound != EXACT) {
                return;
            } else if (move == 0) {
                move = moves[index];
            }
            keys[index] = key;
            moves[index] = move;
            scores[index] = score;
            depths[index] = (byte) Math.max(0, Math.min(127, depth));
            states[index] = (byte) (bound + 1);
            stats.stores++;
            switch (bound) {
                case EXACT -> stats.exactStores++;
                case LOWER -> stats.lowerStores++;
                default -> stats.upperStores++;
            }
        }
    }
}
