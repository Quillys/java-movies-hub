package ru.practicum.moviehub.http;

import com.google.gson.Gson;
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
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
    void postMovie_whenInvalid_doesNotChangeStore() throws Exception {
        assertEquals(400, send("POST", "/movies", "{").statusCode());
        assertEquals(400, send("POST", "/movies", "null").statusCode());
        assertEquals(400, send("POST", "/movies", "{\"title\":\" \" ,\"year\":2000}").statusCode());
        assertTrue(store.findAll().isEmpty());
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
        assertEquals(405, send("PUT", "/movies", "").statusCode());
        assertEquals(404, send("GET", "/movies-extra", "").statusCode());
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
                "[]");
        for (String body : invalidBodies) {
            assertEquals(400, send("POST", "/movies", body).statusCode(), body);
            assertEquals(List.of(existing), store.findAll());
        }
        Movie next = store.add(new Movie(0, "Matrix", 1999));
        assertEquals(existing.getId() + 1, next.getId());
    }

    @Test
    void getMovie_whenIdInvalidOrMissing_returnsError() throws Exception {
        assertEquals(404, send("GET", "/movies/1", "").statusCode());
        assertEquals(400, send("GET", "/movies/2147483648", "").statusCode());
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

    private HttpResponse<String> send(String method, String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(BASE + path))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json; charset=UTF-8")
                .method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
