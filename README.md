# Parallel Merge Sort with Java Fork/Join

A Java implementation and benchmark of Merge Sort parallelized with the `ForkJoinPool` /
`RecursiveAction` framework, compared against a plain sequential baseline.

## What's inside

- `src/SequentialMergeSort.java` — baseline, single-threaded merge sort.
- `src/ParallelMergeSort.java` — Fork/Join implementation that recursively splits the array
  into subtasks once a size threshold is reached, sorting subtasks in parallel and merging
  the results.
- `src/Benchmark.java` — measurement harness: runs both implementations across several
  array sizes, records best/average timings, computes speedup, and also measures speedup
  as a function of the Fork/Join pool's thread count.
- `results/benchmark_results.csv` — timing results by array size (sequential vs. parallel).
- `results/poolsize_results.csv` — speedup as the worker-thread pool size increases.

## Build & run

Requires a JDK (11+).

```bash
cd src
javac *.java
java Benchmark
```

This prints a timing table to the console and (re)writes `benchmark_results.csv` in the
current directory. A second experiment measures speedup vs. pool size for a fixed array
size.

## Notes on results

Parallel speedup depends entirely on the number of CPU cores available at run time —
on a single-core machine a Fork/Join pool cannot show real parallel speedup (this is
expected behavior from Amdahl's Law, not a bug). The included `results/` CSVs were
produced on a 2-core sandbox and already show the expected trend: speedup grows with
both array size and available pool threads. Re-running on a machine with more cores
will show a larger speedup.

## Tech

Java 11+, `java.util.concurrent` (Fork/Join framework). No external dependencies.
