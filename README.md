# Piracy Tracker — Bureau of Copyright Enforcement

Spring Boot REST API + vanilla JS frontend. The frontend never touches files; the backend is the single source of truth and writes `piracy_data.csv` and `piracy_records.txt`.

```
piracy-tracker/
├── backend/                         Spring Boot 3 (Java 17, Maven)
│   └── src/main/java/com/piracytracker/
│       ├── PiracyTrackerApplication.java
│       ├── config/       WebConfig            CORS for the frontend
│       ├── constants/    IndianStates         36 valid states / UTs
│       ├── controller/   PiracyController     HTTP endpoints only
│       ├── service/      PiracyService        business rules, sorting, analytics
│       ├── repository/   CsvRecordRepository  CSV + TXT persistence
│       ├── model/        MovieRecord, AnalysisItem
│       ├── dto/          request / response shapes + validation
│       └── exception/    ApiException, GlobalExceptionHandler  ({"error": "..."})
└── frontend/                        no build step, no dependencies
    ├── index.html
    ├── server.js                    tiny Node static server (port 3000)
    ├── css/styles.css
    └── js/
        ├── config.js                API base URL
        ├── api.js                   all fetch calls
        ├── chart.js                 histogram renderer
        ├── util.js                  DOM helpers, toast
        └── main.js                  state, events, rendering
```

## Run

```bash
# Terminal 1 — API on :8080
cd backend && mvn spring-boot:run

# Terminal 2 — UI on :3000
cd frontend && npm start
```
Open http://localhost:3000. Data files are created in `backend/data/`.

## API

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/piracy/states` | valid states / UTs |
| GET | `/api/piracy/stats` | record count, capacity, total incidents |
| GET | `/api/piracy/records?sortBy=movie\|state\|count&order=asc\|desc` | list |
| POST | `/api/piracy/records` | `{movie, state, count}` — merges with an existing movie+state |
| PATCH | `/api/piracy/records/{id}` | `{action: "increase"\|"decrease", amount}` |
| DELETE | `/api/piracy/records/{id}` | remove |
| GET | `/api/piracy/analysis/{movie\|state}` | totals + percentages, largest first |
| POST | `/api/piracy/compare` | body: `["Kerala","Delhi"]` |
