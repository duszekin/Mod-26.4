package eldermod;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import net.neoforged.fml.loading.FMLPaths;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Controls the player's own Spotify through the official Web API (login with PKCE).
 * The password is only ever typed on Spotify's website. All requests run off the game thread.
 */
final class Spotify {
    static final String REDIRECT = "http://127.0.0.1:8888/callback";

    private record Reply(int code, String body) {}

    private final Settings settings;
    private final Path file = FMLPaths.CONFIGDIR.get().resolve("minebounds-spotify.txt");
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Minebounds Spotify");
        t.setDaemon(true);
        return t;
    });
    private volatile String refresh = "", access = "", song = "", status = "Not connected";
    private volatile long expires;
    private volatile boolean playing, waiting;
    private volatile int volume = 50;
    private int ticks;

    Spotify(Settings settings) {
        this.settings = settings;
        try {
            if (Files.exists(file)) {
                refresh = Files.readString(file).trim();
                if (!refresh.isEmpty()) status = "Connected";
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    boolean connected() {
        return !refresh.isEmpty();
    }

    boolean playing() {
        return playing;
    }

    String status() {
        return status;
    }

    String nowPlaying() {
        return song;
    }

    void copyRedirect() {
        Minecraft.getInstance().keyboardHandler.setClipboard(REDIRECT);
        status = "Address copied";
    }

    void logout() {
        worker.execute(() -> {
            refresh = access = song = "";
            status = "Logged out";
            try {
                Files.deleteIfExists(file);
            } catch (IOException e) {
                status = "Could not delete the saved login";
            }
        });
    }

    void login() {
        String client = settings.get("spotify.client", "");
        if (!client.matches("[A-Za-z0-9]{16,64}")) {
            status = "Paste your Client ID first";
            return;
        }
        if (waiting) return;
        waiting = true;
        String verifier = random(64), state = random(16);
        Thread listener = new Thread(() -> {
            try (ServerSocket server = new ServerSocket(8888, 5, InetAddress.getByName("127.0.0.1"))) {
                server.setSoTimeout(180_000);
                byte[] hash = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
                String url = "https://accounts.spotify.com/authorize?response_type=code&client_id=" + client
                    + "&redirect_uri=" + encode(REDIRECT) + "&state=" + state
                    + "&code_challenge_method=S256&code_challenge=" + Base64.getUrlEncoder().withoutPadding().encodeToString(hash)
                    + "&scope=" + encode("user-read-playback-state user-modify-playback-state");
                status = "Log in on the page in your web browser";
                Minecraft.getInstance().execute(() -> Util.getPlatform().openUri(URI.create(url)));
                String code = null;
                long end = System.currentTimeMillis() + 180_000;
                while (code == null && System.currentTimeMillis() < end) {
                    try (Socket socket = server.accept()) {
                        socket.setSoTimeout(10_000);
                        String line = new BufferedReader(new InputStreamReader(socket.getInputStream(),
                            StandardCharsets.US_ASCII)).readLine();
                        boolean ours = line != null && state.equals(query(line, "state"));
                        if (ours) code = query(line, "code");
                        String page = ours && code != null ? "Connected. Go back to Minecraft." : "Login was not completed.";
                        socket.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nConnection: close\r\n\r\n"
                            + page).getBytes(StandardCharsets.US_ASCII));
                        if (ours && code == null) break;
                    }
                }
                if (code == null) {
                    status = "Login cancelled";
                    return;
                }
                boolean ok = token("grant_type=authorization_code&client_id=" + client + "&code=" + encode(code)
                    + "&redirect_uri=" + encode(REDIRECT) + "&code_verifier=" + verifier);
                status = ok ? "Connected" : "Spotify refused the login. Check the Client ID";
            } catch (Exception e) {
                e.printStackTrace();
                status = "Login failed or timed out";
            } finally {
                waiting = false;
            }
        }, "Minebounds Spotify login");
        listener.setDaemon(true);
        listener.start();
    }

    void toggle() {
        boolean was = playing;
        playing = !was;
        command("PUT", was ? "/pause" : "/play");
    }

    void next() {
        command("POST", "/next");
    }

    void previous() {
        command("POST", "/previous");
    }

    void volume(int by) {
        volume = Math.max(0, Math.min(100, volume + by));
        command("PUT", "/volume?volume_percent=" + volume);
    }

    /** Asks what is playing every few seconds, but only while it is being shown. */
    void tick() {
        if (++ticks % 100 != 0 || !connected()) return;
        boolean shown = "true".equals(settings.get("hud.music", "false")) || Minecraft.getInstance().gui.screen() instanceof Menu;
        if (shown && "true".equals(settings.get("music.spotify", "false"))) worker.execute(this::poll);
    }

    private void command(String method, String path) {
        worker.execute(() -> {
            try {
                Reply reply = api(method, path);
                if (reply.code() == 404) status = "Open Spotify and play something first";
                else if (reply.code() == 403) status = "Spotify says no. Premium is needed";
                else if (reply.code() >= 400) status = "Spotify error " + reply.code();
                else status = "Connected";
                Thread.sleep(600);
                poll();
            } catch (Exception e) {
                status = "Could not reach Spotify";
            }
        });
    }

    private void poll() {
        try {
            Reply reply = api("GET", "");
            if (reply.code() != 200) {
                song = "";
                playing = false;
                return;
            }
            JsonObject json = JsonParser.parseString(reply.body()).getAsJsonObject();
            playing = json.get("is_playing").getAsBoolean();
            if (json.has("device")) {
                var level = json.getAsJsonObject("device").get("volume_percent");
                if (level != null && !level.isJsonNull()) volume = level.getAsInt();
            }
            if (!json.has("item") || json.get("item").isJsonNull()) {
                song = "";
                return;
            }
            JsonObject item = json.getAsJsonObject("item");
            String name = item.get("name").getAsString();
            if (item.has("artists")) {
                name += " - " + item.getAsJsonArray("artists").get(0).getAsJsonObject().get("name").getAsString();
            }
            song = name;
        } catch (Exception e) {
            status = "Could not reach Spotify";
        }
    }

    private Reply api(String method, String path) throws IOException {
        if (System.currentTimeMillis() > expires) {
            token("grant_type=refresh_token&client_id=" + settings.get("spotify.client", "")
                + "&refresh_token=" + encode(refresh));
        }
        HttpURLConnection c = open("https://api.spotify.com/v1/me/player" + path);
        c.setRequestMethod(method);
        c.setRequestProperty("Authorization", "Bearer " + access);
        if (!method.equals("GET")) {
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(0);
            c.getOutputStream().close();
        }
        return read(c);
    }

    private boolean token(String form) throws IOException {
        HttpURLConnection c = open("https://accounts.spotify.com/api/token");
        c.setRequestMethod("POST");
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        c.setDoOutput(true);
        c.getOutputStream().write(form.getBytes(StandardCharsets.UTF_8));
        Reply reply = read(c);
        if (reply.code() != 200) return false;
        JsonObject json = JsonParser.parseString(reply.body()).getAsJsonObject();
        access = json.get("access_token").getAsString();
        expires = System.currentTimeMillis() + (json.get("expires_in").getAsLong() - 60) * 1000;
        if (json.has("refresh_token")) {
            refresh = json.get("refresh_token").getAsString();
            Files.writeString(file, refresh);
        }
        return true;
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        return c;
    }

    private static Reply read(HttpURLConnection c) throws IOException {
        int code = c.getResponseCode();
        try (InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream()) {
            return new Reply(code, in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static String query(String requestLine, String name) {
        String[] parts = requestLine.split(" ");
        int q = parts.length > 1 ? parts[1].indexOf('?') : -1;
        if (q < 0) return null;
        for (String pair : parts[1].substring(q + 1).split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2 && kv[0].equals(name)) return URLDecoder.decode(kv[1], StandardCharsets.UTF_8);
        }
        return null;
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    private static String random(int length) {
        String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        SecureRandom random = new SecureRandom();
        StringBuilder out = new StringBuilder(length);
        for (int i = 0; i < length; i++) out.append(chars.charAt(random.nextInt(chars.length())));
        return out.toString();
    }
}
