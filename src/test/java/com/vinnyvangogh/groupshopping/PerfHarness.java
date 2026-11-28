package com.vinnyvangogh.groupshopping;

import static org.junit.Assert.assertTrue;

import java.nio.file.Path;
import java.util.List;
import org.junit.After;
import org.junit.Before;

/**
 * Base class for CI performance tests: drive a plugin's heaviest path with
 * realistic fixture data and fail when a budget is exceeded.
 *
 * <pre>
 * public class BankViewsPerfTest extends PerfHarness
 * {
 *     &#64;Test
 *     public void thousandItemBank()
 *     {
 *         Bank bank = Fixtures.bank(1500);
 *         measure("tick.bank-index", 200, () -> index.rebuild(bank));
 *         measure("overlay.bank", 500, () -> overlay.render(g));
 *     }
 * }
 * </pre>
 *
 * <p>{@link #measure} warms up, times {@code iterations} runs through the same
 * {@link PerfProbe} the plugin uses, and a failed test names every breach.
 * The names choose the budget ({@code tick.*}/{@code event.*} client thread,
 * {@code overlay.*} p95); {@code PerfBudget.forCi()} applies 3x headroom for a
 * shared runner, so a 1 ms budget fails at 3 ms. Tighten with
 * {@code -Dperf.headroom=1} on a quiet machine.
 *
 * <p>Code under test that already calls {@link PerfProbe} reports through the
 * recorder too, so a heavy method is measured at the same names in CI and in a
 * live client. Results are saved as {@code .perf/ci-<class>.json} for
 * {@code ./gradlew perfReport}.
 *
 * <p>Fixture data must be made up: no real account names (LESSONS.md 7).
 */
public abstract class PerfHarness
{
	/** Iterations thrown away first so JIT compilation is not what gets measured. */
	protected static final int WARMUP = 50;

	private final PerfRecorder recorder = new PerfRecorder();
	private final PerfBudget budget = PerfBudget.forCi();

	@Before
	public void installProbe()
	{
		PerfProbe.install(recorder);
	}

	@After
	public void checkBudgetsAndSave()
	{
		PerfProbe.uninstall();
		Path saved = PerfReport.save("ci-" + getClass().getSimpleName(), "ci", recorder, budget);
		List<String> breaches = PerfReport.breaches(recorder, budget);
		assertTrue("performance budget exceeded (report: " + saved + "):\n  " + String.join("\n  ", breaches),
			breaches.isEmpty());
	}

	/** Runs {@code work} {@code iterations} times, recording each under {@code name}. */
	protected void measure(String name, int iterations, Runnable work)
	{
		for (int i = 0; i < WARMUP; i++)
		{
			work.run();
		}
		for (int i = 0; i < iterations; i++)
		{
			long t = PerfProbe.start();
			work.run();
			PerfProbe.end(name, t);
		}
	}

	/** The recorder, for asserting on a counter such as {@code panel.rebuild}. */
	protected PerfRecorder recorder()
	{
		return recorder;
	}
}
