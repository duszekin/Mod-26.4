package eldermod;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.Locale;

public final class ElderHelper implements ClientModInitializer {
    static final KeyMapping.Category CATEGORY =
        KeyMapping.Category.register(Identifier.fromNamespaceAndPath("elderhelper", "main"));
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
    static Boost boost;
    static Settings settings;
    static Guide guide;
    static Timers timers;
    static Treasure treasure;
    static Xp xp;
    static Music music;
    static Session session;
    static ServerData server;

    @Override
    public void onInitializeClient() {
        settings = new Settings();
        guide = new Guide(settings);
        timers = new Timers(settings);
        treasure = new Treasure(settings);
        xp = new Xp(settings);
        music = new Music(settings);
        session = new Session();
        server = new ServerData(settings);
        map = new WorldMap();
        remnants = new Remnants();
        boost = new Boost();

        for (KeyMapping key : new KeyMapping[] {OPEN_MENU, MAP_TEXT, HIDE_HUD, MOVE_HUD, OPEN_MAP}) {
            KeyMappingHelper.registerKeyMapping(key);
        }
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("elderhelper", "info"), Hud::render);
        ClientTickEvents.START_CLIENT_TICK.register(mc -> treasure.beforeTick(mc));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (OPEN_MENU.consumeClick()) mc.gui.setScreen(new Menu());
            while (OPEN_MAP.consumeClick()) mc.gui.setScreen(new MapScreen());
            while (MAP_TEXT.consumeClick()) treasure.toggleText();
            while (HIDE_HUD.consumeClick()) settings.toggle("hud.visible");
            while (MOVE_HUD.consumeClick()) mc.gui.setScreen(new HudEditor());
            timers.tick();
            guide.tick(mc);
            treasure.afterTick(mc);
            settings.tick();
            server.tick(mc);
            map.tick(mc);
            Waypoints.tick(mc);
            remnants.tick(mc);
            boost.tick(mc);
            xp.alert(mc);
        });
        // read only: what the server already puts on the screen (boss bars come through BossBarMixin)
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> server.message(message.getString(), overlay));
        ClientSendMessageEvents.ALLOW_CHAT.register(message -> !command(message.trim()));
    }

    public static void bossBar(String id, String name) {
        if (server != null) server.bossBar(id, name);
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
