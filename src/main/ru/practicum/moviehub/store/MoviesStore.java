package ru.practicum.moviehub.store;

import ru.practicum.moviehub.model.Movie;

import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MoviesStore {
    private static final int MAX_TITLE_LENGTH = 100;
    private static final int MIN_YEAR = 1888;

    private final Map<Integer, Movie> movies = new LinkedHashMap<>();
    private int nextId = 1;

    public synchronized List<Movie> findAll() {
        return new ArrayList<>(movies.values());
    }

    public synchronized List<Movie> findByYear(int year) {
        if (!isValidYear(year)) {
            throw new IllegalArgumentException("Недопустимый год");
        }
        return movies.values().stream()
                .filter(movie -> movie.getYear() == year)
                .toList();
    }

    public synchronized Movie findById(int id) {
        return movies.get(id);
    }

    public Movie add(Movie movie) {
        if (movie == null) {
            throw new IllegalArgumentException("Фильм не указан");
        }
        return add(movie.getTitle(), movie.getYear());
    }

    public synchronized Movie add(String title, Integer year) {
        List<String> errors = new ArrayList<>();
        if (title == null || title.isBlank()) {
            errors.add("Название должно быть непустой строкой");
        } else if (title.length() > MAX_TITLE_LENGTH) {
            errors.add("Название не должно превышать " + MAX_TITLE_LENGTH + " символов");
        }
        if (year == null || !isValidYear(year)) {
            errors.add("Год должен быть целым числом от " + MIN_YEAR + " до " + maxYear());
        }
        if (!errors.isEmpty()) {
            throw new MovieValidationException(errors);
        }

        Movie saved = new Movie(nextId++, title, year);
        movies.put(saved.getId(), saved);
        return saved;
    }

    private boolean isValidYear(int year) {
        return year >= MIN_YEAR && year <= maxYear();
    }

    private int maxYear() {
        return Year.now().getValue() + 1;
    }

    public synchronized boolean delete(int id) {
        return movies.remove(id) != null;
    }

    public synchronized void clear() {
        movies.clear();
        nextId = 1;
    }
}
