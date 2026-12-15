# Piracy Tracker — Bureau of Copyright Enforcement

Spring Boot REST API + vanilla JS frontend. The frontend never touches files; the single-file backend is the single source of truth and persists all records in `backend/data/piracy_data.csv`.

```
piracy-tracker/
├── backend/                               Spring Boot 3 (Java 17, Maven)
│   ├── pom.xml
│   ├── data/
│   │   └── piracy_data.csv                external CSV data store (Id,Movie,State,Count)
│   └── src/main/
│       ├── java/com/piracytracker/
│       │   └── PiracyTrackerApplication.java   single-file backend (config, constants, models,
│       │                                       DTOs, exceptions, CSV repository, service, controller)
│       └── resources/
│           └── application.properties     port, data-dir, and CORS origins
└── frontend/                              no build step, no external dependencies
    ├── index.html
    ├── package.json
    ├── server.js                          tiny Node static server (port 3000)
    ├── css/
    │   ├── theme.css                      dark-teal design tokens, gradients, glows, radii
    │   └── styles.css                     glass panels, chart, manifest table, responsive layout
    └── js/
        ├── config.js                      API base URL
        ├── api.js                         all fetch calls
        ├── chart.js                       animated histogram renderer + glass tooltips
        ├── effects.js                     cursor spotlight (--mx/--my) and count-up numbers
        ├── util.js                        DOM helpers, toast
        └── main.js                        state, events, rendering
```

## Run

```bash
# Terminal 1 — API on :8080
cd backend && mvn spring-boot:run

# Terminal 2 — UI on :3000
cd frontend && node server.js
```
*(You can also use `npm start` in `frontend/` if PowerShell script execution is enabled.)*

Open **http://localhost:3000**. Data is persisted in `backend/data/piracy_data.csv`.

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
