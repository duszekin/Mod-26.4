Project Elder 8.0.0 for MineBounds (Minecraft 26.4, NeoForge 26.4.0.25-beta or newer, client side)

Download the jar: Releases > Project Elder 8.0.0 > project-elder-neoforge-8.0.0.jar
Delete any older minebounds or elder-helper jar from your mods folder first. Settings and markers are kept.

B menu   H Display Studio   J hide screen display   M world map   N treasure map text
Chat: !elder  !go <name>  !stop  !mark <name>  !unmark <name>  !map <blocks> [mined]  !mapinfo  !remnant  !dump

Menu: Mines (timers, block search, remnant spotter), Explore (mobs, NPCs, places, world map),
Progress (XP, treasure maps, next step), Build (Gems / Experience / Shards pickaxe, 180 recipes, wiki),
Music, Settings.

XP and prestige are read from the pickaxe bar, /xpinfo and server messages, and counted from blocks
otherwise. If the numbers are wrong, type !dump and send config/minebounds-server.txt.

The remnant spotter only marks blocks in direct line of sight. It never shows anything through walls.
The world map uses the terrain from minebounds.com/worldmap (Update Map downloads it again).

Own alert sound: config/minebounds-ping.wav, then pick "My File".
Music: put MP3, OGG or WAV files in config/minebounds-music. Spotify needs Premium and your own app at
developer.spotify.com; the login is saved in config/minebounds-spotify.txt - never share that file.
MP3 decoding uses JLayer by JavaZoom (LGPL).

Data summarised from the minebounds.com wiki and world map, read 1 January 2027.
The Fabric build is paused; the last Fabric release is 7.1.0.
