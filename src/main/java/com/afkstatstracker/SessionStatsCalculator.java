package com.afkstatstracker;

import java.awt.Point;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.IntToLongFunction;

public final class SessionStatsCalculator
{
	private SessionStatsCalculator()
	{
	}

	public static final class SessionStats
	{
		private final long startTime;
		private final long endTime;
		private final int clickCount;
		private final long consistencyScore;
		private final double avgInterval;
		private final double avgDistancePercent;

		public SessionStats(
			long startTime,
			long endTime,
			int clickCount,
			long consistencyScore,
			double avgInterval,
			double avgDistancePercent)
		{
			this.startTime = startTime;
			this.endTime = endTime;
			this.clickCount = clickCount;
			this.consistencyScore = consistencyScore;
			this.avgInterval = avgInterval;
			this.avgDistancePercent = avgDistancePercent;
		}

		public long getStartTime()
		{
			return startTime;
		}

		public long getEndTime()
		{
			return endTime;
		}

		public long getDurationMs()
		{
			return Math.max(0L, endTime - startTime);
		}

		public int getClickCount()
		{
			return clickCount;
		}

		public long getConsistencyScore()
		{
			return consistencyScore;
		}

		public double getAvgInterval()
		{
			return avgInterval;
		}

		public double getAvgDistancePercent()
		{
			return avgDistancePercent;
		}

		public Session toSession(String name)
		{
			return new Session(
				UUID.randomUUID().toString(),
				name,
				startTime,
				endTime,
				clickCount,
				consistencyScore,
				avgInterval,
				avgDistancePercent
			);
		}
	}

	public static long computeConsistency(List<Long> timestamps)
	{
		List<Long> sorted = new ArrayList<>(timestamps);
		Collections.sort(sorted);
		return consistency(sorted.size(), sorted::get);
	}

	private static long consistency(int n, IntToLongFunction timestamp)
	{
		if (n < 3)
		{
			return 0L;
		}
		int numIntervals = n - 1;
		double meanInterval = (timestamp.applyAsLong(n - 1) - timestamp.applyAsLong(0)) / (double) numIntervals;
		if (meanInterval <= 0.0)
		{
			return 0L;
		}

		double sumSqDiff = 0.0;
		for (int i = 1; i < n; i++)
		{
			double interval = timestamp.applyAsLong(i) - timestamp.applyAsLong(i - 1);
			double diff = interval - meanInterval;
			sumSqDiff += diff * diff;
		}
		double variance = sumSqDiff / (numIntervals - 1);
		double stdDev = Math.sqrt(variance);

		double cv = stdDev / meanInterval;
		return (long) ((1.0 / (1.0 + cv)) * 100.0);
	}

	public static double computeAverageInterval(List<Long> timestamps)
	{
		int n = timestamps.size();
		if (n < 2)
		{
			return 0.0;
		}

		List<Long> sorted = new ArrayList<>(timestamps);
		Collections.sort(sorted);

		double sum = 0.0;
		for (int i = 1; i < n; i++)
		{
			sum += (double) (sorted.get(i) - sorted.get(i - 1));
		}
		return sum / (n - 1);
	}

	public static double computeAverageDistance(List<Point> points)
	{
		int n = points.size();
		if (n < 2)
		{
			return 0.0;
		}

		double sum = 0.0;
		for (int i = 1; i < n; i++)
		{
			sum += points.get(i).distance(points.get(i - 1));
		}
		return sum / (n - 1);
	}

	public static double toDistancePercent(double avgPixelDist, int canvasWidth, int canvasHeight)
	{
		double diagonal = Math.hypot(canvasWidth, canvasHeight);
		if (diagonal <= 0.0)
		{
			return 0.0;
		}
		return avgPixelDist / diagonal * 100.0;
	}

	public static SessionStats computeStats(
		List<ClickRecord> clicks,
		long rangeStartMs,
		long rangeEndMs,
		int fallbackCanvasWidth,
		int fallbackCanvasHeight)
	{
		long effectiveStart = rangeStartMs;
		long effectiveEnd = Math.max(rangeStartMs, rangeEndMs);

		if (clicks == null || clicks.isEmpty())
		{
			return new SessionStats(effectiveStart, effectiveEnd, 0, 0L, 0.0, 0.0);
		}

		List<ClickRecord> ordered = new ArrayList<>(clicks);
		ordered.sort(Comparator.comparingLong(ClickRecord::getTimestamp));

		int n = ordered.size();
		long consistency = consistency(n, i -> ordered.get(i).getTimestamp());
		double avgInterval = n < 2 ? 0.0
			: (ordered.get(n - 1).getTimestamp() - ordered.get(0).getTimestamp()) / (double) (n - 1);
		double avgDistancePercent = computeAverageDistancePercent(ordered, fallbackCanvasWidth, fallbackCanvasHeight);

		return new SessionStats(
			effectiveStart,
			effectiveEnd,
			ordered.size(),
			consistency,
			avgInterval,
			avgDistancePercent
		);
	}

	static double computeAverageDistancePercent(
		List<ClickRecord> orderedClicks,
		int fallbackCanvasWidth,
		int fallbackCanvasHeight)
	{
		int n = orderedClicks.size();
		if (n < 2)
		{
			return 0.0;
		}

		double fallbackDiag = Math.hypot(fallbackCanvasWidth, fallbackCanvasHeight);
		double sumPct = 0.0;
		int validLegs = 0;

		for (int i = 1; i < n; i++)
		{
			ClickRecord prev = orderedClicks.get(i - 1);
			ClickRecord curr = orderedClicks.get(i);
			double dx = curr.getX() - prev.getX();
			double dy = curr.getY() - prev.getY();
			double dist = Math.hypot(dx, dy);

			double diag = (curr.getCanvasWidth() > 0 && curr.getCanvasHeight() > 0)
				? Math.hypot(curr.getCanvasWidth(), curr.getCanvasHeight())
				: fallbackDiag;

			if (diag > 0.0)
			{
				sumPct += (dist / diag) * 100.0;
				validLegs++;
			}
		}

		return validLegs > 0 ? sumPct / validLegs : 0.0;
	}
}
