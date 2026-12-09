# Chess AI Explorer

A JavaFX desktop laboratory for learning how chess engines think. Eighteen vertical
tabs progress from a random mover to a small NNUE-style neural network. Every tab
puts a **playable board on the left**: play White or Black against that technique.
On the right are the engine's **configuration and visualizations of its thinking**.
The board, move generator, searches and evaluators are original Java code with no
chess libraries.

| # | Tier | Tab | What the engine does | Visualization |
| --- | --- | --- | --- | --- |
| 1 | Easy | Random moves | Uniformly random legal move (seedable) as a harness for move generation and turn handling | Legal moves by piece, perft node counts per depth, chosen-move arrow |
| 2 | Easy | Material counting | P=1, N/B=3, R=5, Q=9; greedy 1-ply or "safe" 2-ply that sees recaptures | Gain/risk/net per move, material balance |
| 3 | Easy | Move ordering (MVV-LVA) | Captures first by Most Valuable Victim, Least Valuable Attacker | Ordered move list with scores, nodes/cutoffs for none vs MVV-LVA |
| 4 | Easy | Piece-square tables | Material plus positional bonuses per square | Per-piece PST heatmap, evaluation breakdown |
| 5 | Moderate | Minimax & negamax | Full-width fixed-depth search | Expandable search tree with scores, root move scores, minimax vs negamax check |
| 6 | Moderate | Alpha-beta pruning | Same result as negamax with pruned branches | Negamax vs alpha-beta nodes per depth, cutoff statistics, pruned tree |
| 7 | Moderate | Iterative deepening | Depth 1, 2, 3... under a time budget, PV move first | Live per-iteration table, best move/score/time per depth |
| 8 | Moderate | Quiescence search | Captures searched past the horizon with stand-pat | Horizon-effect preset, with/without comparison, quiescence nodes |
| 9 | Hard | Killer moves & history | Two quiet refutations per search ply plus bounded, depth-weighted, side-specific move history | Four-way node/cutoff comparison, learned killer and history tables, middlegame preset |
| 10 | Hard | PVS & aspiration windows | Scout later moves, re-search improvements, and widen failed root windows around the previous iteration's score | Four-way strategy comparison, scout/re-search counters, fail-low/high window attempts |
| 11 | Hard | Null-move pruning | Selective reduced-depth pass probes at eligible alpha-beta nodes, with guards against common failure cases | Baseline vs pruning nodes and scores, probe/cutoff counts, marked search tree, endgame preset |
| 12 | Hard | LMR, futility & extensions | Late quiet-move reductions with full-depth re-search, shallow futility skips, bounded check extensions, mate-distance bounds | Independent feature switches, baseline comparison, counters, marked tree, mate preset |
| 13 | Hard | Static exchange evaluation | Legal least-valuable-attacker exchanges, SEE capture ordering and optional losing-capture quiescence filtering | Capture/promotion gains, poisoned-pawn preset, baseline/counter comparison |
| 14 | Hard | Transposition table | Zobrist hashing, EXACT/LOWER/UPPER bounds, depth-preferred replacement, collision detection | Zobrist key breakdown, hits/cutoffs/collisions, bound pie, fill bar |
| 15 | Hard | Draws & repetition | Game history plus halfmove clock: threefold repetition and fifty-move rule inside the search, never mixed with cached TT scores | Repetition and fifty-move presets, history table, fifty-move progress, exact root scores |
| 16 | Hard | Lazy SMP | Independent workers with diversified root ordering and a coherent shared TT; primary worker selects the move | Worker depths/moves/nodes, primary vs total work, single-worker timing comparison |
| 17 | Hard | Tapered evaluation | Middlegame/endgame blend by phase, with king safety, pawn structure and mobility | Phase bar, MG/EG/tapered term chart, tunable weights |
| 18 | Hard | Neural network (NNUE) | 768 sparse inputs, incremental accumulator, clipped ReLU; trained by distilling the tapered evaluator on self-play positions | Live training loss, prediction scatter, neuron weight heatmaps, activations |

## Run

Install **JDK 21 or newer** and **Maven 3.9+**. A graphical desktop is required;
Linux also needs GTK 3. From the repository root on Windows:

```powershell
mvn -f chess-ai\pom.xml javafx:run
```

On Linux/macOS, use `mvn -f chess-ai/pom.xml javafx:run`.

## How to play

- Click or drag a piece to move. Promotions offer a piece menu.
- **New game as White / New game as Black** starts a game against the current tab's
  engine. Playing Black flips the board and the engine moves first.
- **Engine replies** toggles automatic replies. **Engine move** asks the engine to
  move for the side to move. **Stop** ends a long search early, keeping the best
  move found so far.
- **Undo** takes back to your previous turn. Load any position with **Load FEN**.
- **Import PGN / Export PGN** open or save a UTF-8 game file. Import starts at the
  beginning for review; export always saves the entire recorded game, even while
  viewing an earlier position. Tags, starting FEN and the result are preserved.
  Multi-game files open a selector showing players, event, date, result and length.
  Mainline comments and numeric annotation glyphs (NAGs, including `!`/`?` suffixes)
  are preserved; nested variations are ignored. Invalid files or game selections
  leave the recorded game intact, and cancelling selection changes nothing.
- **Annotate position** edits the comment after the currently viewed move, or a
  leading comment at Start. Blank removes comments without removing imported NAGs.
  Annotated export includes the entire game, independently of the review cursor.
- **Start / Back / Forward / End** navigate the recorded game one half-move at a
  time, showing the current position number without deleting any moves. Historical
  positions are read-only: use **Analyze position** to inspect them, then return to
  **End** to continue playing. Navigation cancels any running search and never
  triggers an automatic engine reply.
- Each board identifies the current opening from a curated built-in catalog.
  When play leaves the catalog, it shows the **last known opening** and how many
  plies ago it was reached; review navigation updates the label. Identification
  also works for loaded FENs and move-order transpositions. It matches piece
  placement, side to move, castling rights and en passant, ignoring move clocks.
  This is a limited catalog of representative positions, not an exhaustive ECO
  database; equivalent positions are labeled using the catalog's chosen name.
- **Analyze position** runs the engine with the current configuration and fills the
  visualizations without moving. Arrows show the best move and principal variation.
- Engines run on a background thread, so the UI stays responsive.

## Engine-vs-engine matches

Open **Engine matches** in the application header. Choose two technique tabs,
configure their engines in those tabs, then start a match. The runner captures
their settings and uses independent per-game engines without running comparison
charts, changing tab boards/caches, or retraining networks. Train or analyze NNUE
first before selecting it for a match.

Defaults are **10 games** and **200 half-moves per game**, both configurable.
Colors alternate; use an even game count for equal color allocation. Select an
**Opening preset** to start from a named opening's displayed PGN line and resulting
FEN, or enter a custom FEN (the default is the standard start position). Editing
the FEN switches back to custom mode. Presets replay the full opening before
engines start, preserving move history for draw detection and PGN review/export;
the half-move limit counts only engine-played plies after the preset. A custom
FEN cannot supply earlier repetition history. Presets do not force book moves:
both engines choose all subsequent moves. Search depths,
time budgets and feature switches come from the selected tabs. Live board and
standings updates run separately from engine work. **Stop match** retains completed
games and an unfinished current game; closing the window cancels the run.
Checkmate and rule-based draws finish games naturally. A move limit or stop is
**not** adjudicated as a draw: its PGN result remains `*` and it is excluded from Elo.
Engine failures are shown explicitly rather than counted as losses.

After a match, select any recorded game and use Start/Back/Forward/End to review
it. The match board is read-only for moves, but comments remain editable.
**Export selected game** saves that game; **Export all games** saves a PGN collection,
including edits to the reviewed game's annotations. Each played move records
the available White-perspective `[%eval ...]`, depth, nodes, time and SAN principal
variation. Random/material engines have no search score, so none is invented.
Game tags record players, captured settings, round, date and termination.
Recognized games also include `ECO` and `Opening` for the latest catalog position
reached, including after transpositions; unidentified games omit those tags.

The displayed **relative Elo A - B** uses score
`s = (wins + draws/2) / finishedGames` and `400 * log10(s / (1-s))`.
Positive values favor A; no absolute rating or arbitrary starting rating is assigned.
The approximate 95% interval transforms a Wilson score interval with draws as
half points. All wins/losses produce an unbounded estimate, not a clamped finite
rating; no finished games means Elo is unavailable. Small samples, repeated
starting positions and deterministic engines violate independence assumptions:
these are educational estimates, not rated results or evidence of a significant
strength difference.

The **Killer moves & history** tab compares MVV-LVA alone, killers alone, history
alone and both on the same PST alpha-beta search. Try the middlegame preset and
toggle iterative deepening: learned priorities carry across iterations, but reset
for each new search. Only legal quiet beta-cutoff moves train the tables; captures
and promotions stay ahead of killers and history-ranked quiet moves. This does not
change evaluation or search depth, and node savings are position-dependent.
These heuristics are opt-in through `SearchConfig.killerMoves` and
`SearchConfig.historyHeuristic`; existing tabs keep their original behavior.
Move-ordering history is distinct from repetition/game history.

The **PVS & aspiration windows** tab compares plain alpha-beta, PVS alone,
aspiration alone and both with the same evaluator and ordering. The narrow-window
example uses a one-centipawn initial half-width to expose fail-low and fail-high
retries. Failed attempts are bounds, not completed iterations; their work counts
toward the node totals. `SearchConfig.principalVariationSearch` and
`SearchConfig.aspirationWindows` are opt-in. Aspiration requires iterative
deepening and skips the first depth and mate-score predictions. Exact-root-score
mode bypasses aspiration and root scouts, while still allowing internal PVS.

The **Null-move pruning** tab compares the same PVS search with the heuristic
off and on. A synthetic pass switches the side to move and clears en passant;
it never enters the game record. Probe subtrees do not use the transposition table
or history-based draws. Probes require a null-window node, sufficient depth,
static evaluation at least beta, a legal move, and enough non-pawn material;
they are skipped in check and near the fifty-move boundary. These guards do **not**
eliminate zugzwang, so null-move pruning is selective: scores and best moves can
differ from full alpha-beta. Even an unstarred root score is only exact for the
selective search when enabled. Other tabs remain unchanged; enable it explicitly
with `SearchConfig.nullMovePruning(true)`.

The **LMR, futility & extensions** tab finishes the search-horizon techniques.
LMR reduces sufficiently late quiet non-checking moves by one ply at non-PV nodes,
then searches the full depth if the reduced result improves alpha. Futility uses
150 centipawns per remaining ply at depths one and two; it never skips the first
searched legal move, tactical moves, checks, evasions or mate windows.
Both are selective and can change scores. Check extensions add at most two plies
per path (including a checked root); they disable TT probing/storage because the
remaining extension budget is path-dependent. Mate-distance pruning tightens
alpha/beta without changing the mate score. All four switches default off:
`lateMoveReductions`, `futilityPruning`, `checkExtensions`, `mateDistancePruning`.

The **Static exchange evaluation** tab follows legal least-valuable attackers on
one target square, including x-rays, pins, king safety, en passant and promotions.
Either side may decline the next recapture. This readable implementation uses
board copies and legal move generation rather than optimized bitboard SEE.
`seeOrdering` is only move ordering; `seePruning` selectively skips losing
quiescence captures, never checking captures, evasions or promotions. A local
exchange estimate is not a tactical proof, so filtering can miss sacrifices.
Both switches default off.

The **Lazy SMP** tab uses `LazySmp.run` with 1-8 workers. Every worker gets a board,
forked evaluator, PV arrays and ordering tables; helper root ordering is rotated.
Atomic full-entry TT snapshots and locked replacement avoid torn cache entries,
while probe/store statistics remain worker-local. Only the primary worker selects
the played move and streams iterations; helpers stop when it finishes, and every
worker is joined before returning. Failures propagate rather than becoming
successful analysis. Worker node totals count all work, not a promised speedup:
scheduling, cache contention and redundant searches can make more threads slower
and can alter tie-breaking. Comparison runs use fresh equal-sized tables.

## Screenshots

![Engine matches and Elo estimation](img/engine-matches.png)

### Easy

![Random moves](img/01-random.png)
![Material counting](img/02-material.png)
![Move ordering](img/03-ordering.png)
![Piece-square tables](img/04-pst.png)

### Moderate

![Minimax and negamax](img/05-minimax.png)
![Alpha-beta pruning](img/06-alphabeta.png)
![Iterative deepening](img/07-iterative.png)
![Quiescence search](img/08-quiescence.png)

### Hard

![Killer moves and history](img/09-heuristics.png)
![PVS and aspiration windows](img/10-pvs.png)
![Null-move pruning](img/11-null.png)
![LMR, futility and extensions](img/12-refinements.png)
![Static exchange evaluation](img/13-see.png)
![Transposition table](img/14-tt.png)
![Draws and repetition](img/15-draws.png)
![Lazy SMP](img/16-smp.png)
![Tapered evaluation](img/17-tapered.png)
![Neural network evaluation](img/18-nnue.png)

## Build and verify

### Windows portable release

Download `chess-ai-<version>-Windows-x64-portable.zip` from a GitHub release,
extract it, and run `ChessAiExplorer\ChessAiExplorer.exe`. Keep the entire extracted
folder together: it contains the application and its Java runtime. **No Java/JRE
installation or administrator access is required.**

To build it locally on Windows with a JDK (including `jpackage`) and PowerShell 7:

```powershell
mvn -f chess-ai\pom.xml -Prelease "-Drevision=0.1.0" clean verify
.\.github\scripts\build-windows-portable.ps1 -Version 0.1.0
```

The script packages an app image, zips it into `dist\`, and verifies that the
extracted executable opens its window with `JAVA_HOME` unset and Java removed from
`PATH`. Release CI performs the same check using JDK 21. No installer is generated.

### JARs and tests

```powershell
mvn -f chess-ai\pom.xml clean verify
mvn -f chess-ai\pom.xml verify "-Djavafx.smoke=true" "-Dprism.order=sw"
mvn -f chess-ai\pom.xml -Prelease package
java -jar chess-ai\target\chess-ai-0.0.1-SNAPSHOT-all.jar
```

Unit tests cover the rules and engines:

- perft counts for standard positions, castling, en passant, promotion, check and
  Zobrist consistency
- negamax/minimax/alpha-beta equivalence, MVV-LVA cutoffs, quiescence and the
  horizon effect
- killer/history ordering equivalence, quiet-only training, per-ply killer
  replacement, bounded side-specific history and fresh per-search tables
- PVS/aspiration score equivalence, legal principal variations, widening on both
  window bounds, exact-root mode, cancellation, TT/quiescence/draw/mate interactions
- null-move probe isolation, en-passant and hash handling, low-material and
  fifty-move safeguards, NNUE accumulators, and measurable pruning
- LMR reductions/re-searches, futility safeguards, legal exchange sequences,
  SEE ordering/filtering, bounded check extensions and mate-distance equivalence
- coherent shared-cache replacement under collisions, worker cancellation/failure,
  legal parallel results and independent NNUE accumulators
- annotated PGN collections, comments/NAG round trips, color-swapped matches,
  natural endings versus unfinished games, cancellation/failures and relative Elo
- legal opening presets, FEN and transposition identification, match history
  preservation and opening-tagged PGN export
- transposition tables, repetition and fifty-move draws
- evaluator symmetry, tapered interpolation, NNUE incremental updates and training

The desktop smoke test is opt-in locally. It renders every tab, runs every analysis,
plays a game as Black, reviews recorded positions (including repetition history),
checks draw scores, matches tab engines, and reviews/exports annotated collections.
On headless Linux, run it through
`xvfb-run -a mvn -f chess-ai/pom.xml verify -Djavafx.smoke=true -Dprism.order=sw`.
Add `-Dchess.screenshots=<absolute path to img>` to regenerate the screenshots.

Coverage reports are generated under `chess-ai/target/site/jacoco`. Release JARs
include JavaFX native libraries for **the build machine's platform**. They are not
universal JARs and do not bundle a JRE; the Windows portable ZIP does bundle one.

## Structure and CI

The layout follows [old-ai](https://github.com/TalaatHarb/old-ai): a nested Maven
application, `net.talaatharb` packages, rules and engines separated from the UI,
JUnit 5, JaCoCo, and a plain launcher for shaded desktop JARs.

```text
chess-ai/
  pom.xml
  src/main/java/net/talaatharb/chess/
    core/                    # Board, moves, legal move generation, FEN/SAN/UCI, Zobrist, draws
    engine/                  # Evaluators, search (minimax..quiescence), TT, tapered eval, NNUE
    ui/                      # ChessBoardPane (reusable playable board), TechniquePane, 15 tabs
    ChessAiLauncher.java
  src/test/java/net/talaatharb/chess/
    core/                    # Perft and rules
    engine/                  # Search and evaluation
    ui/                      # Opt-in JavaFX smoke test
.github/workflows/
  maven.yml                  # Linux, Windows and macOS verification + desktop smoke
  release.yml                # vX.Y.Z tags: per-platform JARs, Windows portable ZIP, checksums
.github/scripts/
  build-windows-portable.ps1  # jpackage app image and standalone startup check
```

`ChessBoardPane` is the reusable component: a resizable canvas board with click/drag
moves, highlights, arrows, game controls and an `Engine` callback. `TechniquePane`
combines it with a scrollable configuration and visualization column. A new
technique only implements `think`, `moveOf` and `show`.

Pull requests and pushes to `develop`, `master` or `main` run the three-platform
build, tests and coverage on `ubuntu-24.04`, `windows-2022` and `macos-15` (ARM64).
A tag such as `v0.1.0` builds all platforms before publishing a GitHub release;
`v0.1.0-rc.1` creates a prerelease.

## UCI protocol

The launcher also supports a headless stdin/stdout engine mode:

```powershell
java -jar chess-ai\target\chess-ai-0.0.1-SNAPSHOT-all.jar --uci
```

Configure an external GUI to run this command (Java 21+ is required for the JAR).
No JavaFX window opens in UCI mode. A minimal session is:

```text
uci
isready
ucinewgame
position startpos moves e2e4 e7e5
go depth 5
```

The engine emits `uciok`, `readyok`, iteration `info` and `bestmove`. Supported
commands include `position startpos` or `position fen <six FEN fields>`, optional
UCI moves, `go depth`, `go movetime`, clock limits (`wtime`, `btime`, `winc`, `binc`,
`movestogo`), `go infinite`, `stop` and `quit`. Input remains responsive during
search. Infinite analysis waits for `stop`, even if search finishes early.
Options: Hash (1-256 MB, rounded down with headroom), Material/PST/Tapered
evaluation, PVS, killer moves, history ordering, null-move pruning and Clear Hash.
The remaining search switches are `LMR`, `Futility`, `SEEOrdering`, `SEEPruning`,
`CheckExtensions` and `MateDistance` (all default false); `Threads` selects 1-8
workers (default 1). Parallel final `info nodes` includes all workers' work;
iteration messages report the primary search, and `info string worker` lines
summarize individual workers.
Unsupported limits such as `ponder`, `searchmoves`, `nodes` and `mate` report an
explicit error; pondering and NNUE model loading are not implemented.

## Roadmap

### Implemented

**Foundations**

- [x] Board representation, legal move generation (perft-verified), FEN, SAN and UCI
- [x] Reusable playable board component, playable as White or Black, in every tab
- [x] Start/back/forward/end game review with historical-position analysis
- [x] Windows portable release with executable and bundled Java runtime
- [x] Headless UCI protocol: asynchronous search, position history, clock/depth
  limits, stop/quit and configurable evaluation/search options
- [x] PGN mainline import/export with tags, FEN, results and review navigation
- [x] Annotated PGN export and multi-game selection with preserved mainline
  comments/NAGs and atomic import
- [x] Engine-vs-engine matches between all technique tabs, alternating colors,
  independent captured configurations, review/export and relative Elo estimation
- [x] Curated opening-position identification and PGN-line match presets with
  history-preservation, transposition recognition and ECO/Opening export tags

**Easy**

- [x] Random legal move selection (baseline test harness)
- [x] Material counting (greedy and recapture-aware)
- [x] Basic move ordering: captures first with MVV-LVA
- [x] Piece-square tables

**Moderate**

- [x] Minimax and negamax search
- [x] Alpha-beta pruning (fail-soft) with cutoff statistics and an optional exact root-score mode
- [x] Iterative deepening with time management and PV-first ordering
- [x] Quiescence search with stand-pat

**Hard**

- [x] Killer moves and the history heuristic: two killers per ply, bounded
  depth-weighted quiet-move history, optional flags and four-way visualization
- [x] Principal variation search and aspiration windows: null-window scouts,
  full re-search on improvement, widening retries and completed-depth preservation
- [x] Null-move pruning: guarded synthetic-pass probes and comparison visualization
- [x] Late move reductions (LMR) with full-depth re-search and guarded futility pruning
- [x] Legal static exchange evaluation (SEE) for ordering and quiescence pruning
- [x] Bounded check extensions and mate-distance pruning
- [x] Lazy SMP multithreaded search with coherent shared TT, isolated worker
  state, cancellation and worker visualization
- [x] Transposition table with Zobrist hashing (pieces, side to move, castling, en
  passant), EXACT/LOWER/UPPER bounds, depth checks, collision detection and mate-score
  ply adjustment
- [x] History-aware draw handling: threefold repetition and fifty-move rule inside
  search, with TT probes/stores kept consistent with path-dependent draws
- [x] Tapered evaluation: MG/EG blend by phase, king safety, pawn structure (doubled,
  isolated, passed) and mobility
- [x] NNUE-style learned evaluation: sparse 768-input accumulator with incremental
  updates, trained in-app by distillation

### Next

**Evaluation**

- [ ] Texel tuning of hand-crafted weights from game results
- [ ] HalfKP/HalfKA king-bucketed NNUE features, a second hidden layer, int8/int16
  quantization and SIMD-friendly inference
- [ ] Training on real game databases (PGN/EPD), with save/load of trained networks

**Knowledge and tooling**

- [ ] Opening book (Polyglot) and Syzygy endgame tablebases
- [ ] Game clock

## Educational scope

The engines are deliberately small and readable rather than strong. They use a
straightforward mailbox board, not bitboards. Search depths and time limits are
bounded so each visualization stays responsive. The NNUE tab trains a tiny network
in seconds from self-play positions labeled by the tapered evaluator. This
demonstrates the architecture and the efficient incremental updates; it does not
match the strength of networks trained on billions of positions.

Conceptual references: the [Chess Programming Wiki](https://www.chessprogramming.org)
(alpha-beta, quiescence, transposition tables, tapered eval, NNUE) and the Stockfish
NNUE documentation. No third-party engine code is reproduced.

## License

Apache-2.0 (see [LICENSE](LICENSE)). OpenJFX is GPLv2 with the Classpath Exception.
Runtime license texts are included under `META-INF` in release JARs.
