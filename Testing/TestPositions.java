package Testing;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import EngineUtil.Position;

//builds engine Positions from FEN for the tests. Position has no FEN loader and its bitboards are package-private,
//so they're set through reflection. Only piece placement and side to move are read ("<placement> w|b");
//castling rights are cleared and there's no en passant square
final class TestPositions {
    private static final String letters = "PNBRQKpnbrqk";
    private static final String[] names = {"Pawns", "Knights", "Bishops", "Rooks", "Queens", "King"};

    private TestPositions() {}

    static Position fromFen(String fen) {
        String[] parts = fen.trim().split(" ");
        long[] bits = new long[12];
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
        return fromBitboards(bits, parts.length < 2 || parts[1].equals("w"));
    }

    //bits[0..5] are white pawns, knights, bishops, rooks, queens, king; bits[6..11] the same for black
    static Position fromBitboards(long[] bits, boolean whiteToMove) {
        try {
            Position position = new Position();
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
            field("whiteToMove").setBoolean(position, whiteToMove);

            Method computeHash = Position.class.getDeclaredMethod("computeHash");
            computeHash.setAccessible(true);
            field("hash").setLong(position, (long) computeHash.invoke(position));
            return position;
        } catch(ReflectiveOperationException exception) {
            throw new IllegalStateException("Position's fields have changed; update TestPositions", exception);
        }
    }

    //the same 12 bitboards fromBitboards takes
    static long[] bitboards(Position position) {
        try {
            long[] bits = new long[12];
            for(int type = 0; type < 6; type++) {
                bits[type] = field("white" + names[type]).getLong(position);
                bits[type + 6] = field("black" + names[type]).getLong(position);
            }
            return bits;
        } catch(ReflectiveOperationException exception) {
            throw new IllegalStateException("Position's fields have changed; update TestPositions", exception);
        }
    }

    //the color-swapped mirror image: flipped top to bottom, white and black traded, the other side to move.
    //Every evaluation term should score it as exactly the negative of the original
    static Position mirror(Position position) {
        long[] bits = bitboards(position);
        long[] mirrored = new long[12];
        for(int type = 0; type < 6; type++) {
            mirrored[type] = Long.reverseBytes(bits[type + 6]);
            mirrored[type + 6] = Long.reverseBytes(bits[type]);
        }
        return fromBitboards(mirrored, !position.isWhiteToMove());
    }

    static String toFen(Position position) {
        long[] bits = bitboards(position);
        char[] board = new char[64];
        java.util.Arrays.fill(board, '.');
        for(int piece = 0; piece < 12; piece++) {
            for(long rest = bits[piece]; rest != 0; rest &= rest - 1) {
                board[Long.numberOfTrailingZeros(rest)] = letters.charAt(piece);
            }
        }
        return toFen(board) + (position.isWhiteToMove() ? " w" : " b");
    }

    //placement only, from 64 squares starting at a8 with '.' for empty
    static String toFen(char[] board) {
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

    //square name like "e4" to the engine's index, where a8 is 0
    static int square(String name) {
        return (7 - (name.charAt(1) - '1')) * 8 + (name.charAt(0) - 'a');
    }

    static String squareName(int square) {
        return "" + (char) ('a' + (square & 7)) + (char) ('8' - (square >>> 3));
    }

    private static Field field(String name) throws NoSuchFieldException {
        Field field = Position.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
