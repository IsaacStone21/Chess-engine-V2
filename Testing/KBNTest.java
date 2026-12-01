package Testing;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import EngineUtil.Engine;
import EngineUtil.MoveGenerator;
import EngineUtil.Position;

//plays king + bishop + knight vs. king endgames out, with the engine moving for both sides, and checks that every one
//ends in mate before the fifty-move rule. The hand-picked positions start with the lone king in a corner the
//bishop can't mate in, which is where a mop-up eval that only looks at "distance from the center" gets stuck.
//Run it from the repository root:
//
//  javac -d <out> EngineUtil/*.java Testing/KBNTest.java
//  java -cp <out> Testing.KBNTest [--time MS] [--random N]
public class KBNTest {
    //the lone king starts in (or right next to) the wrong corner for the bishop; both colors of bishop and both
    //colors of winning side, so a mistake in square color or perspective shows up
    private static final String[] wrongCornerPositions = {
        "k7/8/1K6/8/8/8/8/2B3N1 w",   //dark bishop, black king on a8
        "8/8/8/8/8/8/5K2/2B1N2k w",   //dark bishop, black king on h1
        "7k/8/6K1/8/8/8/8/3N1B2 w",   //light bishop, black king on h8
        "8/8/8/8/8/8/8/k1K2BN1 w",    //light bishop, black king on a1
        "2b3n1/8/8/8/8/1k6/8/K7 b",   //black wins, light bishop, white king on a1
        "3n1b2/8/8/8/8/6k1/8/7K b",   //black wins, dark bishop, white king on h1
        "1k6/8/2K5/8/3B4/8/8/6N1 w",  //dark bishop (d4), black king on b8, next to the wrong corner
        "8/8/8/8/8/2N5/1B4K1/7k w",   //dark bishop (b2), black king on h1
    };

    private static final MoveGenerator moveGenerator = new MoveGenerator();

    public static void main(String[] args) throws Exception {
        long moveTime = 200;
        int randomCount = 12;
        for(int index = 0; index < args.length; index++) {
            switch(args[index]) {
                case "--time" -> moveTime = Long.parseLong(args[++index]);
                case "--random" -> randomCount = Integer.parseInt(args[++index]);
                default -> throw new IllegalArgumentException("unknown option " + args[index]);
            }
        }

        List<String> positions = new ArrayList<>(List.of(wrongCornerPositions));
        positions.addAll(randomPositions(randomCount, new SplittableRandom(20261201)));

        System.out.println("KBNK suite: " + positions.size() + " positions, " + moveTime + " ms per move");
        int mates = 0;
        int totalMoves = 0;
        int longest = 0;

        for(int index = 0; index < positions.size(); index++) {
            String fen = positions.get(index);
            Result result = play(fen, moveTime);
            System.out.printf("%2d  %-32s %s%n", index + 1, fen, result.text);
            if(result.mated) {
                mates++;
                totalMoves += result.moves;
                longest = Math.max(longest, result.moves);
            }
        }

        System.out.println();
        System.out.printf("mated %d / %d", mates, positions.size());
        if(mates > 0) {
            System.out.printf("   average %.1f moves, longest %d", (double) totalMoves / mates, longest);
        }
        System.out.println();
        if(mates != positions.size()) {
            System.exit(1);
        }
    }

    private record Result(boolean mated, int moves, String text) {}

    private static Result play(String fen, long moveTime) throws Exception {
        Position position = fromFen(fen);
        boolean winnerIsWhite = Long.bitCount(position.getWhitePieces()) > 1;
        int startPly = position.getPly();
        short[] moves = new short[MoveGenerator.maxMoves];

        while(true) {
            int winnerMoves = (position.getPly() - startPly + (position.isWhiteToMove() == winnerIsWhite ? 0 : 1)) / 2;

            if(moveGenerator.generateMoves(position, moves) == 0) {
                if(moveGenerator.inCheck(position) && position.isWhiteToMove() != winnerIsWhite) {
                    return new Result(true, winnerMoves, "mate in " + winnerMoves);
                }
                return new Result(false, winnerMoves, "STALEMATE after " + winnerMoves + " moves  " + boardFen(position));
            }
            if(position.isInsufficientMaterial()) {
                return new Result(false, winnerMoves, "PIECE LOST after " + winnerMoves + " moves  " + boardFen(position));
            }
            if(position.getHalfmoveClock() >= 100) {
                return new Result(false, winnerMoves, "FIFTY-MOVE DRAW  final " + boardFen(position));
            }
            if(position.isThreefoldRepetition()) {
                return new Result(false, winnerMoves, "REPETITION after " + winnerMoves + " moves  " + boardFen(position));
            }

            position.playMove(Engine.findBestMove(position, moveTime));
        }
    }

    //random legal KBNK positions with the winning side to move and the lone king not in check
    private static List<String> randomPositions(int count, SplittableRandom random) throws Exception {
        List<String> fens = new ArrayList<>();
        while(fens.size() < count) {
            int[] squares = new int[4];
            for(int piece = 0; piece < 4; piece++) {
                squares[piece] = random.nextInt(64);
                for(int earlier = 0; earlier < piece; earlier++) {
                    if(squares[earlier] == squares[piece]) {
                        piece--;
                        break;
                    }
                }
            }
            char[] board = new char[64];
            java.util.Arrays.fill(board, '.');
            board[squares[0]] = 'K';
            board[squares[1]] = 'B';
            board[squares[2]] = 'N';
            board[squares[3]] = 'k';
            if(Math.max(Math.abs((squares[0] & 7) - (squares[3] & 7)), Math.abs((squares[0] >> 3) - (squares[3] >> 3))) <= 1) {
                continue;
            }
            String fen = toFen(board) + " w";
            Position check = fromFen(toFen(board) + " b");
            if(moveGenerator.inCheck(check)) {
                continue;
            }
            fens.add(fen);
        }
        return fens;
    }

    private static String toFen(char[] board) {
        StringBuilder fen = new StringBuilder();
        for(int rank = 0; rank < 8; rank++) {
            int empty = 0;
            for(int file = 0; file < 8; file++) {
                char piece = board[rank * 8 + file];
                if(piece == '.') {
                    empty++;
                    continue;
                }
                if(empty > 0) {
                    fen.append(empty);
                    empty = 0;
                }
                fen.append(piece);
            }
            if(empty > 0) {
                fen.append(empty);
            }
            if(rank < 7) {
                fen.append('/');
            }
        }
        return fen.toString();
    }

    private static String boardFen(Position position) {
        char[] board = new char[64];
        java.util.Arrays.fill(board, '.');
        String letters = "PNBRQK";
        String[] names = {"Pawns", "Knights", "Bishops", "Rooks", "Queens", "King"};
        try {
            for(int type = 0; type < 6; type++) {
                for(int side = 0; side < 2; side++) {
                    long bits = (long) field((side == 0 ? "white" : "black") + names[type]).get(position);
                    while(bits != 0) {
                        char letter = letters.charAt(type);
                        board[Long.numberOfTrailingZeros(bits)] = side == 0 ? letter : Character.toLowerCase(letter);
                        bits &= bits - 1;
                    }
                }
            }
        } catch(ReflectiveOperationException exception) {
            throw new RuntimeException(exception);
        }
        return toFen(board) + (position.isWhiteToMove() ? " w" : " b");
    }

    //Position has no FEN loader and its bitboards are package-private, so they're set through reflection.
    //Only piece placement and side to move are read: no castling or en passant in these endgames
    private static Position fromFen(String fen) throws Exception {
        String[] parts = fen.split(" ");
        long[] bits = new long[12];
        String letters = "PNBRQKpnbrqk";
        int square = 0;
        for(char c : parts[0].toCharArray()) {
            if(c == '/') {
                continue;
            }
            if(Character.isDigit(c)) {
                square += c - '0';
                continue;
            }
            bits[letters.indexOf(c)] |= 1L << square;
            square++;
        }

        Position position = new Position();
        String[] names = {"Pawns", "Knights", "Bishops", "Rooks", "Queens", "King"};
        long white = 0;
        long black = 0;
        for(int type = 0; type < 6; type++) {
            field("white" + names[type]).setLong(position, bits[type]);
            field("black" + names[type]).setLong(position, bits[type + 6]);
            white |= bits[type];
            black |= bits[type + 6];
        }
        field("whitePieces").setLong(position, white);
        field("blackPieces").setLong(position, black);
        field("occupied").setLong(position, white | black);
        field("castlingRights").setInt(position, 0);
        field("whiteToMove").setBoolean(position, parts[1].equals("w"));

        Method computeHash = Position.class.getDeclaredMethod("computeHash");
        computeHash.setAccessible(true);
        field("hash").setLong(position, (long) computeHash.invoke(position));
        return position;
    }

    private static Field field(String name) throws NoSuchFieldException {
        Field field = Position.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
