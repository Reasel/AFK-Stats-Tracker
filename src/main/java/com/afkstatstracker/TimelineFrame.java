package com.afkstatstracker;

import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.WindowConstants;
import net.runelite.client.util.ImageUtil;

/**
 * Standalone window for the session timeline (modeled on Reimagined World Map's MapWindow).
 */
public class TimelineFrame extends JFrame
{
	public TimelineFrame(JComponent content, Runnable onClose)
	{
		super("AFK Stats Tracker — Session Timeline");
		setIconImage(ImageUtil.loadImageResource(AfkStatsTrackerPlugin.class, "icon.png"));
		setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
		setContentPane(content);
		setMinimumSize(new Dimension(600, 380));
		Rectangle room = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
		setSize(Math.min(1020, room.width), Math.min(620, room.height));
		setLocationByPlatform(true);
		addWindowListener(new WindowAdapter()
		{
			@Override
			public void windowClosed(WindowEvent e)
			{
				if (onClose != null)
				{
					onClose.run();
				}
			}
		});
	}
}
