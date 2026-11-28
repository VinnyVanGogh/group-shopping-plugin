package com.vinnyvangogh.groupshopping;

/**
 * The only performance-monitoring code that ships in a Plugin Hub build, and it
 * does nothing there.
 *
 * <p>Wrap the work worth timing; the dev-run monitor (src/test, never packaged
 * by the Hub) installs a {@link Sink} when it starts. With no sink installed
 * every call is one volatile read and a return: no clock read, no allocation,
 * no logging, no thread.
 *
 * <pre>
 * long t = PerfProbe.start();
 * try { rebuildSnapshot(); } finally { PerfProbe.end("tick.snapshot", t); }
 * </pre>
 *
 * <p>Names carry the budget: {@code tick.*} and {@code event.*} are client
 * thread work (budget: average and maximum per tick), {@code overlay.*} is
 * per-frame render (budget: p95). {@code panel.*} are counters (rebuilds),
 * {@code queue.*} are gauges (executor queue depth). Anything else is reported
 * but has no budget unless the test names one.
 *
 * <p>No reflection, no files, no threads: nothing here can fail a Hub review.
 */
public final class PerfProbe
{
	/** Receives measurements. Implemented by the dev-run monitor and the CI harness. */
	public interface Sink
	{
		void duration(String name, long nanos);

		void count(String name, long delta);

		void gauge(String name, long value);
	}

	private static volatile Sink sink;

	private PerfProbe()
	{
	}

	/** Dev monitor / test harness only. Never call from main code. */
	public static void install(Sink s)
	{
		sink = s;
	}

	/** Removes the sink; calls go back to being no-ops. */
	public static void uninstall()
	{
		sink = null;
	}

	/** Whether anything is listening. Guard expensive argument building with this. */
	public static boolean active()
	{
		return sink != null;
	}

	/** Returns a start stamp for {@link #end}; 0 when nothing is listening. */
	public static long start()
	{
		return sink == null ? 0L : System.nanoTime();
	}

	/** Records the time since {@code startStamp}. Safe with the 0 that {@link #start} returns. */
	public static void end(String name, long startStamp)
	{
		Sink s = sink;
		if (s != null && startStamp != 0L)
		{
			s.duration(name, System.nanoTime() - startStamp);
		}
	}

	/** Counts one occurrence, for example a panel rebuild. */
	public static void count(String name)
	{
		count(name, 1);
	}

	public static void count(String name, long delta)
	{
		Sink s = sink;
		if (s != null)
		{
			s.count(name, delta);
		}
	}

	/** Records a level, for example an executor's queue depth. The monitor keeps the peak. */
	public static void gauge(String name, long value)
	{
		Sink s = sink;
		if (s != null)
		{
			s.gauge(name, value);
		}
	}
}
