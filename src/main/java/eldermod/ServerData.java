package eldermod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads what the server already shows the player (sidebar, boss bars, action bar, server messages and
 * open menus) and feeds it into the progress tracker. Nothing is ever sent to the server.
 */
final class ServerData {
    private static final String NUM = "([0-9][0-9,]*(?:\\.[0-9]+)?\\s*[kmbt]?)";
    private static final Pattern PRESTIGE = Pattern.compile("\\bprestige(?:\\s+level)?\\s*[:»>|\\-]?\\s*\\[?([0-9]{1,2})\\b");
    private static final Pattern RANK = Pattern.compile("\\b(?:rank|mine)\\s*[:»>|\\-]\\s*\\[?([a-z])(?![a-z0-9])");
    private static final Pattern OF = Pattern.compile(NUM + "\\s*/\\s*" + NUM);
    private static final Pattern GAIN = Pattern.compile("\\+\\s*" + NUM + "\\s*(?:mining\\s+)?(?:xp|exp|experience)\\b");
    private static final Pattern STAT = Pattern.compile(
        "^\\W*(money|balance|bank|tokens?|shards?|gems?|beacons?|keys?|blocks(?: mined| broken)?|multiplier|level)\\s*[:»>|\\-]\\s*(\\S.*)$");
    /** The bottom-right pickaxe bar reads like 3-K: prestige 3, rank K. */
    private static final Pattern BAR = Pattern.compile("(?<![0-9.,])([0-9]{1,2})-([A-Z])(?![A-Za-z])");
    private static final String SMALL = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡʏᴢ";
    private static final String PLAIN = "abcdefghijklmnopqrstuvwyz";

    /** One number from the sidebar and what it was when first seen. */
    record Stat(String value, double now, double first) {
        String gained() {
            double d = now - first;
            return d > 0 ? "+" + Hud.shortNumber(d) : "";
        }
    }

    private final Settings settings;
    private final List<String> sidebar = new ArrayList<>();
    private String sidebarTitle = "";
    private final Map<String, String> bossBars = new LinkedHashMap<>();
    private final ArrayDeque<String> messages = new ArrayDeque<>();
    private String actionBar = "";
    private String menuDump = "";
    final Map<String, Stat> stats = new LinkedHashMap<>();
    private long xpSeen, lastGain, barSeen;
    private final Map<String, String> rawBars = new LinkedHashMap<>();
    private String rawAction = "";
    private int ticks;

    ServerData(Settings settings) {
        this.settings = settings;
    }

    boolean auto() {
        return settings.on("xp.auto");
    }

    /** True while the server itself is telling us the XP, so the mod must not also guess it. */
    boolean liveXp() {
        long now = System.currentTimeMillis();
        return auto() && (now - xpSeen < 15_000 || now - lastGain < 60_000);
    }

    boolean connected() {
        return !sidebar.isEmpty();
    }

    String status() {
        if (liveXp()) return "Live from the server";
        if (auto() && System.currentTimeMillis() - barSeen < 30_000) return "Rank synced, counting your blocks";
        return connected() && auto() ? "Reading the server, counting your blocks" : "Counting your blocks";
    }

    void tick(Minecraft mc) {
        if (++ticks % 10 != 0) return;
        if (mc.level == null || mc.player == null) {
            sidebar.clear();
            bossBars.clear();
            stats.clear();
            return;
        }
        readSidebar(mc);
        readMenu(mc);
        if (auto()) apply();
    }

    private void readSidebar(Minecraft mc) {
        sidebar.clear();
        sidebarTitle = "";
        Scoreboard board = mc.level.getScoreboard();
        Objective objective = board.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (objective == null) return;
        sidebarTitle = clean(objective.getDisplayName().getString());
        board.listPlayerScores(objective).stream()
            .filter(e -> !e.isHidden())
            .sorted(Comparator.comparingInt(PlayerScoreEntry::value).reversed())
            .limit(15)
            .forEach(e -> {
                String line = clean(PlayerTeam.formatNameForTeam(board.getPlayersTeam(e.owner()), e.ownerName()).getString());
                if (!line.isBlank()) sidebar.add(line);
            });
    }

    /** Remembers the last server menu that was open, for the saved report. */
    private void readMenu(Minecraft mc) {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) return;
        StringBuilder out = new StringBuilder("Menu: " + clean(screen.getTitle().getString()) + "\n");
        int shown = 0;
        for (Slot slot : screen.getMenu().slots) {
            if (slot.container == mc.player.getInventory() || slot.getItem().isEmpty()) continue;
            out.append("  [").append(clean(slot.getItem().getHoverName().getString())).append("]\n");
            ItemLore lore = slot.getItem().get(DataComponents.LORE);
            if (lore != null) {
                for (Component line : lore.lines()) out.append("      ").append(clean(line.getString())).append('\n');
            }
            shown++;
        }
        if (shown > 0) menuDump = out.toString();
    }

    void bossBar(String id, String text) {
        bossBars.put(id, clean(text));
        rawBars.put(id, text);
        while (bossBars.size() > 8) {
            String oldest = bossBars.keySet().iterator().next();
            bossBars.remove(oldest);
            rawBars.remove(oldest);
        }
    }

    /** A message from the server (not typed by a player). */
    void message(String raw, boolean overlay) {
        String text = clean(raw);
        if (text.isBlank() || text.startsWith("[Project Elder]")) return;
        if (overlay) {
            actionBar = text;
            rawAction = raw;
        } else {
            messages.add(text);
            while (messages.size() > 25) messages.removeFirst();
        }
        // the answer to /xpinfo
        String lower = text.toLowerCase(Locale.ROOT);
        Matcher of = OF.matcher(lower);
        if (auto() && !overlay && (lower.startsWith("xp") || lower.startsWith("mining xp") || lower.startsWith("rank xp")) && of.find()) {
            ElderHelper.xp.fromServer((int) number(of.group(1)), (int) number(of.group(2)));
        }
        Matcher gain = GAIN.matcher(text.toLowerCase(Locale.ROOT));
        // in chat the gain must start the line, so quoted text is never counted
        if (auto() && gain.find() && (overlay || gain.start() < 3)) {
            double xp = number(gain.group(1));
            lastGain = System.currentTimeMillis();
            // when the sidebar shows XP, apply() already counts the change
            if (System.currentTimeMillis() - xpSeen > 15_000) {
                ElderHelper.session.gained(xp);
                ElderHelper.xp.add((int) Math.min(xp, 1_000_000));
            }
        }
    }

    private void apply() {
        Integer prestige = null;
        Character rank = null;
        int done = -1, need = -1;
        List<String> lines = new ArrayList<>(sidebar);
        lines.addAll(bossBars.values());
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).toLowerCase(Locale.ROOT);
            // some sidebars put the label on one line and the value on the next
            if (line.matches("\\W*(prestige|rank|mine|xp|experience)\\W*") && i + 1 < lines.size()) {
                line = line.replaceAll("\\W", "") + ": " + lines.get(i + 1).toLowerCase(Locale.ROOT).trim();
            }
            Matcher m = PRESTIGE.matcher(line);
            if (m.find() && !line.contains("prestige point")) prestige = Integer.parseInt(m.group(1));
            m = RANK.matcher(line);
            if (m.find()) rank = Character.toUpperCase(m.group(1).charAt(0));
            if (line.contains("xp") || line.contains("experience")) {
                m = OF.matcher(line);
                if (m.find()) {
                    done = (int) Math.min(number(m.group(1)), Integer.MAX_VALUE);
                    need = (int) Math.min(number(m.group(2)), Integer.MAX_VALUE);
                }
            }
            m = STAT.matcher(line);
            if (m.find()) remember(Text.title(m.group(1)), lines.get(i), m.group(2));
        }
        // the pickaxe bar wins over anything guessed from the sidebar
        List<String> bars = new ArrayList<>(bossBars.values());
        bars.add(actionBar);
        bars.addAll(sidebar);
        for (String line : bars) {
            Matcher m = BAR.matcher(line);
            if (!m.find()) continue;
            int p = Integer.parseInt(m.group(1));
            char r = m.group(2).charAt(0);
            if (p > 40 || r - 'A' >= Math.min(26, 7 + 3 * p)) continue;
            prestige = p;
            rank = r;
            barSeen = System.currentTimeMillis();
            break;
        }
        Xp xp = ElderHelper.xp;
        if (prestige != null && prestige <= 40 && prestige != xp.prestige()) xp.setPrestige(prestige);
        if (rank != null && (rank - 'A' != xp.rank() || !settings.data.containsKey("xp.rank"))) {
            // a new rank starts with an empty bar
            if (settings.data.containsKey("xp.rank")) xp.setDone(0);
            xp.setRank(String.valueOf(rank));
        }
        if (done >= 0 && need > 0) {
            if (xpSeen > 0 && done > xp.done()) ElderHelper.session.gained(done - xp.done());
            xpSeen = System.currentTimeMillis();
            xp.fromServer(done, need);
        }
    }

    private void remember(String name, String line, String lower) {
        int at = line.toLowerCase(Locale.ROOT).lastIndexOf(lower);
        String value = at >= 0 ? line.substring(at).trim() : lower.trim();
        Matcher m = Pattern.compile(NUM).matcher(lower);
        double now = m.find() ? number(m.group(1)) : 0;
        Stat old = stats.get(name);
        stats.put(name, new Stat(value, now, old == null ? now : old.first()));
    }

    static double number(String text) {
        String s = text.replace(",", "").replace(" ", "").toLowerCase(Locale.ROOT);
        if (s.isEmpty()) return 0;
        int unit = "kmbt".indexOf(s.charAt(s.length() - 1));
        if (unit >= 0) s = s.substring(0, s.length() - 1);
        try {
            return Double.parseDouble(s) * Math.pow(1000, unit + 1);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Strips colour codes and turns fancy letters into normal ones. */
    static String clean(String text) {
        String s = Normalizer.normalize(text.replaceAll("§.", ""), Normalizer.Form.NFKC);
        StringBuilder out = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            int i = SMALL.indexOf(c);
            if (i >= 0) out.append(PLAIN.charAt(i));
            else if (Character.getType(c) != Character.PRIVATE_USE) out.append(c);
        }
        return out.toString().trim();
    }

    private static String escape(String text) {
        StringBuilder out = new StringBuilder();
        for (char c : text.toCharArray()) {
            if (c >= 32 && c < 127) out.append(c);
            else out.append(String.format("\\u%04x", (int) c));
        }
        return out.toString();
    }

    /** Writes everything the mod can see to a file, so the reader can be matched to the server. */
    void dump() {
        Minecraft mc = Minecraft.getInstance();
        StringBuilder out = new StringBuilder("Sidebar title: " + sidebarTitle + "\n");
        for (String line : sidebar) out.append("  ").append(line).append('\n');
        out.append("Boss bars:\n");
        for (String line : bossBars.values()) out.append("  ").append(line).append('\n');
        out.append("Action bar: ").append(actionBar).append('\n');
        if (mc.player != null) {
            out.append("XP bar: level ").append(mc.player.experienceLevel).append(", ")
                .append(Math.round(mc.player.experienceProgress * 100)).append("%\n");
        }
        out.append("Server messages:\n");
        for (String line : messages) out.append("  ").append(line).append('\n');
        out.append(menuDump);
        out.append("Raw boss bars:\n");
        for (String line : rawBars.values()) out.append("  ").append(escape(line)).append('\n');
        out.append("Raw action bar: ").append(escape(rawAction)).append('\n');
        Path file = Platform.configDir().resolve("minebounds-server.txt");
        try {
            Files.writeString(file, out.toString());
            ElderHelper.say("Saved what the server shows to config/minebounds-server.txt");
        } catch (IOException e) {
            ElderHelper.say("Could not save the server file");
        }
    }
}
