package com.piracytracker.repository;

import com.piracytracker.model.MovieRecord;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/**
 * File persistence. Writes piracy_data.csv (machine readable) and
 * piracy_records.txt (human readable report) on every save.
 */
@Repository
public class CsvRecordRepository {

    private static final String CSV_HEADER = "Id,Movie,State,Count";

    private final Path csvPath;
    private final Path txtPath;

    public CsvRecordRepository(@Value("${piracy.data-dir}") String dataDir) {
        Path dir = Paths.get(dataDir);
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create data directory " + dir, e);
        }
        this.csvPath = dir.resolve("piracy_data.csv");
        this.txtPath = dir.resolve("piracy_records.txt");
    }

    public List<MovieRecord> load() {
        List<MovieRecord> records = new ArrayList<>();
        if (!Files.exists(csvPath)) return records;
        try {
            List<String> lines = Files.readAllLines(csvPath);
            for (String line : lines.stream().skip(1).toList()) {
                parse(line).ifPresent(records::add);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + csvPath, e);
        }
        return records;
    }

    public void save(List<MovieRecord> records) {
        StringBuilder csv = new StringBuilder(CSV_HEADER).append('\n');
        StringBuilder txt = new StringBuilder("MOVIE PIRACY RECORDS\n====================\n\n");
        for (MovieRecord r : records) {
            csv.append("%s,%s,%s,%d%n".formatted(r.id(), r.movie(), r.state(), r.count()));
            txt.append("Movie : %s%nState : %s%nCount : %d%n--------------------%n"
                    .formatted(r.movie(), r.state(), r.count()));
        }
        try {
            writeAtomically(csvPath, csv.toString());
            writeAtomically(txtPath, txt.toString());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write data files", e);
        }
    }

    /** Accepts the new 4-column format and the legacy 3-column one (Movie,State,Count). */
    private java.util.Optional<MovieRecord> parse(String line) {
        String[] p = line.split(",", -1);
        try {
            if (p.length == 4) {
                int count = Integer.parseInt(p[3].trim());
                return count >= 0 ? java.util.Optional.of(new MovieRecord(p[0].trim(), p[1].trim(), p[2].trim(), count))
                                  : java.util.Optional.empty();
            }
            if (p.length == 3) {
                int count = Integer.parseInt(p[2].trim());
                return count >= 0 ? java.util.Optional.of(MovieRecord.create(p[0].trim(), p[1].trim(), count))
                                  : java.util.Optional.empty();
            }
        } catch (NumberFormatException ignored) { /* skip malformed line */ }
        return java.util.Optional.empty();
    }

    /** Write to a temp file then move it, so a crash never leaves a half-written file. */
    private void writeAtomically(Path target, String content) throws IOException {
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(tmp, content);
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
    }
}
