package com.afkstatstracker;

import java.awt.Rectangle;
import java.awt.geom.Rectangle2D;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TimelinePopupBoundsTest
{
	@Test
	public void testEncodeDecodeRoundTrip()
	{
		Rectangle2D rect = new Rectangle2D.Double(0.10, 0.15, 0.70, 0.65);
		String encoded = TimelinePopupWindow.encode(rect, false);
		Object[] decoded = TimelinePopupWindow.decode(encoded);

		assertNotNull(decoded);
		Rectangle2D out = (Rectangle2D) decoded[0];
		assertEquals(0.10, out.getX(), 1e-4);
		assertEquals(0.15, out.getY(), 1e-4);
		assertEquals(0.70, out.getWidth(), 1e-4);
		assertEquals(0.65, out.getHeight(), 1e-4);
		assertFalse((Boolean) decoded[1]);

		String maxEncoded = TimelinePopupWindow.encode(rect, true);
		Object[] maxDecoded = TimelinePopupWindow.decode(maxEncoded);
		assertNotNull(maxDecoded);
		assertTrue((Boolean) maxDecoded[1]);
	}

	@Test
	public void testDecodeMaxOnlyAndInvalid()
	{
		Object[] maxOnly = TimelinePopupWindow.decode("max");
		assertNotNull(maxOnly);
		assertNull(maxOnly[0]);
		assertTrue((Boolean) maxOnly[1]);

		assertNull(TimelinePopupWindow.decode(""));
		assertNull(TimelinePopupWindow.decode("bad,data"));
		assertNull(TimelinePopupWindow.decode("0.1,0.1,0.01,0.5"));
	}

	@Test
	public void testFitClampsToViewAndMinSize()
	{
		Rectangle view = new Rectangle(100, 50, 1000, 800);
		Rectangle fitted = TimelinePopupWindow.fit(new Rectangle2D.Double(0.9, 0.9, 0.2, 0.2), view);

		// Width clamped to MIN_WIDTH, position kept inside view
		assertEquals(TimelinePopupWindow.MIN_WIDTH, fitted.width);
		assertEquals(TimelinePopupWindow.MIN_HEIGHT, fitted.height);
		assertTrue(fitted.x >= view.x);
		assertTrue(fitted.y >= view.y);
		assertTrue(fitted.x + fitted.width <= view.x + view.width);
		assertTrue(fitted.y + fitted.height <= view.y + view.height);
	}
}
