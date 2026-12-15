package com.piracytracker;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Repository;
import org.springframework.stereotype.Service;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Single-file Spring Boot backend for the Piracy Tracker application.
 *
 * <p>Architecture overview:
 * <ul>
 *   <li>Configuration &amp; Constants: CORS rules for the frontend and valid Indian state/UT names.</li>
 *   <li>Models &amp; DTOs: Immutable Java records for stored piracy records, analytics, and API payloads.</li>
 *   <li>Exceptions: Custom HTTP-status exception and global handler returning {@code {"error": "..."}}.</li>
 *   <li>Repository: Reads and atomically writes all records to the single external CSV file
 *       {@code piracy_data.csv} inside the directory configured by {@code piracy.data-dir}
 *       (defaults to {@code backend/data/piracy_data.csv}).</li>
 *   <li>Service &amp; Controller: Thread-safe business rules and REST endpoints under {@code /api/piracy}.</li>
 * </ul>
 */

// ============================================================================
// APPLICATION ENTRY POINT
// ============================================================================

/**
 * Main Spring Boot bootstrap class that launches the embedded Tomcat server
 * and scans {@code com.piracytracker} components in this file.
 */
@SpringBootApplication
public class PiracyTrackerApplication {

    /**
     * Application entry point.
     *
     * @param args command-line arguments passed to Spring Boot
     */
    public static void main(String[] args) {
        SpringApplication.run(PiracyTrackerApplication.class, args);
    }
}

// ============================================================================
// CONFIG
// ============================================================================

/**
 * Spring MVC configuration that enables Cross-Origin Resource Sharing (CORS)
 * so the separate frontend server (e.g. {@code http://localhost:3000}) can call the API.
 */
@Configuration
class WebConfig implements WebMvcConfigurer {

    private final String[] allowedOrigins;

    /**
     * Creates the CORS configuration using origins loaded from {@code piracy.allowed-origins}.
     *
     * @param allowedOrigins array of permitted frontend origin URLs
     */
    public WebConfig(@Value("${piracy.allowed-origins}") String[] allowedOrigins) {
        // Store a defensive copy so external callers cannot mutate the configured array.
        this.allowedOrigins = allowedOrigins == null ? new String[0] : allowedOrigins.clone();
    }

    /**
     * Registers CORS rules for all {@code /api/**} endpoints, allowing the configured
     * frontend origins and standard REST HTTP methods.
     *
     * @param registry Spring MVC CORS registry to configure
     */
    @Override
    public void addCorsMappings(@NonNull CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(allowedOrigins)
                .allowedMethods("GET", "POST", "PATCH", "DELETE", "OPTIONS");
    }
}

// ============================================================================
// CONSTANTS
// ============================================================================

/**
 * Reference list of all 28 Indian states and 8 union territories accepted by the tracker.
 */
final class IndianStates {

    /** Unmodifiable canonical list of valid state and union territory names. */
    public static final List<String> ALL = List.of(
            "Andhra Pradesh", "Arunachal Pradesh", "Assam", "Bihar", "Chhattisgarh",
            "Goa", "Gujarat", "Haryana", "Himachal Pradesh", "Jharkhand", "Karnataka",
            "Kerala", "Madhya Pradesh", "Maharashtra", "Manipur", "Meghalaya", "Mizoram",
            "Nagaland", "Odisha", "Punjab", "Rajasthan", "Sikkim", "Tamil Nadu",
            "Telangana", "Tripura", "Uttar Pradesh", "Uttarakhand", "West Bengal",
            "Andaman and Nicobar Islands", "Chandigarh",
            "Dadra and Nagar Haveli and Daman and Diu", "Delhi", "Jammu and Kashmir",
            "Ladakh", "Lakshadweep", "Puducherry");

    private IndianStates() {}

    /**
     * Checks whether a given state or union territory name is in the official list.
     *
     * @param state candidate state or union territory name (case-sensitive)
     * @return {@code true} if the state is valid, {@code false} otherwise
     */
    public static boolean isValid(String state) {
        return ALL.contains(state);
    }
}

// ============================================================================
// MODELS
// ============================================================================

/**
 * Immutable domain model representing a single movie piracy entry in one state/UT.
 *
 * @param id    short unique 8-character identifier
 * @param movie movie title
 * @param state Indian state or union territory name
 * @param count number of recorded piracy incidents
 */
record MovieRecord(String id, String movie, String state, int count) {

    /**
     * Factory method that creates a new {@link MovieRecord} with a generated 8-character ID.
     *
     * @param movie movie title
     * @param state Indian state or union territory name
     * @param count initial incident count
     * @return newly created immutable {@link MovieRecord}
     */
    public static MovieRecord create(String movie, String state, int count) {
        return new MovieRecord(UUID.randomUUID().toString().substring(0, 8), movie, state, count);
    }

    /**
     * Returns a copy of this record with an updated incident count.
     *
     * @param newCount replacement incident count
     * @return new {@link MovieRecord} preserving {@code id}, {@code movie}, and {@code state}
     */
    public MovieRecord withCount(int newCount) {
        return new MovieRecord(id, movie, state, newCount);
    }
}

/**
 * Aggregated analytics entry representing total incidents and percentage share
 * for a single movie or state.
 *
 * @param name       movie title or state name
 * @param count      total piracy incidents for this group
 * @param percentage share of the grand total rounded to 2 decimal places
 */
record AnalysisItem(String name, int count, double percentage) {

    /**
     * Computes an {@link AnalysisItem} from a group count and the overall grand total.
     *
     * @param name       movie title or state name
     * @param count      incident count for this group
     * @param grandTotal sum of incident counts across all groups
     * @return {@link AnalysisItem} with calculated percentage (0 when grandTotal is 0)
     */
    public static AnalysisItem of(String name, int count, int grandTotal) {
        double pct = grandTotal == 0 ? 0 : Math.round(count * 10000.0 / grandTotal) / 100.0;
        return new AnalysisItem(name, count, pct);
    }
}

// ============================================================================
// DTOs
// ============================================================================

/**
 * Request payload for creating a new piracy record (or merging into an existing movie+state entry).
 *
 * @param movie non-blank movie title up to 100 characters with no commas (to keep CSV clean)
 * @param state non-blank Indian state or union territory name
 * @param count positive incident count (&gt;= 1)
 */
record CreateRecordRequest(
        @NotBlank(message = "Movie title is required.")
        @Size(max = 100, message = "Movie title can be at most 100 characters.")
        @Pattern(regexp = "[^,]*", message = "Movie title cannot contain commas.")
        String movie,

        @NotBlank(message = "State is required.")
        String state,

        @Min(value = 1, message = "Count must be greater than zero.")
        int count) {
}

/**
 * Request payload for increasing or decreasing an existing record's incident count.
 *
 * @param action adjustment direction: {@code "increase"} or {@code "decrease"} (case-insensitive)
 * @param amount positive delta to add or subtract (&gt;= 1)
 */
record AdjustCountRequest(
        @NotBlank(message = "Action is required.")
        @Pattern(regexp = "(?i)increase|decrease", message = "Action must be 'increase' or 'decrease'.")
        String action,

        @Min(value = 1, message = "Amount must be positive.")
        int amount) {
}

/**
 * Response payload summarizing tracker capacity and overall incident volume.
 *
 * @param totalRecords   current number of stored records
 * @param capacity       maximum allowed records ({@value PiracyService#MAX_RECORDS})
 * @param totalIncidents sum of incident counts across all stored records
 */
record StatsResponse(int totalRecords, int capacity, long totalIncidents) {}

/**
 * Response payload for state-to-state piracy comparisons.
 *
 * @param records    individual movie records matching the requested states
 * @param summary    per-state aggregated totals and percentage shares, sorted largest first
 * @param grandTotal combined incident count across the compared states
 */
record CompareResult(List<MovieRecord> records, List<AnalysisItem> summary, int grandTotal) {}

// ============================================================================
// EXCEPTIONS
// ============================================================================

/**
 * Domain runtime exception carrying an explicit HTTP status code for API error responses.
 */
class ApiException extends RuntimeException {

    private static final long serialVersionUID = 1L;
    private final HttpStatus status;

    /**
     * Creates a new API exception with the given HTTP status and user-facing message.
     *
     * @param status  HTTP status code to return to the client
     * @param message descriptive error message
     */
    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    /**
     * Returns the HTTP status associated with this error.
     *
     * @return HTTP status code
     */
    public HttpStatus getStatus() {
        return status;
    }
}

/**
 * Global REST exception handler that normalizes every error response into
 * {@code {"error": "message"}} so the frontend can display errors consistently.
 */
@RestControllerAdvice
class GlobalExceptionHandler {

    /**
     * Handles domain {@link ApiException} errors using the exception's HTTP status.
     *
     * @param ex thrown {@link ApiException}
     * @return JSON error body with the exception's HTTP status
     */
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Map<String, String>> handleApi(ApiException ex) {
        String message = ex.getMessage() != null ? ex.getMessage() : "Request failed.";
        return ResponseEntity.status(ex.getStatus()).body(Map.of("error", message));
    }

    /**
     * Handles Bean Validation failures from {@code @Valid} request bodies, returning
     * the first field validation message with HTTP 400.
     *
     * @param ex validation exception containing field binding errors
     * @return HTTP 400 response with {@code {"error": "<validation message>"}}
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> handleValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(FieldError::getDefaultMessage)
                .orElse("Invalid request.");
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }

    /**
     * Handles malformed or unreadable JSON request bodies with HTTP 400.
     *
     * @return HTTP 400 response with {@code {"error": "Malformed request body."}}
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> handleUnreadable() {
        return ResponseEntity.badRequest().body(Map.of("error", "Malformed request body."));
    }

    /**
     * Catch-all handler for unexpected server errors, returning HTTP 500 without leaking internals.
     *
     * @return HTTP 500 response with {@code {"error": "Unexpected server error."}}
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> handleOther() {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", "Unexpected server error."));
    }
}

// ============================================================================
// REPOSITORY
// ============================================================================

/**
 * File-based persistence repository that reads and atomically writes all piracy records
 * to a single external CSV file ({@code piracy_data.csv}) under {@code piracy.data-dir}.
 */
@Repository
class CsvRecordRepository {

    private static final String CSV_HEADER = "Id,Movie,State,Count";

    private final Path csvPath;

    /**
     * Initializes the repository, creating the external data directory if needed and
     * pointing persistence to {@code piracy_data.csv}.
     *
     * @param dataDir directory path configured via {@code piracy.data-dir}
     */
    public CsvRecordRepository(@Value("${piracy.data-dir}") String dataDir) {
        Path dir = Paths.get(dataDir);
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create data directory " + dir, e);
        }
        this.csvPath = dir.resolve("piracy_data.csv");
    }

    /**
     * Loads all valid piracy records from {@code piracy_data.csv}.
     * Returns an empty list if the CSV file does not exist yet.
     *
     * @return list of parsed {@link MovieRecord} entries
     */
    public List<MovieRecord> load() {
        List<MovieRecord> records = new ArrayList<>();
        if (!Files.exists(csvPath)) {
            return records;
        }
        try {
            List<String> lines = Files.readAllLines(csvPath);
            // Skip the header row and parse each remaining CSV line.
            for (String line : lines.stream().skip(1).toList()) {
                parse(line).ifPresent(records::add);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + csvPath, e);
        }
        return records;
    }

    /**
     * Serializes all records to CSV format and writes {@code piracy_data.csv} atomically.
     *
     * @param records complete list of records to persist
     */
    public void save(List<MovieRecord> records) {
        StringBuilder csv = new StringBuilder(CSV_HEADER).append('\n');
        for (MovieRecord r : records) {
            csv.append("%s,%s,%s,%d%n".formatted(r.id(), r.movie(), r.state(), r.count()));
        }
        try {
            writeAtomically(csvPath, csv.toString());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write data file " + csvPath, e);
        }
    }

    /**
     * Parses a single CSV row into a {@link MovieRecord}.
     * Supports both the current 4-column format ({@code Id,Movie,State,Count}) and the
     * legacy 3-column format ({@code Movie,State,Count}).
     *
     * @param line raw CSV line
     * @return parsed {@link MovieRecord}, or {@link Optional#empty()} if malformed/negative
     */
    private Optional<MovieRecord> parse(String line) {
        String[] p = line.split(",", -1);
        try {
            if (p.length == 4) {
                int count = Integer.parseInt(p[3].trim());
                return count >= 0
                        ? Optional.of(new MovieRecord(p[0].trim(), p[1].trim(), p[2].trim(), count))
                        : Optional.empty();
            }
            if (p.length == 3) {
                int count = Integer.parseInt(p[2].trim());
                return count >= 0
                        ? Optional.of(MovieRecord.create(p[0].trim(), p[1].trim(), count))
                        : Optional.empty();
            }
        } catch (NumberFormatException ignored) {
            // Skip malformed lines rather than failing startup on a single bad row.
        }
        return Optional.empty();
    }

    /**
     * Writes content to a temporary sibling file first and atomically replaces the target
     * so an interrupted write never corrupts {@code piracy_data.csv}.
     *
     * @param target  destination file path
     * @param content full UTF-8 text content to write
     * @throws IOException if writing or moving the temporary file fails
     */
    private void writeAtomically(Path target, String content) throws IOException {
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(tmp, content);
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
    }
}

// ============================================================================
// SERVICE
// ============================================================================

/**
 * Core business logic for managing piracy records, computing analytics, and comparing states.
 * All public methods are {@code synchronized} so concurrent requests keep memory and CSV in sync.
 */
@Service
class PiracyService {

    /** Maximum number of distinct movie+state records permitted in storage. */
    public static final int MAX_RECORDS = 500;

    private final CsvRecordRepository repository;
    private final List<MovieRecord> records;

    /**
     * Initializes the service by loading existing records from {@link CsvRecordRepository}.
     *
     * @param repository external CSV persistence repository
     */
    public PiracyService(CsvRecordRepository repository) {
        this.repository = repository;
        this.records = new ArrayList<>(repository.load());
    }

    // ---------- queries ----------

    /**
     * Lists all piracy records, optionally sorted by movie, state, or count.
     *
     * @param sortBy optional sort field ({@code "movie"}, {@code "state"}, or {@code "count"})
     * @param order  sort direction ({@code "desc"} for descending; any other value sorts ascending)
     * @return snapshot list of matching {@link MovieRecord} items
     */
    public synchronized List<MovieRecord> list(String sortBy, String order) {
        String key = sortBy == null ? "" : sortBy.toLowerCase(Locale.ROOT);
        Comparator<MovieRecord> cmp = switch (key) {
            case "count" -> Comparator.comparingInt(MovieRecord::count);
            case "state" -> Comparator.comparing(MovieRecord::state, String.CASE_INSENSITIVE_ORDER);
            case "movie" -> Comparator.comparing(MovieRecord::movie, String.CASE_INSENSITIVE_ORDER);
            default -> null;
        };
        List<MovieRecord> out = new ArrayList<>(records);
        if (cmp != null) {
            out.sort("desc".equalsIgnoreCase(order) ? cmp.reversed() : cmp);
        }
        return out;
    }

    /**
     * Computes high-level summary statistics for the dashboard header.
     *
     * @return {@link StatsResponse} with record count, capacity, and total incidents
     */
    public synchronized StatsResponse stats() {
        long total = records.stream().mapToLong(MovieRecord::count).sum();
        return new StatsResponse(records.size(), MAX_RECORDS, total);
    }

    /**
     * Aggregates total incidents and percentage shares grouped by either movie or state.
     *
     * @param type grouping dimension: {@code "movie"} or {@code "state"}
     * @return list of {@link AnalysisItem} sorted from highest count to lowest
     */
    public synchronized List<AnalysisItem> analyze(String type) {
        boolean byState = "state".equalsIgnoreCase(type);
        if (!byState && !"movie".equalsIgnoreCase(type)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Analysis type must be 'movie' or 'state'.");
        }
        Map<String, Integer> grouped = new LinkedHashMap<>();
        for (MovieRecord r : records) {
            grouped.merge(byState ? r.state() : r.movie(), r.count(), Integer::sum);
        }
        return toItems(grouped);
    }

    /**
     * Compares piracy records and per-state totals across one or more selected states.
     *
     * @param states non-empty list of valid Indian state or union territory names
     * @return {@link CompareResult} containing matched records, per-state summary, and grand total
     */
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

    /**
     * Adds a new piracy record or merges its count into an existing record if the same
     * movie and state already exist, then persists to CSV.
     *
     * @param req validated creation payload
     * @return created or merged {@link MovieRecord}
     */
    public synchronized MovieRecord add(CreateRecordRequest req) {
        String movie = req.movie().trim();
        if (movie.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Movie title is required.");
        }
        if (!IndianStates.isValid(req.state())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid state selection.");
        }

        // Merge with an existing movie+state entry (case-insensitive on movie title) if present.
        for (int i = 0; i < records.size(); i++) {
            MovieRecord existing = records.get(i);
            if (existing.movie().equalsIgnoreCase(movie) && existing.state().equals(req.state())) {
                MovieRecord merged = existing.withCount(safeAdd(existing.count(), req.count()));
                records.set(i, merged);
                persist();
                return merged;
            }
        }

        // Enforce capacity limit only when inserting a brand-new record.
        if (records.size() >= MAX_RECORDS) {
            throw new ApiException(HttpStatus.CONFLICT, "Record limit (" + MAX_RECORDS + ") reached.");
        }
        MovieRecord created = MovieRecord.create(movie, req.state(), req.count());
        records.add(created);
        persist();
        return created;
    }

    /**
     * Deletes a piracy record by ID and persists the updated list to CSV.
     *
     * @param id unique record identifier
     */
    public synchronized void delete(String id) {
        if (!records.removeIf(r -> r.id().equals(id))) {
            throw notFound(id);
        }
        persist();
    }

    /**
     * Increases or decreases a record's incident count while guarding against negative counts
     * and integer overflow, then persists to CSV.
     *
     * @param id  unique record identifier
     * @param req validated adjustment direction and amount
     * @return updated {@link MovieRecord}
     */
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

    /** Converts grouped count totals into {@link AnalysisItem} entries sorted largest first. */
    private List<AnalysisItem> toItems(Map<String, Integer> grouped) {
        int grand = grouped.values().stream().mapToInt(Integer::intValue).sum();
        return grouped.entrySet().stream()
                .map(e -> AnalysisItem.of(e.getKey(), e.getValue(), grand))
                .sorted(Comparator.comparingInt(AnalysisItem::count).reversed())
                .toList();
    }

    /** Adds two ints and converts arithmetic overflow into a 400 Bad Request {@link ApiException}. */
    private int safeAdd(int a, int b) {
        try {
            return Math.addExact(a, b);
        } catch (ArithmeticException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Count overflow.");
        }
    }

    /** Finds the list index for a record ID or throws 404 Not Found. */
    private int indexOf(String id) {
        for (int i = 0; i < records.size(); i++) {
            if (records.get(i).id().equals(id)) {
                return i;
            }
        }
        throw notFound(id);
    }

    /** Builds a consistent 404 Not Found exception for missing record IDs. */
    private ApiException notFound(String id) {
        return new ApiException(HttpStatus.NOT_FOUND, "No record with id " + id + ".");
    }

    /** Writes the current in-memory record list to {@code piracy_data.csv}. */
    private void persist() {
        repository.save(records);
    }
}

// ============================================================================
// CONTROLLER
// ============================================================================

/**
 * REST API controller exposing all piracy-tracker endpoints under {@code /api/piracy}.
 * Handles HTTP request binding/validation and delegates business logic to {@link PiracyService}.
 */
@RestController
@RequestMapping("/api/piracy")
class PiracyController {

    private final PiracyService service;

    /**
     * Constructs the controller with its backing {@link PiracyService}.
     *
     * @param service piracy business service
     */
    public PiracyController(PiracyService service) {
        this.service = service;
    }

    /**
     * GET {@code /api/piracy/states}: Returns all 36 accepted Indian state and UT names.
     *
     * @return immutable list of valid state/UT names
     */
    @GetMapping("/states")
    public List<String> states() {
        return IndianStates.ALL;
    }

    /**
     * GET {@code /api/piracy/stats}: Returns record count, capacity, and total incidents.
     *
     * @return {@link StatsResponse} summary
     */
    @GetMapping("/stats")
    public StatsResponse stats() {
        return service.stats();
    }

    /**
     * GET {@code /api/piracy/records}: Lists stored piracy records with optional sorting.
     *
     * @param sortBy optional sort column ({@code movie}, {@code state}, or {@code count})
     * @param order  sort order ({@code asc} or {@code desc}, defaults to {@code asc})
     * @return sorted list of {@link MovieRecord} objects
     */
    @GetMapping("/records")
    public List<MovieRecord> records(@RequestParam(required = false) String sortBy,
                                     @RequestParam(defaultValue = "asc") String order) {
        return service.list(sortBy, order);
    }

    /**
     * POST {@code /api/piracy/records}: Creates a piracy record or merges counts if the
     * movie+state pair already exists.
     *
     * @param request validated {@link CreateRecordRequest} JSON body
     * @return created or merged {@link MovieRecord} with HTTP 201 Created
     */
    @PostMapping("/records")
    @ResponseStatus(HttpStatus.CREATED)
    public MovieRecord add(@Valid @RequestBody CreateRecordRequest request) {
        return service.add(request);
    }

    /**
     * PATCH {@code /api/piracy/records/{id}}: Increases or decreases a record's incident count.
     *
     * @param id      record ID path parameter
     * @param request validated {@link AdjustCountRequest} JSON body
     * @return updated {@link MovieRecord}
     */
    @PatchMapping("/records/{id}")
    public MovieRecord adjust(@PathVariable String id, @Valid @RequestBody AdjustCountRequest request) {
        return service.adjust(id, request);
    }

    /**
     * DELETE {@code /api/piracy/records/{id}}: Deletes a record by ID.
     *
     * @param id record ID path parameter
     */
    @DeleteMapping("/records/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        service.delete(id);
    }

    /**
     * GET {@code /api/piracy/analysis/{type}}: Returns grouped incident totals and percentages.
     *
     * @param type grouping type ({@code movie} or {@code state})
     * @return list of {@link AnalysisItem} sorted largest first
     */
    @GetMapping("/analysis/{type}")
    public List<AnalysisItem> analysis(@PathVariable String type) {
        return service.analyze(type);
    }

    /**
     * POST {@code /api/piracy/compare}: Compares piracy records and totals across selected states.
     *
     * @param states JSON array of state/UT names to compare
     * @return {@link CompareResult} with matching records, per-state summary, and grand total
     */
    @PostMapping("/compare")
    public CompareResult compare(@RequestBody List<String> states) {
        return service.compare(states);
    }
}
