package com.vinnyvangogh.groupshopping;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.Map;
import java.util.TreeMap;

/** Item id to quantity, sorted by id so two equal holdings encode to the same string. */
final class ItemCounts
{
	/** Ids above this are not items the game has; a peer sending one is broken. */
	static final int MAX_ITEM_ID = 1 << 20;

	private ItemCounts()
	{
	}

	static int saturatingAdd(int a, int b)
	{
		long sum = (long) a + b;
		return sum > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) sum;
	}

	/** {@code [id, qty, id, qty, ...]}, ascending by id. */
	static JsonArray toJson(Map<Integer, Integer> counts)
	{
		JsonArray out = new JsonArray();
		for (Map.Entry<Integer, Integer> e : new TreeMap<>(counts).entrySet())
		{
			out.add(e.getKey());
			out.add(e.getValue());
		}
		return out;
	}

	/** Reads a flat pair array from a peer. Bad pairs are dropped, duplicates summed, at most {@code max} kept. */
	static Map<Integer, Integer> fromJson(JsonElement e, int max)
	{
		Map<Integer, Integer> out = new TreeMap<>();
		if (e == null || !e.isJsonArray())
		{
			return out;
		}
		JsonArray array = e.getAsJsonArray();
		for (int i = 0; i + 1 < array.size(); i += 2)
		{
			Long id = longValue(array.get(i));
			Long qty = longValue(array.get(i + 1));
			if (id == null || qty == null || id <= 0 || id >= MAX_ITEM_ID || qty <= 0)
			{
				continue;
			}
			int key = id.intValue();
			if (!out.containsKey(key) && out.size() >= max)
			{
				continue;
			}
			int q = qty > Integer.MAX_VALUE ? Integer.MAX_VALUE : qty.intValue();
			out.merge(key, q, ItemCounts::saturatingAdd);
		}
		return out;
	}

	static Long longValue(JsonElement e)
	{
		if (e == null || !e.isJsonPrimitive() || !((JsonPrimitive) e).isNumber())
		{
			return null;
		}
		try
		{
			double d = e.getAsDouble();
			if (d != Math.floor(d) || Double.isInfinite(d))
			{
				return null;
			}
			return e.getAsLong();
		}
		catch (NumberFormatException ex)
		{
			return null;
		}
	}
}
