## N-Body simulation

### A brief analysis of the problem

The problem consists of understanding which parts of the proposed algorithm can be parallelized. To do this, it was necessary to analyze the algorithm. It was possible to divide the algorithm into 3 main parts, described below.

```
vt = 0;     /* virtual time */         
dt  = 0.01; /* time increment at each iteration */

initialize a set of bodies b (position, mass, velocity)

loop {
    
    // first part: velocity update
    For each body b[i]:
      compute total force exerted by other bodies b[j]
      compute the instant acceleration, given the total force and mass
      update body velocity, given the acceleration and the virtual time elapsed dt   
    //

    // second part: position update
    Update bodies positions, given the velocity and virtual time elapsed dt
    //
    
    // last part (present only in the GUI case): display on the GUI
    vt = vt + dt;
    Display current stage;  /* if visualisation is required */
    // 
}
```

**First part:** if the velocity computation is split across several processes (n processes ≤ n bodies), the operations can be executed concurrently. This holds as long as each process performing operations on the bodies waits before carrying out other operations. Since each process owns a specific body, it is the only one allowed to write to that body's acceleration and velocity fields, while other processes that use that body only read its mass and position. For this reason there are no race conditions, and it is not necessary to turn every single body into a monitor.

#### Clarification
It would be possible to make the computation of the total force on each body concurrent as well. After all, that function does the following:

```
total <- Vector2D(0, 0)

For each body b[i]:
    IF NOT (b equals other) THEN
        TRY
            total <- total + b.computeGForceBy(other)
        CATCH InfiniteForceException
            // coincident bodies: zero distance, skip this pair
        END TRY
```

Each iteration could in turn be made concurrent for the same reason as before; this choice was not made because, in practice, commercial PCs have between 6 and 12 cores. Creating additional sub-processes — specifically, if a process is assigned to each body, and each of those processes in turn spawns n-body sub-processes, the total would be n*n processes. Already with 4 processes this would mean 16 processes, which would not make full use of the processor.

**Second part:** applying the same approach as in the first part leads to the same observation. Here, each process only reads dt (a constant) and the velocity in order to update the position.

**Last part:** in all possible scenarios where a GUI is present, a single process must be responsible for updating vt and updating the view.

### A brief description of the adopted design

The design follows directly from the analysis above: each worker is given exclusive write-ownership of a fixed subset of bodies, while all workers may freely read every body's position and mass. This "owner writes, everyone reads" invariant removes the need for per-body locking or monitors, but it is only safe if the two phases of a simulation step never overlap across workers. If one worker started phase 2 (reading velocities to update positions) while another was still finishing phase 1 (writing velocities), or started computing phase 1 of the *next* step while someone else had not yet finished writing positions for the *current* one, the invariant would be violated and the simulation would read inconsistent state. The architecture is therefore organized around enforcing that ordering explicitly, rather than around protecting individual data fields.

**Partitioning.** The set of bodies is split once, upfront, into as many contiguous chunks as there are workers (threads or tasks). Each worker owns one chunk for the whole simulation: it always writes the same bodies' velocity and position fields, and only ever reads other workers' bodies. This static partitioning keeps the design simple and avoids any coordination overhead for work distribution.

**Why a barrier.** Because every worker must finish writing velocities for *all* its bodies before *any* worker can start updating positions (position update depends on the freshly computed velocity), and symmetrically every worker must finish writing positions before *any* worker can start the next step's force computation (force computation depends on every body's current position), each simulation step has two hard synchronization points. A barrier is the natural construct for this: it lets each worker proceed at its own pace within a phase, but blocks it from entering the next phase until every other worker has completed the previous one.

**FSP model** The FSP model is [here](main.lts).

**Multithreaded version.** Workers are long-lived platform threads, one per chunk, each running the full step loop (compute velocities → hit barrier → update positions → hit barrier → repeat). The barrier itself is a small hand-built monitor: a counter of arrivals guarded by `wait`/`notifyAll`, plus a generation counter so that it can be reused across all `nSteps` iterations.

**Task-based version.** Here the same two phases are expressed as two batches of tasks submitted to an `ExecutorService`, using `invokeAll`. Since `invokeAll` only returns once every submitted task has completed, it already provides the same join-before-proceeding guarantee a barrier would — so no separate barrier object is needed; the executor's own blocking semantics play that role implicitly.

**GUI version.** Same task-based workers as above; the only addition is a way to pause, resume, step, or stop the simulation from the Swing window. A `SimulationMonitor` is split into two interfaces: `SimulationCommands` (pause/resume/stop/doStep), used by the view, and `SimulationState` (isStopped/waitIfSuspended), used by `MainAgent`. Before each step the agent calls `waitIfSuspended()`, which blocks while paused and releases on `resume()` or for one iteration on `doStep()`; `stop()` lets the loop exit cleanly. Giving each side only the interface it needs keeps the view and the agent decoupled from each other, talking only through the shared monitor.

### Performance tests

The sequential version was very similar to both our mono threaded version. 

```
impl        threads  median (ms)     min (ms)    speedup
threaded          1       1610.6       1582.6      1.00x
threaded          2        825.4        821.4      1.95x
threaded          4        467.3        441.1      3.45x
threaded          8        449.9        442.8      3.58x
threaded         12        377.9        364.2      4.26x

tasked            1       1608.0       1601.1      1.00x
tasked            2        837.5        829.1      1.92x
tasked            4        521.4        470.2      3.08x
tasked            8        435.4        432.3      3.69x
tasked           12        439.2        422.7      3.66x
```

![Benchmark results](benchmark_chart.png)

### Verification of the program using model-checking

The multithreaded (non-Executor) version was verified with [Java PathFinder](https://github.com/javapathfinder/jpf-core), exercising the real `BarrierImpl` + `ComputeAgent` + `Partition` on tiny instances (2-4 bodies, 1-2 steps) so that JPF could explore every possible thread interleaving exhaustively rather than just a few lucky runs. Two properties of interest were checked: the absence of deadlocks (via `DeadlockAnalyzer`) and the absence of data races on the bodies' fields (via `PreciseRaceDetector`), together with JPF's default check for uncaught exceptions. Each run was also checked for a *functional* property: the final state reached under any interleaving must be bit-identical to a single-threaded sequential reference running the same algorithm, since per-body summation order never changes across versions.

Three configurations were run:

- **`ThreadedSim`** (3 bodies, 2 threads, 1 step): the normal case, nThreads < nBodies.
- **`ThreadedSim-edge`** (3 bodies, 4 threads, 1 step): an edge case where `nThreads` exceeds `nBodies`. Here `Partition` only produces 3 chunks, and the barrier must be sized from the actual number of chunks rather than from the requested thread count — sizing it from `nThreads` instead would make the fourth, non-existent participant's slot never arrive, deadlocking the other three forever.
- **`RacySanity`**: a negative control, where the barrier is swapped for a no-op implementation that does not block anyone. This is expected to, and does, produce a race, which confirms that the detector is actually active and that a clean result on the other two configurations is meaningful rather than a silent false negative.

All three runs matched expectations — no deadlock or race on the two real configurations, and a confirmed race on the sanity check — giving confidence that the two-barrier synchronization scheme is correctly implemented and that the "owner writes, everyone reads" invariant from the design actually holds at runtime, at least for the small instances JPF can exhaustively explore (this is not a proof of correctness at the scale of 1000 bodies, only for the modelled tiny instance).

```bash
=== ThreadedSim
    threaded OK 3,2,1
    elapsed time:       00:00:12
    states:             new=43341,visited=85037,backtracked=128378,end=2
    -> PASS (no errors detected)
=== ThreadedSim-edge
    threaded OK 3,4,1
    elapsed time:       00:08:07
    states:             new=1586065,visited=4667715,backtracked=6253780,end=2
    -> PASS (no errors detected)
=== RacySanity
    elapsed time:       00:00:00
    states:             new=436,visited=198,backtracked=436,end=2
    -> PASS (race detected, as expected)
```