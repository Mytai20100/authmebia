package com.authmebia.api;

import com.authmebia.AuthMeBia;
import com.authmebia.api.Discord;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.bukkit.entity.Player;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public class Welcome {
    private static final String MOJANG_PROFILE_URL = "https://api.mojang.com/users/profiles/minecraft/";
    private static final String MOJANG_SESSION_URL = "https://sessionserver.mojang.com/session/minecraft/profile/";
    private static final Pattern VALID_NAME = Pattern.compile("^[A-Za-z0-9_]{1,16}$");
    private static final Pattern HEX_ID = Pattern.compile("^[0-9a-fA-F]{32}$");
    private static final long SKIN_CACHE_MS = 10L * 60L * 1000L;
    private static final Map<String, CachedSkin> MOJANG_SKIN_CACHE = new ConcurrentHashMap<>();
    private record CachedSkin(String url, long at) {}
    private record HttpResult(int code, String body) {}

    private final AuthMeBia plugin;
    public Welcome(AuthMeBia plugin) {
        this.plugin = plugin;
    }
    public void handle(Player player, boolean firstJoin) {
        handle(player, firstJoin, false);
    }
    public void handle(Player player, boolean firstJoin, boolean force) {
        boolean imageEnabled = plugin.cfg().welcomeImageEnabled();
        boolean discordEnabled = force ? hasWebhook() : plugin.cfg().discordNotifyEnabled(firstJoin);
        if (!imageEnabled) {
            if (discordEnabled) sendDiscordMessage(player, firstJoin);
            return;
        }
        try {
            File jsonFile = new File(plugin.getDataFolder(), "welcome.json");
            if (!jsonFile.exists()) {
                if (discordEnabled) {
                    plugin.getLogger().warning("welcome.json is missing; falling back to the Discord text message");
                    sendDiscordMessage(player, firstJoin);
                } else {
                    plugin.getLogger().warning("welcome.json is missing; skipping welcome image");
                }
                return;
            }
            String raw = Files.readString(jsonFile.toPath());
            if (raw.contains("{player_avatar}")) {
                waitForSkinTexture(player);
            }
            JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
            JsonObject sizeObj = root.getAsJsonObject("welcome_size");
            int width = sizeObj.get("width").getAsInt();
            int height = sizeObj.get("height").getAsInt();
            int radial = root.has("radial") ? root.get("radial").getAsInt() : 0;
            BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = canvas.createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                if (radial > 0) {
                    g.setClip(new RoundRectangle2D.Double(0, 0, width, height, radial, radial));
                }
                JsonArray layers = root.getAsJsonArray("layers");
                layers.asList().stream()
                        .map(JsonElement::getAsJsonObject)
                        .sorted((a, b) -> {
                            int za = a.has("z") ? a.get("z").getAsInt() : 0;
                            int zb = b.has("z") ? b.get("z").getAsInt() : 0;
                            return Integer.compare(za, zb);
                        })
                        .forEach(layer -> drawLayer(g, layer, player, width, height));
            } finally {
                g.dispose();
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(canvas, "png", out);
            byte[] imageBytes = out.toByteArray();
            if (discordEnabled) {
                String webhook = plugin.cfg().discordWebhook();
                if (!webhook.isEmpty()) {
                    Discord.sendImage(plugin.httpClient(), webhook, imageBytes,
                            "welcome_" + player.getName() + ".png",
                            caption(player, firstJoin));
                }
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Welcome image error: " + e.getMessage());
            if (discordEnabled) sendDiscordMessage(player, firstJoin);
        }
    }

    private void sendDiscordMessage(Player player, boolean firstJoin) {
        String webhook = plugin.cfg().discordWebhook();
        if (webhook == null || webhook.isBlank()) return;
        String rawTitle = plugin.cfg().discordNotifyTitle(firstJoin, player.getName());
        String rawContent = plugin.cfg().discordNotifyContent(firstJoin, player.getName());
        boolean showAvatar = hasAvatarToken(rawTitle) || hasAvatarToken(rawContent);
        String title = DiscordMarkdown.render(stripAvatar(rawTitle));
        String content = DiscordMarkdown.render(stripAvatar(rawContent));
        byte[] avatar = null;
        if (showAvatar) {
            waitForSkinTexture(player);
            avatar = playerHeadPng(player);
            if (avatar == null) {
                plugin.getLogger().info("Discord notification for " + player.getName()
                        + " has no avatar: no skin texture in the player profile and no Mojang skin for this name.");
            }
        }
        JsonObject payload = Discord.componentsV2(title, content,
                avatar != null ? "attachment://player_head.png" : null);
        if (avatar != null) {
            Discord.sendComponents(plugin.httpClient(), webhook.trim(), payload,
                    avatar, "player_head.png");
        } else {
            Discord.sendComponents(plugin.httpClient(), webhook.trim(), payload);
        }
    }

    private String caption(Player player, boolean firstJoin) {
        String title = DiscordMarkdown.render(stripAvatar(
                plugin.cfg().discordNotifyTitle(firstJoin, player.getName())));
        String content = DiscordMarkdown.render(stripAvatar(
                plugin.cfg().discordNotifyContent(firstJoin, player.getName())));
        String caption = title.isBlank() ? content
                : content.isBlank() ? title : title + "\n" + content;
        return caption.length() <= 2000 ? caption : caption.substring(0, 2000);
    }

    private static boolean hasAvatarToken(String raw) {
        return raw != null && raw.contains("{player_avatar}");
    }

    private static String stripAvatar(String raw) {
        return raw == null ? "" : raw.replace("{player_avatar}", "").trim();
    }

    /**
     * Renders the player's head from the skin texture already attached to the
     * profile and returns it as a PNG. The image is uploaded with the webhook
     * message, so notifications do not depend on an external avatar service.
     */
    private byte[] playerHeadPng(Player player) {
        BufferedImage head = fetchPlayerHead(player);
        if (head == null) return null;
        int size = 128;
        BufferedImage scaled = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = scaled.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(head, 0, 0, size, size, null);
        } finally {
            g.dispose();
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(scaled, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            plugin.getLogger().warning("Player head render error: " + e.getMessage());
            return null;
        }
    }

    private boolean hasWebhook() {
        String webhook = plugin.cfg().discordWebhook();
        return webhook != null && !webhook.isBlank();
    }

    private void drawLayer(Graphics2D g, JsonObject layer, Player player, int canvasW, int canvasH) {
        try {
            String name = layer.has("name") ? layer.get("name").getAsString() : "";
            int x = layer.has("x") ? layer.get("x").getAsInt() : 0;
            int y = layer.has("y") ? layer.get("y").getAsInt() : 0;
            int size = layer.has("size") ? layer.get("size").getAsInt() : 64;

            if (name.equals("background")) {
                if (layer.has("color")) {
                    g.setColor(Color.decode(layer.get("color").getAsString()));
                    g.fillRect(0, 0, canvasW, canvasH);
                }
                if (layer.has("patch")) {
                    String patch = layer.get("patch").getAsString();
                    File f = new File(plugin.getDataFolder(), patch);
                    if (f.exists()) {
                        BufferedImage bg = ImageIO.read(f);
                        g.drawImage(bg, 0, 0, canvasW, canvasH, null);
                    }
                } else if (layer.has("url")) {
                    BufferedImage bg = fetchImage(layer.get("url").getAsString());
                    if (bg != null) g.drawImage(bg, 0, 0, canvasW, canvasH, null);
                }
                return;
            }
            if (layer.has("patch")) {
                String patch = layer.get("patch").getAsString();
                if (patch.equals("{player_avatar}")) {
                    BufferedImage avatar = fetchPlayerHead(player);
                    if (avatar != null) g.drawImage(avatar, x, y, size, size, null);
                } else {
                    File f = new File(plugin.getDataFolder(), patch);
                    if (f.exists()) {
                        BufferedImage img = ImageIO.read(f);
                        g.drawImage(img, x, y, size, size, null);
                    }
                }
            } else if (layer.has("url")) {
                BufferedImage img = fetchImage(layer.get("url").getAsString());
                if (img != null) g.drawImage(img, x, y, size, size, null);
            }
            if (layer.has("color") && layer.has("font")) {
                String text = name.equals("player_name") ? player.getName() : name;
                g.setColor(Color.decode(layer.get("color").getAsString()));
                String font = layer.get("font").getAsString();
                g.setFont(new Font(font, Font.PLAIN, size));
                g.drawString(text, x, y + size);
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Layer draw error: " + e.getMessage());
        }
    }
    private boolean hasSkinTexture(Player player) {
        try {
            org.bukkit.profile.PlayerTextures textures = player.getPlayerProfile().getTextures();
            return textures != null && textures.getSkin() != null;
        } catch (Throwable t) {
            return false;
        }
    }
    private void waitForSkinTexture(Player player) {
        if (hasSkinTexture(player) || org.bukkit.Bukkit.isPrimaryThread()) return;
        for (int attempt = 0; attempt < 4 && player.isOnline(); attempt++) {
            try {
                Thread.sleep(500L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            if (hasSkinTexture(player)) return;
        }
    }

    private BufferedImage fetchPlayerHead(Player player) {
        // 1) Skin texture already attached to the profile (online-mode, or a
        //    skin plugin such as SkinsRestorer).
        try {
            org.bukkit.profile.PlayerTextures textures = player.getPlayerProfile().getTextures();
            URL skinUrl = textures != null ? textures.getSkin() : null;
            if (skinUrl != null) {
                BufferedImage fullSkin = fetchImageFromUrl(skinUrl);
                if (fullSkin != null) {
                    return cropHead(fullSkin);
                }
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Skin texture read error: " + e.getMessage());
        }
        try {
            URL mojangSkin = lookupMojangSkin(player.getName());
            if (mojangSkin != null) {
                BufferedImage fullSkin = fetchImageFromUrl(mojangSkin);
                if (fullSkin != null) {
                    return cropHead(fullSkin);
                }
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Mojang skin lookup error: " + e.getMessage());
        }
        return null;
    }
    private URL lookupMojangSkin(String name) throws IOException {
        if (name == null || !VALID_NAME.matcher(name).matches()) return null;
        String key = name.toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        CachedSkin cached = MOJANG_SKIN_CACHE.get(key);
        if (cached != null && now - cached.at() < SKIN_CACHE_MS) {
            return cached.url() == null ? null : new URL(cached.url());
        }

        HttpResult profile = httpGet(MOJANG_PROFILE_URL + name);
        if (profile == null) return null;
        if (profile.code() == 204 || profile.code() == 404) {
            MOJANG_SKIN_CACHE.put(key, new CachedSkin(null, now));
            return null;
        }
        if (profile.code() != 200) return null;
        String id = jsonString(profile.body(), "id");
        if (id == null || !HEX_ID.matcher(id).matches()) return null;

        HttpResult session = httpGet(MOJANG_SESSION_URL + id);
        if (session == null) return null;
        if (session.code() == 204 || session.code() == 404) {
            MOJANG_SKIN_CACHE.put(key, new CachedSkin(null, now));
            return null;
        }
        if (session.code() != 200) return null;

        String skin = extractSkinUrl(session.body());
        MOJANG_SKIN_CACHE.put(key, new CachedSkin(skin, now));
        return skin == null ? null : new URL(skin);
    }

    private String extractSkinUrl(String sessionJson) {
        try {
            JsonObject root = JsonParser.parseString(sessionJson).getAsJsonObject();
            JsonArray props = root.getAsJsonArray("properties");
            if (props == null) return null;
            for (JsonElement el : props) {
                JsonObject prop = el.getAsJsonObject();
                if (!prop.has("name") || !"textures".equals(prop.get("name").getAsString())) continue;
                String decoded = new String(
                        Base64.getDecoder().decode(prop.get("value").getAsString()),
                        StandardCharsets.UTF_8);
                JsonObject textures = JsonParser.parseString(decoded).getAsJsonObject()
                        .getAsJsonObject("textures");
                if (textures == null || !textures.has("SKIN")) return null;
                JsonObject skin = textures.getAsJsonObject("SKIN");
                return skin.has("url") ? skin.get("url").getAsString() : null;
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Mojang skin parse error: " + e.getMessage());
        }
        return null;
    }

    private static String jsonString(String json, String field) {
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            return o.has(field) && !o.get(field).isJsonNull() ? o.get(field).getAsString() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private HttpResult httpGet(String url) {
        Request req = new Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "mytai20100/authmebia")
                .get()
                .build();
        try (Response resp = plugin.httpClient().newCall(req).execute()) {
            String body = resp.body() == null ? "" : resp.body().string();
            return new HttpResult(resp.code(), body);
        } catch (IOException e) {
            plugin.getLogger().warning("Mojang request failed: " + e.getMessage());
            return null;
        }
    }

    private BufferedImage fetchImageFromUrl(URL url) {
        try {
            Request req = new Request.Builder().url(url.toString()).build();
            try (Response resp = plugin.httpClient().newCall(req).execute()) {
                if (resp.isSuccessful() && resp.body() != null) {
                    return ImageIO.read(resp.body().byteStream());
                }
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Skin image fetch error: " + e.getMessage());
        }
        return null;
    }
    private BufferedImage cropHead(BufferedImage skin) {
        int headSize = 8;
        BufferedImage head = new BufferedImage(headSize, headSize, BufferedImage.TYPE_INT_ARGB);
        Graphics2D hg = head.createGraphics();
        try {
            hg.drawImage(skin, 0, 0, headSize, headSize, 8, 8, 16, 16, null);
            if (skin.getWidth() >= 64 && skin.getHeight() >= 32) {
                hg.drawImage(skin, 0, 0, headSize, headSize, 40, 8, 48, 16, null);
            }
        } finally {
            hg.dispose();
        }
        return head;
    }
    private BufferedImage fetchImage(String url) {
        try {
            Request req = new Request.Builder().url(url).build();
            try (Response resp = plugin.httpClient().newCall(req).execute()) {
                if (resp.isSuccessful() && resp.body() != null) {
                    return ImageIO.read(resp.body().byteStream());
                }
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Image fetch error: " + e.getMessage());
        }
        return null;
    }
}
