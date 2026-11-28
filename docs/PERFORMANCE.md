# Performance: Group Shopping

Performance budgets are part of done, like a passing build. A change that makes
a hot path slower than its budget is not finished. The goal is that even a weak
PC runs this plugin without noticing it.

## Budgets

| What | Budget |
| --- | --- |
| Client thread, per tick, per plugin (`tick.*`, `event.*`) | under 1 ms average, under 5 ms maximum |
| Overlay render, per frame (`overlay.*`) | under 0.5 ms at p95 |
| Event-thread stall | over 100 ms is a warning, with the stack |

Override with `-PperfClientAvgMs`, `-PperfClientMaxMs`, `-PperfOverlayP95Ms`,
`-PperfEdtStallMs`, `-PperfHeadroom` on `run`, `runLowEnd` and `perfTest`.

## In the code

`PerfProbe` is the only perf code in the shipped plugin, and with no monitor
installed each call is a volatile read and a return. Wrap the work that matters:

```java
long t = PerfProbe.start();
try { rebuildSnapshot(); } finally { PerfProbe.end("tick.snapshot", t); }

PerfProbe.count("panel.rebuild");          // how often a panel is rebuilt
PerfProbe.gauge("queue.lookup", depth);    // executor queue depth, peak per minute
```

The name picks the budget: `tick.`/`event.` client thread, `overlay.` per frame.
Time every GameTick handler and every event subscriber, each overlay's
`render`, panel rebuilds, and the lookup executor's queue depth. Never call
`PerfProbe` with a name built per call (`"tick." + id`): the names are a small
fixed set.

Everything else (`PerfMonitor`, `PerfWatchdog`, `PerfReport`, ...) is in
`src/test` and cannot reach a Hub build.

## Dev run

`./gradlew run` starts the monitor. Once a minute it logs one line:

    group-shopping perf: tick.snapshot n=100 avg=0.21ms p95=0.40ms max=1.10ms | overlay.main n=3000 ... | gc.pauseMs=12 |

and a `BUDGET EXCEEDED` warning when a budget is broken. An event-thread or
client-thread stall over the limit logs the stuck thread's stack. Sideloaded
(shadow jar, developer mode) the same monitor starts as the developer plugin
"Group Shopping perf monitor"; `-Dperf.monitor=false` turns it off.

## Low-end

`./gradlew runLowEnd` is `run` on 2 CPUs and a 768 MB G1 heap. Tune with
`-PlowEndCpus=2 -PlowEndHeap=512m`. Use it before declaring a UI or lookup
change done.

## CI perf tests

Extend `PerfHarness`; name the class `*PerfTest`. Drive the heaviest path with
realistic, made-up fixture data (a 1500-item bank, a five-member group, a long
log, a 1000-item list):

```java
public class BankPerfTest extends PerfHarness
{
	@Test
	public void bigBankRebuild()
	{
		Bank bank = Fixtures.bank(1500);
		measure("tick.bank-rebuild", 200, () -> index.rebuild(bank));
	}
}
```

`./gradlew build` runs them with 3x headroom for a noisy CI runner;
`./gradlew perfTest` runs only them, with headroom 1.

## Report

`./gradlew perfReport` prints the worst offenders, saves the run under
`.perf/history/<commit>.json`, and lists any probe whose avg or p95 grew over
25% since the last different commit. `.perf/` is gitignored.
