package com.vinnyvangogh.groupshopping;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;

/**
 * GC pauses and per-thread allocation, as the change since the previous
 * sample: {@code gc.count}, {@code gc.pauseMs}, {@code alloc.client.kb},
 * {@code alloc.edt.kb}.
 *
 * <p>Allocation comes from {@code com.sun.management.ThreadMXBean}, which
 * every HotSpot JDK exports. On a JVM without it the allocation figures are
 * left out rather than guessed.
 */
@Slf4j
final class PerfGcSampler
{
	private final PerfProbe.Sink sink;
	private final List<GarbageCollectorMXBean> collectors = ManagementFactory.getGarbageCollectorMXBeans();
	private final ThreadMXBean threads = ManagementFactory.getThreadMXBean();
	private final Map<String, Long> allocatedBefore = new HashMap<>();
	private long lastCount;
	private long lastMillis;

	PerfGcSampler(PerfProbe.Sink sink)
	{
		this.sink = sink;
	}

	void sample()
	{
		try
		{
			sampleGc();
			sampleAllocation("alloc.client.kb", "Client");
			sampleAllocation("alloc.edt.kb", "AWT-EventQueue");
		}
		catch (RuntimeException e)
		{
			log.debug("gc sample failed", e);
		}
	}

	private void sampleGc()
	{
		long count = 0;
		long millis = 0;
		for (GarbageCollectorMXBean c : collectors)
		{
			count += Math.max(0, c.getCollectionCount());
			millis += Math.max(0, c.getCollectionTime());
		}
		sink.count("gc.count", count - lastCount);
		sink.count("gc.pauseMs", millis - lastMillis);
		lastCount = count;
		lastMillis = millis;
	}

	private void sampleAllocation(String name, String threadPrefix)
	{
		if (!(threads instanceof com.sun.management.ThreadMXBean))
		{
			return;
		}
		com.sun.management.ThreadMXBean sun = (com.sun.management.ThreadMXBean) threads;
		for (long id : threads.getAllThreadIds())
		{
			ThreadInfo info = threads.getThreadInfo(id);
			if (info == null || !info.getThreadName().startsWith(threadPrefix))
			{
				continue;
			}
			long now = sun.getThreadAllocatedBytes(id);
			Long before = allocatedBefore.put(name, now);
			if (before != null && now >= before)
			{
				sink.count(name, (now - before) / 1024);
			}
			return;
		}
	}
}
