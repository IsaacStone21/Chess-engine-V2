# Communication Protocol between Pi and Teensy

The Pi will keep track of the official game state and engine.  
The Teensy will send an array of SquareStates to the Pi, which will determine if a move was made and what it is.  

| Command | Args                     | Reply           | Notes                         |
|---------|--------------------------|-----------------|-------------------------------|
| `PING`  | `<token>`                | `OK <token>`    | Echoes the token back         |
| `INIT`  | none                     | `OK` / `ERR`    | Homes the gantry              |
| `SCAN`  | none                     | `<64 chars>`    | One char per square, see below |
| `MOVE`  | `<W\|B> <from> <to> <moveType>`     | `OK` / `ERR`    | Polarity, start and target index (0–63), move type (see below) |

**SCAN reply format:** 64 characters, no spaces, square 0 first.
`W` = white piece, `B` = black piece, `E` = empty.

**Square indices:** a8 = 0, h1 = 63, a1 = 56, h8 = 7.

**MOVE move types:**

| Type | Meaning    | Notes |
|------|------------|-------|
| `N`  | Normal     | Straight move from `<from>` to `<to>` |
| `X`  | Capture    | The piece on `<to>` is moved to the graveyard first |
| `E`  | En passant | `<to>` is the square the pawn lands on; the captured pawn is one rank behind it |
| `C`  | Castling   | Sent as the king's move (`4 6`, `4 2`, `60 62`, `60 58`); the Teensy moves the rook as well |

A missing or unknown move type replies `ERR`.