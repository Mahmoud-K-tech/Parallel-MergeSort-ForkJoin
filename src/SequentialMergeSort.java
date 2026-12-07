/**
 * SequentialMergeSort.java
 *
 * Single-threaded, textbook top-down merge sort. This class is the
 * performance and correctness BASELINE that ParallelMergeSort is measured
 * against in the accompanying report.
 *
 * Design notes:
 *  - Uses one auxiliary buffer array allocated ONCE for the whole sort,
 *    rather than allocating a new array on every merge call. This avoids
 *    unnecessary garbage-collector pressure and keeps the sequential
 *    baseline as fast as reasonably possible -- a slow, unfair baseline
 *    would make the parallel version look better than it really is.
 *  - sortRange(...) and merge(...) are package-private (no access
 *    modifier) on purpose: ParallelMergeSort lives in the same default
 *    package and reuses these exact methods for its sequential base case
 *    and for the merge step. Sharing the code guarantees both
 *    implementations perform IDENTICAL work per element, so any timing
 *    difference we measure is due to parallel decomposition alone, not to
 *    two subtly different algorithms.
 */
public final class SequentialMergeSort {

    private SequentialMergeSort() {
        // Utility class: no instances.
    }

    /**
     * Sorts the given array in place, ascending order.
     */
    public static void sort(int[] array) {
        if (array == null || array.length < 2) {
            return;
        }
        int[] buffer = new int[array.length];
        sortRange(array, buffer, 0, array.length - 1);
    }

    /**
     * Recursively sorts array[lo..hi] (inclusive) using buffer as scratch
     * space. Classic divide-and-conquer: split, recurse on both halves,
     * merge the two sorted halves back together.
     */
    static void sortRange(int[] array, int[] buffer, int lo, int hi) {
        if (lo >= hi) {
            return; // 0 or 1 element: already sorted.
        }
        int mid = lo + (hi - lo) / 2; // avoids overflow vs. (lo+hi)/2
        sortRange(array, buffer, lo, mid);
        sortRange(array, buffer, mid + 1, hi);
        merge(array, buffer, lo, mid, hi);
    }

    /**
     * Merges the two adjacent sorted runs array[lo..mid] and
     * array[mid+1..hi] into a single sorted run array[lo..hi].
     */
    static void merge(int[] array, int[] buffer, int lo, int mid, int hi) {
        System.arraycopy(array, lo, buffer, lo, hi - lo + 1);

        int i = lo;      // cursor into left run (in buffer)
        int j = mid + 1; // cursor into right run (in buffer)
        int k = lo;      // write cursor into array

        while (i <= mid && j <= hi) {
            array[k++] = (buffer[i] <= buffer[j]) ? buffer[i++] : buffer[j++];
        }
        while (i <= mid) {
            array[k++] = buffer[i++];
        }
        while (j <= hi) {
            array[k++] = buffer[j++];
        }
    }
}
