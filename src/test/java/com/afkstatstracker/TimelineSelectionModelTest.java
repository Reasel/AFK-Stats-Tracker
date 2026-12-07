package com.afkstatstracker;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TimelineSelectionModelTest
{
	@Test
	public void testDefaultsPinnedToFullRange()
	{
		TimelineSelectionModel model = new TimelineSelectionModel();
		assertTrue(model.isPinStartToFirst());
		assertTrue(model.isPinEndToNow());
		assertEquals(1_000L, model.resolveStartMs(1_000L, 10_000L));
		assertEquals(10_000L, model.resolveEndMs(1_000L, 10_000L));
	}

	@Test
	public void testSetMarkersAndSwapWhenCrossing()
	{
		TimelineSelectionModel model = new TimelineSelectionModel();
		AtomicInteger changes = new AtomicInteger();
		model.addListener(changes::incrementAndGet);

		model.setStartMarker(3_000L, 1_000L, 10_000L);
		model.setEndMarker(7_000L, 1_000L, 10_000L);
		assertFalse(model.isPinStartToFirst());
		assertFalse(model.isPinEndToNow());
		assertEquals(3_000L, model.resolveStartMs(1_000L, 10_000L));
		assertEquals(7_000L, model.resolveEndMs(1_000L, 10_000L));

		// Drag start past end -> swaps cleanly
		model.setStartMarker(9_000L, 1_000L, 10_000L);
		assertEquals(7_000L, model.resolveStartMs(1_000L, 10_000L));
		assertEquals(9_000L, model.resolveEndMs(1_000L, 10_000L));

		// Drag end before start -> swaps cleanly
		model.setEndMarker(4_000L, 1_000L, 10_000L);
		assertEquals(4_000L, model.resolveStartMs(1_000L, 10_000L));
		assertEquals(7_000L, model.resolveEndMs(1_000L, 10_000L));

		model.resetToFull();
		assertTrue(model.isPinStartToFirst());
		assertTrue(model.isPinEndToNow());
		assertEquals(5, changes.get());
	}
}
