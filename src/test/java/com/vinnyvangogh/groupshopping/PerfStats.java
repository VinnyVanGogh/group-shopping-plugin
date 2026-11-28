package com.vinnyvangogh.groupshopping;

import java.util.Arrays;

/**
 * Running figures for one probe name: count, total, max, and p50/p95 over the
 * most recent {@link #WINDOW} samples. Thread-safe by being synchronized; the
 * probes are cheap enough that contention is not the cost being measured.
 */
final class PerfStats
{
	static final int WINDOW = 2048;

	private final long[] ring = new long[WINDOW];
	private int filled;
	private int next;
	private long count;
	private long totalNanos;
	private long maxNanos;

	synchronized void add(long nanos)
	{
		ring[next] = nanos;
		next = (next + 1) % WINDOW;
		filled = Math.min(filled + 1, WINDOW);
		count++;
		totalNanos += nanos;
		maxNanos = Math.max(maxNanos, nanos);
	}

	synchronized Snapshot snapshot()
	{
		long[] sorted = Arrays.copyOf(ring, filled);
		Arrays.sort(sorted);
		return new Snapshot(count, totalNanos, maxNanos, percentile(sorted, 0.50), percentile(sorted, 0.95));
	}

	/** Zeroes the figures; the monitor does this after each summary line so a minute is a minute. */
	synchronized void reset()
	{
		filled = 0;
		next = 0;
		count = 0;
		totalNanos = 0;
		maxNanos = 0;
	}

	static long percentile(long[] sorted, double p)
	{
		if (sorted.length == 0)
		{
			return 0;
		}
		int index = (int) Math.ceil(p * sorted.length) - 1;
		return sorted[Math.max(0, Math.min(sorted.length - 1, index))];
	}

	/** An immutable copy, so a report never reads a window that is still moving. */
	static final class Snapshot
	{
		final long count;
		final long totalNanos;
		final long maxNanos;
		final long p50Nanos;
		final long p95Nanos;

		Snapshot(long count, long totalNanos, long maxNanos, long p50Nanos, long p95Nanos)
		{
			this.count = count;
			this.totalNanos = totalNanos;
			this.maxNanos = maxNanos;
			this.p50Nanos = p50Nanos;
			this.p95Nanos = p95Nanos;
		}

		double avgMs()
		{
			return count == 0 ? 0 : totalNanos / (double) count / 1e6;
		}

		double maxMs()
		{
			return maxNanos / 1e6;
		}

		double p50Ms()
		{
			return p50Nanos / 1e6;
		}

		double p95Ms()
		{
			return p95Nanos / 1e6;
		}
	}
}
