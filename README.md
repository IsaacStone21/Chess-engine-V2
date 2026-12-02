# Chess Engine V2

A chess engine written from scratch in Java, with a Swing GUI for playing against it, and firmware for a
physical self-moving chessboard driven by a Teensy 4.1.

The physical board is a work in progress. The engine and GUI can be played today.

## Repository layout

```
EngineUtil/     The engine: board representation, move generation, search, evaluation, opening book
GUI/            Swing front end for playing against the engine; piece images live in GUI/PNGs/
Testing/        Match.java, which plays two versions of the engine against each other, plus evaluation tests
Firmware/       PlatformIO project for the Teensy 4.1 that moves pieces on the physical board
```

## The engine

**Board and move generation**
- Bitboard position representation, with magic bitboards for sliding-piece attacks
- Strictly legal move generation using pin masks and check detection (no pseudo-legal filtering)
- Moves packed into a `short`
- Zobrist hashing, with incremental make/unmake

**Search**
- Negamax with alpha-beta pruning and iterative deepening, limited by think time (3 seconds per move by default)
- Quiescence search on captures
- Transposition table
- Move ordering: transposition table move, then captures by MVV-LVA, then killer moves and the history heuristic
- Null-move pruning and late move reductions
- Draw detection: threefold repetition and the fifty-move rule
- A built-in opening book

**Evaluation**
- Material plus piece-square tables
- Separate middlegame and endgame tables for pawns and kings, blended by game phase
- A mop-up term that drives the enemy king to the edge in won endgames
- Pawn structure: a bonus for connected pawns (defended by, or beside, a friendly pawn), larger as they advance

## Running the GUI

Requires a JDK (developed on Java 27; any recent JDK with `switch` expressions should work).

Run these from the repository root. The piece images are loaded by a path relative to the working directory.

```sh
javac -d out GUI/*.java EngineUtil/*.java
java -cp out GUI.Main
```

## Testing engine changes

`Testing/Match.java` plays one commit of the engine against another (or against your uncommitted working
tree) and reports the score. It compiles each version into a temp folder and loads them with separate class
loaders, so there is no build step:

```sh
java Testing/Match.java HEAD                  # working tree vs. the last commit
java Testing/Match.java 97a4ffe --time 200    # working tree vs. 97a4ffe, 200 ms per move
java Testing/Match.java HEAD~2 HEAD           # two commits against each other
```

Options: `--games N`, `--time MS` (default 100), `--depth N`, `--threads N` (games played at once; default
half the logical cores). Each opening in its list is played twice, once with each version as white. It works
with any commit from `97a4ffe` onward.

### Tuning evaluation weights

`--set NAME=VALUES` changes one of the new version's `Engine` weights before the match, and `--old-set` the old
version's, so two weightings can play each other without editing or committing anything. `worktree` names
the working tree as a version. Tables (`int[]` fields) take every entry, comma-separated:

```sh
# bigger endgame connected-pawn bonuses vs. the current ones
java Testing/Match.java worktree --games 200 --set "connectedPawnEndgame=0,6,9,15,24,39,60,0"

# what the connected-pawn term is worth: current weights vs. the term switched off
java Testing/Match.java worktree --games 200 --old-set "connectedPawnMiddlegame=0,0,0,0,0,0,0,0" --old-set "connectedPawnEndgame=0,0,0,0,0,0,0,0"
```

The match header prints the weights each side actually loaded. 52 games only show differences of roughly
±90 Elo; use 200 or more for weight changes.

### Evaluation checks

```sh
javac -d out EngineUtil/*.java Testing/*.java
java -cp out Testing.PawnStructureTest      # pawn structure terms and eval symmetry; under a second
java -cp out Testing.KBNTest --time 1000    # king + bishop + knight mates, engine vs. itself; slow
```

## The physical board (work in progress)

The plan is a Raspberry Pi that runs the engine and keeps the official game state, and a Teensy 4.1 that
reads the board and moves the pieces. They talk over the serial protocol in
[Firmware/Protocol.md](Firmware/Protocol.md).

Hardware the firmware drives:
- **Gantry:** a CoreXY belt system with two stepper motors (2 mm pitch belt, 16-tooth pulleys) and X/Y limit
  switches for homing
- **Electromagnet:** on an H-bridge, so its polarity can be flipped to pick up white or black pieces
- **Sensors:** one analog sensor per square, read through multiplexers, which classify each square as white,
  black or empty

Firmware libraries are in `Firmware/lib/` (`Stepper`, `Gantry`, `Electromagnet`, `Multiplexor`).

To build and flash, install [PlatformIO](https://platformio.org/) and run from `Firmware/`:

```sh
pio run -t upload
```

## Using the board
When turning on the board, remove your own king from the board. The board must start in the starting position.
