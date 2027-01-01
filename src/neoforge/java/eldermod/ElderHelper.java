package eldermod;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientChatEvent;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.CustomizeHudOverlayEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterHudLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Locale;

@Mod(value = "elderhelper", dist = Dist.CLIENT)
public final class ElderHelper {
    static final KeyMapping.Category CATEGORY =
        new KeyMapping.Category(Identifier.fromNamespaceAndPath("elderhelper", "main"));
    static final KeyMapping OPEN_MENU = new KeyMapping(
        "key.elderhelper.menu", InputConstants.Type.KEYBOARD, InputConstants.KEY_B, CATEGORY);

    static final KeyMapping MAP_TEXT = new KeyMapping(
        "key.elderhelper.map", InputConstants.Type.KEYBOARD, InputConstants.KEY_N, CATEGORY);

    static final KeyMapping HIDE_HUD = new KeyMapping(
        "key.elderhelper.hud", InputConstants.Type.KEYBOARD, InputConstants.KEY_J, CATEGORY);
    static final KeyMapping MOVE_HUD = new KeyMapping(
        "key.elderhelper.move", InputConstants.Type.KEYBOARD, InputConstants.KEY_H, CATEGORY);

    static final KeyMapping OPEN_MAP = new KeyMapping(
        "key.elderhelper.worldmap", InputConstants.Type.KEYBOARD, InputConstants.KEY_M, CATEGORY);

    static WorldMap map;
    static Remnants remnants;
    static Settings settings;
    static Guide guide;
    static Timers timers;
    static Treasure treasure;
    static Steps steps;
    static Xp xp;
    static Music music;
    static Spotify spotify;
    static Session session;
    static ServerData server;

    public ElderHelper(IEventBus modBus) {
        settings = new Settings();
        guide = new Guide(settings);
        timers = new Timers(settings);
        treasure = new Treasure(settings);
        steps = new Steps(settings);
        xp = new Xp(settings);
        music = new Music(settings);
        spotify = new Spotify(settings);
        session = new Session();
        server = new ServerData(settings);
        map = new WorldMap();
        remnants = new Remnants();

        modBus.addListener((RegisterKeyMappingsEvent event) -> {
            event.registerCategory(CATEGORY);
            event.register(OPEN_MENU);
            event.register(MAP_TEXT);
            event.register(HIDE_HUD);
            event.register(MOVE_HUD);
            event.register(OPEN_MAP);
        });
        modBus.addListener((RegisterHudLayersEvent event) ->
            event.registerAboveAll(Identifier.fromNamespaceAndPath("elderhelper", "info"), Hud::render));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Pre event) -> treasure.beforeTick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> {
            Minecraft mc = Minecraft.getInstance();
            while (OPEN_MENU.consumeClick()) mc.gui.setScreen(new Menu());
            while (OPEN_MAP.consumeClick()) mc.gui.setScreen(new MapScreen());
            while (MAP_TEXT.consumeClick()) treasure.toggleText();
            while (HIDE_HUD.consumeClick()) settings.toggle("hud.visible");
            while (MOVE_HUD.consumeClick()) mc.gui.setScreen(new HudEditor());
            timers.tick();
            guide.tick(mc);
            treasure.afterTick(mc);
            settings.tick();
            spotify.tick();
            server.tick(mc);
            map.tick(mc);
            Waypoints.tick(mc);
            remnants.tick(mc);
        });
        // read only: what the server already puts on the screen
        NeoForge.EVENT_BUS.addListener((ClientChatReceivedEvent.System event) ->
            server.message(event.getMessage().getString(), event.isOverlay()));
        NeoForge.EVENT_BUS.addListener((CustomizeHudOverlayEvent.BossEventProgress event) ->
            server.bossBar(event.getBossEvent().getId().toString(), event.getBossEvent().getName().getString()));
        NeoForge.EVENT_BUS.addListener((ClientChatEvent event) -> {
            if (command(event.getMessage().trim())) event.setCanceled(true);
        });
    }

    static void say(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.sendSystemMessage(Component.literal("[Project Elder] " + Text.title(text)));
    }

    /** Chat shortcuts. Returns true if the line was a mod command and must not reach the server. */
    private static boolean command(String message) {
        String[] p = message.split("\\s+", 2);
        String arg = p.length > 1 ? p[1].trim() : "";
        switch (p[0].toLowerCase(Locale.ROOT)) {
            case "!elder" -> timers.print();
            case "!map" -> treasure.command(Minecraft.getInstance(), arg);
            case "!mapinfo" -> treasure.describeHeld(Minecraft.getInstance());
            case "!go" -> guide.go(Guide.key(arg));
            case "!stop" -> guide.stop();
            case "!dump" -> server.dump();
            case "!remnant" -> Remnants.learn();
            case "!mark" -> guide.mark(Guide.key(arg));
            case "!unmark" -> guide.unmark(Guide.key(arg));
            default -> {
                return false;
            }
        }
        return true;
    }
}
