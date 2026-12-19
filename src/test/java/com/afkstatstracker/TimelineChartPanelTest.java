package com.afkstatstracker;

import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.SwingUtilities;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class TimelineChartPanelTest
{
	@Test
	public void hoverReusesChartUntilDataOrViewportChanges() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			AtomicInteger reads = new AtomicInteger();
			AutoTrackLog log = new AutoTrackLog(System.currentTimeMillis() - 60_000L)
			{
				@Override
				synchronized List<ClickRecord> getChartClicks(long start, long end)
				{
					reads.incrementAndGet();
					return super.getChartClicks(start, end);
				}
			};
			TimelineChartPanel chart = new TimelineChartPanel(log, new TimelineSelectionModel(), null);
			chart.setSize(900, 360);
			Graphics2D g = new BufferedImage(900, 360, BufferedImage.TYPE_INT_RGB).createGraphics();
			try
			{
				chart.paint(g);
				for (int x = 200; x < 210; x++)
				{
					chart.dispatchEvent(new MouseEvent(chart, MouseEvent.MOUSE_MOVED, 0, 0, x, 170, 0, false));
					chart.paint(g);
				}
				assertEquals(1, reads.get());
				log.recordClick(System.currentTimeMillis(), 1, 1, 800, 600);
				chart.refreshChart();
				chart.paint(g);
				assertEquals(2, reads.get());
				chart.zoomBy(0.5, 0.5);
				chart.paint(g);
				assertEquals(3, reads.get());
				chart.setSize(800, 360);
				chart.paint(g);
				assertEquals(4, reads.get());
			}
			finally
			{
				g.dispose();
			}
		});
	}
}
