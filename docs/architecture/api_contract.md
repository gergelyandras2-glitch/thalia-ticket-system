# API Szerződés és Interfész Architektúra

## 1. Milyen interfész teremt kapcsolatot a komponensek között?

A **ThaliaTickets** színházi jegyértékesítő rendszerben a Use Case-ek, az üzleti szabályok és az adatmodell között **többszintű interfészréteg** teremt tiszta, lazán csatolt (loosely coupled) kapcsolatot:

1. **Külső Prezentációs és REST API Interfész (HTTP / JSON & HTML):**
   - A **böngésző (kliensoldali JS / Thymeleaf nézetek / jövőbeli mobilalkalmazás)** és a **Backend** között a **HTTP REST API** (`@RestController` – `BookingApiController`) és a **Spring MVC végpontok** (`PerformanceController`, `BookingController`, `TicketController`, `AdminController`) teremtenek kapcsolatot.
   - Az adatcsere **DTO-kon (Data Transfer Objects)** keresztül történik (`SeatDto`, `BookingRequestDto`, `BookingResponseDto`, `PerformanceCreateDto`, `DashboardStatsDto`), így a belső JPA entitások és az adatbázis-séma el van rejtve a külső fogyasztók elől.

2. **Alkalmazás- és Üzleti Logikai Interfész (Service Layer):**
   - A Controllerek és az adatmodell között a **`PerformanceService`** és **`BookingService`** osztályok nyújtanak tranzakciós üzleti interfészt (`@Transactional`). Itt érvényesülnek a Use Case-ekhez rendelt üzleti szabályok (BR-01–BR-18).

3. **Adathozzáférési Interfész (Spring Data JPA Repository Interfaces):**
   - Az üzleti szolgáltatások és a relációs adatbázis között a **`JpaRepository` interfészek** (`TheaterHallRepository`, `PerformanceRepository`, `PerformanceSeatRepository`, `BookingRepository`, `TicketRepository`) teremtenek absztrakciós kapcsolatot, beleértve a `PESSIMISTIC_WRITE` zárolási szerződést is.

4. **Külső Rendszer Interfész (Payment Gateway Adapter – UC9):**
   - A jegyvásárlási folyamat és a külső fizetési szolgáltató (OTP SimplePay / Stripe) között egy dedikált **`PaymentGateway` interfész** (adapter minta) biztosítja a fizetési tranzakciók indítását és visszacsatolását.

```
[ Kliens / Böngésző / Mobil ]
        │   ▲
        │   │  HTTP / REST API (JSON DTO) vagy Spring MVC (HTML)
        ▼   │
[ Controller Réteg (REST / MVC) ]  ── Validáció (@Valid DTO)
        │   ▲
        │   │  Service Interfész (@Transactional, Üzleti Szabályok)
        ▼   │
[ Service Réteg (PerformanceService, BookingService) ] ──▶ [ PaymentGateway Interfész ]
        │   ▲
        │   │  Spring Data JPA Repository Interfészek (PESSIMISTIC_WRITE)
        ▼   │
[ Adatbázis Réteg (H2 / PostgreSQL - ERD Táblák és Kényszerek) ]
```

---

## 2. API Szerződés (RESTful API Contract)

Az alábbi táblázat a rendszer összes Use Case-éhez (`UC1–UC9`) tartozó egységes **RESTful API szerződést** tartalmazza.  
*(A megjegyzés oszlop jelzi a kapcsolódó üzleti szabályokat és a jelenlegi kódbázisban már létező `/api/...` illetve MVC megfelelőket is.)*

| Művelet | Javasolt API | Metódus | Sikeres válasz | Megjegyzés |
|---|---|---|---|---|
| **Előadások listázása és keresése (UC1)** | `/api/performances?query={q}&genre={g}` | `GET` | `200 OK` (`List<PerformanceSummaryDto>`) | BR-01, BR-02: Csak jövőbeli előadások időrendben, kis-/nagybetű-független keresés. *(Jelenlegi MVC: `GET /performances`)* |
| **Előadás részletes adatlapja (UC2)** | `/api/performances/{id}` | `GET` | `200 OK` (`PerformanceDetailDto`) | BR-03: Tartalmazza a leírást, termet, alapárat és szabad helyek számát. Nem létező ID esetén `404 Not Found`. *(Jelenlegi MVC: `GET /performances/{id}`)* |
| **Nézőtéri székek állapotának lekérése (UC3)** | `/api/performances/{id}/seats` | `GET` | `200 OK` (`List<SeatDto>`) | BR-04, BR-05: Valós idejű ülésrend, státusz (`FREE`/`RESERVED`/`SOLD`), szektor és számított ár. **Már implementálva:** `BookingApiController.getSeats()` |
| **Jegyvásárlás és foglalás létrehozása (UC4)** | `/api/bookings` | `POST` | `201 Created` (`BookingResponseDto`) | BR-06..BR-10: `@Valid BookingRequestDto` törzzsel. `PESSIMISTIC_WRITE` zár a székekre. Már foglalt széknél `409 Conflict`, validációs hibánál `400 Bad Request`. *(Jelenlegi MVC: `POST /bookings/confirm-order`)* |
| **Online fizetés indítása / webhook (UC9)** | `/api/payments/checkout` | `POST` | `200 OK` (`PaymentStatusDto`) | BR-18: Külső Payment Gateway interfész hívása; sikertelen fizetés esetén `402 Payment Required` és tranzakció rollback. |
| **Foglalás és jegyek lekérdezése (UC5)** | `/api/bookings/{bookingCode}?email={email}` | `GET` | `200 OK` (`BookingResponseDto`) | BR-11: Ellenőrzi a `bookingCode` + `email` egyezést (`403 Forbidden` eltéréskor, `404 Not Found` ha nem létezik). *(Jelenlegi MVC: `GET /tickets/lookup`)* |
| **Digitális E-jegy lekérése (UC5)** | `/api/tickets/{ticketCode}` | `GET` | `200 OK` (`TicketDto`) | BR-11: Visszaadja az egyedi jegy adatait és QR-adatát (PDF/nyomtatáshoz). *(Jelenlegi MVC: `GET /tickets/{ticketCode}`)* |
| **Foglalás lemondása / visszaváltása (UC6)** | `/api/bookings/{bookingCode}/cancel` | `POST` *(vagy `DELETE /api/bookings/{bookingCode}`)* | `200 OK` (`CancellationResponseDto`) | BR-12, BR-13: Törzsben/paraméterben e-mail ellenőrzés; székek `FREE` állapotba állítása. 24 órán belül vagy már lemondva: `409 Conflict`. *(Jelenlegi MVC: `POST /bookings/cancel`)* |
| **Új előadás meghirdetése – Admin (UC7)** | `/api/admin/performances` | `POST` | `201 Created` (`PerformanceDetailDto`) | BR-14..BR-16: `@Valid PerformanceCreateDto`; automatikusan legenerálja a `PerformanceSeat` mátrixot. Teremütközésnél `409 Conflict`. *(Jelenlegi MVC: `POST /admin/performances/new`)* |
| **Értékesítési statisztikák – Admin (UC8)** | `/api/stats` | `GET` | `200 OK` (`DashboardStatsDto`) | BR-17: Összes bevétel (`CONFIRMED`), foglalások száma, eladott székek, telítettségi %. **Már implementálva:** `BookingApiController.getStats()` |

---

## 3. Példa Request / Response Szerződések (JSON)

### 3.1 `POST /api/bookings` (Jegyvásárlás – UC4)
**Request Body (`BookingRequestDto`):**
```json
{
  "performanceId": 1,
  "seatIds": [12, 13],
  "customerName": "Minta János",
  "customerEmail": "janos.minta@example.hu",
  "customerPhone": "+36 30 123 4567"
}
```

**Sikeres válasz (`201 Created` – `BookingResponseDto`):**
```json
{
  "bookingCode": "THX-A1B2C3D4",
  "customerName": "Minta János",
  "customerEmail": "janos.minta@example.hu",
  "totalAmount": 9000,
  "performanceTitle": "Az éjféli szonáta",
  "performanceDate": "2026. november 20. (péntek) 19:00",
  "hallName": "Nagyszínpad",
  "seatLabels": [
    "Zsöllye (Földszint) - 2. sor 2. szék",
    "Zsöllye (Földszint) - 2. sor 3. szék"
  ],
  "ticketCodes": [
    "TKT-2026-9F8E7D6C",
    "TKT-2026-5B4A3C2D"
  ]
}
```

**Üzleti hiba válasz (`409 Conflict` – ha valamelyik szék már foglalt):**
```json
{
  "timestamp": "2026-12-16T14:05:00",
  "status": 409,
  "error": "Conflict",
  "message": "A(z) Zsöllye (Földszint) - 2. sor 2. szék helyet időközben már lefoglalták vagy megvásárolták!"
}
```

### 3.2 `GET /api/stats` (Statisztikák – UC8)
**Sikeres válasz (`200 OK` – `DashboardStatsDto`):**
```json
{
  "totalRevenue": 28500.00,
  "totalBookings": 2,
  "totalTicketsSold": 6,
  "totalAvailableSeats": 282,
  "overallOccupancyRate": 2.1
}
```
