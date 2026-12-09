package net.talaatharb.chess.engine;

import java.util.Optional;

/** Relative logistic Elo from finished games, with an approximate Wilson score interval. */
public record EloEstimate(int wins, int draws, int losses, double score, double difference,
        double lower95, double upper95) {
    public static Optional<EloEstimate> of(int wins, int draws, int losses) {
        if (wins < 0 || draws < 0 || losses < 0) throw new IllegalArgumentException("Negative game count");
        int n = Math.addExact(Math.addExact(wins, draws), losses);
        if (n == 0) return Optional.empty();
        double score = (wins + draws * 0.5) / n;
        double z2 = 1.959963984540054 * 1.959963984540054;
        double center = (score + z2 / (2 * n)) / (1 + z2 / n);
        double radius = Math.sqrt(z2 * (score * (1 - score) / n + z2 / (4.0 * n * n))) / (1 + z2 / n);
        return Optional.of(new EloEstimate(wins, draws, losses, score, elo(score),
                elo(score == 0 ? 0 : Math.max(0, center - radius)),
                elo(score == 1 ? 1 : Math.min(1, center + radius))));
    }

    private static double elo(double score) {
        if (score <= 0) return Double.NEGATIVE_INFINITY;
        if (score >= 1) return Double.POSITIVE_INFINITY;
        return 400 * Math.log10(score / (1 - score));
    }
}
