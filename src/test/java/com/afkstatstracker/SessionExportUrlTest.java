package com.afkstatstracker;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SessionExportUrlTest
{
	@Test
	public void buildSubmitUrlProducesValidUriWithRoundedSessionJson() throws Exception
	{
		Gson gson = new Gson();
		Session session = new Session(
			"id-1",
			"NMZ & Redwoods #1 \"test\"",
			1_700_000_000_000L,
			1_700_003_600_000L,
			120,
			88L,
			15234.5678,
			12.3456
		);

		String url = SessionExportUrl.buildSubmitUrl(session, gson);
		assertTrue(url.startsWith(SessionExportUrl.SUBMIT_URL + "#session="));

		URI uri = new URI(url);
		String fragment = uri.getRawFragment();
		assertTrue(fragment.startsWith("session="));

		String decodedJson = URLDecoder.decode(fragment.substring("session=".length()), StandardCharsets.UTF_8.name());
		JsonObject obj = new JsonParser().parse(decodedJson).getAsJsonObject();

		assertEquals("NMZ & Redwoods #1 \"test\"", obj.get("name").getAsString());
		assertEquals(1_700_000_000_000L, obj.get("startTime").getAsLong());
		assertEquals(1_700_003_600_000L, obj.get("endTime").getAsLong());
		assertEquals(120, obj.get("clickCount").getAsInt());
		assertEquals(88L, obj.get("consistencyScore").getAsLong());
		assertEquals(15234.57, obj.get("avgInterval").getAsDouble(), 0.0);
		assertEquals(12.35, obj.get("avgDistancePercent").getAsDouble(), 0.0);
	}
}
