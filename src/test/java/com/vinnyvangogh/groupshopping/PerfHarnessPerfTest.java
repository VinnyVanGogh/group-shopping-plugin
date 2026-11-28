package com.vinnyvangogh.groupshopping;

import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/**
 * The shape every plugin's perf test takes, run against a stand-in workload so
 * the harness itself is exercised by {@code ./gradlew perfTest}. Copy this,
 * rename it {@code <Thing>PerfTest}, and replace the workload with the
 * plugin's heaviest path and realistic made-up fixture data.
 */
public class PerfHarnessPerfTest extends PerfHarness
{
	@Test
	public void aThousandItemListRebuildIsWithinTheTickBudget()
	{
		List<String> items = new ArrayList<>();
		for (int i = 0; i < 1500; i++)
		{
			items.add("Item " + i);
		}
		measure("tick.list-rebuild", 200, () ->
		{
			List<String> copy = new ArrayList<>(items);
			copy.sort(null);
			PerfProbe.count("panel.rebuild");
		});
		assertTrue(recorder().counters().get("panel.rebuild") >= 200);
	}
}
