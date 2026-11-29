package com.vinnyvangogh.groupshopping;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** The JSON helpers the shopping payloads share with GIM's party codec (same wire shape, {@code {"v":1,"k":kind}}). */
final class GroupCodec
{
	static final int PROTOCOL = 1;

	/** The largest payload GIM accepts in one message. */
	static final int MAX_PAYLOAD_CHARS = 6000;

	private GroupCodec()
	{
	}

	/** {@code {"v":1,"k":kind}}, the start of every payload. */
	static JsonObject header(String kind)
	{
		JsonObject o = new JsonObject();
		o.addProperty("v", PROTOCOL);
		o.addProperty("k", kind);
		return o;
	}

	/** {@code field} as a string, "" when missing or not a primitive. */
	static String string(JsonObject in, String field)
	{
		JsonElement e = in.get(field);
		return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
	}

	/** {@code field} is true; false when missing or not a primitive. */
	static boolean flag(JsonObject in, String field)
	{
		JsonElement e = in.get(field);
		return e != null && e.isJsonPrimitive() && e.getAsBoolean();
	}

	/** The payload's JSON object; null when it is empty, longer than {@code maxChars}, or not an object. */
	static JsonObject object(Gson gson, String json, int maxChars)
	{
		if (json == null || json.isEmpty() || json.length() > maxChars)
		{
			return null;
		}
		try
		{
			JsonElement root = gson.fromJson(json, JsonElement.class);
			return root != null && root.isJsonObject() ? root.getAsJsonObject() : null;
		}
		catch (RuntimeException e)
		{
			return null;
		}
	}
}
