# Frozen - Production Management System

> Enterprise-grade backend for a food industry SME (cervecería), designed and built as a full production lifecycle management system.

[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5.6-6DB33F?logo=spring)](https://spring.io/projects/spring-boot)
[![Java](https://img.shields.io/badge/Java-17-ED8B00?logo=openjdk)](https://openjdk.org/)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-13+-336791?logo=postgresql)](https://www.postgresql.org/)
[![Maven](https://img.shields.io/badge/Maven-CB151C?logo=apache-maven)](https://maven.apache.org/)
[![Tests](https://img.shields.io/badge/Tests-150%2B%20cases-brightgreen)]()

## Try it

- Live demo: https://frozen-frontend-drab.vercel.app (the login page has one-click buttons for each role)
- Video walkthrough: https://www.youtube.com/watch?v=XAVPtlDaPRM

Every role has its own user, all with the password `EnigCode123`: `admin`, `gerentegeneral`, `gerenteplanta`, `supervisorproduccion`, `supervisorcalidad`, `supervisoralmacen`, `operarioproduccion`, `operariocalidad`, `operarioalmacen`. The data is made up and the demo runs on free hosting (Vercel, Render and Neon), so the first load can take about a minute while the server wakes up.

This is my fork of the team repo ([julian-chocobar/frozen-backend](https://github.com/julian-chocobar/frozen-backend)), with the deploy setup added. Frontend: [FranSaMa373/frozen-frontend](https://github.com/FranSaMa373/frozen-frontend).

---

## Project Overview

**Frozen** is a comprehensive production management platform built for a mid-sized brewery. The system handles the entire manufacturing workflow — from raw material inventory and recipe definition, through production orders and batch execution, to quality control gates, warehouse visualization, and executive analytics dashboards.

The project was developed following professional software engineering standards, integrating high-level technical architecture with an Agile management approach to ensure the delivery of a production-ready enterprise application.

---

## Key Technical Achievements

### System Architecture
- **Modular layered design** with 20+ domain modules following clean separation of concerns (Controller → Service → Repository → Model)
- **DTO pattern with MapStruct** for type-safe object mapping, eliminating boilerplate and preventing entity leakage to the API layer
- **JPA Specification pattern** for dynamic, composable query filtering across all list endpoints
- **Multi-environment configuration** (dev/prod profiles) with externalized environment variables

### Security & Access Control
- **Role-based authorization** with 7 distinct roles (ADMIN, GERENTE_GENERAL, GERENTE_DE_PLANTA, SUPERVISOR_DE_PRODUCCION, SUPERVISOR_DE_CALIDAD, OPERARIO_DE_ALMACEN, OPERARIO_DE_CALIDAD)
- **Fine-grained endpoint security** using `@PreAuthorize` with role and resource-owner checks
- **Login attempt throttling** with temporary user blocking after repeated failures
- **HTTPS enforcement** via custom servlet filter in production

### Real-Time Communication
- **Server-Sent Events (SSE)** for live push notifications with heartbeat (30s), connection pooling (max 2/user), and automatic dead-connection cleanup
- **12+ notification types** covering production orders, batch events, quality reviews, low-stock alerts, and pending movements
- **SSE health monitoring** endpoint with metrics for connection overload detection

### Production Workflow Engine
- **Automated batch scheduling** — cron job that evaluates daily production capacity and assigns batches to available sectors
- **Multi-phase production pipeline** with 9 production phases (MOLIENDA → MACERACIÓN → COCCIÓN → FERMENTACIÓN → MADURACIÓN → FILTRACIÓN → ENVASADO → DESALCOHOLIZACIÓN → ETIQUETADO)
- **Quality review gate system** — phases must pass quality parameter inspection before advancing; critical failures cascade to batch cancellation
- **Automatic waste calculation** using JPA lifecycle hooks (`@PreUpdate`)

### Inventory & Warehouse Management
- **Dual stock tracking** (available + reserved) with atomic reservation/confirmation/return flows
- **Stock competition handling** — concurrent orders compete for limited inventory with full transactional rollback
- **Warehouse location system** with zone/section/level coordinates and SVG visual map rendering
- **Low-stock alerting** triggered automatically when material levels fall below configurable thresholds

### Analytics & Reporting
- **Production traceability PDFs** generated with iText 8, containing full batch lineage: materials, phases, quality results, and responsible users
- **Dashboard analytics** with cached aggregation queries for monthly production, material consumption, waste tracking, and efficiency metrics
- **Custom JPA native queries** with projection interfaces for performant data aggregation

## Project Governance & Management

The project was managed using an Agile framework, ensuring that technical development remained aligned with the business requirements of the food industry SME.

### Agile Orchestration
- **Scrum Framework**: The team followed the full Agile lifecycle, including Product Backlog refinement, Sprint Planning, Daily Stand-ups, and Sprint Retrospectives.
- **Backlog Management**: Complex business requirements were translated into actionable User Stories, prioritized by value and technical dependency to maintain a consistent delivery velocity.
- **Iterative Execution**: Development was organized into Sprints, allowing for continuous feedback, blocker removal, and incremental delivery of the system's modules.

### Governance & Documentation
- **Stakeholder Alignment**: A formal communication cadence was established through **Meeting Minutes** and **Progress Reports**, ensuring transparency and alignment across the project team and stakeholders.
- **Strategic Planning**: A comprehensive **Project Plan** was developed to define the architectural roadmap, risk mitigation strategies, and resource allocation.
- **Operational Handoff**: A detailed **User Manual** was authored to ensure seamless onboarding and operational continuity for the end users.

The project plan, the five progress reports, the meeting minutes and the user manual are in [docs/proyecto](docs/proyecto) (in Spanish, with team members' names redacted).

---


| Category | Technologies |
|----------|-------------|
| **Backend** | Spring Boot 3.5.6, Java 17, Spring Security, Spring Data JPA, Spring WebSocket (SSE) |
| **Database** | PostgreSQL, H2 (testing) |
| **Mapping** | MapStruct 1.5.5, Lombok 1.18.30 |
| **Testing** | JUnit 5, Spring Security Test, Spring REST Docs, H2 in-memory |
| **Reporting** | iText PDF 8.0.2 |
| **API Docs** | SpringDoc OpenAPI (Swagger UI) |
| **Caching** | Spring Cache, Caffeine |
| **Build** | Maven, Maven Wrapper |

---

## Module Breakdown

| Module | Responsibility |
|--------|---------------|
| **production_orders** | Order lifecycle: creation, approval, rejection, cancellation with material reservation |
| **batches** | Batch management, automated scheduling, phase progression, traceability PDF generation |
| **production_phases** | Phase execution tracking, quality review workflow, waste calculation |
| **production_phases_qualities** | Quality parameter entry and validation per phase |
| **materials** | Raw material inventory, stock management, warehouse location mapping |
| **movements** | Stock movement tracking (ingress, egress, reservation, return) |
| **recipes** | Recipe definitions linking materials to production phases |
| **products** | Product catalog with phase configuration (alcoholic vs non-alcoholic) |
| **product_phases** | Phase templates with duration, capacity, and quality requirements |
| **quality_parameters** | Quality control parameter definitions per phase |
| **sectors** | Work area management with supervisor assignment and production capacity |
| **packagings** | Packaging and labeling material definitions |
| **warehouse** | Warehouse layout SVG rendering and location validation |
| **analytics** | Production KPIs, dashboard stats, efficiency calculations |
| **notifications** | Real-time SSE notifications with persistent storage |
| **users** | User management with role-based access control |
| **system_configurations** | Application-wide configuration management |

---

## Testing Strategy

| Test Type | Count | Coverage |
|-----------|-------|----------|
| Unit Tests | 120+ | Service logic, mappers, validators, utilities |
| Integration Tests | 20+ | Full API flows with H2 database |
| Security Tests | 30+ | Authentication, authorization, access matrices |
| E2E Tests | 4 | Complete production lifecycle scenarios |
| Repository Tests | 10+ | Custom JPA queries and specifications |

**E2E scenarios tested:**
- Complete production order → batch → material reservation flow
- Multi-order stock competition with rollback
- Insufficient stock rejection with transactional integrity
- Batch cancellation with material return and phase suspension

---

## API Quick Start

```bash
# Clone & run
git clone <repository-url>
cd frozen-backend
./mvnw spring-boot:run

# Access Swagger UI
http://localhost:8080/swagger-ui.html

# SSE notification stream
GET /notifications/stream  (authenticated)

# Analytics dashboard
GET /analytics/dashboard/monthly  (GERENTE_GENERAL)
```

---

## Domain Model Highlights

```
Product ──1:N── ProductPhase ──1:N── Recipe ──N:1── Material
    │                                      │
    │                               MaterialType
    │                               (MALTA, LUPULO,
    │                                LEVADURA, AGUA,
    │                                ENVASE, ETIQUETADO)
    │
ProductionOrder ──1:1── Batch ──1:N── ProductionPhase ──1:N── ProductionMaterial
       │                     │                │
       │                     │           QualityParameter
       │                     │
   OrderStatus         BatchStatus
  (PENDIENTE,          (PENDIENTE,
   APROBADA,            EN_PRODUCCION,
   RECHAZADA,           COMPLETADO,
   CANCELADA)           CANCELADO)
```

---

## What This Project Demonstrates

- **Professional SDLC Management**: Integration of technical architecture with Agile management to lead the project from initial requirement gathering to final delivery.
- **Complex business logic translation**: real-world production workflows modeled as executable code with proper state management.
- **Enterprise security patterns**: multi-role RBAC, resource-level authorization, brute-force protection.
- **Performance considerations**: caching strategies, query optimization, connection pooling, scheduled task design.
- **Quality-first mindset**: comprehensive test pyramid with unit, integration, security, and E2E tests.
- **API design**: RESTful conventions, pagination, filtering, DTO separation, OpenAPI documentation.
- **Real-time systems**: SSE push notifications with connection lifecycle management and health monitoring.

---

## Deploy

The demo runs from this repo: `Dockerfile` and `render.yaml` (Render Blueprint) for the backend, PostgreSQL on Neon, and the frontend on Vercel with `BACKEND_URL` pointing here and `NEXT_PUBLIC_DEMO_MODE=true`. Render asks for `DB_URL` (`jdbc:postgresql://<host>/neondb?sslmode=require`), `DB_USERNAME`, `DB_PASSWORD` and `SP_PASSWORD`; the sample data and demo users load on the first start.

---

## Team

Built by a team of six at Universidad Nacional de General Sarmiento (Laboratorio de Construcción de Software, 2025). I was the backend lead and Scrum Master.

---

## License

This project was developed as part of an academic/professional portfolio. All rights reserved.
