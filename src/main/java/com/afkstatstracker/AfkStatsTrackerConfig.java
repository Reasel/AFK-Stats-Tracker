package com.afkstatstracker;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Keybind;

@ConfigGroup(AfkStatsTrackerConfig.GROUP)
public interface AfkStatsTrackerConfig extends Config
{
	String GROUP = "afkStatsTracker";

	@ConfigItem(
		keyName = "autoTrack",
		name = "Auto-track clicks",
		description = "Continuously record clicks while logged in so you can slice and save sessions from the timeline",
		position = 0
	)
	default boolean autoTrack()
	{
		return true;
	}

	@ConfigItem(
		keyName = "openTimelineKey",
		name = "Open timeline hotkey",
		description = "Opens and closes the session timeline; Escape also closes the in-game popup",
		position = 1
	)
	default Keybind openTimelineKey()
	{
		return Keybind.NOT_SET;
	}

	@ConfigItem(
		keyName = "openInWindow",
		name = "Open timeline in a window",
		description = "Hotkey opens the timeline in its own window instead of the in-game popup",
		position = 2
	)
	default boolean openInWindow()
	{
		return false;
	}

	@ConfigItem(
		keyName = "popupBounds",
		name = "",
		description = "",
		hidden = true
	)
	default String popupBounds()
	{
		return "";
	}
}
