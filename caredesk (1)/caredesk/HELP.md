# CareDesk | CSIS231 Java Technologies

CareDesk is a desktop clinic workflow application. Administrators manage staff accounts and roles, receptionists manage patient intake and bookings, and doctors view their own schedules and appointments and write medical notes. Staff can continue to sign in with a password whether or not they enroll a face.

The project demonstrates a role-scoped clinic workflow shared across REST and gRPC, with database-backed scheduling and a JavaFX client. Its main objectives are to preserve appointment and medical history, prevent overlapping bookings, and give each staff role appropriate access.

| Role | Typical workflow |
|---|---|
| Administrator | Manage staff and custom roles, configure schedules, and oversee appointments and records. |
| Receptionist | Register patients, look up active doctors and schedules, book appointments, and cancel bookings. |
| Doctor | View their own schedule and appointments, complete ended appointments, and write notes for their assigned patients' appointments. |

## Architecture and source layout

```mermaid
flowchart LR
    subgraph Desktop["CareDesk JavaFX desktop"]
        UI["JavaFX Application Thread: FXML views, controllers, session"]
        TASK["Background JavaFX Task workers"]
        CAM["Camera worker: preview capture and JPEG encoding"]
        CLIENT["REST clients and shared gRPC channel"]
        UI -->|Dispatch requests and cancel view work| TASK
        UI -->|Start or stop preview| CAM
        TASK -->|Call API client| CLIENT
        TASK -->|Success, failure, or cancellation callback| UI
        CAM -->|Platform.runLater: frames and errors| UI
    end
    subgraph Backend["CareDesk Spring Boot backend"]
        R["REST controllers"]
        G["CareDeskGrpcService"]
        A["JWT and role / ownership checks"]
        S["Shared services, DTOs, and mappers"]
        P["JPA repositories"]
        J["AppointmentReminderScheduler: @Scheduled every 15 minutes"]
        E["appointmentTaskExecutor: @Async reminder worker"]
        R --> A
        G --> A
        A --> S
        S --> P
        J -->|Dispatch reminder lookup| E
        E -->|Query upcoming appointments and log reminders| P
    end
    CLIENT -->|REST JSON or multipart| R
    CLIENT -->|gRPC schedules and staff workflows| G
    P --> DB["PostgreSQL"]
    Y["Flyway B1 → V2 → V3"] --> DB
    S -->|Face enrollment and matching| C["CompreFace 1.2.0 in Docker"]
```

- Backend `src/main/java/com/caredesk/caredesk/` is organized by layer: `controller`, `service`, `repository`, `model`, `dto`, `mapper`, `security`, `grpc`, and support packages. The protobuf contract lives in [caredesk.proto](src/main/proto/caredesk.proto).
- Desktop `CareDeskDesktop/src/main/` contains JavaFX FXML views and CSS, controllers, and REST/gRPC client classes under `api`. `SceneManager` owns navigation, and `Session` stores the signed-in identity and JWT in memory. Password and face login both populate it.
- Stack: Java 17, Spring Boot 4.1.1, PostgreSQL, Flyway 12.4.0, Spring Security, BCrypt, JJWT, springdoc, gRPC Java 1.83.1, protobuf 4.35.1, JavaFX 17.0.6, AtlantaFX, Jackson, OpenPnP Capture, JUnit/Mockito, and CompreFace 1.2.0. Both project wrappers use Maven 3.9.16 for the protobuf build.
- Booking and status changes use doctor-row locking, overlap checks, and appointment versions. The scheduled reminder task delegates to an async worker that queries and logs upcoming appointments. It does not send messages.

## Database and migration setup

```mermaid
erDiagram
    ROLES ||--o{ USERS : assigns
    USERS ||--o{ DOCTOR_SCHEDULES : works
    USERS ||--o{ APPOINTMENTS : attends
    PATIENTS ||--o{ APPOINTMENTS : books
    APPOINTMENTS ||--o| MEDICAL_NOTES : documents
    USERS ||--o| FACE_ENROLLMENTS : enrolls
    ROLES {
        int id PK
        varchar name UK
    }
    USERS {
        bigint id PK
        int role_id FK
        varchar email UK
        varchar password_hash
        varchar full_name
        varchar specialization
        timestamptz created_at
        boolean active
    }
    PATIENTS {
        bigint id PK
        varchar national_id UK
        varchar full_name
        date date_of_birth
        varchar phone_number
        text allergies
        timestamptz created_at
    }
    DOCTOR_SCHEDULES {
        bigint id PK
        bigint doctor_id FK
        varchar day_of_week
        time start_time
        time end_time
    }
    APPOINTMENTS {
        bigint id PK
        bigint patient_id FK
        bigint doctor_id FK
        timestamptz appointment_time
        int duration_minutes
        varchar status
        bigint version
        timestamptz created_at
    }
    MEDICAL_NOTES {
        bigint id PK
        bigint appointment_id FK,UK
        text diagnosis
        text prescription
        timestamptz created_at
    }
    FACE_ENROLLMENTS {
        bigint id PK
        bigint user_id FK,UK
        uuid compreface_subject_id UK
        timestamptz enrolled_at
    }
```

1. Start PostgreSQL and create an **empty database** for a new installation using your database administration tool. The default CareDesk database is `care_desk` on port 5432. Use a different database name for rehearsals or tests.
2. Flyway applies `B1__create_core_schema.sql` to an empty schema, then V2 creates face enrollments and V3 adds `users.active`. B1 seeds `1 = ROLE_ADMIN`, `2 = DOCTOR`, and `3 = RECEPTIONIST`. It does not seed an account or password. Flyway ignores B1 on an existing baseline-1 installation with V2 and V3 applied. Hibernate uses `ddl-auto=validate`.
3. The schema includes required foreign keys, unique email and national ID, one note per appointment, unique face enrollment per user and subject, date/shift/duration/status checks, and indexes for doctor-day and appointment lookups. The database still accepts legacy `IN_PROGRESS`; the appointment status update API permits `SCHEDULED`, `COMPLETED`, and `CANCELLED`.
4. On a new installation only, run the packaged JAR in an interactive PowerShell terminal with the bootstrap profile. The app prompts for the first admin credentials. Stop that process before launching the regular application. Never use the bootstrap command on an existing installation for rehearsal.

```powershell
java -jar .\target\caredesk-0.0.1-SNAPSHOT.jar --spring.profiles.active=bootstrap-admin --spring.main.web-application-type=none --spring.grpc.server.enabled=false
```

### Local configuration

The backend reads credentials from environment variables. On Windows, load them from the local, Git-ignored `.env` before launching Maven or the JAR. Keep the file private and share only `.env.example`.

| Setting | Purpose |
|---|---|
| `SPRING_DATASOURCE_URL` | JDBC URL, for example `jdbc:postgresql://localhost:5432/care_desk`. |
| `CAREDESK_DB_USERNAME`, `CAREDESK_DB_PASSWORD` | Credentials for the PostgreSQL role that can access the CareDesk databases. |
| `CAREDESK_JWT_SECRET` | JWT signing secret, at least 32 UTF-8 bytes. Changing it invalidates tokens signed with the old value. |
| `COMPREFACE_API_URL`, `COMPREFACE_API_KEY` | Defaults to local URL `http://localhost:8000`; supply the recognition service API key privately. |
| `FACE_MIN_SIMILARITY` | Overrides the configured CompreFace match threshold (application default 0.1). |
| `app.jwt.expiration-minutes` | Spring property for token lifetime. Default is 60 minutes. |
| `SPRING_GRPC_SERVER_PORT` | Override the native gRPC listener port, normally 9090. REST runs on 8080 by default. |
| `caredesk.grpc.host`, `caredesk.grpc.port` | Desktop JVM system properties. Defaults are `127.0.0.1` and `9090`. The desktop uses plaintext gRPC on loopback and TLS for remote targets. Its REST URL is currently fixed to `http://localhost:8080/api`. |

From the backend directory, copy the template once, then edit the local file privately:

```powershell
if (!(Test-Path -LiteralPath .env)) { Copy-Item -LiteralPath .env.example -Destination .env }
notepad .env
.\scripts\Load-CareDeskEnv.ps1
```

Use one unquoted `KEY=VALUE` line per setting. The loader treats values literally and accepts full-line comments. Enter the existing local database credentials and signing secret to preserve access and token continuity. Enter the CompreFace key for face workflows. You can leave it blank for a password-only session. The loader uses an already-set process variable ahead of the file value. After editing `.env`, load it from a fresh PowerShell session to pick up changes. Run Maven or the JAR from the same session so it inherits the settings.

## Install, build, and run on Windows

Install a JDK 17 distribution and PostgreSQL. Set `JAVA_HOME` to the JDK and check `java -version` in PowerShell. The included Maven wrappers supply Maven. Install and start Docker Desktop and connect a webcam if you plan to demonstrate facial recognition. On a first checkout, allow Maven to download the wrapper, project dependencies, and Windows protobuf tools. Configure the database connection and create the empty database before launching the backend. After building the backend JAR, bootstrap the first admin only for a fresh installation.

Run the two applications in separate PowerShell terminals. Preserve the project directory layout because the desktop build generates stubs from the backend proto. Override `-Dcaredesk.proto.directory` if the two projects are moved.

```powershell
# Backend terminal, after preparing .env
Set-Location 'C:\projects\careDesk\caredesk (1)\caredesk'
.\scripts\Load-CareDeskEnv.ps1
.\mvnw.cmd '-DskipTests' package
java -jar .\target\caredesk-0.0.1-SNAPSHOT.jar
```

```powershell
# Desktop terminal, after the backend is ready
Set-Location 'C:\projects\careDesk\CareDeskDesktop'
.\mvnw.cmd clean verify
.\mvnw.cmd javafx:run
```

Use a JDK 17 installation as `JAVA_HOME`. If the older desktop wrapper bootstrap cannot find its cache on Windows, set `MAVEN_OPTS` for that terminal to include `-Dmaven.user.home=<your-user-maven-directory>`. 

### Tests

Point the backend test process explicitly at a **disposable PostgreSQL database**. The integration suite writes and cleans fixture rows. The default test profile uses `care_desk_test`.

```powershell
Set-Location 'C:\projects\careDesk\caredesk (1)\caredesk'
.\scripts\Load-CareDeskEnv.ps1
.\mvnw.cmd '-Dspring.datasource.url=jdbc:postgresql://localhost:5432/<disposable-db>' clean verify
Set-Location 'C:\projects\careDesk\CareDeskDesktop'
.\mvnw.cmd clean verify
```

Read `target/surefire-reports` on the backend. Unit tests cover the gRPC interceptor, async reminder work, booking/status behavior and staff service safeguards. Integration tests cover real PostgreSQL races, REST authorization and medical notes, and the application RPCs over TCP. Desktop Maven tests use a loopback HTTP server to check the appointment PATCH request, successful response mapping, and HTTP 409 handling. A modular launch and three-role interactive rehearsal remain separate checks.

## Authentication and authorization

Password login compares the supplied password against a BCrypt hash. New passwords must have at least 12 characters and at most 72 UTF-8 bytes. Face login uses the same session response as password login. JJWT signs a token with the user ID as its subject and an expiration. REST and gRPC reload the user and authorities for protected calls, so deleted accounts lose access even with a previously issued token. The application keeps the desktop session in memory. Logging out clears that session and cancels any active doctor schedule request. A previously issued token expires on the server according to its configured lifetime.

## REST and gRPC contracts

REST uses `/api` and JSON except the two face endpoints, which use multipart field `file`. Password login and face login issue the same authentication response with identity, role, and JWT. Use the bearer header for protected requests. The server derives authorization from the current active user and role. Desktop logout clears the local session.

| REST resource | Operations and access |
|---|---|
| `/api/auth` | `POST /login` and `POST /face-login` are public. `POST /register?roleId=…` is admin-only. |
| `/api/users` | `GET` and `POST` on the base path, `GET`, `PUT`, and `DELETE /{id}`, and legacy `GET /doctors`. All require admin. DELETE soft-deletes the user and keeps references. Self-demotion, self-deactivation, and removal of the last active admin are blocked. |
| `/api/roles` | `GET` and `POST` on the base path, `GET`, `PUT`, and `DELETE /{id}`, and `GET /search?name=…`. All require admin. Create/update accept a JSON `name`. Lookups and writes return only `id` and `name`. Built-in roles and their normalized aliases are protected. |
| `/api/doctor-directory` | Staff-only GET of active doctor IDs and names. |
| `/api/patients` | `GET` on the base path and `GET /{id}` for staff, with doctor ownership restrictions. `POST` on the base path and `PUT /{id}` for admin/receptionist. `DELETE /{id}` requires admin. |
| `/api/doctor-schedules` | `GET` on the base path and `GET /{id}` for staff, with doctor ownership restrictions. `POST` on the base path, `PUT /{id}`, and `DELETE /{id}` require admin/receptionist. |
| `/api/appointments` | Admin/receptionist use `GET` and `POST` on the base path and `DELETE /{id}`. Doctors use `GET /me`. Staff may read scoped details or `GET /doctor/{doctorId}?status=…` subject to ownership. PATCH `/{id}/status` accepts a JSON body with `status` and `version`; allowed transitions depend on role and ownership. |
| `/api/medical-notes` | Staff can use `GET` on the base path or `GET /{id}`. Doctors see notes for their own appointments. Admin and the assigned doctor can use `POST /appointment/{appointmentId}` and `PUT /{id}`. `DELETE /{id}` requires admin. Ended, non-cancelled appointments can receive notes and become completed. Receptionists currently have read access. |
| `/api/face-enrollments` | `POST` lets authenticated staff upload a face image for their own account. A second enrollment returns HTTP 409. |

### REST examples

Use `Content-Type: application/json` for JSON writes and `Authorization: Bearer <JWT>` for protected requests. IDs, dates and placeholders below are illustrative.

**Password login** · `POST /api/auth/login`

```json
{"email":"doctor@example.test","password":"<test-password>"}
```

Response:

```json
{"id":12,"email":"doctor@example.test","fullName":"Demo Doctor","role":"DOCTOR","token":"<JWT>"}
```

**Book an appointment** · `POST /api/appointments`

```json
{"patientId":8,"doctorId":12,"appointmentTime":"2030-03-04T09:00:00+02:00","durationMinutes":30}
```

**Change its status** · `PATCH /api/appointments/42/status`

```json
{"status":"COMPLETED","version":0}
```

Example response after an authorized transition on an ended appointment:

```json
{
  "id":42,"patientId":8,"patientName":"Demo Patient","doctorId":12,"doctorName":"Demo Doctor",
  "appointmentTime":"2030-03-04T09:00:00+02:00","durationMinutes":30,"status":"COMPLETED","version":1
}
```

Use the version from the latest appointment response. Administrators may request all supported statuses, receptionists may cancel, and a doctor may complete their own appointment after its end. The booking service locks the doctor row, checks their working hours and detects overlapping active appointments within the transaction. Status updates take the same lock, refresh the appointment, check the submitted version, and recheck availability when restoring `SCHEDULED`. JPA increments the version when it writes a change. Refresh and review before retrying a stale update. A stale version yields HTTP 409:

```json
{"error":"Appointment was modified by another user. Please refresh and try again."}
```

**Create a custom role** · `POST /api/roles` with `{"name":"CUSTOM_DEMO"}`. An example response is `{"id":4,"name":"CUSTOM_DEMO"}`.

**Enroll a face** · `POST /api/face-enrollments` with an authenticated multipart request whose file field is `file`. Success returns `{"message":"Face registered successfully."}`. Public `POST /api/auth/face-login` accepts the same field and returns the login response illustrated above.

Inspect the actual REST schemas at [Swagger UI](http://localhost:8080/swagger-ui/index.html) or [OpenAPI JSON](http://localhost:8080/v3/api-docs). Validation, conflict and missing-resource errors generally expose an `error` field. The security filter returns 401 or 403. An invalid appointment status returns 400, and adding a note to a cancelled appointment returns 409.

### gRPC contract

The gRPC service is `caredesk.CareDeskGrpcService`. All ten methods require metadata `authorization: Bearer <JWT>`. The schedule and appointment collection RPCs require a `doctor_id` matching the signed-in doctor. The staff RPCs apply the same role and ownership rules as their REST counterparts.

| RPC | Contract | Desktop use |
|---|---|---|
| `GetDoctorSchedule` | Doctor ID → repeated schedule rows in one response | Initial load, refresh, and filter for the doctor schedule screen |
| `GetDoctorAppointments` | Doctor ID and optional status → repeated appointment rows in one response | Backend and TCP tests; desktop appointment screens still use REST |
| `StreamDoctorAppointments` | Same appointment input → one message per result, then completion | Backend and TCP tests; finite stream, no desktop subscription |
| `ListDoctorDirectory` | Empty → active doctor IDs and names | Booking and schedule doctor pickers |
| `ListPatients` | Empty → patients visible to the caller | Patients table and booking patient picker |
| `GetAppointment` | Appointment ID → appointment and version | Appointment details |
| `BookAppointment` | Patient ID, doctor ID, offset-aware time, duration → appointment and version | Book Appointment submit |
| `UpdateAppointmentStatus` | Appointment ID, status, and explicitly supplied version → appointment and current version | Update Status submit |
| `ListMedicalNotes` | Empty → notes visible to the caller | Medical Notes table load and refresh |
| `CreateMedicalNote` | Appointment ID, diagnosis, optional prescription → saved note | Add Medical Note submit |

The wire types are `DoctorScheduleRequest` and `DoctorScheduleResponse` for schedules, and `DoctorAppointmentsRequest` for both appointment RPCs. The unary appointment response is `DoctorAppointmentsResponse`; the stream emits individual `AppointmentMessage` values. Appointment times and schedule hours are transmitted as strings. The gRPC service uses the same schedule and appointment services as REST.

gRPC returns `UNAUTHENTICATED` for missing or invalid credentials, `PERMISSION_DENIED` for role or ownership failures, `NOT_FOUND` for missing records, and `INVALID_ARGUMENT` for malformed requests. Staff writes can return `ABORTED` for a stale version, `FAILED_PRECONDITION` for invalid appointment state, or `ALREADY_EXISTS` for duplicate notes and booking conflicts. JavaFX calls use a five-second deadline and a shared channel that closes on exit. The doctor schedule RPC also cancels on navigation or logout. Schedule details and writes and admin/receptionist schedule lists remain on REST. The client does not retry writes through REST after a timeout. Refresh and verify the outcome before resubmitting.

## Background work

Desktop controllers use JavaFX `Task` workers to keep REST calls and the doctor schedule RPC off the application thread. The schedule screen cancels in-flight gRPC work when navigating away or logging out and ignores callbacks from inactive requests. Leaving the camera screen invalidates its preview and face-request callbacks and cancels pending desktop work. An enrollment already received by the server can still finish there. The background reminder job uses `@Scheduled` every 15 minutes and delegates to an `@Async` worker. It queries and logs upcoming appointments.

## CompreFace on Windows

The presentation machine already has the CompreFace **1.2.0** Compose stack. The local Compose file is under the user's `compreface` directory. The UI is published on port 8000, and its nginx proxies admin, API, and core requests on the Compose network. CompreFace has its own PostgreSQL container and data volume, separate from CareDesk PostgreSQL.

```powershell
Set-Location 'C:\projects\careDesk\caredesk (1)\caredesk'
powershell.exe -NoProfile -File .\scripts\Start-CompreFace.ps1
# Read-only health check when the stack is already running
powershell.exe -NoProfile -File .\scripts\Start-CompreFace.ps1 -CheckOnly
```

The script waits for Docker, then starts existing PostgreSQL → core → recognition API → admin → UI containers. It checks PostgreSQL readiness, the core health endpoint, and direct/proxied HTTP responses. For this installed version, unauthenticated admin and recognition routes return 401 and 400 respectively. Those checks establish routing, while an authenticated recognition probe or enrollment rehearsal is needed to establish credential and recognition readiness. If the UI is running with stale upstream routes after the other components are ready, the script restarts **only** `compreface-ui` and rechecks the proxy. It does not recreate containers, remove volumes, or print API keys.

On a machine without those containers, install the official CompreFace 1.2.0 Compose release and provision it separately. In the local dashboard, create or select a Face Recognition service, set its key privately as `COMPREFACE_API_KEY`, and start CareDesk with that setting. Do not replace a running project or use teardown/volume removal commands on the presentation machine.

**Face flow.** Sign in normally as staff, open Face Enrollment, and capture an image of the consenting test subject. CompreFace stores the subject example and CareDesk stores the subject link to that account. After logout, **Login with Face** submits a camera image. CareDesk requires one usable face, a recognized subject at or above the configured threshold, and an active linked staff account. Password login remains available. Use disposable accounts and consenting subjects for rehearsal.

## Presentation checklist

1. Start CareDesk PostgreSQL and run the CompreFace startup script. Open the dashboard at `http://localhost:8000` and verify sign-in privately. A responding UI alone does not prove the recognition API is usable.
2. Start the backend with the correct database and private credentials. Confirm Flyway finishes and JPA initializes. Open Swagger or request `/v3/api-docs`; expect 200. Use `Test-NetConnection localhost -Port 9090` to establish gRPC listener reachability, then confirm an authenticated call by opening the doctor schedule screen.
3. Start JavaFX using the commands above. Sign in as receptionist, show doctor directory and schedules, register a disposable patient, and book a slot. Optionally demonstrate a conflicting booking rejection.
4. Sign in as a doctor. Demonstrate initial schedule load, refresh, and filter through gRPC and own appointments through REST. Show medical-note creation on a prearranged ended appointment. Demonstrate the server-streaming RPC separately with a prepared local gRPC client or the backend TCP integration test.
5. Sign in as admin. Demonstrate staff creation/editing and soft deletion on a disposable account. Keep the real admin and demo doctor active.
6. Demonstrate face enrollment and login only after rehearsing with the actual webcam, local CompreFace key, and a consenting subject. Keep password login ready if the camera or recognition is unavailable.

| Symptom | Check |
|---|---|
| JavaFX cannot reach Spring Boot | Check REST on 8080 and the backend startup logs. CompreFace port 8000 is a separate service. |
| Doctor schedule reports gRPC unavailable or timeout | Check the native listener on 9090, desktop port/host settings, and the doctor session. A successful Swagger request only verifies REST. |
| CompreFace UI shows 502 immediately after backend-container restarts | Run the startup script. Ensure direct upstream checks pass before restarting only the UI proxy. Do not recreate containers. |
| CompreFace admin actuator reports DOWN | Check its logs privately and confirm dashboard sign-in. The script reports this warning separately from route availability. |
| Face match or camera fails | Verify the webcam can open, avoid multiple faces, confirm the recognition key, and keep password login available. A no-face upstream 400 can currently be surfaced as CareDesk 502. |
| JavaFX module resolution mentions AtlantaFX | Use Maven clean. The unpacked Primer Light copy belongs under `target/theme-assets`, outside the application module; keep this POM fix intact. |
| Appointment status update returns HTTP 409 | Refresh the appointment list and review the current status and version before retrying. If the error reports a scheduling conflict or timing restriction, resolve that condition first. |
| Flyway says core tables are absent | Verify the datasource, that B1/V2/V3 are packaged, and the schema history. A non-empty partially initialized schema is unsafe to auto-baseline blindly. |
