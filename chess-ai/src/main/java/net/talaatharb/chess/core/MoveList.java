package net.talaatharb.chess.core;

import java.util.Arrays;

/** Allocation-free move buffer with an attached score array for move ordering. */
public final class MoveList {
    private int[] moves = new int[256];
    private int[] scores = new int[256];
    private int size;

    public void clear() {
        size = 0;
    }

    public void add(int move) {
        if (size == moves.length) {
            moves = Arrays.copyOf(moves, size * 2);
            scores = Arrays.copyOf(scores, size * 2);
        }
        moves[size++] = move;
    }

    public int size() {
        return size;
    }

    public int get(int index) {
        return moves[index];
    }

    public int score(int index) {
        return scores[index];
    }

    public void setScore(int index, int score) {
        scores[index] = score;
    }

    public void set(int index, int move) {
        moves[index] = move;
    }

    public void remove(int index) {
        System.arraycopy(moves, index + 1, moves, index, size - index - 1);
        System.arraycopy(scores, index + 1, scores, index, size - index - 1);
        size--;
    }

    /** Moves the highest-scored remaining move to {@code index} (stable for ties). */
    public void pickBest(int index) {
        int best = index;
        for (int i = index + 1; i < size; i++) {
            if (scores[i] > scores[best]) {
                best = i;
            }
        }
        if (best != index) {
            int move = moves[best];
            int score = scores[best];
            System.arraycopy(moves, index, moves, index + 1, best - index);
            System.arraycopy(scores, index, scores, index + 1, best - index);
            moves[index] = move;
            scores[index] = score;
        }
    }

    public boolean contains(int move) {
        for (int i = 0; i < size; i++) {
            if (moves[i] == move) {
                return true;
            }
        }
        return false;
    }

    public int[] toArray() {
        return Arrays.copyOf(moves, size);
    }
}
