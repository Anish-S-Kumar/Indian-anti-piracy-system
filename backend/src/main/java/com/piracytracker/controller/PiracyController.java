package com.piracytracker.controller;

import com.piracytracker.constants.IndianStates;
import com.piracytracker.dto.*;
import com.piracytracker.model.AnalysisItem;
import com.piracytracker.model.MovieRecord;
import com.piracytracker.service.PiracyService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** HTTP layer only: parse, validate, delegate to the service. */
@RestController
@RequestMapping("/api/piracy")
public class PiracyController {

    private final PiracyService service;

    public PiracyController(PiracyService service) {
        this.service = service;
    }

    @GetMapping("/states")
    public List<String> states() {
        return IndianStates.ALL;
    }

    @GetMapping("/stats")
    public StatsResponse stats() {
        return service.stats();
    }

    @GetMapping("/records")
    public List<MovieRecord> records(@RequestParam(required = false) String sortBy,
                                     @RequestParam(defaultValue = "asc") String order) {
        return service.list(sortBy, order);
    }

    @PostMapping("/records")
    @ResponseStatus(HttpStatus.CREATED)
    public MovieRecord add(@Valid @RequestBody CreateRecordRequest request) {
        return service.add(request);
    }

    @PatchMapping("/records/{id}")
    public MovieRecord adjust(@PathVariable String id, @Valid @RequestBody AdjustCountRequest request) {
        return service.adjust(id, request);
    }

    @DeleteMapping("/records/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        service.delete(id);
    }

    @GetMapping("/analysis/{type}")
    public List<AnalysisItem> analysis(@PathVariable String type) {
        return service.analyze(type);
    }

    @PostMapping("/compare")
    public CompareResult compare(@RequestBody List<String> states) {
        return service.compare(states);
    }
}
