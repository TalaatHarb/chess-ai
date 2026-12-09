# Chess AI Explorer

A JavaFX desktop laboratory for learning how chess engines think. Fifteen vertical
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
| 12 | Hard | Transposition table | Zobrist hashing, EXACT/LOWER/UPPER bounds, depth-preferred replacement, collision detection | Zobrist key breakdown, hits/cutoffs/collisions, bound pie, fill bar |
| 13 | Hard | Draws & repetition | Game history plus halfmove clock: threefold repetition and fifty-move rule inside the search, never mixed with cached TT scores | Repetition and fifty-move presets, history table, fifty-move progress, exact root scores |
| 14 | Hard | Tapered evaluation | Middlegame/endgame blend by phase, with king safety, pawn structure and mobility | Phase bar, MG/EG/tapered term chart, tunable weights |
| 15 | Hard | Neural network (NNUE) | 768 sparse inputs, incremental accumulator, clipped ReLU; trained by distilling the tapered evaluator on self-play positions | Live training loss, prediction scatter, neuron weight heatmaps, activations |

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
- **Start / Back / Forward / End** navigate the recorded game one half-move at a
  time, showing the current position number without deleting any moves. Historical
  positions are read-only: use **Analyze position** to inspect them, then return to
  **End** to continue playing. Navigation cancels any running search and never
  triggers an automatic engine reply.
- **Analyze position** runs the engine with the current configuration and fills the
  visualizations without moving. Arrows show the best move and principal variation.
- Engines run on a background thread, so the UI stays responsive.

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

## Screenshots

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
![Transposition table](img/12-tt.png)
![Draws and repetition](img/13-draws.png)
![Tapered evaluation](img/14-tapered.png)
![Neural network evaluation](img/15-nnue.png)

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
- transposition tables, repetition and fifty-move draws
- evaluator symmetry, tapered interpolation, NNUE incremental updates and training

The desktop smoke test is opt-in locally. It renders every tab, runs every analysis,
plays a game as Black, reviews recorded positions (including repetition history),
and checks draw scores. On headless Linux, run it through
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

## Roadmap

### Implemented

**Foundations**

- [x] Board representation, legal move generation (perft-verified), FEN, SAN and UCI
- [x] Reusable playable board component, playable as White or Black, in every tab
- [x] Start/back/forward/end game review with historical-position analysis
- [x] Windows portable release with executable and bundled Java runtime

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

**Search**

- [ ] Late move reductions (LMR) and futility pruning
- [ ] Static exchange evaluation (SEE) for ordering and quiescence pruning
- [ ] Check extensions and mate-distance pruning
- [ ] Lazy SMP multithreaded search

**Evaluation**

- [ ] Texel tuning of hand-crafted weights from game results
- [ ] HalfKP/HalfKA king-bucketed NNUE features, a second hidden layer, int8/int16
  quantization and SIMD-friendly inference
- [ ] Training on real game databases (PGN/EPD), with save/load of trained networks

**Knowledge and tooling**

- [ ] Opening book (Polyglot) and Syzygy endgame tablebases
- [ ] UCI protocol, so the engines run in other GUIs and tournaments
- [ ] Engine-vs-engine matches between tabs with Elo estimation
- [ ] PGN import/export and game clock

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
