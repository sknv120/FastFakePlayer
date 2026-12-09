package dev.jiaren.fastfakeplayer.core.skin;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import dev.jiaren.fastfakeplayer.api.BotSkin;
import dev.jiaren.fastfakeplayer.core.config.PluginConfig;

import java.io.IOException;
import java.lang.reflect.Type;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;

public final class SkinService {
    private static final Type CACHE_MAP_TYPE = new TypeToken<Map<String, BotSkin>>() { }.getType();
    private static final long NEGATIVE_CACHE_TTL_MS = 10 * 60_000L;

    private final PluginConfig config;
    private final Logger logger;
    private final Path cacheFile;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final Map<String, BotSkin> cache = new ConcurrentHashMap<>();
    private final Map<String, Long> negativeCacheUntil = new ConcurrentHashMap<>();
    private final Map<String, CompletableFuture<Optional<BotSkin>>> inFlight = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "FFP-SkinFetcher");
        t.setDaemon(true);
        return t;
    });
    private final HttpClient httpClient;

    public SkinService(Path dataFolder, PluginConfig config, Logger logger) {
        this.config = config;
        this.logger = logger;
        this.cacheFile = dataFolder.resolve("data").resolve("skin-cache.json");
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofMillis(config.getSkinFetchTimeoutMs()))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
        loadCacheFromDisk();
    }

    public Optional<BotSkin> getCachedSkin(String skinName) {
        if (skinName == null || skinName.isBlank()) {
            return Optional.empty();
        }
        String key = skinName.trim().toLowerCase(Locale.ROOT);
        BotSkin skin = cache.get(key);
        if (skin == null || !skin.isValid()) {
            return Optional.empty();
        }
        long ttlMillis = config.getSkinCacheTtlMinutes() * 60_000L;
        if (System.currentTimeMillis() - skin.fetchedAtMillis() > ttlMillis) {
            cache.remove(key, skin);
            return Optional.empty();
        }
        return Optional.of(skin);
    }

    public CompletableFuture<Optional<BotSkin>> fetchSkinAsync(String skinName) {
        if (skinName == null || skinName.isBlank() || !config.isEnableSkinFetch()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        Optional<BotSkin> cached = getCachedSkin(skinName);
        if (cached.isPresent()) {
            return CompletableFuture.completedFuture(cached);
        }

        String trimmed = skinName.trim();
        String key = trimmed.toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        Long blockedUntil = negativeCacheUntil.get(key);
        if (blockedUntil != null) {
            if (now < blockedUntil) {
                return CompletableFuture.completedFuture(Optional.empty());
            }
            negativeCacheUntil.remove(key, blockedUntil);
        }

        return inFlight.computeIfAbsent(key, k -> CompletableFuture.supplyAsync(() -> {
            Optional<BotSkin> fetched = fetchFromMojang(trimmed);
            if (fetched.isEmpty()) {
                fetched = fetchFromAshcon(trimmed);
            }
            if (fetched.isPresent()) {
                cache.put(k, fetched.get());
                negativeCacheUntil.remove(k);
                saveCacheToDisk();
            } else {
                negativeCacheUntil.put(k, System.currentTimeMillis() + NEGATIVE_CACHE_TTL_MS);
            }
            return fetched;
        }, executor).whenComplete((res, ex) -> inFlight.remove(k)));
    }

    private Optional<BotSkin> fetchFromMojang(String skinName) {
        try {
            String encoded = URLEncoder.encode(skinName, StandardCharsets.UTF_8);
            HttpRequest profileReq = HttpRequest.newBuilder()
                .uri(URI.create("https://api.mojang.com/users/profiles/minecraft/" + encoded))
                .timeout(Duration.ofMillis(config.getSkinFetchTimeoutMs()))
                .header("User-Agent", "FastFakePlayer/1.1")
                .GET()
                .build();

            HttpResponse<String> profileResp = httpClient.send(profileReq, HttpResponse.BodyHandlers.ofString());
            if (profileResp.statusCode() != 200 || profileResp.body() == null || profileResp.body().isBlank()) {
                return Optional.empty();
            }

            JsonObject profileObj = JsonParser.parseString(profileResp.body()).getAsJsonObject();
            if (!profileObj.has("id")) {
                return Optional.empty();
            }
            String rawUuid = profileObj.get("id").getAsString();

            HttpRequest sessionReq = HttpRequest.newBuilder()
                .uri(URI.create("https://sessionserver.mojang.com/session/minecraft/profile/" + rawUuid + "?unsigned=false"))
                .timeout(Duration.ofMillis(config.getSkinFetchTimeoutMs()))
                .header("User-Agent", "FastFakePlayer/1.1")
                .GET()
                .build();

            HttpResponse<String> sessionResp = httpClient.send(sessionReq, HttpResponse.BodyHandlers.ofString());
            if (sessionResp.statusCode() != 200 || sessionResp.body() == null || sessionResp.body().isBlank()) {
                return Optional.empty();
            }

            JsonObject sessionObj = JsonParser.parseString(sessionResp.body()).getAsJsonObject();
            if (!sessionObj.has("properties")) {
                return Optional.empty();
            }
            JsonArray props = sessionObj.getAsJsonArray("properties");
            for (JsonElement element : props) {
                JsonObject prop = element.getAsJsonObject();
                if ("textures".equals(prop.get("name").getAsString())) {
                    String value = prop.get("value").getAsString();
                    String signature = (prop.has("signature") && !prop.get("signature").isJsonNull())
                        ? normalizeSignature(prop.get("signature").getAsString())
                        : null;
                    return Optional.of(new BotSkin(skinName, value, signature, System.currentTimeMillis()));
                }
            }
        } catch (Exception e) {
            if (config.isDebug()) {
                logger.warning("Mojang skin fetch failed for " + skinName + ": " + e.getMessage());
            }
        }
        return Optional.empty();
    }

    private Optional<BotSkin> fetchFromAshcon(String skinName) {
        try {
            String encoded = URLEncoder.encode(skinName, StandardCharsets.UTF_8);
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("https://api.ashcon.app/mojang/v2/user/" + encoded))
                .timeout(Duration.ofMillis(config.getSkinFetchTimeoutMs()))
                .header("User-Agent", "FastFakePlayer/1.1")
                .GET()
                .build();

            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200 || resp.body() == null || resp.body().isBlank()) {
                return Optional.empty();
            }

            JsonObject root = JsonParser.parseString(resp.body()).getAsJsonObject();
            if (!root.has("textures")) {
                return Optional.empty();
            }
            JsonObject textures = root.getAsJsonObject("textures");
            if (!textures.has("raw")) {
                return Optional.empty();
            }
            JsonObject raw = textures.getAsJsonObject("raw");
            if (!raw.has("value")) {
                return Optional.empty();
            }
            String value = raw.get("value").getAsString();
            String signature = (raw.has("signature") && !raw.get("signature").isJsonNull())
                ? normalizeSignature(raw.get("signature").getAsString())
                : null;
            return Optional.of(new BotSkin(skinName, value, signature, System.currentTimeMillis()));
        } catch (Exception e) {
            if (config.isDebug()) {
                logger.warning("Ashcon skin fetch failed for " + skinName + ": " + e.getMessage());
            }
        }
        return Optional.empty();
    }

    private static String normalizeSignature(String raw) {
        return (raw == null || raw.isBlank()) ? null : raw;
    }

    private void pruneExpired() {
        long now = System.currentTimeMillis();
        long ttlMillis = config.getSkinCacheTtlMinutes() * 60_000L;
        cache.entrySet().removeIf(entry -> {
            BotSkin skin = entry.getValue();
            return skin == null || !skin.isValid() || (now - skin.fetchedAtMillis() > ttlMillis);
        });
        negativeCacheUntil.entrySet().removeIf(entry -> now >= entry.getValue());
    }

    private void loadCacheFromDisk() {
        try {
            if (!Files.isRegularFile(cacheFile)) {
                return;
            }
            String json = Files.readString(cacheFile, StandardCharsets.UTF_8);
            Map<String, BotSkin> loaded = gson.fromJson(json, CACHE_MAP_TYPE);
            if (loaded != null) {
                for (Map.Entry<String, BotSkin> entry : loaded.entrySet()) {
                    BotSkin skin = entry.getValue();
                    if (skin != null && skin.isValid()) {
                        cache.put(
                            entry.getKey().toLowerCase(Locale.ROOT),
                            new BotSkin(skin.sourceName(), skin.textureValue(), normalizeSignature(skin.textureSignature()), skin.fetchedAtMillis())
                        );
                    }
                }
                pruneExpired();
            }
        } catch (Exception e) {
            logger.warning("Failed to load skin cache: " + e.getMessage());
        }
    }

    private synchronized void saveCacheToDisk() {
        try {
            pruneExpired();
            Path parent = cacheFile.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path temp = cacheFile.resolveSibling("skin-cache.json.tmp");
            Files.writeString(temp, gson.toJson(cache), StandardCharsets.UTF_8);
            try {
                Files.move(temp, cacheFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ex) {
                Files.move(temp, cacheFile, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            if (config.isDebug()) {
                logger.warning("Failed to save skin cache: " + e.getMessage());
            }
        }
    }

    public void shutdown() {
        saveCacheToDisk();
        executor.shutdownNow();
        try {
            httpClient.close();
        } catch (Throwable ignored) {
        }
    }
}
