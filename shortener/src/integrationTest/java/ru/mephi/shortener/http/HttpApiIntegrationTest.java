package ru.mephi.shortener.http;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.mephi.shortener.MutableClock;
import ru.mephi.shortener.ShortenerApp;
import ru.mephi.shortener.config.AppConfig;
import ru.mephi.shortener.config.ConfigLoader;
import ru.mephi.shortener.infra.storage.FileLinkRepository;
import ru.mephi.shortener.service.LinkService;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Интеграция HTTP-слоя, сервиса и файлового хранилища: настоящий сервер на случайном порту,
 * настоящий JSON-файл на диске, управляемые часы для проверки срока жизни.
 */
public class HttpApiIntegrationTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String TARGET = "https://openjdk.org/jeps/444";

    @TempDir
    private Path dir;

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T10:00:00Z"));
    private final ByteArrayOutputStream accessLog = new ByteArrayOutputStream();
    private final HttpClient client = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private ShortenerHttpServer server;
    private String base;

    @BeforeEach
    public void startServer() throws IOException {
        server = start(new FileLinkRepository(storage()));
        base = "http://localhost:" + server.port();
    }

    @AfterEach
    public void stopServer() {
        server.close();
    }

    private Path storage() {
        return dir.resolve("links.json");
    }

    private ShortenerHttpServer start(FileLinkRepository repository) throws IOException {
        Properties overrides = new Properties();
        overrides.setProperty("storage.file", "");
        overrides.setProperty("link.ttl", "1h");
        AppConfig config = ConfigLoader.load(Optional.empty(), overrides);
        LinkService links = ShortenerApp.createLinkService(config, repository, notification -> { }, clock);
        return ShortenerHttpServer.start(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0),
                links, UUID::randomUUID, clock, new PrintStream(accessLog, true, StandardCharsets.UTF_8));
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> create(String body, UUID owner) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + "/api/links"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (owner != null) {
            request.header("X-User-Id", owner.toString());
        }
        return send(request);
    }

    private HttpResponse<String> follow(String code) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(URI.create(base + "/" + code)).GET());
    }

    private static JsonNode json(HttpResponse<String> response) throws IOException {
        return JSON.readTree(response.body());
    }

    @Test
    public void createdLinkIsStoredInFileAndSurvivesRestart() throws Exception {
        HttpResponse<String> created = create("{\"url\":\"" + TARGET + "\",\"clickLimit\":3}", null);
        assertEquals(201, created.statusCode(), created.body());
        String code = json(created).get("code").asText();
        assertTrue(created.headers().firstValue("X-User-Id").isPresent());
        assertEquals(base + "/" + code, json(created).get("shortUrl").asText());

        assertEquals(302, follow(code).statusCode());
        server.close();

        String stored = Files.readString(storage());
        assertTrue(stored.contains(code) && stored.contains(TARGET), stored);

        server = start(new FileLinkRepository(storage()));
        base = "http://localhost:" + server.port();
        HttpResponse<String> afterRestart = follow(code);
        assertEquals(302, afterRestart.statusCode());
        assertEquals(TARGET, afterRestart.headers().firstValue("Location").orElseThrow());
    }

    @Test
    public void exhaustedAndExpiredLinksAnswerGone() throws Exception {
        String limited = json(create("{\"url\":\"" + TARGET + "\",\"clickLimit\":1}", null)).get("code").asText();
        String expiring = json(create("{\"url\":\"" + TARGET + "\"}", null)).get("code").asText();

        assertEquals(302, follow(limited).statusCode());
        HttpResponse<String> exhausted = follow(limited);
        assertEquals(410, exhausted.statusCode());
        assertTrue(exhausted.body().contains("исчерпан"), exhausted.body());

        clock.advance(Duration.ofHours(2));
        assertEquals(410, follow(expiring).statusCode());
        assertEquals(404, follow(expiring).statusCode(), "просроченная ссылка удаляется");
    }

    @Test
    public void onlyOwnerCanManageLink() throws Exception {
        UUID owner = UUID.randomUUID();
        String code = json(create("{\"url\":\"" + TARGET + "\"}", owner)).get("code").asText();
        URI item = URI.create(base + "/api/links/" + code);

        HttpResponse<String> foreign = send(HttpRequest.newBuilder(item)
                .header("X-User-Id", UUID.randomUUID().toString()).DELETE());
        assertEquals(403, foreign.statusCode());
        assertEquals(401, send(HttpRequest.newBuilder(item).GET()).statusCode());

        HttpResponse<String> patched = send(HttpRequest.newBuilder(item)
                .header("X-User-Id", owner.toString())
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"clickLimit\":42}")));
        assertEquals(200, patched.statusCode(), patched.body());
        assertEquals(42, json(patched).get("clickLimit").asInt());

        HttpResponse<String> list = send(HttpRequest.newBuilder(URI.create(base + "/api/links"))
                .header("X-User-Id", owner.toString()).GET());
        assertEquals(1, json(list).size());

        assertEquals(204, send(HttpRequest.newBuilder(item).header("X-User-Id", owner.toString()).DELETE())
                .statusCode());
        assertEquals(404, follow(code).statusCode());
    }

    @Test
    public void invalidRequestsAreRejectedWithReadableErrors() throws Exception {
        HttpResponse<String> badScheme = create("{\"url\":\"ftp://example.com/file\"}", null);
        assertEquals(400, badScheme.statusCode());
        assertTrue(json(badScheme).get("error").asText().contains("ftp"), badScheme.body());

        assertEquals(400, create("{\"url\":", null).statusCode());
        assertEquals(400, create("{\"url\":\"" + TARGET + "\",\"clickLimit\":0}", null).statusCode());
        assertEquals(400, create("{\"link\":\"" + TARGET + "\"}", null).statusCode());

        HttpResponse<String> badOwner = send(HttpRequest.newBuilder(URI.create(base + "/api/links"))
                .header("X-User-Id", "not-a-uuid").GET());
        assertEquals(400, badOwner.statusCode());

        HttpResponse<String> plainText = send(HttpRequest.newBuilder(URI.create(base + "/api/links"))
                .header("Content-Type", "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString(TARGET)));
        assertEquals(415, plainText.statusCode());

        assertEquals(405, send(HttpRequest.newBuilder(URI.create(base + "/api/links"))
                .DELETE()).statusCode());
        assertEquals(404, follow("no-such-page!").statusCode());
    }

    @Test
    public void healthAndIndexPageAreServed() throws Exception {
        HttpResponse<String> health = send(HttpRequest.newBuilder(URI.create(base + "/health")).GET());
        assertEquals(200, health.statusCode());
        assertEquals("UP", json(health).get("status").asText());

        HttpResponse<String> index = send(HttpRequest.newBuilder(URI.create(base + "/")).GET());
        assertEquals(200, index.statusCode());
        assertTrue(index.body().contains("<form"), "главная страница содержит форму");
        assertTrue(accessLog.toString(StandardCharsets.UTF_8).contains("GET /health -> 200"));
    }
}
