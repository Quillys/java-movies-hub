package ru.practicum.moviehub.store;

import java.util.List;

public class MovieValidationException extends IllegalArgumentException {
    private final List<String> details;

    public MovieValidationException(List<String> details) {
        super("Ошибка валидации");
        this.details = List.copyOf(details);
    }

    public List<String> getDetails() {
        return details;
    }
}
