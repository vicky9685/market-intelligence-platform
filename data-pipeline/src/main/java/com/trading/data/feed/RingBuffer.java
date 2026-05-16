package com.trading.data.feed;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Consumer;

/**
 * Thread-safe, lock-minimized Ring Buffer (Circular Buffer) for OHLCV market data.
 *
 * Design Pattern: Circular Buffer / Ring Buffer — O(1) push, O(1) tail read.
 * Used to maintain the last N candles per instrument for indicator computation.
 *
 * Key properties:
 *  - Fixed memory footprint regardless of data age
 *  - O(1) append and random access
 *  - Thread-safe: concurrent reads via ReentrantReadWriteLock
 *  - Supports snapshot copying for indicator computation without locking
 *  - Java 21: Parameterized with T, used primarily as RingBuffer<OHLCV>
 *
 * Data structure: array-backed circular buffer with head/tail pointers.
 *
 * Memory layout:
 *   [ ... | 5 | 6 | 7 | HEAD | 1 | 2 | 3 | 4 | ... ]
 *                          ↑ oldest            ↑ newest → wraps around
 *
 * @param <T> Element type (typically OHLCV, MarketData, or BigDecimal)
 */
public final class RingBuffer<T> implements Iterable<T> {

    private final Object[] buffer;
    private final int capacity;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    // write index (next slot to write into)
    private int writeIdx = 0;
    // how many elements have been written (capped at capacity once full)
    private int size     = 0;

    public RingBuffer(int capacity) {
        if (capacity <= 0)
            throw new IllegalArgumentException("RingBuffer capacity must be positive: " + capacity);
        this.capacity = capacity;
        this.buffer   = new Object[capacity];
    }

    // ── Write ─────────────────────────────────────────────────────────────────

    /**
     * Append an element. O(1). Overwrites oldest element when full.
     */
    public void push(T element) {
        lock.writeLock().lock();
        try {
            buffer[writeIdx] = element;
            writeIdx = (writeIdx + 1) % capacity;
            if (size < capacity) size++;
        } finally {
            lock.writeLock().unlock();
        }
    }

    // ── Read ──────────────────────────────────────────────────────────────────

    /**
     * Get element at logical index (0 = oldest, size-1 = newest). O(1).
     */
    @SuppressWarnings("unchecked")
    public T get(int logicalIndex) {
        lock.readLock().lock();
        try {
            if (logicalIndex < 0 || logicalIndex >= size)
                throw new IndexOutOfBoundsException("Index " + logicalIndex + " out of bounds [0, " + size + ")");
            int physicalIdx = toPhysicalIndex(logicalIndex);
            return (T) buffer[physicalIdx];
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Get the latest (newest) element. O(1).
     */
    public T latest() {
        lock.readLock().lock();
        try {
            if (size == 0) throw new NoSuchElementException("RingBuffer is empty");
            return get(size - 1);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Get the oldest element. O(1).
     */
    public T oldest() {
        lock.readLock().lock();
        try {
            if (size == 0) throw new NoSuchElementException("RingBuffer is empty");
            return get(0);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Get the last N elements as an immutable snapshot list. O(N).
     * Safe to use after releasing the lock (snapshot is decoupled).
     */
    public List<T> lastN(int n) {
        lock.readLock().lock();
        try {
            int count = Math.min(n, size);
            List<T> result = new ArrayList<>(count);
            for (int i = size - count; i < size; i++) {
                result.add(get(i));
            }
            return List.copyOf(result);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Snapshot the entire buffer as a list, oldest-to-newest. O(N).
     */
    public List<T> snapshot() {
        return lastN(capacity);
    }

    // ── State queries ─────────────────────────────────────────────────────────

    public int size() {
        lock.readLock().lock();
        try { return size; } finally { lock.readLock().unlock(); }
    }

    public int capacity() { return capacity; }

    public boolean isEmpty() { return size() == 0; }

    public boolean isFull()  { return size() == capacity; }

    // ── Bulk operations ───────────────────────────────────────────────────────

    /**
     * Apply a consumer to each element from oldest to newest (read-locked).
     */
    public void forEach(Consumer<? super T> action) {
        lock.readLock().lock();
        try {
            for (int i = 0; i < size; i++) action.accept(get(i));
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Compute a rolling statistic over the last N elements.
     * Uses a snapshot to avoid holding the lock during computation.
     */
    public double computeRolling(int window, java.util.function.ToDoubleFunction<T> extractor,
                                  RollingStatistic statistic) {
        List<T> snap = lastN(window);
        if (snap.isEmpty()) return 0;
        double[] values = snap.stream().mapToDouble(extractor).toArray();
        return switch (statistic) {
            case SUM     -> java.util.Arrays.stream(values).sum();
            case AVERAGE -> java.util.Arrays.stream(values).average().orElse(0);
            case MIN     -> java.util.Arrays.stream(values).min().orElse(0);
            case MAX     -> java.util.Arrays.stream(values).max().orElse(0);
            case STD_DEV -> {
                double avg = java.util.Arrays.stream(values).average().orElse(0);
                double variance = java.util.Arrays.stream(values)
                        .map(v -> Math.pow(v - avg, 2)).average().orElse(0);
                yield Math.sqrt(variance);
            }
        };
    }

    public enum RollingStatistic { SUM, AVERAGE, MIN, MAX, STD_DEV }

    // ── Iterator ─────────────────────────────────────────────────────────────

    @Override
    public Iterator<T> iterator() {
        // Iterator over snapshot — no lock held during iteration
        List<T> snap = snapshot();
        return snap.iterator();
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    /**
     * Convert logical index (0 = oldest) to physical array index.
     * When buffer is full: oldest is at writeIdx; newest is at writeIdx-1.
     */
    private int toPhysicalIndex(int logicalIndex) {
        if (size < capacity) {
            return logicalIndex;
        }
        // Full buffer — oldest is at writeIdx
        return (writeIdx + logicalIndex) % capacity;
    }

    @Override
    public String toString() {
        return "RingBuffer{capacity=" + capacity + ", size=" + size() + ", latest=" +
                (isEmpty() ? "empty" : latest()) + "}";
    }
}
