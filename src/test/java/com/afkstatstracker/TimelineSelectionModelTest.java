package com.afkstatstracker;

import java.awt.event.MouseEvent;
import javax.swing.SwingUtilities;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TimelineSelectionModelTest
{
	@Test
	public void testMarkerDragPublishesFinalSelectionOnce() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			long start = System.currentTimeMillis() - 10_800_000L;
			AutoTrackLog log = new AutoTrackLog(start);
			log.recordClick(start, 0, 0, 800, 600);
			TimelineSelectionModel model = new TimelineSelectionModel();
			AtomicInteger updates = new AtomicInteger();
			model.addListener(updates::incrementAndGet);
			TimelineChartPanel chart = new TimelineChartPanel(log, model, null);
			chart.setSize(900, 360);
			chart.dispatchEvent(new MouseEvent(chart, MouseEvent.MOUSE_PRESSED, 0, 0, 50, 170, 1, false, MouseEvent.BUTTON1));
			for (int x = 60; x <= 400; x += 10)
			{
				chart.dispatchEvent(new MouseEvent(chart, MouseEvent.MOUSE_DRAGGED, 0, MouseEvent.BUTTON1_DOWN_MASK, x, 170, 0, false));
			}
			assertTrue(model.resolveStartMs(start, System.currentTimeMillis()) > start);
			assertEquals(0, updates.get());
			chart.dispatchEvent(new MouseEvent(chart, MouseEvent.MOUSE_RELEASED, 0, 0, 400, 170, 1, false, MouseEvent.BUTTON1));
			assertEquals(1, updates.get());
			assertFalse(model.isAdjusting());
		});
	}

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
