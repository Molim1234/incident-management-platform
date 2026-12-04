# Incident Management Platform

A Spring Boot application for receiving service alerts, tracking incidents, assigning operational ownership, and escalating unacknowledged incidents through team-defined policies. The project includes role-based administrator and user dashboards alongside a secured REST API.

## 1. Project Overview

Incident Desk centralizes incident intake and response for services organized into teams. Incoming alerts can create incidents or be attached to an existing active incident for the same service and error code. Administrators manage teams, users, services, and escalation policies; assigned users work incidents from their own dashboard.

The application is implemented as a layered Spring Boot application with a PostgreSQL persistence layer and a Thymeleaf web interface. It is suitable as a portfolio project demonstrating REST APIs, persistence, security, scheduled work, and server-rendered dashboards.

## 2. Main Features

- Receive service alerts through an authenticated API and group matching active alerts into incidents.
- Track incident status, assignment, escalation level, deadlines, alerts, and event history.
- Acknowledge, reject, and resolve incidents from the user workflow.
- Automatically advance eligible open incidents through a team escalation policy.
- Manually reassign or escalate incidents from administrator operations.
- Manage teams, users, services, and escalation levels.
- Optionally create a user's escalation level as part of administrator user creation by supplying a timeout.
- Monitor configured service health endpoints on a schedule and request an on-demand check.
- View administrator dashboards for incidents, analytics, team and user workload, service health, and audit records.
- Authenticate API requests with JWT access tokens and refresh tokens; use form login for browser dashboards.

## 3. Technologies Used

- Java 21
- Spring Boot 4.1.2
- Spring MVC and REST controllers
- Spring Data JPA and Hibernate
- Spring Security, OAuth 2.0 Resource Server, and Nimbus JOSE JWT
- Thymeleaf, HTML, CSS, and JavaScript
- PostgreSQL and the PostgreSQL JDBC driver
- Maven (Maven Wrapper included)
- Jakarta Bean Validation
- Spring Actuator
- JUnit and Spring Boot testing dependencies, with Mockito-based unit tests

The Maven file also declares Redis, AMQP, and WebSocket starters. The current application source does not contain corresponding Redis, message-broker, or WebSocket feature implementations, so they are not described as active application features here.

## 4. Application Architecture

The code is organized into conventional application layers:

```text
Browser (Thymeleaf pages + JavaScript)       REST clients
                  \                            /
                   Controllers and security filters
                               |
                    Services / business rules
                               |
                  Repositories and JDBC queries
                               |
                  PostgreSQL (JPA entities)
```

- `controller`: REST endpoints and page routes.
- `service`: authentication, incident workflows, escalation, administration, audit, and service monitoring.
- `entity`: JPA model mapped to relational tables.
- `repository`: Spring Data JPA data access; administrator reporting also uses JDBC queries.
- `dto` and `mapper`: request/response models and entity-to-response mapping.
- `security` and `config`: JWT, browser/API security chains, authentication, and the bounded health-check executor.
- `templates` and `static`: Thymeleaf pages, CSS, and browser-side JavaScript.

`DemoApplication` enables Spring scheduling. `EscalationService` checks due incidents every 30 seconds, while `ServiceMonitoringService` schedules health checks using the configured interval.

## 5. Incident Management Workflow

1. An authenticated caller submits an alert to `POST /api/alerts` with a service ID, error code, and message.
2. The application looks for an `OPEN` or `ACKNOWLEDGED` incident with the same service and error code. If found, it adds the alert and an `ALERT_ADDED` event to that incident.
3. If no matching active incident exists, the application creates an `OPEN` incident, assigns the first escalation-policy level, and records a `CREATED` event. A level 1 user must be configured for this initial assignment.
4. The assigned user can acknowledge, reject, or resolve the incident. Acknowledgement changes its status to `ACKNOWLEDGED` and clears its escalation deadline. Resolution records a resolution time and event. Rejection is allowed for open incidents and immediately invokes escalation to the next eligible level.
5. Administrators can inspect incident details and event history, reassign an incident to a user in the service's team, or request a manual escalation.

Incident statuses are `OPEN`, `ACKNOWLEDGED`, and `RESOLVED`. Incident events include creation, acknowledgement, resolution, added alerts, assignment, rejection, escalation, and escalation exhaustion.

## 6. Automatic Incident Escalation

Escalation policies belong to teams. Each level specifies a user and a timeout in minutes; level numbers are assigned sequentially by the backend.

1. When a new incident is created, it is assigned to level 1. If there is a later eligible level assigned to a different user, the application sets `nextEscalationAt` to the current time plus the level 1 timeout.
2. A scheduled task runs every 30 seconds and selects open incidents whose non-null `nextEscalationAt` is due. The repository query requests a pessimistic write lock for the selected incidents.
3. For each selected incident, the service finds the lowest level number greater than the current level whose user differs from the current assignee.
4. If a next level is found, the incident's assignee and current level are updated and an `ESCALATED` event is recorded. If another eligible level follows, the next deadline is set using the newly assigned level's timeout. Otherwise, no further deadline is set.
5. If no eligible level remains, the incident stays open, is unassigned, has no next escalation deadline, and receives an `ESCALATION_EXHAUSTED` event.
6. Acknowledgement stops deadline-based escalation by clearing the deadline and changing the status. User rejection and administrator-requested manual escalation can advance an open incident immediately.

Adding an escalation level assigns the next number within that team's policy. The policy service also schedules a deadline for qualifying open incidents that have no current deadline and now have a later eligible level. Creating a user with the optional escalation timeout calls this same policy service within the user-creation operation; leaving the timeout blank creates the user without adding a level.

## 7. Authentication and Authorization (JWT)

The application supports form login for browser pages and JWT bearer authentication for stateless API routes. Roles are `ADMIN` and `USER`.

- `POST /api/auth/bootstrap` creates the first administrator only when no administrator exists. It requires the configured bootstrap secret. If the email belongs to an existing legacy account, that account is promoted to the first administrator.
- `POST /api/auth/login` validates email and password and returns an access token and refresh token.
- Access tokens are signed with HS256 and contain the user's email, ID, team ID, and role. Their default lifetime is 15 minutes.
- Refresh tokens are random opaque values. Only SHA-256 hashes are stored in the database. Refreshing rotates the token; logout revokes it. The default refresh-token lifetime is 7 days.
- Passwords are stored with BCrypt at strength 12. Passwords must be 12–72 characters at user creation.
- Administrator routes manage users and operational configuration. User incident routes are restricted to the `USER` role, and incident-level authorization checks the assigned user/team scope.
- Password and role updates revoke the affected user's refresh tokens. Existing access tokens retain their embedded claims until they expire.

For JWT-protected API calls, send:

```http
Authorization: Bearer <access-token>
```

See [`SECURITY.md`](SECURITY.md) for the endpoint-level access policy and bootstrap request details.

## 8. Database Structure

The JPA entities map the main domain data to PostgreSQL tables:

| Table | Purpose |
| --- | --- |
| `teams` | Operational teams. A team can have users, services, and one escalation policy. |
| `users` | Team members and administrators, including password hash and role. |
| `services` | Team-owned services and their health-check configuration and latest health result. |
| `escalation_policies` | One policy associated with a team. |
| `escalation_levels` | Ordered policy levels with a user and timeout; level numbers are unique within a policy. |
| `incidents` | Incident status, service, assignee, escalation level, and timestamps. |
| `alerts` | Incoming error code and message linked to a service and incident. |
| `incident_events` | Incident timeline, including event type and assignment/actor metadata. |
| `audit_log` | Administrative and authentication actions with actor and entity details. |
| `refresh_tokens` | Hashed refresh-token values, expiry, revocation state, and user association. |

The current `application.properties` sets `spring.jpa.hibernate.ddl-auto=update`, so Hibernate may update the schema when the application starts. Flyway is present as a dependency but is **disabled** by the checked-in configuration (`spring.flyway.enabled=false`). No migration files are part of the current source tree. For environments where schema changes must be controlled, configure schema management deliberately before starting the application.

## 9. Admin Dashboard

Administrator pages are served under `/admin` and `/dashboard`. The dashboard includes:

![Administrator operations dashboard overview](docs/images/admin-dashboard-overview.png)

![Administrator All Incidents page with search and filtering controls](docs/images/admin-all-incidents.png)

![Incident Analytics dashboard showing MTTA, MTTR, resolution rate, and incident charts](docs/images/admin-incident-analytics.png)

- An overview of incident counts and recent incidents.
- Incident search, status and ownership filters, pagination, and incident detail/timeline views.
- Manual incident reassignment and escalation.
- Incident analytics by status, service, team, user, error code, repeated incidents, and trends.
- Team and user workload/performance summaries, including MTTA and MTTR calculations.
- Team and user administration, including optional escalation-level creation during user setup.
- Service management, service health, configurable health-check target/path, and on-demand checks.
- An audit log with filters for actor, action, entity type, date, and text.

## 10. User Dashboard

User pages are served under `/user`. An authenticated user can view their dashboard, incoming incidents, active incidents, resolved incidents, and profile. Incident actions are scoped to incidents assigned to the authenticated user and include acknowledgement, rejection with a reason, and resolution. Incident events and escalation deadlines are included in the incident view.

![User dashboard showing incidents assigned to the signed-in user](docs/images/user-dashboard-overview.png)

## 11. Installation and Setup Instructions

### Prerequisites

- JDK 21
- PostgreSQL
- Git (to clone the repository)

### Prepare PostgreSQL

Create a database and a dedicated application role. Replace the placeholders locally; do not commit credentials:

```sql
CREATE ROLE incident_app LOGIN PASSWORD '<choose-a-local-password>';
CREATE DATABASE incident_db OWNER incident_app;
```

The checked-in datasource URL points to `localhost:5433/incident_db`. If PostgreSQL listens elsewhere, override the URL with `SPRING_DATASOURCE_URL`.

### Configure environment variables

Set database credentials and fresh secrets in the environment before starting the application. The examples below use placeholders, not usable secrets.

PowerShell:

```powershell
$env:SPRING_DATASOURCE_URL = "jdbc:postgresql://localhost:5433/incident_db"
$env:SPRING_DATASOURCE_USERNAME = "incident_app"
$env:SPRING_DATASOURCE_PASSWORD = "<your-local-database-password>"
$env:JWT_SECRET = "<random-secret-at-least-32-bytes>"
$env:APP_BOOTSTRAP_SECRET = "<separate-one-time-bootstrap-secret>"
```

The JWT secret must contain at least 32 bytes. Keep both secrets out of source control and use a secret manager in deployed environments.

### Create the first administrator

After starting the application, use the bootstrap endpoint once, supplying the same bootstrap secret through the request body. Bootstrap is disabled after an administrator has been created. The endpoint and JSON fields are documented in [`SECURITY.md`](SECURITY.md).

## 12. Configuration (PostgreSQL and Application Properties)

The main configuration is in `src/main/resources/application.properties`.

| Setting | Current default / behavior |
| --- | --- |
| `spring.datasource.url` | `jdbc:postgresql://localhost:5433/incident_db` |
| `spring.datasource.username` / `spring.datasource.password` | Local-development values in the properties file; override with `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD`. Do not use or publish real credentials from a local environment. |
| `spring.jpa.hibernate.ddl-auto` | `update` |
| `spring.jpa.open-in-view` | `false` |
| `spring.flyway.enabled` | `false` |
| `app.security.jwt-secret` | Reads `JWT_SECRET`; the checked-in fallback is for local development only and must be replaced outside that context. |
| `app.security.bootstrap-secret` | Reads `APP_BOOTSTRAP_SECRET`; use a separate secret for first-admin bootstrap. |
| `app.security.access-token-minutes` | `15` |
| `app.security.refresh-token-days` | `7` |
| `app.health-check.interval-ms` | `60000` (one minute) |
| `app.health-check.timeout-ms` | `3000` |

Spring environment variables override the matching property values. Avoid committing local overrides or production secrets.

## 13. How to Run the Application

From the project root, with Java and PostgreSQL configured:

```powershell
.\mvnw.cmd spring-boot:run
```

The browser login is available at `http://localhost:8080/login`. After authenticating, administrators are directed to the admin dashboard and users to their workspace. The API is available under `/api`.

To build a package without starting it:

```powershell
.\mvnw.cmd package
```

On Linux or macOS, use `./mvnw spring-boot:run` and `./mvnw package`.

**Schema note:** starting the application uses the configured Hibernate `update` behavior. Flyway is disabled by default. Review and override schema-management settings before running against any database whose schema must not be changed.

## 14. Testing

Run the test suite with:

```powershell
.\mvnw.cmd test
```

The checked-in tests cover incident workflows, escalation policy sequencing and escalation behavior, user incident access, browser security, administrator operations, and service health monitoring. There is also a Spring context-load test. The current test sources do not configure Testcontainers or an automated PostgreSQL container, so database-specific behavior is not represented as verified by a real-PostgreSQL integration suite.

## 15. Future Improvements

- Replace Hibernate schema auto-update with a reviewed, versioned schema migration workflow for deployed environments.
- Add PostgreSQL integration tests for locking, transaction boundaries, and concurrent scheduler execution.
- Add operational notification channels for new incidents and escalation events.
- Add deployment guidance for secrets, database backups, health probes, and production logging.
- Add richer API documentation and examples for alert producers.
- Decide whether Redis, AMQP, or WebSocket dependencies are needed; remove unused dependencies or implement and document the intended integrations.
