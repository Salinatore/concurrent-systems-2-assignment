# Testing with Java PathFinder

## Why `jpf/src` has its own copies of the sources
JPF (jpf-core `java-17`/`master`) can only execute Java <= 17 bytecode and must itself run on JDK 17.
The project targets Java 25, so `jpf/src` holds hand-ported, JPF-compatible copies of the relevant
classes, compiled with `javac --release 17` by `build-jpf.sh`. Three files differ from their real
counterparts, for the reasons below; everything else (`Body`, `V2d`, `BarrierImpl`, `ComputeAgent`,
the threaded `MainAgent`) is the real code, copied unchanged.

| File | Java 25 feature replaced |
|---|---|
| `model/Model.java` | unnamed variable `catch (... _)` (22); `List.copyOf` (JPF cannot run it) |
| `util/Partition.java` | `Gatherers.windowFixed` (24), `Math.ceilDiv` (18), `List.of`/`copyOf` |
| `threaded/.../MainAgent.java` | `Stream.toList()` (JPF cannot run it) replaced with `Collectors.toList()`; logging removed |

Only the **multithreaded (non-Executor)** version is currently verified this way. The task-based
version (`ExecutorService`/`invokeAll`) has no JPF harness yet, since JPF's support for
`ThreadPoolExecutor`/`FutureTask` is too limited to model it meaningfully.

## Setup (once)
    git clone https://github.com/javapathfinder/jpf-core.git && cd jpf-core
    ./gradlew buildJars          # with JDK 17 active
    export JPF_HOME=$PWD

## Run
    cd jpf
    ./build-jpf.sh               # any JDK >= 17
    JPF_HOME=... ./run-jpf.sh    # or: java -jar $JPF_HOME/build/RunJPF.jar ThreadedSim.jpf

| Config | What it checks |
|---|---|
| `ThreadedSim.jpf` | real threaded `MainAgent`, 3 bodies / 2 threads / 1 step: no deadlock, no race, result == sequential |
| `ThreadedSim-edge.jpf` | nThreads (4) > nBodies (3): `Partition` gives 3 chunks; a barrier sized 4 would deadlock |
| `RacySanity.jpf` | **must report an error**: barrier replaced by a no-op. Proves race detection works |

Change sizes via `target.args = nBodies,nThreads,nSteps` in the .jpf file. Keep them tiny
(2-4 bodies, 1-2 steps): JPF explores interleavings exhaustively.

## Reading results
- `no errors detected` on `ThreadedSim`/`ThreadedSim-edge` **and** an error on `RacySanity` = good.
- `deadlock` -> `DeadlockAnalyzer` prints which thread waits on what.
- `data race` -> `PreciseRaceDetector` names the field and both threads.
- This is exhaustive only for the tiny instance and for what JPF models; it is not a proof for 1000 bodies.

## If something goes wrong
- `Unsupported class file version`: JPF is running on, or classes were compiled for, a JDK > 17.
- Spurious races inside JDK classes: widen `race.exclude` in the .jpf file.