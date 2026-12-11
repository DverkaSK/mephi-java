package ru.mephi.shortener.e2e;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Сквозные сценарии пользователя против запущенного приложения (в CI это собранный Docker-образ,
 * который затем публикуется). Адрес задаётся свойством e2e.baseUrl.
 */
@DisplayName("E2E: жизненный цикл короткой ссылки")
public class LinkLifecycleE2ETest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String BASE = System.getProperty("e2e.baseUrl", "http://localhost:8080")
            .replaceAll("/+$", "");
    private static final String EXPECTED_VERSION = System.getProperty("e2e.expectedVersion", "");
    private static final String TARGET = "https://github.com/DverkaSK?from=e2e-" + UUID.randomUUID();

    private final HttpClient client = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return client.send(request.timeout(Duration.ofSeconds(10)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder api(String path, UUID owner) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(BASE + path))
                .header("Content-Type", "application/json");
        return owner == null ? request : request.header("X-User-Id", owner.toString());
    }

    private HttpResponse<String> follow(String shortUrl) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(URI.create(shortUrl)).GET());
    }

    private static JsonNode json(HttpResponse<String> response) throws IOException {
        return JSON.readTree(response.body());
    }

    @Test
    @DisplayName("Сервис жив и отдаёт ожидаемую версию сборки")
    public void serviceIsUpWithExpectedVersion() throws Exception {
        HttpResponse<String> health = send(HttpRequest.newBuilder(URI.create(BASE + "/health")).GET());

        assertEquals(200, health.statusCode());
        assertEquals("UP", json(health).get("status").asText());
        if (!EXPECTED_VERSION.isBlank()) {
            assertEquals(EXPECTED_VERSION, json(health).get("version").asText());
        }
    }

    @Test
    @DisplayName("Создать ссылку, перейти по ней до исчерпания лимита, поднять лимит, удалить")
    public void shortLinkFullLifecycle() throws Exception {
        // 1. Новый пользователь сокращает ссылку с лимитом 2 и получает свой UUID
        HttpResponse<String> created = send(api("/api/links", null)
                .POST(HttpRequest.BodyPublishers.ofString("{\"url\":\"" + TARGET + "\",\"clickLimit\":2}")));
        assertEquals(201, created.statusCode(), created.body());
        UUID owner = UUID.fromString(created.headers().firstValue("X-User-Id").orElseThrow());
        String code = json(created).get("code").asText();
        String shortUrl = json(created).get("shortUrl").asText();
        assertTrue(shortUrl.endsWith("/" + code), shortUrl);

        // 2. Два перехода по короткой ссылке ведут на исходный адрес
        for (int click = 1; click <= 2; click++) {
            HttpResponse<String> redirect = follow(shortUrl);
            assertEquals(302, redirect.statusCode(), "переход " + click);
            assertEquals(TARGET, redirect.headers().firstValue("Location").orElseThrow());
        }

        // 3. Третий переход блокируется: лимит исчерпан
        HttpResponse<String> blocked = follow(shortUrl);
        assertEquals(410, blocked.statusCode());
        assertTrue(blocked.body().contains("исчерпан"), blocked.body());

        // 4. Владелец видит ссылку в своём списке с отметкой об исчерпании
        JsonNode mine = json(send(api("/api/links", owner).GET()));
        assertEquals(1, mine.size());
        assertEquals("LIMIT_EXHAUSTED", mine.get(0).get("status").asText());

        // 5. Владелец поднимает лимит, и ссылка снова работает
        HttpResponse<String> raised = send(api("/api/links/" + code, owner)
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"clickLimit\":5}")));
        assertEquals(200, raised.statusCode(), raised.body());
        assertEquals(3, json(raised).get("remainingClicks").asInt());
        assertEquals(302, follow(shortUrl).statusCode());

        // 6. Владелец удаляет ссылку, после чего она не находится
        assertEquals(204, send(api("/api/links/" + code, owner).DELETE()).statusCode());
        assertEquals(404, follow(shortUrl).statusCode());
    }

    @Test
    @DisplayName("Чужой пользователь не может управлять ссылкой")
    public void strangerCannotManageLink() throws Exception {
        HttpResponse<String> created = send(api("/api/links", null)
                .POST(HttpRequest.BodyPublishers.ofString("{\"url\":\"" + TARGET + "\"}")));
        UUID owner = UUID.fromString(created.headers().firstValue("X-User-Id").orElseThrow());
        String code = json(created).get("code").asText();
        UUID stranger = UUID.randomUUID();
        assertNotEquals(owner, stranger);

        assertEquals(403, send(api("/api/links/" + code, stranger)
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"url\":\"https://evil.example.com\"}")))
                .statusCode());
        assertEquals(403, send(api("/api/links/" + code, stranger).DELETE()).statusCode());
        assertEquals(0, json(send(api("/api/links", stranger).GET())).size());

        HttpResponse<String> stillOriginal = follow(json(created).get("shortUrl").asText());
        assertEquals(TARGET, stillOriginal.headers().firstValue("Location").orElseThrow());
        send(api("/api/links/" + code, owner).DELETE());
    }

    @Test
    @DisplayName("Некорректный адрес отклоняется с понятной ошибкой")
    public void invalidUrlIsRejected() throws Exception {
        HttpResponse<String> response = send(api("/api/links", null)
                .POST(HttpRequest.BodyPublishers.ofString("{\"url\":\"javascript:alert(1)\"}")));

        assertEquals(400, response.statusCode());
        assertTrue(json(response).get("error").asText().length() > 0);
    }

    @Test
    @DisplayName("Главная страница с формой открывается")
    public void indexPageIsAvailable() throws Exception {
        HttpResponse<String> page = send(HttpRequest.newBuilder(URI.create(BASE + "/")).GET());

        assertEquals(200, page.statusCode());
        assertTrue(page.headers().firstValue("Content-Type").orElse("").startsWith("text/html"));
        assertTrue(page.body().contains("Сервис коротких ссылок"));
    }
}
