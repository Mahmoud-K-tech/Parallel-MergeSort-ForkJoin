import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RecursiveAction;

/**
 * ParallelMergeSort.java
 *
 * Parallel merge sort built on java.util.concurrent's Fork/Join framework
 * (JSR-166, java.util.concurrent). This is the "parallel design" half of
 * the experiment described in the Performance Report.
 *
 * WHY FORK/JOIN FOR THIS PROBLEM
 * Merge sort is a textbook divide-and-conquer algorithm: a problem of size
 * n is split into independent subproblems of size n/2, each subproblem is
 * solved recursively, and the two results are combined (merged). This is
 * exactly the shape of computation the Fork/Join framework was designed
 * for (Doug Lea's original Fork/Join paper uses divide-and-conquer sorts
 * and array operations as the canonical motivating examples).
 *
 * THREAD COMMUNICATION AND SYNCHRONIZATION MODEL
 *  - A ForkJoinPool maintains a small, fixed pool of worker threads
 *    (by default: one per available CPU core, Runtime.availableProcessors()).
 *  - Each worker thread owns a double-ended queue (deque) of tasks.
 *    A worker pushes new tasks (fork()) onto the HEAD of its own deque and
 *    pops from the head when looking for its next task (LIFO, good cache
 *    locality for the thread that created the task).
 *  - When a worker's own deque is empty, it "steals" a task from the TAIL
 *    of another (busy) worker's deque instead of going idle. This is the
 *    "work-stealing" scheduling algorithm, and it is what lets Fork/Join
 *    load-balance irregular / recursive workloads automatically -- no
 *    thread ever has to be manually assigned work.
 *  - fork() is the "send half the work to be picked up by someone else"
 *    signal: it does not block, it just makes the subtask visible for
 *    stealing.
 *  - join() is the synchronization barrier: it blocks the calling task
 *    until the forked subtask has completed, and -- critically -- while
 *    blocked, the calling worker thread does NOT sit idle. It participates
 *    in running other queued/stealable tasks (compensation), which is why
 *    Fork/Join scales far better than naively creating and join()-ing raw
 *    java.lang.Thread objects for the same recursive workload.
 *  - There is no explicit lock, no wait()/notify(), and no shared mutable
 *    state between sibling tasks: the array is partitioned into disjoint
 *    [lo, hi] index ranges before any task starts, so two tasks never
 *    write to the same array slot at the same time. Correctness therefore
 *    comes from the recursive DECOMPOSITION itself, not from explicit
 *    synchronization primitives -- this is the central design idea behind
 *    "parallel design" as opposed to "concurrent design with shared state".
 *
 * TUNING: THE SEQUENTIAL CUTOFF
 * Forking a task has real overhead (object allocation, queue push,
 * potential thread wake-up). If we forked all the way down to arrays of
 * size 1, that overhead would dwarf the O(1) work being done per task and
 * the parallel version would be slower than the sequential one. The
 * standard fix, used here, is a SEQUENTIAL_THRESHOLD: once a subrange is
 * smaller than the threshold, the task stops forking and just calls the
 * plain sequential algorithm (SequentialMergeSort.sortRange) directly.
 * This is the same "coarsening" strategy used in java.util.Arrays
 * .parallelSort's own implementation.
 */
public final class ParallelMergeSort {

    /**
     * Below this many elements, a task sorts sequentially instead of
     * forking further. Value chosen empirically (see Performance Report,
     * Section 5) as a balance between parallelism and fork/join overhead.
     */
    private static final int SEQUENTIAL_THRESHOLD = 8_000;

    private ParallelMergeSort() {
        // Utility class: no instances.
    }

    /** Sorts using the JVM-wide common ForkJoinPool. */
    public static void sort(int[] array) {
        sort(array, ForkJoinPool.commonPool());
    }

    /** Sorts using a caller-supplied pool (used by the benchmark to control parallelism). */
    public static void sort(int[] array, ForkJoinPool pool) {
        if (array == null || array.length < 2) {
            return;
        }
        int[] buffer = new int[array.length];
        // pool.invoke(...) submits the root task and blocks the CALLING
        // thread (e.g. main) until the entire sort tree has completed.
        pool.invoke(new SortTask(array, buffer, 0, array.length - 1));
    }

    /**
     * A RecursiveAction represents "do work, return nothing" -- appropriate
     * here since we sort in place. (RecursiveTask<V> would be used instead
     * if each subtask needed to return a value, e.g. a parallel sum.)
     */
    private static final class SortTask extends RecursiveAction {
        private final int[] array;
        private final int[] buffer;
        private final int lo;
        private final int hi;

        SortTask(int[] array, int[] buffer, int lo, int hi) {
            this.array = array;
            this.buffer = buffer;
            this.lo = lo;
            this.hi = hi;
        }

        @Override
        protected void compute() {
            if (hi - lo < SEQUENTIAL_THRESHOLD) {
                // Base case: small enough that forking would cost more than
                // it saves. Reuse the exact sequential routine so the two
                // algorithms are provably doing identical work per element.
                SequentialMergeSort.sortRange(array, buffer, lo, hi);
                return;
            }

            int mid = lo + (hi - lo) / 2;
            SortTask leftTask = new SortTask(array, buffer, lo, mid);
            SortTask rightTask = new SortTask(array, buffer, mid + 1, hi);

            // fork(): hand the LEFT half off to be run by another worker
            // thread (or stolen later). This call returns immediately.
            leftTask.fork();

            // Compute the RIGHT half on the current thread instead of also
            // forking it. This is a standard Fork/Join idiom: forking only
            // one of the two children and directly computing the other
            // halves the number of tasks created (and thus the fork/join
            // bookkeeping overhead) without reducing available parallelism.
            rightTask.compute();

            // join(): synchronization point. Blocks until leftTask is done;
            // while "blocked", this worker thread helps execute other
            // pending tasks from the pool instead of idling.
            leftTask.join();

            // Both halves are now fully sorted and neither task is still
            // writing to the array -- safe to merge without any lock.
            SequentialMergeSort.merge(array, buffer, lo, mid, hi);
        }
    }
}
