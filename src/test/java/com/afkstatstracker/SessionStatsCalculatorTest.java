package com.afkstatstracker;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

public class SessionStatsCalculatorTest
{
	@Test
	public void testConsistencyUniformIntervalsIs100()
	{
		List<Long> ts = Arrays.asList(1000L, 6000L, 11000L, 16000L);
		assertEquals(100L, SessionStatsCalculator.computeConsistency(ts));
	}

	@Test
	public void testConsistencyFewerThanThreeClicksIsZero()
	{
		assertEquals(0L, SessionStatsCalculator.computeConsistency(Collections.emptyList()));
		assertEquals(0L, SessionStatsCalculator.computeConsistency(Collections.singletonList(1000L)));
		assertEquals(0L, SessionStatsCalculator.computeConsistency(Arrays.asList(1000L, 5000L)));
	}

	@Test
	public void testConsistencySimultaneousClicksIsZero()
	{
		List<Long> ts = Arrays.asList(1000L, 1000L, 1000L);
		assertEquals(0L, SessionStatsCalculator.computeConsistency(ts));
	}

	@Test
	public void testComputeStatsFromClickRecordsAndToSession()
	{
		// Canvas 300x400 -> diagonal 500. Moves: (0,0)->(50,0)=10%, (50,0)->(50,100)=20% => avg 15%
		List<ClickRecord> clicks = Arrays.asList(
			new ClickRecord(10_000L, 0, 0, 300, 400),
			new ClickRecord(20_000L, 50, 0, 300, 400),
			new ClickRecord(30_000L, 50, 100, 300, 400)
		);

		SessionStatsCalculator.SessionStats stats =
			SessionStatsCalculator.computeStats(clicks, 5_000L, 35_000L, 765, 503);

		assertEquals(5_000L, stats.getStartTime());
		assertEquals(35_000L, stats.getEndTime());
		assertEquals(30_000L, stats.getDurationMs());
		assertEquals(3, stats.getClickCount());
		assertEquals(100L, stats.getConsistencyScore());
		assertEquals(10_000.0, stats.getAvgInterval(), 1e-6);
		assertEquals(15.0, stats.getAvgDistancePercent(), 1e-6);

		Session session = stats.toSession("Redwoods");
		assertNotNull(session.getId());
		assertEquals("Redwoods", session.getName());
		assertEquals(5_000L, session.getStartTime());
		assertEquals(35_000L, session.getEndTime());
		assertEquals(3, session.getClickCount());
		assertEquals(100L, session.getConsistencyScore());
		assertEquals(10_000.0, session.getAvgInterval(), 1e-6);
		assertEquals(15.0, session.getAvgDistancePercent(), 1e-6);
	}

	@Test
	public void testComputeStatsFallsBackWhenRecordCanvasZero()
	{
		// Fallback canvas 300x400 -> diagonal 500; move 50px = 10%
		List<ClickRecord> clicks = Arrays.asList(
			new ClickRecord(1000L, 0, 0, 0, 0),
			new ClickRecord(2000L, 30, 40, 0, 0)
		);

		SessionStatsCalculator.SessionStats stats =
			SessionStatsCalculator.computeStats(clicks, 1000L, 2000L, 300, 400);

		assertEquals(10.0, stats.getAvgDistancePercent(), 1e-6);
	}
}
