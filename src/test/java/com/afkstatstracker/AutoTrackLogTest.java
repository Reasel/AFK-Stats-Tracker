package com.afkstatstracker;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class AutoTrackLogTest
{
	@Test
	public void testRecordAndRangeSlice()
	{
		AutoTrackLog log = new AutoTrackLog(1_000L);
		log.recordClick(2_000L, 10, 10, 800, 600);
		log.recordClick(5_000L, 20, 20, 800, 600);
		log.recordClick(9_000L, 30, 30, 800, 600);
		log.recordClick(15_000L, 40, 40, 800, 600);

		assertEquals(4, log.getClickCount());
		assertEquals(2_000L, log.getFirstClickTime());
		assertEquals(15_000L, log.getLastClickTime());

		List<ClickRecord> slice = log.getClicksInRange(5_000L, 9_000L);
		assertEquals(2, slice.size());
		assertEquals(5_000L, slice.get(0).getTimestamp());
		assertEquals(9_000L, slice.get(1).getTimestamp());
	}

	@Test
	public void testPauseSpansTrackLogoutDurations()
	{
		AutoTrackLog log = new AutoTrackLog(1_000L);
		log.setLoggedIn(true, 1_000L);
		log.setLoggedIn(false, 5_000L);
		// Open pause span while still logged out
		List<long[]> openSpans = log.getPauseSpans(10_000L);
		assertEquals(1, openSpans.size());
		assertEquals(5_000L, openSpans.get(0)[0]);
		assertEquals(10_000L, openSpans.get(0)[1]);

		// Log back in closes the span
		log.setLoggedIn(true, 12_000L);
		List<long[]> closedSpans = log.getPauseSpans(20_000L);
		assertEquals(1, closedSpans.size());
		assertEquals(5_000L, closedSpans.get(0)[0]);
		assertEquals(12_000L, closedSpans.get(0)[1]);

		// Very brief (< 1s) flicker is ignored
		log.setLoggedIn(false, 20_000L);
		log.setLoggedIn(true, 20_500L);
		assertEquals(1, log.getPauseSpans(25_000L).size());
	}

	@Test
	public void testClearResetsAndNotifiesListeners()
	{
		AutoTrackLog log = new AutoTrackLog(1_000L);
		AtomicInteger notifications = new AtomicInteger();
		log.addListener(notifications::incrementAndGet);

		log.recordClick(2_000L, 1, 2, 800, 600);
		assertEquals(1, notifications.get());

		log.clear(50_000L, true);
		assertTrue(log.isEmpty());
		assertEquals(50_000L, log.getTrackingStartTime());
		assertEquals(2, notifications.get());
	}
}
