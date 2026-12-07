import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ForkJoinPool;

/**
 * Benchmark.java
 *
 * Measurement harness for the Sequential vs. Fork/Join Parallel merge
 * sort comparison described in the Performance Report (Section 5,
 * "Performance Measurement & Analysis").
 *
 * Methodology:
 *  1. For each input size, generate ONE random array (fixed seed, so the
 *     experiment is reproducible) and reuse independent COPIES of it for
 *     every trial, so both algorithms sort identical data.
 *  2. Run several warm-up iterations first and discard their timings.
 *     The JVM's JIT compiler optimizes "hot" code after it has run a
 *     number of times; without a warm-up, the first few timed iterations
 *     would unfairly include interpretation/compilation overhead.
 *  3. Time each sort with System.nanoTime() (monotonic, high-resolution --
 *     unlike System.currentTimeMillis(), it is not affected by wall-clock
 *     adjustments and is the correct tool for measuring elapsed duration).
 *  4. Run MEASURED_TRIALS timed trials per size and report both the best
 *     (least noise from OS scheduling / GC pauses) and the average.
 *  5. Verify correctness of every sorted result against java.util.Arrays
 *     .sort's output before trusting any timing from that run.
 *  6. Write a CSV of the results for use in the report's chart.
 */
public class Benchmark {

    private static final int WARMUP_TRIALS = 3;
    private static final int MEASURED_TRIALS = 5;
    private static final long RANDOM_SEED = 42L;

    public static void main(String[] args) throws IOException {
        int[] sizes = {100_000, 1_000_000, 5_000_000, 20_000_000};

        printEnvironment();

        System.out.println();
        System.out.printf(Locale.US, "%-12s %-16s %-16s %-16s %-16s %-10s%n",
                "N", "Seq best(ms)", "Seq avg(ms)", "Par best(ms)", "Par avg(ms)", "Speedup(best)");
        System.out.println("-".repeat(92));

        StringBuilder csv = new StringBuilder();
        csv.append("N,seq_best_ms,seq_avg_ms,par_best_ms,par_avg_ms,speedup_best,speedup_avg\n");

        for (int n : sizes) {
            Result result = benchmarkSize(n);
            System.out.printf(Locale.US, "%-12d %-16.3f %-16.3f %-16.3f %-16.3f %-10.2fx%n",
                    n, result.seqBestMs, result.seqAvgMs, result.parBestMs, result.parAvgMs,
                    result.seqBestMs / result.parBestMs);

            csv.append(String.format(Locale.US, "%d,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f%n",
                    n, result.seqBestMs, result.seqAvgMs, result.parBestMs, result.parAvgMs,
                    result.seqBestMs / result.parBestMs, result.seqAvgMs / result.parAvgMs));
        }

        try (PrintWriter out = new PrintWriter(new FileWriter("benchmark_results.csv"))) {
            out.print(csv);
        }
        System.out.println();
        System.out.println("Results written to benchmark_results.csv");

        runPoolSizeExperiment(20_000_000);
    }

    private static void printEnvironment() {
        Runtime rt = Runtime.getRuntime();
        System.out.println("=== Test Environment ===");
        System.out.println("Java version:        " + System.getProperty("java.version"));
        System.out.println("JVM:                 " + System.getProperty("java.vm.name"));
        System.out.println("OS:                  " + System.getProperty("os.name") + " " + System.getProperty("os.arch"));
        System.out.println("Available processors: " + rt.availableProcessors());
        System.out.println("ForkJoinPool.commonPool() parallelism: " + ForkJoinPool.commonPool().getParallelism());
        System.out.println("Max heap (MB):        " + (rt.maxMemory() / (1024 * 1024)));
    }

    private static Result benchmarkSize(int n) {
        int[] source = randomArray(n, RANDOM_SEED);
        int[] expected = Arrays.copyOf(source, source.length);
        Arrays.sort(expected); // ground truth for correctness checks

        // ---- Warm-up (JIT), timings discarded ----
        for (int t = 0; t < WARMUP_TRIALS; t++) {
            SequentialMergeSort.sort(Arrays.copyOf(source, source.length));
            ParallelMergeSort.sort(Arrays.copyOf(source, source.length));
        }

        // ---- Measured trials: Sequential ----
        double seqBest = Double.MAX_VALUE;
        double seqTotal = 0;
        for (int t = 0; t < MEASURED_TRIALS; t++) {
            int[] copy = Arrays.copyOf(source, source.length);
            long start = System.nanoTime();
            SequentialMergeSort.sort(copy);
            long elapsed = System.nanoTime() - start;
            if (!Arrays.equals(copy, expected)) {
                throw new IllegalStateException("Sequential sort produced an incorrect result for N=" + n);
            }
            double ms = elapsed / 1_000_000.0;
            seqBest = Math.min(seqBest, ms);
            seqTotal += ms;
        }

        // ---- Measured trials: Parallel ----
        double parBest = Double.MAX_VALUE;
        double parTotal = 0;
        for (int t = 0; t < MEASURED_TRIALS; t++) {
            int[] copy = Arrays.copyOf(source, source.length);
            long start = System.nanoTime();
            ParallelMergeSort.sort(copy);
            long elapsed = System.nanoTime() - start;
            if (!Arrays.equals(copy, expected)) {
                throw new IllegalStateException("Parallel sort produced an incorrect result for N=" + n);
            }
            double ms = elapsed / 1_000_000.0;
            parBest = Math.min(parBest, ms);
            parTotal += ms;
        }

        return new Result(seqBest, seqTotal / MEASURED_TRIALS, parBest, parTotal / MEASURED_TRIALS);
    }

    /**
     * Secondary experiment: hold N fixed and vary the ForkJoinPool's
     * parallelism level explicitly. This isolates the effect of the
     * NUMBER OF WORKER THREADS from everything else, which is useful for
     * discussing how measured speedup depends on the number of physical
     * cores actually available on the machine running the benchmark.
     */
    private static void runPoolSizeExperiment(int n) throws IOException {
        System.out.println();
        System.out.println("=== Secondary experiment: speedup vs. explicit pool parallelism (N=" + n + ") ===");
        int[] source = randomArray(n, RANDOM_SEED);
        int[] expected = Arrays.copyOf(source, source.length);
        Arrays.sort(expected);

        int maxLevel = Math.max(8, Runtime.getRuntime().availableProcessors() * 2);
        java.util.LinkedHashSet<Integer> levelSet = new java.util.LinkedHashSet<>(java.util.List.of(1, 2, 4, maxLevel));
        int[] levels = levelSet.stream().mapToInt(Integer::intValue).toArray();

        System.out.printf(Locale.US, "%-14s %-16s %-10s%n", "Pool size", "Best time(ms)", "Speedup");
        System.out.println("-".repeat(42));

        StringBuilder csv = new StringBuilder("pool_size,best_ms,speedup\n");
        double baseline = -1;

        for (int level : levels) {
            ForkJoinPool pool = new ForkJoinPool(level);
            try {
                double best = Double.MAX_VALUE;
                for (int t = 0; t < WARMUP_TRIALS; t++) {
                    ParallelMergeSort.sort(Arrays.copyOf(source, source.length), pool);
                }
                for (int t = 0; t < MEASURED_TRIALS; t++) {
                    int[] copy = Arrays.copyOf(source, source.length);
                    long start = System.nanoTime();
                    ParallelMergeSort.sort(copy, pool);
                    long elapsed = System.nanoTime() - start;
                    if (!Arrays.equals(copy, expected)) {
                        throw new IllegalStateException("Incorrect result at pool size " + level);
                    }
                    best = Math.min(best, elapsed / 1_000_000.0);
                }
                if (baseline < 0) baseline = best;
                System.out.printf(Locale.US, "%-14d %-16.3f %-10.2fx%n", level, best, baseline / best);
                csv.append(String.format(Locale.US, "%d,%.3f,%.3f%n", level, best, baseline / best));
            } finally {
                pool.shutdown();
            }
        }

        try (PrintWriter out = new PrintWriter(new FileWriter("poolsize_results.csv"))) {
            out.print(csv);
        }
    }

    private static int[] randomArray(int n, long seed) {
        Random rnd = new Random(seed);
        int[] arr = new int[n];
        for (int i = 0; i < n; i++) {
            arr[i] = rnd.nextInt();
        }
        return arr;
    }

    private static final class Result {
        final double seqBestMs, seqAvgMs, parBestMs, parAvgMs;

        Result(double seqBestMs, double seqAvgMs, double parBestMs, double parAvgMs) {
            this.seqBestMs = seqBestMs;
            this.seqAvgMs = seqAvgMs;
            this.parBestMs = parBestMs;
            this.parAvgMs = parAvgMs;
        }
    }
}
