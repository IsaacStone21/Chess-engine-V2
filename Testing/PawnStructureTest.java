package Testing;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import EngineUtil.Engine;
import EngineUtil.Position;

//checks the pawn structure terms in the evaluation. Runs in well under a second:
//
//  javac -d <out> EngineUtil/*.java Testing/PawnStructureTest.java Testing/TestPositions.java
//  java -cp <out> Testing.PawnStructureTest
//
//1. Exact answers: for each position, the set of pawns Engine.connectedPawns reports for one side must match the
//   expected squares. Several cases put pawns on the a- and h-files where a missing edge mask would wrap a shift
//   onto the other side of the board.
//2. Bonus: the eval must change by exactly the table entries for the right ranks, which catches a rank lookup
//   that's upside down (the symmetry check can't, if it's upside down for both colors alike).
//3. Symmetry: every position must evaluate to exactly the negative of its color-swapped mirror image, which
//   catches most white/black and direction mistakes in any evaluation term, not just the pawn ones.
//
//To find good weights for these terms, play games with Testing/Match.java and its --set option instead.
public class PawnStructureTest {
    private record ConnectedCase(String description, String fen, boolean white, String expected) {}

    private static final ConnectedCase[] connectedCases = {
        new ConnectedCase("example from the plan", "4k3/8/8/8/3PP3/5P2/P6P/4K3 w", true, "d4 e4"),
        new ConnectedCase("chain: each pawn defended by the one behind", "4k3/8/8/8/3P4/2P5/1P6/4K3 w", true, "c3 d4"),
        new ConnectedCase("side by side on the edge files", "4k3/8/8/PP4PP/8/8/8/4K3 w", true, "a5 b5 g5 h5"),
        new ConnectedCase("doubled pawns aren't connected", "4k3/8/8/8/4P3/4P3/8/4K3 w", true, ""),
        new ConnectedCase("a lone pawn", "4k3/8/8/8/4P3/8/8/4K3 w", true, ""),
        new ConnectedCase("defended from two sides", "4k3/8/8/3P4/2P1P3/8/8/4K3 w", true, "d5"),
        new ConnectedCase("white wrap: h3 + 1 lands on a2", "4k3/8/8/8/8/7P/P7/4K3 w", true, ""),
        new ConnectedCase("white wrap: h2 guarding up-right lands on a2", "4k3/8/8/8/8/8/P6P/4K3 w", true, ""),
        new ConnectedCase("white wrap: a2 guarding up-left lands on h4", "4k3/8/8/8/7P/8/P7/4K3 w", true, ""),
        new ConnectedCase("black chain", "4k3/8/5p2/3pp3/8/8/8/4K3 w", false, "d5 e5"),
        new ConnectedCase("black wrap: h6 + 1 lands on a5", "4k3/8/7p/p7/8/8/8/4K3 w", false, ""),
        new ConnectedCase("black wrap: h7 guarding down-right lands on a5", "4k3/7p/8/p7/8/8/8/4K3 w", false, ""),
        new ConnectedCase("black wrap: a6 guarding down-left lands on h6", "4k3/8/p6p/8/8/8/8/4K3 w", false, ""),
        new ConnectedCase("one side's pawns ignore the other's", "4k3/8/8/3p4/4P3/8/8/4K3 w", true, ""),
    };

    //kings and pawns only, so the game phase is 0 and only the endgame table counts. The ranks are how far each
    //connected pawn has come from its own side (1 = starting rank, 6 = about to promote); the expected change in
    //the eval is read from Engine's current table, so the check still holds after the weights are tuned
    private record BonusCase(String description, String fen, int[] whiteRanks, int[] blackRanks) {}

    private static final BonusCase[] bonusCases = {
        new BonusCase("white pair on the 6th rank", "4k3/8/2PP4/8/8/8/8/4K3 w", new int[] {5, 5}, new int[] {}),
        new BonusCase("black pair on its 3rd rank (rank 6)", "4k3/8/2pp4/8/8/8/8/4K3 w", new int[] {}, new int[] {2, 2}),
        new BonusCase("white chain b2-c3-d4", "4k3/8/8/8/3P4/2P5/1P6/4K3 w", new int[] {2, 3}, new int[] {}),
        new BonusCase("both sides, uneven", "4k3/p7/1p6/8/8/5PP1/8/4K3 w", new int[] {2, 2}, new int[] {2}),
    };

    //positions with lopsided pawn structures (and some pieces) for the symmetry check
    private static final String[] symmetryPositions = {
        "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w",
        "r1bqkb1r/pp3ppp/2n1pn2/2pp4/3P4/2PBPN2/PP3PPP/RNBQK2R w",
        "4k3/pp3ppp/8/3P4/8/8/PP3PPP/4K3 w",
        "4k3/8/8/2P1P3/1P6/8/7P/4K3 b",
        "8/5pk1/6p1/7p/P7/1P6/2P5/2K5 w",
        "r4rk1/1pp2ppp/p1np1n2/4p3/2P1P3/2NP1N2/PP3PPP/R4RK1 w",
        "8/8/1p6/pP6/P7/8/5k1K/8 w",
        "2kr3r/ppp2ppp/8/8/3P4/2P2P2/PP4PP/R3R1K1 b",
        "8/p7/1p6/2p5/3P4/4P3/5P2/k6K w",
        "6k1/5ppp/8/8/8/8/PPP5/1K6 w",
    };

    public static void main(String[] args) throws Exception {
        Method connectedPawns = Engine.class.getDeclaredMethod("connectedPawns", long.class, boolean.class);
        connectedPawns.setAccessible(true);

        List<String> failures = new ArrayList<>();

        for(ConnectedCase test : connectedCases) {
            Position position = TestPositions.fromFen(test.fen());
            long[] bits = TestPositions.bitboards(position);
            long pawns = test.white() ? bits[0] : bits[6];
            long connected = (long) connectedPawns.invoke(null, pawns, test.white());

            String actual = squareList(connected);
            String expected = String.join(" ", new TreeSet<>(List.of(test.expected().isEmpty() ? new String[0] : test.expected().split(" "))));
            boolean pass = actual.equals(expected);
            System.out.printf("%-4s connected  %-48s expected [%s] got [%s]%n", pass ? "ok" : "FAIL", test.description(), expected, actual);
            if(!pass) {
                failures.add("connected: " + test.description());
            }
        }

        System.out.println();
        Field endgameField = Engine.class.getDeclaredField("connectedPawnEndgame");
        endgameField.setAccessible(true);
        int[] endgameTable = (int[]) endgameField.get(null);

        for(BonusCase test : bonusCases) {
            int expected = 0;
            for(int rank : test.whiteRanks()) {
                expected += endgameTable[rank];
            }
            for(int rank : test.blackRanks()) {
                expected -= endgameTable[rank];
            }

            //the bonus is the eval with the table minus the eval with it zeroed out
            Position position = TestPositions.fromFen(test.fen());
            int withBonus = Engine.evaluate(position);
            int[] saved = endgameTable.clone();
            java.util.Arrays.fill(endgameTable, 0);
            int withoutBonus = Engine.evaluate(position);
            System.arraycopy(saved, 0, endgameTable, 0, saved.length);

            int actual = withBonus - withoutBonus;
            boolean pass = actual == expected;
            System.out.printf("%-4s bonus      %-48s expected %+4d got %+4d%n", pass ? "ok" : "FAIL", test.description(), expected, actual);
            if(!pass) {
                failures.add("bonus: " + test.description());
            }
        }

        System.out.println();
        for(String fen : symmetryPositions) {
            Position position = TestPositions.fromFen(fen);
            Position mirrored = TestPositions.mirror(position);
            int score = Engine.evaluate(position);
            int mirroredScore = Engine.evaluate(mirrored);
            boolean pass = score == -mirroredScore;
            System.out.printf("%-4s symmetry   %-60s %5d vs mirror %5d%n", pass ? "ok" : "FAIL", fen, score, mirroredScore);
            if(!pass) {
                failures.add("symmetry: " + fen);
            }
        }

        System.out.println();
        if(failures.isEmpty()) {
            System.out.println("all " + (connectedCases.length + bonusCases.length + symmetryPositions.length) + " checks passed");
        } else {
            System.out.println(failures.size() + " failed:");
            failures.forEach(failure -> System.out.println("  " + failure));
            System.exit(1);
        }
    }

    //square names in a sorted, space-separated list, to compare against the expected text
    private static String squareList(long squares) {
        TreeSet<String> names = new TreeSet<>();
        for(long rest = squares; rest != 0; rest &= rest - 1) {
            names.add(TestPositions.squareName(Long.numberOfTrailingZeros(rest)));
        }
        return String.join(" ", names);
    }
}
