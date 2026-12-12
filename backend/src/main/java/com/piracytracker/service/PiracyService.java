package com.piracytracker.service;

import com.piracytracker.constants.IndianStates;
import com.piracytracker.dto.*;
import com.piracytracker.exception.ApiException;
import com.piracytracker.model.AnalysisItem;
import com.piracytracker.model.MovieRecord;
import com.piracytracker.repository.CsvRecordRepository;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** All business rules live here. Methods are synchronized: one writer at a time, files always consistent. */
@Service
public class PiracyService {

    public static final int MAX_RECORDS = 500;

    private final CsvRecordRepository repository;
    private final List<MovieRecord> records;

    public PiracyService(CsvRecordRepository repository) {
        this.repository = repository;
        this.records = new ArrayList<>(repository.load());
    }

    // ---------- queries ----------

    public synchronized List<MovieRecord> list(String sortBy, String order) {
        Comparator<MovieRecord> cmp = switch (sortBy == null ? "" : sortBy.toLowerCase()) {
            case "count" -> Comparator.comparingInt(MovieRecord::count);
            case "state" -> Comparator.comparing(MovieRecord::state, String.CASE_INSENSITIVE_ORDER);
            case "movie" -> Comparator.comparing(MovieRecord::movie, String.CASE_INSENSITIVE_ORDER);
            default -> null;
        };
        List<MovieRecord> out = new ArrayList<>(records);
        if (cmp != null) out.sort("desc".equalsIgnoreCase(order) ? cmp.reversed() : cmp);
        return out;
    }

    public synchronized StatsResponse stats() {
        long total = records.stream().mapToLong(MovieRecord::count).sum();
        return new StatsResponse(records.size(), MAX_RECORDS, total);
    }

    public synchronized List<AnalysisItem> analyze(String type) {
        boolean byState = "state".equalsIgnoreCase(type);
        if (!byState && !"movie".equalsIgnoreCase(type)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Analysis type must be 'movie' or 'state'.");
        }
        Map<String, Integer> grouped = new LinkedHashMap<>();
        for (MovieRecord r : records) grouped.merge(byState ? r.state() : r.movie(), r.count(), Integer::sum);
        return toItems(grouped);
    }

    public synchronized CompareResult compare(List<String> states) {
        if (states == null || states.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Select at least one state to compare.");
        }
        if (!states.stream().allMatch(IndianStates::isValid)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "One or more states are invalid.");
        }
        List<MovieRecord> matched = records.stream().filter(r -> states.contains(r.state())).toList();
        Map<String, Integer> grouped = new LinkedHashMap<>();
        matched.forEach(r -> grouped.merge(r.state(), r.count(), Integer::sum));
        int grandTotal = matched.stream().mapToInt(MovieRecord::count).sum();
        return new CompareResult(matched, toItems(grouped), grandTotal);
    }

    // ---------- commands ----------

    /** Adds a record. If the same movie already exists for that state, the counts are merged. */
    public synchronized MovieRecord add(CreateRecordRequest req) {
        String movie = req.movie().trim();
        if (movie.isEmpty()) throw new ApiException(HttpStatus.BAD_REQUEST, "Movie title is required.");
        if (!IndianStates.isValid(req.state())) throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid state selection.");

        for (int i = 0; i < records.size(); i++) {
            MovieRecord existing = records.get(i);
            if (existing.movie().equalsIgnoreCase(movie) && existing.state().equals(req.state())) {
                MovieRecord merged = existing.withCount(safeAdd(existing.count(), req.count()));
                records.set(i, merged);
                persist();
                return merged;
            }
        }
        if (records.size() >= MAX_RECORDS) {
            throw new ApiException(HttpStatus.CONFLICT, "Record limit (" + MAX_RECORDS + ") reached.");
        }
        MovieRecord created = MovieRecord.create(movie, req.state(), req.count());
        records.add(created);
        persist();
        return created;
    }

    public synchronized void delete(String id) {
        if (!records.removeIf(r -> r.id().equals(id))) throw notFound(id);
        persist();
    }

    public synchronized MovieRecord adjust(String id, AdjustCountRequest req) {
        int index = indexOf(id);
        MovieRecord current = records.get(index);
        int updated;
        if ("increase".equalsIgnoreCase(req.action())) {
            updated = safeAdd(current.count(), req.amount());
        } else {
            if (req.amount() > current.count()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Cannot reduce below zero.");
            }
            updated = current.count() - req.amount();
        }
        MovieRecord result = current.withCount(updated);
        records.set(index, result);
        persist();
        return result;
    }

    // ---------- helpers ----------

    private List<AnalysisItem> toItems(Map<String, Integer> grouped) {
        int grand = grouped.values().stream().mapToInt(Integer::intValue).sum();
        return grouped.entrySet().stream()
                .map(e -> AnalysisItem.of(e.getKey(), e.getValue(), grand))
                .sorted(Comparator.comparingInt(AnalysisItem::count).reversed())
                .collect(Collectors.toList());
    }

    private int safeAdd(int a, int b) {
        try {
            return Math.addExact(a, b);
        } catch (ArithmeticException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Count overflow.");
        }
    }

    private int indexOf(String id) {
        for (int i = 0; i < records.size(); i++) if (records.get(i).id().equals(id)) return i;
        throw notFound(id);
    }

    private ApiException notFound(String id) {
        return new ApiException(HttpStatus.NOT_FOUND, "No record with id " + id + ".");
    }

    private void persist() {
        repository.save(records);
    }
}
