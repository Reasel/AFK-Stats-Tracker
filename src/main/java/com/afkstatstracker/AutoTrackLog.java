package com.afkstatstracker;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Thread-safe in-memory log of auto-tracked clicks and logged-out spans for the current RuneLite run.
 */
public class AutoTrackLog
{
	private static final long MIN_PAUSE_SPAN_MS = 1_000L;

	private final List<ClickRecord> clicks = new ArrayList<>();
	private final List<long[]> pauseSpans = new ArrayList<>();
	private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

	private long trackingStartTime;
	private long currentPauseStart = -1L;

	public AutoTrackLog()
	{
		this(System.currentTimeMillis());
	}

	public AutoTrackLog(long startTimeMs)
	{
		this.trackingStartTime = startTimeMs;
	}

	public void addListener(Runnable listener)
	{
		listeners.add(listener);
	}

	public void removeListener(Runnable listener)
	{
		listeners.remove(listener);
	}

	public void recordClick(long timestamp, int x, int y, int canvasWidth, int canvasHeight)
	{
		synchronized (this)
		{
			if (clicks.isEmpty() && timestamp < trackingStartTime)
			{
				trackingStartTime = timestamp;
			}
			// Keep range searches valid even if the system clock moves backwards.
			int index = timestamp >= getLastClickTime() ? clicks.size() : upperBound(timestamp);
			clicks.add(index, new ClickRecord(timestamp, x, y, canvasWidth, canvasHeight));
		}
		notifyListeners();
	}

	public void setLoggedIn(boolean loggedIn, long nowMs)
	{
		boolean changed = false;
		synchronized (this)
		{
			if (!loggedIn)
			{
				if (currentPauseStart < 0L)
				{
					currentPauseStart = nowMs;
					changed = true;
				}
			}
			else
			{
				if (currentPauseStart >= 0L)
				{
					if (nowMs - currentPauseStart >= MIN_PAUSE_SPAN_MS)
					{
						pauseSpans.add(new long[]{currentPauseStart, nowMs});
					}
					currentPauseStart = -1L;
					changed = true;
				}
			}
		}
		if (changed)
		{
			notifyListeners();
		}
	}

	public synchronized List<ClickRecord> getClicks()
	{
		return new ArrayList<>(clicks);
	}

	public synchronized List<ClickRecord> getClicksInRange(long startMs, long endMs)
	{
		return slice(startMs, endMs, false);
	}

	synchronized List<ClickRecord> getChartClicks(long startMs, long endMs)
	{
		// The first visible interval begins at the preceding click.
		return slice(startMs, endMs, true);
	}

	private List<ClickRecord> slice(long startMs, long endMs, boolean includePrevious)
	{
		if (endMs < startMs)
		{
			return new ArrayList<>();
		}
		int from = startMs == Long.MIN_VALUE ? 0 : upperBound(startMs - 1);
		return new ArrayList<>(clicks.subList(includePrevious && from > 0 ? from - 1 : from, upperBound(endMs)));
	}

	synchronized int upperBound(long timestamp)
	{
		int lo = 0;
		int hi = clicks.size();
		while (lo < hi)
		{
			int mid = (lo + hi) >>> 1;
			if (clicks.get(mid).getTimestamp() <= timestamp)
			{
				lo = mid + 1;
			}
			else
			{
				hi = mid;
			}
		}
		return lo;
	}

	public synchronized List<long[]> getPauseSpans(long nowMs)
	{
		List<long[]> copy = new ArrayList<>(pauseSpans.size() + 1);
		for (long[] span : pauseSpans)
		{
			copy.add(new long[]{span[0], span[1]});
		}
		if (currentPauseStart >= 0L && nowMs > currentPauseStart)
		{
			copy.add(new long[]{currentPauseStart, nowMs});
		}
		return copy;
	}

	public synchronized int getClickCount()
	{
		return clicks.size();
	}

	public synchronized long getTrackingStartTime()
	{
		return trackingStartTime;
	}

	public synchronized long getFirstClickTime()
	{
		return clicks.isEmpty() ? trackingStartTime : clicks.get(0).getTimestamp();
	}

	public synchronized long getLastClickTime()
	{
		return clicks.isEmpty() ? trackingStartTime : clicks.get(clicks.size() - 1).getTimestamp();
	}

	public synchronized boolean isEmpty()
	{
		return clicks.isEmpty();
	}

	public void clear(long nowMs, boolean currentlyLoggedIn)
	{
		synchronized (this)
		{
			clicks.clear();
			pauseSpans.clear();
			trackingStartTime = nowMs;
			currentPauseStart = currentlyLoggedIn ? -1L : nowMs;
		}
		notifyListeners();
	}

	private void notifyListeners()
	{
		for (Runnable listener : listeners)
		{
			listener.run();
		}
	}
}
