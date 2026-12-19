package com.afkstatstracker;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Shared observable start/end marker selection state across timeline views.
 */
public class TimelineSelectionModel
{
	private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

	private boolean adjusting;
	private Long startMarkerMs;
	private Long endMarkerMs;
	private boolean pinStartToFirst = true;
	private boolean pinEndToNow = true;

	public void addListener(Runnable listener)
	{
		listeners.add(listener);
	}

	public void removeListener(Runnable listener)
	{
		listeners.remove(listener);
	}

	public boolean isPinStartToFirst()
	{
		return pinStartToFirst;
	}

	public boolean isPinEndToNow()
	{
		return pinEndToNow;
	}

	public long resolveStartMs(long fallbackFirstMs, long fallbackNowMs)
	{
		long start = (pinStartToFirst || startMarkerMs == null) ? fallbackFirstMs : startMarkerMs;
		long end = (pinEndToNow || endMarkerMs == null) ? fallbackNowMs : endMarkerMs;
		return Math.min(start, end);
	}

	public long resolveEndMs(long fallbackFirstMs, long fallbackNowMs)
	{
		long start = (pinStartToFirst || startMarkerMs == null) ? fallbackFirstMs : startMarkerMs;
		long end = (pinEndToNow || endMarkerMs == null) ? fallbackNowMs : endMarkerMs;
		return Math.max(start, end);
	}

	public void setStartMarker(long ms, long fallbackFirstMs, long fallbackNowMs)
	{
		long currentEnd = resolveEndMs(fallbackFirstMs, fallbackNowMs);
		pinStartToFirst = false;
		if (ms <= currentEnd)
		{
			startMarkerMs = ms;
		}
		else
		{
			startMarkerMs = currentEnd;
			endMarkerMs = ms;
			pinEndToNow = false;
		}
		notifyListeners();
	}

	public void setEndMarker(long ms, long fallbackFirstMs, long fallbackNowMs)
	{
		long currentStart = resolveStartMs(fallbackFirstMs, fallbackNowMs);
		pinEndToNow = false;
		if (ms >= currentStart)
		{
			endMarkerMs = ms;
		}
		else
		{
			endMarkerMs = currentStart;
			startMarkerMs = ms;
			pinStartToFirst = false;
		}
		notifyListeners();
	}

	public void pinStartToFirst()
	{
		pinStartToFirst = true;
		startMarkerMs = null;
		notifyListeners();
	}

	public void pinEndToNow()
	{
		pinEndToNow = true;
		endMarkerMs = null;
		notifyListeners();
	}

	public void resetToFull()
	{
		pinStartToFirst = true;
		pinEndToNow = true;
		startMarkerMs = null;
		endMarkerMs = null;
		notifyListeners();
	}

	boolean isAdjusting()
	{
		return adjusting;
	}

	void setAdjusting(boolean adjusting)
	{
		this.adjusting = adjusting;
		if (!adjusting)
		{
			notifyListeners();
		}
	}

	private void notifyListeners()
	{
		if (adjusting)
		{
			return;
		}
		for (Runnable listener : listeners)
		{
			listener.run();
		}
	}
}
