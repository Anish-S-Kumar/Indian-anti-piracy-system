package com.piracytracker.model;

import java.util.UUID;

/** One piracy entry: how many incidents a movie had in a state. Immutable. */
public record MovieRecord(String id, String movie, String state, int count) {

    public static MovieRecord create(String movie, String state, int count) {
        return new MovieRecord(UUID.randomUUID().toString().substring(0, 8), movie, state, count);
    }

    public MovieRecord withCount(int newCount) {
        return new MovieRecord(id, movie, state, newCount);
    }
}
