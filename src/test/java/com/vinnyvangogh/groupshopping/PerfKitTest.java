package com.vinnyvangogh.groupshopping;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Test;

/**
 * Tests the perf kit itself, so a budget that never fires cannot pass for a
 * budget that holds. Adversarial cases first: an exceeded budget must fail, a
 * stalled thread must be reported, and an uninstalled probe must cost nothing.
 */
public class PerfKitTest
{
	@After
	public void uninstall()
	{
		PerfProbe.uninstall();
	}

	@Test
	public void aSlowTickBreachesTheClientBudget()
	{
		PerfRecorder recorder = new PerfRecorder();
		recorder.duration("tick.snapshot", TimeUnit.MILLISECONDS.toNanos(9));
		List<String> breaches = PerfReport.breaches(recorder, PerfBudget.defaults());
		assertTrue(breaches.toString(), breaches.stream().anyMatch(b -> b.contains("tick.snapshot max")));
		assertTrue(breaches.toString(), breaches.stream().anyMatch(b -> b.contains("tick.snapshot avg")));
	}

	@Test
	public void aSlowOverlayFrameBreachesTheP95Budget()
	{
		PerfRecorder recorder = new PerfRecorder();
		for (int i = 0; i < 100; i++)
		{
			recorder.duration("overlay.main", TimeUnit.MILLISECONDS.toNanos(2));
		}
		assertFalse(PerfReport.breaches(recorder, PerfBudget.defaults()).isEmpty());
	}

	@Test
	public void headroomWidensTheLimitButDoesNotRemoveIt()
	{
		PerfRecorder recorder = new PerfRecorder();
		recorder.duration("tick.x", TimeUnit.MILLISECONDS.toNanos(2));
		PerfBudget strict = new PerfBudget(1, 5, 0.5, 100, 1);
		PerfBudget ci = new PerfBudget(1, 5, 0.5, 100, 3);
		assertFalse(strict.breaches("tick.x", recorder.timers().get("tick.x")).isEmpty());
		assertTrue(ci.breaches("tick.x", recorder.timers().get("tick.x")).isEmpty());
		recorder.duration("tick.x", TimeUnit.MILLISECONDS.toNanos(40));
		assertFalse(ci.breaches("tick.x", recorder.timers().get("tick.x")).isEmpty());
	}

	@Test
	public void namesWithoutABudgetAreReportedNotFailed()
	{
		PerfRecorder recorder = new PerfRecorder();
		recorder.duration("lookup.parse", TimeUnit.SECONDS.toNanos(5));
		assertTrue(PerfReport.breaches(recorder, PerfBudget.defaults()).isEmpty());
		assertTrue(PerfReport.summaryLine(recorder).contains("lookup.parse"));
	}

	@Test
	public void percentilesAreOverTheWindow()
	{
		PerfStats stats = new PerfStats();
		for (long i = 1; i <= 100; i++)
		{
			stats.add(i);
		}
		PerfStats.Snapshot s = stats.snapshot();
		assertEquals(50, s.p50Nanos);
		assertEquals(95, s.p95Nanos);
		assertEquals(100, s.maxNanos);
		assertEquals(0, new PerfStats().snapshot().p95Nanos);
	}

	@Test
	public void anUninstalledProbeIsInert()
	{
		PerfProbe.uninstall();
		assertFalse(PerfProbe.active());
		assertEquals(0L, PerfProbe.start());
		PerfProbe.end("tick.x", 0L);
		PerfProbe.count("panel.rebuild");
		PerfProbe.gauge("queue.lookup", 3);
	}

	@Test
	public void probeCallsReachTheSink()
	{
		PerfRecorder recorder = new PerfRecorder();
		PerfProbe.install(recorder);
		long t = PerfProbe.start();
		PerfProbe.end("tick.x", t);
		PerfProbe.count("panel.rebuild");
		PerfProbe.count("panel.rebuild");
		PerfProbe.gauge("queue.lookup", 4);
		PerfProbe.gauge("queue.lookup", 2);
		assertEquals(1, recorder.timers().get("tick.x").count);
		assertEquals(2L, (long) recorder.counters().get("panel.rebuild"));
		assertEquals(4L, (long) recorder.peakGauges().get("queue.lookup"));
	}

	@Test
	public void theJsonReportCarriesBreaches()
	{
		PerfRecorder recorder = new PerfRecorder();
		recorder.duration("tick.slow", TimeUnit.MILLISECONDS.toNanos(50));
		String json = PerfReport.toJson("ci", recorder, PerfBudget.defaults());
		assertTrue(json, json.contains("\"tick.slow\":{\"count\":1"));
		assertTrue(json, json.contains("\"breaches\":[\"tick.slow"));
	}

	@Test(timeout = 10_000)
	public void aStalledThreadIsReportedOncePerStall() throws Exception
	{
		ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
		CountDownLatch reported = new CountDownLatch(1);
		PerfProbe.Sink sink = new PerfProbe.Sink()
		{
			@Override
			public void duration(String name, long nanos)
			{
				if (name.equals("unit.stall"))
				{
					reported.countDown();
				}
			}

			@Override
			public void count(String name, long delta)
			{
			}

			@Override
			public void gauge(String name, long value)
			{
			}
		};
		// A poster that drops the ping is a thread that never answers.
		PerfWatchdog dog = new PerfWatchdog("unit", "no-such-thread", task -> { }, 100, sink, scheduler);
		try
		{
			dog.start();
			assertTrue("a stall over the limit must be reported", reported.await(5, TimeUnit.SECONDS));
		}
		finally
		{
			dog.stop();
			scheduler.shutdownNow();
		}
	}

	@Test(timeout = 10_000)
	public void aResponsiveThreadIsNotReported() throws Exception
	{
		ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
		PerfRecorder recorder = new PerfRecorder();
		PerfWatchdog dog = new PerfWatchdog("unit", "no-such-thread", Runnable::run, 100, recorder, scheduler);
		try
		{
			dog.start();
			TimeUnit.MILLISECONDS.sleep(400);
			assertTrue(recorder.timers().isEmpty());
		}
		finally
		{
			dog.stop();
			scheduler.shutdownNow();
		}
	}

	@Test
	public void stoppingTheMonitorUninstallsTheProbe()
	{
		PerfMonitor monitor = PerfMonitor.start(PerfBudget.defaults(), null);
		assertTrue(PerfProbe.active());
		monitor.stop();
		assertFalse(PerfProbe.active());
	}
}
