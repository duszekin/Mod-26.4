Minebounds 7.1.0 (Minecraft 26.4, NeoForge 26.4.0.25-beta or newer, client side)

Download the jar: Releases > Minebounds 7.1.0 > minebounds-neoforge-7.3.0.jar
Delete any older elder-helper jar from your mods folder first. Your settings and markers are kept.

Press B for the menu. Press N to show or hide the treasure map %.
Display tab: choose what stays on screen. H moves and resizes the boxes, J hides them all.
Own alert sound: config/minebounds-ping.wav, then pick "My File".
Treasure maps: set "Blocks Needed" once per map. !mapinfo prints what the held item says.
Chat shortcuts: !elder  !go <name>  !stop  !mark <name>  !unmark <name>  !map <blocks> [mined]  !mapinfo

Data summarised from the minebounds.com wiki and world map, read 1 January 2027.

Music tab
  My Files: put MP3, OGG or WAV files in config/minebounds-music (the Folder button opens it).
  Spotify: needs Premium and your own app at developer.spotify.com with the redirect URI
  http://127.1.0.1:8888/callback. The login is saved in config/minebounds-spotify.txt - never share that file.
MP3 decoding uses JLayer by JavaZoom (LGPL).

Fabric (Minecraft 26.4.1)
  Download minebounds-fabric-7.1.0.jar. Needs Fabric Loader 0.20.1+ and Fabric API 0.170.1+26.4.1.
  Source: the fabric/ folder, which shares all features with the NeoForge build in src/.

Screen display (7.2.0, NeoForge)
  Press H for the Display Studio: drag panels, click one to change style, colour, title, bars and size.
  Progress is read from the sidebar, boss bars and server messages. Nothing is sent to the server.
  Type !dump to save what the server shows to config/minebounds-server.txt.

Blocks and map (7.3.0, NeoForge)
  Blocks tab: search a block to see the mines that have it.
  M opens the world map. It fills in as you walk (terrain only). Right-click adds a waypoint.
