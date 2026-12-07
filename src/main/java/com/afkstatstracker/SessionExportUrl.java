package com.afkstatstracker;

import com.google.gson.Gson;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

public final class SessionExportUrl
{
	public static final String SITE_URL = "https://afk.statstracker.workers.dev/";
	public static final String SUBMIT_URL = "https://afk.statstracker.workers.dev/submit";

	private SessionExportUrl()
	{
	}

	public static Session roundForExport(Session session)
	{
		return new Session(
			session.getId(),
			session.getName(),
			session.getStartTime(),
			session.getEndTime(),
			session.getClickCount(),
			session.getConsistencyScore(),
			Math.round(session.getAvgInterval() * 100) / 100.0,
			Math.round(session.getAvgDistancePercent() * 100) / 100.0
		);
	}

	public static String buildSubmitUrl(Session session, Gson gson)
	{
		String json = gson.toJson(roundForExport(session));
		try
		{
			String encoded = URLEncoder.encode(json, StandardCharsets.UTF_8.name())
				.replace("+", "%20");
			return SUBMIT_URL + "#session=" + encoded;
		}
		catch (UnsupportedEncodingException e)
		{
			throw new IllegalStateException("UTF-8 not supported", e);
		}
	}
}
