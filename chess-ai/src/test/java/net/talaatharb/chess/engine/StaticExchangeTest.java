package net.talaatharb.chess.engine;

import static org.junit.jupiter.api.Assertions.*;

import net.talaatharb.chess.core.Board;
import org.junit.jupiter.api.Test;

class StaticExchangeTest {
    private static int see(String fen, String uci) {
        Board board = Board.fromFen(fen);
        long key = board.key();
        int history = board.historySize();
        int result = StaticExchange.evaluate(board, board.parseUci(uci));
        assertEquals(fen, board.toFen());
        assertEquals(key, board.key());
        assertEquals(history, board.historySize());
        return result;
    }

    @Test
    void distinguishesFreeAndPoisonedCaptures() {
        assertEquals(100, see("4k3/8/8/3p4/8/8/8/3QK3 w - - 0 1", "d1d5"));
        assertEquals(-800, see("4k3/8/4p3/3p4/8/8/8/3QK3 w - - 0 1", "d1d5"));
    }

    @Test
    void revealsXraysAndAllowsDecliningRecaptures() {
        assertEquals(100, see("3rk3/8/8/3p4/8/8/3R4/3RK3 w - - 0 1", "d2d5"));
        assertEquals(-400, see("3rk3/8/8/3p4/8/8/3R4/4K3 w - - 0 1", "d2d5"));
    }

    @Test
    void excludesPinnedAttackersAndIllegalKingRecaptures() {
        assertEquals(100, see("4k3/4n3/8/3p4/2P5/8/8/4R1K1 w - - 0 1", "c4d5"));
        assertEquals(100, see("8/8/4k3/3p4/8/1B6/8/3RK3 w - - 0 1", "d1d5"));
    }

    @Test
    void accountsForEnPassantPromotionsAndUnderpromotions() {
        assertEquals(0, see("3rk3/8/8/3pP3/8/8/8/4K3 w - d6 0 1", "e5d6"));
        assertEquals(1300, see("1r5k/P7/8/8/8/8/8/7K w - - 0 1", "a7b8q"));
        assertEquals(700, see("1r5k/P7/8/8/8/8/8/7K w - - 0 1", "a7b8n"));
        assertEquals(-100, see("1r5k/P7/8/8/8/8/8/7K w - - 0 1", "a7a8q"));
    }
}
