package com.vinnyvangogh.groupshopping;

import java.util.ArrayList;
import java.util.List;

/**
 * The performance budgets: part of done, like a passing build.
 *
 * <p>Defaults (Board 2026-11-18): client thread under 1 ms average and 5 ms
 * maximum per tick per plugin; overlay under 0.5 ms at p95; an event-thread
 * stall over 100 ms is a warning. Override with system properties
 * ({@code -Dperf.clientAvgMs=2}), or Gradle properties on {@code run},
 * {@code runLowEnd} and {@code perfTest} ({@code -PperfClientAvgMs=2}).
 *
 * <p>{@code headroom} multiplies every limit. The CI harness uses a larger one
 * than a dev run, because a shared CI runner is slower and noisier than a
 * desk; the limits stay honest and the headroom is the stated allowance.
 */
final class PerfBudget
{
	static final double DEFAULT_CLIENT_AVG_MS = 1.0;
	static final double DEFAULT_CLIENT_MAX_MS = 5.0;
	static final double DEFAULT_OVERLAY_P95_MS = 0.5;
	static final long DEFAULT_EDT_STALL_MS = 100;

	final double clientAvgMs;
	final double clientMaxMs;
	final double overlayP95Ms;
	final long edtStallMs;
	final double headroom;

	PerfBudget(double clientAvgMs, double clientMaxMs, double overlayP95Ms, long edtStallMs, double headroom)
	{
		this.clientAvgMs = clientAvgMs;
		this.clientMaxMs = clientMaxMs;
		this.overlayP95Ms = overlayP95Ms;
		this.edtStallMs = edtStallMs;
		this.headroom = headroom;
	}

	static PerfBudget defaults()
	{
		return fromProperties(1.0);
	}

	/** Defaults with CI allowance: {@code -Dperf.headroom} wins, otherwise {@code ciHeadroom}. */
	static PerfBudget forCi()
	{
		return fromProperties(3.0);
	}

	private static PerfBudget fromProperties(double defaultHeadroom)
	{
		return new PerfBudget(
			number("perf.clientAvgMs", DEFAULT_CLIENT_AVG_MS),
			number("perf.clientMaxMs", DEFAULT_CLIENT_MAX_MS),
			number("perf.overlayP95Ms", DEFAULT_OVERLAY_P95_MS),
			(long) number("perf.edtStallMs", DEFAULT_EDT_STALL_MS),
			number("perf.headroom", defaultHeadroom));
	}

	private static double number(String property, double fallback)
	{
		String raw = System.getProperty(property);
		if (raw == null || raw.trim().isEmpty())
		{
			return fallback;
		}
		try
		{
			return Double.parseDouble(raw.trim());
		}
		catch (NumberFormatException e)
		{
			throw new IllegalArgumentException("-D" + property + " is not a number: " + raw);
		}
	}

	boolean isClientThread(String name)
	{
		return name.startsWith("tick.") || name.startsWith("event.");
	}

	boolean isOverlay(String name)
	{
		return name.startsWith("overlay.");
	}

	/** Every way {@code stats} breaks the budget for {@code name}; empty when within it. */
	List<String> breaches(String name, PerfStats.Snapshot stats)
	{
		List<String> out = new ArrayList<>();
		if (stats.count == 0)
		{
			return out;
		}
		if (isClientThread(name))
		{
			check(out, name, "avg", stats.avgMs(), clientAvgMs * headroom);
			check(out, name, "max", stats.maxMs(), clientMaxMs * headroom);
		}
		else if (isOverlay(name))
		{
			check(out, name, "p95", stats.p95Ms(), overlayP95Ms * headroom);
		}
		return out;
	}

	private static void check(List<String> out, String name, String what, double actualMs, double limitMs)
	{
		if (actualMs > limitMs)
		{
			out.add(String.format("%s %s %.3f ms > budget %.3f ms", name, what, actualMs, limitMs));
		}
	}
}
