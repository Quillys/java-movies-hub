package ru.practicum.moviehub.http;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.practicum.moviehub.model.Movie;
import ru.practicum.moviehub.store.MoviesStore;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Year;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MoviesApiTest {
    private static final String BASE = "http://localhost:8080";
    private static final Gson GSON = new Gson();
    private static MoviesStore store;
    private static MoviesServer server;
    private static HttpClient client;

    @BeforeAll
    static void beforeAll() {
        store = new MoviesStore();
        server = new MoviesServer(store, 8080);
        server.start();
        client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    }

    @BeforeEach
    void beforeEach() {
        store.clear();
    }

    @AfterAll
    static void afterAll() {
        if (server != null) {
            server.stop();
        }
    }

    @Test
    void getMovies_whenEmpty_returnsEmptyArray() throws Exception {
        HttpResponse<String> response = send("GET", "/movies", "");
        assertEquals(200, response.statusCode());
        assertEquals("application/json; charset=UTF-8",
                response.headers().firstValue("Content-Type").orElse(""));
        assertEquals("[]", response.body());
    }

    @Test
    void getMovies_whenNotEmpty_returnsMovies() throws Exception {
        store.add(new Movie(0, "Матрица", 1999));
        HttpResponse<String> response = send("GET", "/movies", "");
        assertEquals(200, response.statusCode());
        List<Movie> movies = GSON.fromJson(response.body(), new ListOfMoviesTypeToken().getType());
        assertEquals(1, movies.size());
        assertEquals("Матрица", movies.get(0).getTitle());
        assertEquals(1999, movies.get(0).getYear());
    }

    @Test
    void postMovie_whenValid_createsMovie() throws Exception {
        HttpResponse<String> response = send("POST", "/movies", "{\"title\":\"Alien\",\"year\":1979}");
        assertEquals(201, response.statusCode());
        Movie movie = GSON.fromJson(response.body(), Movie.class);
        assertTrue(movie.getId() > 0);
        assertEquals("Alien", store.findById(movie.getId()).getTitle());
        assertEquals(200, send("GET", "/movies/" + movie.getId(), "").statusCode());
    }

    @Test
    void postMovie_whenBodyIsNotJsonObject_returns400() throws Exception {
        for (String body : List.of("", "{", "null", "[]", "{title:'Test',year:1999}", "{}{}",
                "{\"title\":\"\\u12xz\",\"year\":2000}")) {
            assertError(400, send("POST", "/movies", body));
        }
        assertTrue(store.findAll().isEmpty());
    }

    @Test
    void postMovie_whenBothFieldsInvalid_returnsBothDetails() throws Exception {
        HttpResponse<String> response = send("POST", "/movies", "{\"title\":\"  \",\"year\":1887}");
        JsonObject error = assertError(422, response);
        assertEquals(2, error.getAsJsonArray("details").size());
        assertTrue(store.findAll().isEmpty());
    }

    @Test
    void postMovie_checksTitleLength() throws Exception {
        String title = "Я".repeat(100);
        assertError(422, send("POST", "/movies", movieJson(title + "Я", 2000)));
        assertEquals(201, send("POST", "/movies", movieJson(title, 2000)).statusCode());
        assertEquals(title, store.findById(1).getTitle());
    }

    @Test
    void postMovie_checksYearBoundaries() throws Exception {
        int nextYear = Year.now().getValue() + 1;
        assertError(422, send("POST", "/movies", movieJson("Рано", 1887)));
        assertError(422, send("POST", "/movies", movieJson("Поздно", nextYear + 1)));
        assertEquals(201, send("POST", "/movies", movieJson("Первый", 1888)).statusCode());
        assertEquals(201, send("POST", "/movies", movieJson("Новый", nextYear)).statusCode());
        assertEquals(2, store.findAll().size());
    }

    @Test
    void store_rejectsInvalidMoviesBeforeAssigningId() {
        int tooLate = Year.now().getValue() + 2;
        assertThrows(IllegalArgumentException.class, () -> store.add(new Movie(0, "A".repeat(101), 1999)));
        assertThrows(IllegalArgumentException.class, () -> store.add(new Movie(0, "Test", 1887)));
        assertThrows(IllegalArgumentException.class, () -> store.add(new Movie(0, "Test", tooLate)));
        assertTrue(store.findAll().isEmpty());
        assertEquals(1, store.add(new Movie(0, "Test", 1888)).getId());
    }

    @Test
    void postMovie_whenContentTypeIsMissingOrWrong_returns415() throws Exception {
        String body = movieJson("Alien", 1979);
        assertError(415, send("POST", "/movies", body, null));
        assertError(415, send("POST", "/movies", body, "text/plain"));
        assertError(415, send("POST", "/movies", body, "application/jsonp"));
        assertError(415, send("POST", "/movies", "{", "text/html"));
        assertTrue(store.findAll().isEmpty());
    }

    @Test
    void postMovie_acceptsJsonWithOrWithoutCharset() throws Exception {
        String body = movieJson("Матрица", 1999);
        assertEquals(201, send("POST", "/movies", body, "application/json").statusCode());
        assertEquals(201, send("POST", "/movies", body, "Application/JSON; charset=utf-8").statusCode());
    }

    @Test
    void getMovies_filtersByYearAndPreservesOrder() throws Exception {
        store.add(new Movie(0, "Матрица", 1999));
        store.add(new Movie(0, "Чужой", 1979));
        store.add(new Movie(0, "Зелёная миля", 1999));
        HttpResponse<String> response = send("GET", "/movies?year=1999", "", null);
        assertEquals(200, response.statusCode());
        List<Movie> movies = GSON.fromJson(response.body(), new ListOfMoviesTypeToken().getType());
        assertEquals(List.of("Матрица", "Зелёная миля"), movies.stream().map(Movie::getTitle).toList());
        assertEquals(3, store.findAll().size());
    }

    @Test
    void getMovies_whenNoYearMatches_returnsEmptyArray() throws Exception {
        store.add(new Movie(0, "Матрица", 1999));
        HttpResponse<String> response = send("GET", "/movies?year=2000", "");
        assertEquals(200, response.statusCode());
        assertEquals("[]", response.body());
    }

    @Test
    void getMovies_whenYearIsInvalid_returns400() throws Exception {
        int tooLate = Year.now().getValue() + 2;
        for (String query : List.of("year", "year=", "year=abc", "year=1999.5", "year=2147483648",
                "year=1887", "year=" + tooLate, "year=1999&year=2000")) {
            assertError(400, send("GET", "/movies?" + query, ""));
        }
    }

    @Test
    void deleteMovie_whenExists_removesMovie() throws Exception {
        Movie movie = store.add(new Movie(0, "Alien", 1979));
        String path = "/movies/" + movie.getId();
        HttpResponse<String> response = send("DELETE", path, "");
        assertEquals(204, response.statusCode());
        assertEquals("", response.body());
        assertEquals(404, send("GET", path, "").statusCode());
        assertEquals(404, send("DELETE", path, "").statusCode());
    }

    @Test
    void unsupportedMethod_returnsMethodNotAllowed() throws Exception {
        assertError(405, send("PUT", "/movies", ""));
        assertError(405, send("POST", "/movies/1", ""));
    }

    @Test
    void unknownPath_returnsJsonError() throws Exception {
        assertError(404, send("GET", "/movies-extra", ""));
        assertError(404, send("GET", "/missing", ""));
        assertError(404, send("GET", "/movies/1/other", ""));
    }

    @Test
    void getMovies_decodesQueryParametersSeparately() throws Exception {
        store.add(new Movie(0, "Alien", 1979));
        store.add(new Movie(0, "Матрица", 1999));
        HttpResponse<String> response = send("GET", "/movies?tag=a%26year%3D1979&year=%31%39%39%39", "");
        assertEquals(200, response.statusCode());
        List<Movie> movies = GSON.fromJson(response.body(), new ListOfMoviesTypeToken().getType());
        assertEquals(1, movies.size());
        assertEquals(1999, movies.get(0).getYear());
    }

    @Test
    void postMovie_whenInvalidFields_preservesExistingMovie() throws Exception {
        Movie existing = store.add(new Movie(0, "Alien", 1979));
        List<String> invalidBodies = List.of(
                "{\"title\":123,\"year\":2000}",
                "{\"title\":\"Alien\",\"year\":\"1979\"}",
                "{\"year\":1979}",
                "{\"title\":\"Alien\"}",
                "{\"title\":null,\"year\":1979}",
                "{\"title\":\"Alien\",\"year\":0}",
                "{\"title\":\"Alien\",\"year\":-1}",
                "{\"title\":\"Alien\",\"year\":1979.5}",
                "{\"title\":\"Alien\",\"year\":2147483648}",
                "{\"title\":\"   \",\"year\":1999}",
                "{}");
        for (String body : invalidBodies) {
            assertError(422, send("POST", "/movies", body));
            assertEquals(List.of(existing), store.findAll());
        }
        Movie next = store.add(new Movie(0, "Matrix", 1999));
        assertEquals(existing.getId() + 1, next.getId());
    }

    @Test
    void getMovie_whenIdInvalidOrMissing_returnsError() throws Exception {
        assertError(404, send("GET", "/movies/1", ""));
        for (String id : List.of("abc", "0", "-1", "2147483648")) {
            assertError(400, send("GET", "/movies/" + id, ""));
            assertError(400, send("DELETE", "/movies/" + id, ""));
        }
    }

    @Test
    void postMovie_afterDeletion_doesNotReuseId() throws Exception {
        Movie first = store.add(new Movie(0, "Alien", 1979));
        assertEquals(204, send("DELETE", "/movies/" + first.getId(), "").statusCode());
        HttpResponse<String> response = send("POST", "/movies", "{\"title\":\"Matrix\",\"year\":1999}");
        assertEquals(201, response.statusCode());
        Movie second = GSON.fromJson(response.body(), Movie.class);
        assertTrue(second.getId() > first.getId());
        assertEquals("/movies/" + second.getId(), response.headers().firstValue("Location").orElse(""));
    }

    private String movieJson(String title, int year) {
        JsonObject body = new JsonObject();
        body.addProperty("title", title);
        body.addProperty("year", year);
        return GSON.toJson(body);
    }

    private JsonObject assertError(int status, HttpResponse<String> response) {
        assertEquals(status, response.statusCode(), response.body());
        assertEquals("application/json; charset=UTF-8", response.headers().firstValue("Content-Type").orElse(""));
        JsonObject error = GSON.fromJson(response.body(), JsonObject.class);
        assertTrue(error.has("error"));
        assertFalse(error.get("error").getAsString().isBlank());
        assertFalse(error.has("message"));
        if (status == 422) {
            assertTrue(error.getAsJsonArray("details").size() > 0);
        }
        return error;
    }

    private HttpResponse<String> send(String method, String path, String body) throws Exception {
        return send(method, path, body, "application/json; charset=UTF-8");
    }

    private HttpResponse<String> send(String method, String path, String body, String contentType) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(BASE + path))
                .timeout(Duration.ofSeconds(5))
                .method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (contentType != null) {
            builder.header("Content-Type", contentType);
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
