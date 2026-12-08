package net.talaatharb.chess.core;

public enum GameStatus {
    ONGOING("In progress", false),
    CHECKMATE("Checkmate", true),
    STALEMATE("Draw by stalemate", true),
    THREEFOLD_REPETITION("Draw by threefold repetition", true),
    FIFTY_MOVE_RULE("Draw by the fifty-move rule", true),
    INSUFFICIENT_MATERIAL("Draw by insufficient material", true);

    private final String description;
    private final boolean finished;

    GameStatus(String description, boolean finished) {
        this.description = description;
        this.finished = finished;
    }

    public String description() {
        return description;
    }

    public boolean finished() {
        return finished;
    }
}
