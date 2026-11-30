package com.vinnyvangogh.groupshopping;

import net.runelite.client.party.messages.PartyMemberMessage;

/**
 * The one message Group Shopping sends over RuneLite Party: a group list, a request, a claim, quest progress or a
 * request event, as one versioned JSON string read by {@link ShoppingCodec}.
 *
 * <p>The relay routes by {@code getSimpleName()}, so the class name is the message's type id, shared by every plugin
 * on the client. It is author-prefixed so it cannot meet another plugin's message.
 *
 * <p><b>The class name is the wire contract.</b> Do not rename it.
 */
public class VvgGroupShoppingMessage extends PartyMemberMessage
{
	private String payload;

	public VvgGroupShoppingMessage()
	{
	}

	VvgGroupShoppingMessage(String payload)
	{
		this.payload = payload;
	}

	public String getPayload()
	{
		return payload;
	}
}
