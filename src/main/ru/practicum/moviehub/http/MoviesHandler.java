package ru.practicum.moviehub.http;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.sun.net.httpserver.HttpExchange;
import ru.practicum.moviehub.api.ErrorResponse;
import ru.practicum.moviehub.model.Movie;
import ru.practicum.moviehub.store.MovieValidationException;
import ru.practicum.moviehub.store.MoviesStore;

import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class MoviesHandler extends BaseHttpHandler {
    private final MoviesStore store;
    private final Gson gson = new Gson();

    public MoviesHandler(MoviesStore store) {
        this.store = store;
    }

    @Override
    public void handle(HttpExchange ex) throws IOException {
        try {
            String path = ex.getRequestURI().getPath();
            String method = ex.getRequestMethod();
            if (path.equals("/movies")) {
                if (method.equalsIgnoreCase("GET")) {
                    getMovies(ex);
                } else if (method.equalsIgnoreCase("POST")) {
                    addMovie(ex);
                } else {
                    methodNotAllowed(ex, "GET, POST");
                }
            } else if (path.matches("/movies/[^/]+")) {
                handleMovie(ex, method, path.substring("/movies/".length()));
            } else {
                sendError(ex, 404, "Ресурс не найден");
            }
        } finally {
            ex.close();
        }
    }

    private void getMovies(HttpExchange ex) throws IOException {
        List<Movie> movies;
        try {
            Integer year = parseYear(ex.getRequestURI().getRawQuery());
            movies = year == null ? store.findAll() : store.findByYear(year);
        } catch (IllegalArgumentException e) {
            sendError(ex, 400, "Некорректный параметр запроса — 'year'");
            return;
        }
        sendJson(ex, 200, gson.toJson(movies));
    }

    private Integer parseYear(String query) {
        if (query == null) {
            return null;
        }
        Integer year = null;
        for (String parameter : query.split("&")) {
            String[] parts = parameter.split("=", 2);
            String name = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            if (!name.equals("year")) {
                continue;
            }
            if (year != null || parts.length != 2) {
                throw new IllegalArgumentException("Ожидается одно значение year");
            }
            year = Integer.valueOf(URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
        }
        return year;
    }

    private void addMovie(HttpExchange ex) throws IOException {
        String contentType = ex.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !contentType.split(";", 2)[0].trim().equalsIgnoreCase("application/json")) {
            sendError(ex, 415, "Неподдерживаемый тип данных");
            return;
        }

        JsonObject object;
        try (JsonReader reader = new JsonReader(new InputStreamReader(ex.getRequestBody(), StandardCharsets.UTF_8))) {
            JsonElement parsed = gson.getAdapter(JsonElement.class).read(reader);
            if (!parsed.isJsonObject() || reader.peek() != JsonToken.END_DOCUMENT) {
                throw new JsonParseException("Ожидается один JSON-объект");
            }
            object = parsed.getAsJsonObject();
        } catch (IOException | JsonParseException | NumberFormatException e) {
            sendError(ex, 400, "Некорректный JSON");
            return;
        }

        JsonElement title = object.get("title");
        String name = title != null && title.isJsonPrimitive() && title.getAsJsonPrimitive().isString()
                ? title.getAsString() : null;
        Movie saved;
        try {
            saved = store.add(name, readYear(object.get("year")));
        } catch (MovieValidationException e) {
            sendJson(ex, 422, gson.toJson(new ErrorResponse(e.getMessage(), e.getDetails())));
            return;
        }
        ex.getResponseHeaders().set("Location", "/movies/" + saved.getId());
        sendJson(ex, 201, gson.toJson(saved));
    }

    private Integer readYear(JsonElement year) {
        if (year == null || !year.isJsonPrimitive() || !year.getAsJsonPrimitive().isNumber()) {
            return null;
        }
        try {
            return year.getAsBigDecimal().intValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            return null;
        }
    }

    private void handleMovie(HttpExchange ex, String method, String value) throws IOException {
        int id;
        try {
            id = Integer.parseInt(value);
        } catch (NumberFormatException e) {
            id = 0;
        }
        if (id <= 0) {
            sendError(ex, 400, "Некорректный ID");
            return;
        }
        if (method.equalsIgnoreCase("GET")) {
            Movie movie = store.findById(id);
            if (movie == null) {
                sendError(ex, 404, "Фильм не найден");
            } else {
                sendJson(ex, 200, gson.toJson(movie));
            }
        } else if (method.equalsIgnoreCase("DELETE")) {
            if (store.delete(id)) {
                sendNoContent(ex);
            } else {
                sendError(ex, 404, "Фильм не найден");
            }
        } else {
            methodNotAllowed(ex, "GET, DELETE");
        }
    }

    private void methodNotAllowed(HttpExchange ex, String allowed) throws IOException {
        ex.getResponseHeaders().set("Allow", allowed);
        sendError(ex, 405, "Метод не поддерживается");
    }

    private void sendError(HttpExchange ex, int status, String message) throws IOException {
        sendJson(ex, status, gson.toJson(new ErrorResponse(message)));
    }
}
