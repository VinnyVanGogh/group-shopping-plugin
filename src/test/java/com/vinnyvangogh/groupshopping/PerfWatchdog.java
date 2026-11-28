package com.vinnyvangogh.groupshopping;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;

/**
 * Says what a thread is stuck inside. Generalised from Quest Route's
 * {@code EdtWatchdog}, which is how its tab-switch stall was pinned on AWT's
 * component-mixing pass rather than on a layout.
 *
 * <p>A ping is posted to the watched thread every {@link #PING_MILLIS}; when
 * one goes unanswered past the stall limit, the thread's stack is logged where
 * it currently is, once per stall. The top frame is the answer.
 *
 * <p>One instance watches the event thread, another can watch the client
 * thread. It runs on a scheduler it is given, so {@link #stop()} ends it: a
 * hand-rolled daemon loop cannot be cancelled and leaks one poller per toggle.
 */
@Slf4j
final class PerfWatchdog
{
	static final long PING_MILLIS = 50;
	private static final int STACK_DEPTH = 40;

	private final String label;
	private final String threadNamePrefix;
	private final Consumer<Runnable> poster;
	private final long stallMillis;
	private final PerfProbe.Sink recorder;
	private final ScheduledExecutorService scheduler;
	private final ThreadMXBean threads = ManagementFactory.getThreadMXBean();

	private ScheduledFuture<?> sampling;
	private volatile long lastAnswered = System.currentTimeMillis();
	private boolean reportedThisStall;

	/**
	 * @param label            "edt" or "client": the probe name is {@code <label>.stall}
	 * @param threadNamePrefix how to find the watched thread, for the stack
	 * @param poster           runs a task on the watched thread, e.g. {@code SwingUtilities::invokeLater}
	 */
	PerfWatchdog(String label, String threadNamePrefix, Consumer<Runnable> poster, long stallMillis,
		PerfProbe.Sink recorder, ScheduledExecutorService scheduler)
	{
		this.label = label;
		this.threadNamePrefix = threadNamePrefix;
		this.poster = poster;
		this.stallMillis = stallMillis;
		this.recorder = recorder;
		this.scheduler = scheduler;
	}

	/** Safe to call twice. */
	void start()
	{
		if (sampling == null)
		{
			lastAnswered = System.currentTimeMillis();
			sampling = scheduler.scheduleWithFixedDelay(this::sample, PING_MILLIS, PING_MILLIS, TimeUnit.MILLISECONDS);
		}
	}

	/** Safe when never started. */
	void stop()
	{
		if (sampling != null)
		{
			sampling.cancel(false);
			sampling = null;
		}
	}

	/** Nothing here may throw: a scheduled task that throws is silently cancelled. */
	private void sample()
	{
		try
		{
			poster.accept(() -> lastAnswered = System.currentTimeMillis());
			long stalledFor = System.currentTimeMillis() - lastAnswered;
			if (stalledFor < stallMillis)
			{
				reportedThisStall = false;
				return;
			}
			if (!reportedThisStall)
			{
				reportedThisStall = true;
				recorder.duration(label + ".stall", TimeUnit.MILLISECONDS.toNanos(stalledFor));
				log.warn("{}", describe(stalledFor));
			}
		}
		catch (RuntimeException e)
		{
			log.debug("{} watchdog sample failed", label, e);
		}
	}

	private String describe(long stalledFor)
	{
		StringBuilder out = new StringBuilder(PerfReport.SLUG).append(" perf: ").append(label)
			.append(" stalled ").append(stalledFor).append("ms");
		ThreadInfo info = find();
		if (info == null)
		{
			return out.append(", thread not found").toString();
		}
		out.append(" in state ").append(info.getThreadState()).append('\n');
		for (StackTraceElement frame : info.getStackTrace())
		{
			out.append("    at ").append(frame).append('\n');
		}
		return out.toString();
	}

	private ThreadInfo find()
	{
		for (long id : threads.getAllThreadIds())
		{
			ThreadInfo candidate = threads.getThreadInfo(id, STACK_DEPTH);
			if (candidate != null && candidate.getThreadName().startsWith(threadNamePrefix))
			{
				return candidate;
			}
		}
		return null;
	}
}
