package dev.codex.tensurahelper;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/** Polls the player's read-only Tensura Anarchy API record for surge updates. */
public final class SurgeApiClient {
    private static final long POLL_INTERVAL_MS = 60_000L;
    private static final long MAX_SURGE_SECONDS = 365L * 24 * 60 * 60;
    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .build();

    private static volatile String status = "API key not set";
    private static volatile boolean inFlight;
    private static long nextPollAt;
    private static String etag = "";

    private SurgeApiClient() {}

    public static void tick(Minecraft minecraft) {
        String key = ModuleSettings.surgeApiKey;
        if (key == null || key.isBlank() || minecraft.player == null) return;
        long now = System.currentTimeMillis();
        if (inFlight || now < nextPollAt) return;
        nextPollAt = now + POLL_INTERVAL_MS;
        inFlight = true;

        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("https://tensura-anarchy.com/api/me"))
            .timeout(Duration.ofSeconds(20))
            .header("Authorization", "Bearer " + key)
            .header("Accept", "application/json")
            .GET();
        if (!etag.isBlank()) request.header("If-None-Match", etag);

        HTTP.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString())
            .whenComplete((response, failure) -> {
                inFlight = false;
                if (failure != null) {
                    status = "Connection failed; retrying in 1 min";
                    return;
                }
                if (response.statusCode() == 304) {
                    status = "Connected; surge data unchanged";
                    return;
                }
                if (response.statusCode() == 401) {
                    status = "API key rejected or expired";
                    return;
                }
                if (response.statusCode() == 429) {
                    status = "API rate limited; retrying later";
                    return;
                }
                if (response.statusCode() != 200) {
                    status = "API unavailable (HTTP " + response.statusCode() + ")";
                    return;
                }
                response.headers().firstValue("ETag").ifPresent(value -> etag = value);
                try {
                    JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
                    JsonElement generated = root.get("generated");
                    if (generated != null && generated.isJsonPrimitive()
                        && System.currentTimeMillis() - generated.getAsLong() > 120_000L) {
                        status = "API data is stale; waiting for server";
                        minecraft.execute(SurgeCountdown::clear);
                        return;
                    }
                    JsonElement surge = root.get("surge");
                    applySurge(surge != null && surge.isJsonObject() ? surge.getAsJsonObject() : null, minecraft);
                    status = "Connected; updates every minute";
                } catch (RuntimeException ignored) {
                    status = "Could not read the API response";
                }
            });
    }

    private static void applySurge(JsonObject surge, Minecraft minecraft) {
        if (surge == null) {
            minecraft.execute(SurgeCountdown::clear);
            return;
        }
        String state = string(surge, "state");
        if (state.equals("active")) {
            minecraft.execute(() -> SurgeCountdown.setApiRemainingSeconds(0, minecraft));
            return;
        }
        if (state.equals("none") || state.equals("off")) {
            minecraft.execute(SurgeCountdown::setNoSurge);
            return;
        }

        String report = string(surge, "report");
        if (report.toLowerCase(java.util.Locale.ROOT).contains("pool near this soul")) {
            minecraft.execute(() -> SurgeCountdown.onChatMessage(report, minecraft));
            return;
        }

        JsonObject detail = surge.has(state) && surge.get(state).isJsonObject()
            ? surge.getAsJsonObject(state) : surge;
        if (detail != null && state.equals("counting") && detail.has("dueInMs")) {
            setRemainingFromMilliseconds(detail.get("dueInMs").getAsLong(), minecraft);
            return;
        }
        if (detail != null && state.equals("announced") && detail.has("startsAt")) {
            long seconds = Math.max(0, (detail.get("startsAt").getAsLong() - System.currentTimeMillis()) / 1000L);
            minecraft.execute(() -> SurgeCountdown.setApiRemainingSeconds(Math.min(MAX_SURGE_SECONDS, seconds), minecraft));
            return;
        }
        minecraft.execute(SurgeCountdown::clear);
    }

    private static void setRemainingFromMilliseconds(long milliseconds, Minecraft minecraft) {
        long seconds = Math.max(0, Math.min(MAX_SURGE_SECONDS, milliseconds / 1000L));
        minecraft.execute(() -> SurgeCountdown.setApiRemainingSeconds(seconds, minecraft));
    }

    private static String string(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element == null || element.isJsonNull() ? "" : element.getAsString();
    }

    public static String status() {
        return status;
    }

    public static void setStatus(String value) {
        status = value;
    }

    public static void configurationChanged() {
        nextPollAt = 0;
        etag = "";
        status = ModuleSettings.surgeApiKey == null || ModuleSettings.surgeApiKey.isBlank()
            ? "API key not set" : "Waiting to connect";
        if (ModuleSettings.surgeApiKey == null || ModuleSettings.surgeApiKey.isBlank()) {
            SurgeCountdown.clear();
        }
    }
}
