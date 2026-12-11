package ru.practicum.moviehub.http;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import ru.practicum.moviehub.api.ErrorResponse;
import ru.practicum.moviehub.model.Movie;
import ru.practicum.moviehub.store.MoviesStore;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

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
                    sendJson(ex, 200, gson.toJson(store.findAll()));
                } else if (method.equalsIgnoreCase("POST")) {
                    addMovie(ex);
                } else {
                    methodNotAllowed(ex, "GET, POST");
                }
            } else if (path.matches("/movies/[0-9]+")) {
                handleMovie(ex, method, path.substring("/movies/".length()));
            } else {
                sendError(ex, 404, "Not found");
            }
        } finally {
            ex.close();
        }
    }

    private void addMovie(HttpExchange ex) throws IOException {
        Movie saved;
        try (InputStream input = ex.getRequestBody()) {
            String body = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            JsonElement parsed = JsonParser.parseString(body);
            if (!parsed.isJsonObject()) {
                throw new IllegalArgumentException("Invalid movie");
            }
            JsonObject object = parsed.getAsJsonObject();
            JsonElement title = object.get("title");
            JsonElement year = object.get("year");
            if (title == null || !title.isJsonPrimitive() || !title.getAsJsonPrimitive().isString()
                    || year == null || !year.isJsonPrimitive() || !year.getAsJsonPrimitive().isNumber()) {
                throw new IllegalArgumentException("Invalid movie");
            }
            int releaseYear = year.getAsBigDecimal().intValueExact();
            saved = store.add(new Movie(0, title.getAsString(), releaseYear));
        } catch (JsonParseException | IllegalArgumentException | ArithmeticException e) {
            sendError(ex, 400, "Invalid movie");
            return;
        }
        ex.getResponseHeaders().set("Location", "/movies/" + saved.getId());
        sendJson(ex, 201, gson.toJson(saved));
    }

    private void handleMovie(HttpExchange ex, String method, String value) throws IOException {
        int id;
        try {
            id = Integer.parseInt(value);
        } catch (NumberFormatException e) {
            sendError(ex, 400, "Invalid id");
            return;
        }
        if (method.equalsIgnoreCase("GET")) {
            Movie movie = store.findById(id);
            if (movie == null) {
                sendError(ex, 404, "Movie not found");
            } else {
                sendJson(ex, 200, gson.toJson(movie));
            }
        } else if (method.equalsIgnoreCase("DELETE")) {
            if (store.delete(id)) {
                sendNoContent(ex);
            } else {
                sendError(ex, 404, "Movie not found");
            }
        } else {
            methodNotAllowed(ex, "GET, DELETE");
        }
    }

    private void methodNotAllowed(HttpExchange ex, String allowed) throws IOException {
        ex.getResponseHeaders().set("Allow", allowed);
        sendError(ex, 405, "Method not allowed");
    }

    private void sendError(HttpExchange ex, int status, String message) throws IOException {
        sendJson(ex, status, gson.toJson(new ErrorResponse(message)));
    }
}
