package com.vinnyvangogh.groupshopping;

import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Collects what {@link PerfProbe} reports, plus what the monitor measures
 * itself (event-thread stalls, GC, allocation), under one set of names.
 */
final class PerfRecorder implements PerfProbe.Sink
{
	private final Map<String, PerfStats> timers = new ConcurrentHashMap<>();
	private final Map<String, AtomicLong> counters = new ConcurrentHashMap<>();
	private final Map<String, AtomicLong> peaks = new ConcurrentHashMap<>();

	@Override
	public void duration(String name, long nanos)
	{
		timers.computeIfAbsent(name, k -> new PerfStats()).add(nanos);
	}

	@Override
	public void count(String name, long delta)
	{
		counters.computeIfAbsent(name, k -> new AtomicLong()).addAndGet(delta);
	}

	@Override
	public void gauge(String name, long value)
	{
		peaks.computeIfAbsent(name, k -> new AtomicLong(Long.MIN_VALUE)).accumulateAndGet(value, Math::max);
	}

	Map<String, PerfStats.Snapshot> timers()
	{
		Map<String, PerfStats.Snapshot> out = new TreeMap<>();
		timers.forEach((name, stats) -> out.put(name, stats.snapshot()));
		return out;
	}

	Map<String, Long> counters()
	{
		Map<String, Long> out = new TreeMap<>();
		counters.forEach((name, n) -> out.put(name, n.get()));
		return out;
	}

	Map<String, Long> peakGauges()
	{
		Map<String, Long> out = new TreeMap<>();
		peaks.forEach((name, n) -> out.put(name, n.get()));
		return out;
	}

	/** Starts a new window. Counters and peaks restart too: a summary line covers one interval. */
	void reset()
	{
		timers.values().forEach(PerfStats::reset);
		counters.clear();
		peaks.clear();
	}
}
