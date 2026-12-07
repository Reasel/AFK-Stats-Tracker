package com.afkstatstracker;

import java.awt.Point;

public final class ClickRecord
{
	private final long timestamp;
	private final int x;
	private final int y;
	private final int canvasWidth;
	private final int canvasHeight;

	public ClickRecord(long timestamp, int x, int y, int canvasWidth, int canvasHeight)
	{
		this.timestamp = timestamp;
		this.x = x;
		this.y = y;
		this.canvasWidth = canvasWidth;
		this.canvasHeight = canvasHeight;
	}

	public long getTimestamp()
	{
		return timestamp;
	}

	public int getX()
	{
		return x;
	}

	public int getY()
	{
		return y;
	}

	public int getCanvasWidth()
	{
		return canvasWidth;
	}

	public int getCanvasHeight()
	{
		return canvasHeight;
	}

	public Point toPoint()
	{
		return new Point(x, y);
	}
}
