package com.piracytracker.dto;

import com.piracytracker.model.AnalysisItem;
import com.piracytracker.model.MovieRecord;
import java.util.List;

public record CompareResult(List<MovieRecord> records, List<AnalysisItem> summary, int grandTotal) {}
