package ru.practicum.moviehub.store;

import ru.practicum.moviehub.model.Movie;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MoviesStore {
    private final Map<Integer, Movie> movies = new LinkedHashMap<>();
    private int nextId = 1;

    public synchronized List<Movie> findAll() {
        return new ArrayList<>(movies.values());
    }

    public synchronized Movie findById(int id) {
        return movies.get(id);
    }

    public synchronized Movie add(Movie movie) {
        if (movie == null || movie.getTitle() == null || movie.getTitle().isBlank()
                || movie.getYear() <= 0) {
            throw new IllegalArgumentException("Invalid movie");
        }
        Movie saved = new Movie(nextId++, movie.getTitle(), movie.getYear());
        movies.put(saved.getId(), saved);
        return saved;
    }

    public synchronized boolean delete(int id) {
        return movies.remove(id) != null;
    }

    public synchronized void clear() {
        movies.clear();
        nextId = 1;
    }
}
