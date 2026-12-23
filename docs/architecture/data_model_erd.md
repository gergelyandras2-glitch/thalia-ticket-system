# Adatmodell (ERD), Kapcsolatok és Kényszerek

Ez a dokumentum a **ThaliaTickets** színházi jegyértékesítő rendszer relációs adatmodelljét, entitás-kapcsolat diagramját (ERD), valamint az adatintegritást biztosító adatbázis- és alkalmazásszintű kényszereket írja le a JPA entitások (`hu.szinhaz.ticket.model`) alapján.

---

## 1. Entity-Relationship Diagram (ERD)

```mermaid
erDiagram
    THEATER_HALLS ||--o{ PERFORMANCES : "helyszíne (1 : 0..N)"
    PERFORMANCES ||--|{ PERFORMANCE_SEATS : "tartalmazza (1 : 1..N)"
    PERFORMANCE_SEATS ||--o| TICKETS : "kiállítva rá (1 : 0..1)"
    BOOKINGS ||--|{ TICKETS : "tartalmazza (1 : 1..N)"

    THEATER_HALLS {
        BIGINT id PK "AUTO_INCREMENT"
        VARCHAR(100) name "NOT NULL"
        VARCHAR(500) description "NULL"
        INT rows_count "NOT NULL"
        INT cols_count "NOT NULL"
        INT total_capacity "rows_count * cols_count"
    }

    PERFORMANCES {
        BIGINT id PK "AUTO_INCREMENT"
        BIGINT hall_id FK "NOT NULL -> theater_halls(id)"
        VARCHAR(150) title "NOT NULL"
        VARCHAR(100) author "NOT NULL"
        VARCHAR(2000) description "NULL"
        VARCHAR(50) genre "NOT NULL"
        TIMESTAMP date_time "NOT NULL"
        DECIMAL(10_2) base_price "NOT NULL (>= 500)"
        INT duration_minutes "DEFAULT 120"
        VARCHAR(255) image_url "NULL"
    }

    PERFORMANCE_SEATS {
        BIGINT id PK "AUTO_INCREMENT"
        BIGINT performance_id FK "NOT NULL -> performances(id)"
        INT row_number "NOT NULL"
        INT seat_number "NOT NULL"
        VARCHAR(20) sector "NOT NULL (ZSOLLYE|ERKELY|PAHOLY)"
        DOUBLE price_multiplier "NOT NULL"
        VARCHAR(20) status "NOT NULL (FREE|RESERVED|SOLD)"
        BIGINT version "Optimistic Lock (@Version)"
    }

    BOOKINGS {
        BIGINT id PK "AUTO_INCREMENT"
        VARCHAR(30) booking_code UK "NOT NULL, UNIQUE"
        VARCHAR(120) customer_name "NOT NULL"
        VARCHAR(120) customer_email "NOT NULL"
        VARCHAR(30) customer_phone "NOT NULL"
        TIMESTAMP booking_time "NOT NULL"
        DECIMAL(10_2) total_amount "NOT NULL"
        VARCHAR(20) status "NOT NULL (CONFIRMED|CANCELLED)"
    }

    TICKETS {
        BIGINT id PK "AUTO_INCREMENT"
        VARCHAR(40) ticket_code UK "NOT NULL, UNIQUE"
        BIGINT performance_seat_id FK,UK "NOT NULL, UNIQUE -> performance_seats(id)"
        BIGINT booking_id FK "NOT NULL -> bookings(id)"
        DECIMAL(10_2) price "NOT NULL"
        TIMESTAMP issue_time "NOT NULL"
    }
```

---

## 2. Entitások és Kapcsolatok (Relationships)

| Kapcsolat | Kardinalitás | Idegen kulcs (FK) | Tulajdonos / Kaszkád viselkedés | Üzleti jelentés |
|---|---|---|---|---|
| `TheaterHall` $\leftrightarrow$ `Performance` | **1 : 0..N** | `performances.hall_id` $\rightarrow$ `theater_halls.id` | `@OneToMany(mappedBy = "hall", cascade = ALL, orphanRemoval = true)` | Egy színházteremben több előadást is tarthatnak; minden előadás pontosan egy teremhez tartozik. |
| `Performance` $\leftrightarrow$ `PerformanceSeat` | **1 : 1..N** | `performance_seats.performance_id` $\rightarrow$ `performances.id` | `@OneToMany(mappedBy = "performance", cascade = ALL, orphanRemoval = true)` | Egy előadáshoz a terem mérete alapján (`rowsCount × colsCount`) generált ülésmátrix tartozik. |
| `Booking` $\leftrightarrow$ `Ticket` | **1 : 1..N** | `tickets.booking_id` $\rightarrow$ `bookings.id` | `@OneToMany(mappedBy = "booking", cascade = ALL, orphanRemoval = true)` | Egy foglalás egy vagy több belépőjegyből áll; minden jegy pontosan egy foglaláshoz tartozik. |
| `PerformanceSeat` $\leftrightarrow$ `Ticket` | **1 : 0..1** | `tickets.performance_seat_id` $\rightarrow$ `performance_seats.id` | `@OneToOne` (`nullable = false`, egyedi külső kulcs) | Egy előadás egy adott ülőhelyére egyszerre legfeljebb egy érvényes jegy adható ki. *(Lemondáskor az üzleti szabály felszabadítja a széket.)* |

---

## 3. Adatbázis és Alkalmazásszintű Kényszerek (Constraints)

### 3.1 Elsődleges és Idegen Kulcs Kényszerek (PK / FK)
- Minden tábla szurrogátum `BIGINT` (`GenerationType.IDENTITY`) elsődleges kulccsal (`id`) rendelkezik.
- Minden idegen kulcs (`hall_id`, `performance_id`, `performance_seat_id`, `booking_id`) **`NOT NULL`** megkötéssel szerepel, így árva rekordok (`orphan records`) nem jöhetnek létre.

### 3.2 Egyediségi Kényszerek (UNIQUE Constraints)
1. **`performance_seats` összetett egyedi kulcs:**
   - `@UniqueConstraint(columnNames = {"performance_id", "row_number", "seat_number"})`
   - Garantálja, hogy ugyanazon az előadáson nem létezhet két azonos sor- és székszámú ülőhely.
2. **`bookings.booking_code` (`UNIQUE`, `length = 30`):**
   - Minden foglalási azonosító (`THX-XXXXXXXX`) globálisan egyedi.
3. **`tickets.ticket_code` (`UNIQUE`, `length = 40`):**
   - Minden E-jegy kód (`TKT-YYYY-XXXXXXXX`) globálisan egyedi, QR-kódos/vonalkódos beléptetéshez.
4. **`tickets.performance_seat_id` (`@OneToOne` egyedi kulcs):**
   - Adatbázis szinten is akadályozza, hogy egy `PerformanceSeat`-hez két `Ticket` rekord kapcsolódjon párhuzamosan.
   - *Megjegyzés a lemondáshoz (FR-06):* Ha egy lemondott szék később újra eladásra kerül, akkor vagy a lemondott jegy `performance_seat_id` hivatkozását célszerű történeti táblába/archívumba mozgatni, vagy a `Ticket` táblán részleges egyedi indexet (`WHERE status = 'ACTIVE'`) alkalmazni a későbbi újraértékesítés támogatására.

### 3.3 Tartomány- és Értékkészlet Kényszerek (Domain / Enum / Validation)
- **`Sector` (EnumType.STRING, max 20 char):** Csak `{ZSOLLYE, ERKELY, PAHOLY}` értékeket vehet fel (szorzók: `1.0`, `1.2`, `1.6`).
- **`SeatStatus` (EnumType.STRING, max 20 char):** Csak `{FREE, RESERVED, SOLD}` értékeket vehet fel; alapértelmezés: `FREE`.
- **`BookingStatus` (EnumType.STRING, max 20 char):** Csak `{CONFIRMED, CANCELLED}` értékeket vehet fel; alapértelmezés: `CONFIRMED`.
- **`performances.base_price` (`DECIMAL(10,2)`):** DTO szinten `@DecimalMin("500.0")`, negatív vagy 500 Ft alatti jegyár nem rögzíthető.
- **`bookings.customer_email` (`VARCHAR(120)`):** `@NotBlank`, `@Email` formátumellenőrzés.
- **`bookings.customer_phone` (`VARCHAR(30)`):** `@NotBlank`, `@Pattern("^[+0-9\\s-]{7,20}$")`.

### 3.4 Konkurencia- és Tranzakciós Kényszerek
- **Pessimistic Write Lock (`LockModeType.PESSIMISTIC_WRITE`):** A `PerformanceSeatRepository.findByIdInWithLock` metódus adatbázis szintű sorkizárást (`SELECT ... FOR UPDATE`) használ a foglalás pillanatában.
- **Optimistic Lock (`@Version` a `PerformanceSeat.version` mezőn):** Plusz védelmi vonal az elveszett frissítések (lost update) elkerülésére.
- **Tranzakciós izoláció:** `Isolation.READ_COMMITTED` + `@Transactional` rollback hibás vagy már foglalt szék esetén.
