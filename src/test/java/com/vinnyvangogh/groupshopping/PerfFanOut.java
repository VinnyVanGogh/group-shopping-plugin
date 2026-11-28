package com.vinnyvangogh.groupshopping;

/** Sends every measurement to each target, so a rolling window and a whole-run record can both see it. */
final class PerfFanOut implements PerfProbe.Sink
{
	private final PerfProbe.Sink[] targets;

	PerfFanOut(PerfProbe.Sink... targets)
	{
		this.targets = targets;
	}

	@Override
	public void duration(String name, long nanos)
	{
		for (PerfProbe.Sink t : targets)
		{
			t.duration(name, nanos);
		}
	}

	@Override
	public void count(String name, long delta)
	{
		for (PerfProbe.Sink t : targets)
		{
			t.count(name, delta);
		}
	}

	@Override
	public void gauge(String name, long value)
	{
		for (PerfProbe.Sink t : targets)
		{
			t.gauge(name, value);
		}
	}
}
