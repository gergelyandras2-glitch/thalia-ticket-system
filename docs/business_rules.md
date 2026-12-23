# Üzleti Szabályok (Business Rules) – Use Case-ekhez rendelve

A dokumentum a **ThaliaTickets** színházi jegyértékesítő rendszer Use Case modelljéhez (`use_case.drawio`) rendelt üzleti szabályokat (`BR-xx`) rögzíti, összekapcsolva azokat a funkcionális követelményekkel (`docs/requirements.md`) és az implementációval.

---

## 1. Use Case – Üzleti Szabály Mátrix

| Use Case ID & Név | Kapcsolódó FR | Üzleti Szabályok (Business Rules) |
|---|---|---|
| **UC1: Előadások böngészése és keresése** | FR-01 | **BR-01, BR-02** |
| **UC2: Előadás adatlap megtekintése** | FR-02 | **BR-03** |
| **UC3: Nézőtéri székek kiválasztása** | FR-03 | **BR-04, BR-05, BR-06** |
| **UC4: Jegyvásárlás és tranzakció** | FR-04 | **BR-07, BR-08, BR-09, BR-10** |
| **UC5: E-jegy letöltése / megtekintése** | FR-05 | **BR-11** |
| **UC6: Jegy lemondása / visszaváltása** | FR-06 | **BR-12, BR-13** |
| **UC7: Előadások kezelése és meghirdetése** | FR-07 | **BR-14, BR-15, BR-16** |
| **UC8: Értékesítési statisztikák megtekintése** | FR-08 | **BR-17** |
| **UC9: Online fizetés feldolgozása** | FR-04 | **BR-18** |

---

## 2. Részletes Üzleti Szabályok Use Case-enként

### UC1: Előadások böngészése és keresése (Színházlátogató)
- **BR-01 (Időbeli láthatóság):** A nyilvános műsorfüzet alapértelmezetten csak a jövőbeli (`dateTime >= aktuális időpont`) előadásokat jeleníti meg, időrendben növekvő sorrendben (`PerformanceController.listPerformances`).
- **BR-02 (Keresési és szűrési szabály):** A keresés címre vagy szerzőre kis- és nagybetű-érzéketlen részszöveg-egyezéssel történik (`LOWER LIKE %query%`); műfaj szerinti szűrésnél az `"ALL"` érték minden műfajt visszaad (`PerformanceService.search`).

### UC2: Előadás adatlap megtekintése (Színházlátogató)
- **BR-03 (Előadás létezése és kapacitás-kijelzés):** Csak létező `performanceId` esetén tölthető be az adatlap (ellenkező esetben `IllegalArgumentException`). Az adatlapon a szabad (`SeatStatus.FREE`) székek aktuális száma és a kezdő alapár (`basePrice`) jelenik meg.

### UC3: Nézőtéri székek kiválasztása (Jegyvásárló)
- **BR-04 (Csak szabad szék választható):** Kizárólag `FREE` státuszú ülőhely jelölhető ki vásárlásra. A `RESERVED` vagy `SOLD` státuszú székek nem választhatók ki.
- **BR-05 (Dinamikus szektor-árazás):** Egy ülőhely ára az előadás alapárának és a szektor szorzójának szorzata, egész forintra kerekítve (`RoundingMode.HALF_UP`):
  - `ZSOLLYE` (Zsöllye): `1.0 × basePrice`
  - `ERKELY` (Erkély): `1.2 × basePrice`
  - `PAHOLY` (VIP Páholy): `1.6 × basePrice`
- **BR-06 (Minimum kijelölési szabály):** A kosár továbbításához és a fizetés megkezdéséhez legalább 1 ülőhely kiválasztása kötelező (`@NotEmpty` a `BookingRequestDto.seatIds` mezőn).

### UC4: Jegyvásárlás és tranzakció (Jegyvásárló)
- **BR-07 (Kettős foglalás tilalma – Pessimistic Locking):** A foglalási tranzakció (`@Transactional(isolation = READ_COMMITTED)`) adatbázis szintű kizárólagos írási zárat (`LockModeType.PESSIMISTIC_WRITE`, `SELECT ... FOR UPDATE`) tesz a kiválasztott `performance_seats` sorokra. Ha bármelyik szék már nem `FREE` státuszú, a teljes tranzakció visszagörget (`IllegalStateException`), és egyetlen szék sem kerül eladásra.
- **BR-08 (Vásárlói adatok validációja):** A foglalás rögzítéséhez kötelező a név (`@NotBlank`), a szintaktikailag érvényes e-mail cím (`@NotBlank`, `@Email` – tároláskor kisbetűsítve és trimmelve) és a telefonszám (`@Pattern("^[+0-9\\s-]{7,20}$")`).
- **BR-09 (Atomi végösszeg-számítás és státuszváltás):** A fizetendő végösszeget (`totalAmount`) minden esetben a szerver számolja újra a zárolt székek `calculatePrice()` értékeinek összegéből (kliensoldali ár nem elfogadott). Sikeres tranzakciókor minden érintett szék `SOLD` státuszba kerül, és a foglalás `CONFIRMED` státusszal jön létre.
- **BR-10 (Egyedi azonosítók generálása):** Minden foglalás egyedi `THX-XXXXXXXX` formátumú foglalási kódot kap, és minden lefoglalt székhez pontosan 1 egyedi `TKT-YYYY-XXXXXXXX` kódú jegy (`Ticket`) készül.

### UC5: E-jegy letöltése / megtekintése (Jegyvásárló)
- **BR-11 (Jegymegtekintés és jogosultság):** Az elektronikus jegy egyedi `ticketCode` alapján érhető el (`TicketController.viewTicket`), és tartalmazza az előadás, a terem, a szektor, a sor, a székszám, az ár és a kiállítás időpontjának adatait. A foglalás lekérdezésénél (`/tickets/lookup`), ha e-mail cím is megadásra kerül, annak egyeznie kell a foglalásban tárolt `customerEmail`-lel.

### UC6: Jegy lemondása / visszaváltása (Jegyvásárló)
- **BR-12 (Tulajdonosi ellenőrzés és egyszeri lemondás):** Foglalás kizárólag a pontos `bookingCode` és a vásárláskor megadott `customerEmail` együttes egyezése esetén mondható le. Már `CANCELLED` státuszú foglalás nem mondható le újra (`IllegalStateException`).
- **BR-13 (24 órás lemondási határidő és szék-felszabadítás):** Lemondáskor a foglalás státusza `CANCELLED` lesz, és a hozzá tartozó összes szék státusza automatikusan visszaáll `FREE` értékre. *(Üzleti követelmény az FR-06 alapján: a lemondás csak az előadás kezdete előtt legalább 24 órával engedélyezett – javasolt validáció: `performance.dateTime.isAfter(LocalDateTime.now().plusHours(24))`).*

### UC7: Előadások kezelése és meghirdetése (Színházi Adminisztrátor)
- **BR-14 (Kötelező előadásadatok és minimum ár):** Új előadás csak érvényes címmel, szerzővel, műfajjal, kezdési időponttal, létező teremmel (`hallId`) és legalább **500 Ft** alapárral (`@DecimalMin("500.0")`) hozható létre (`PerformanceCreateDto`).
- **BR-15 (Automatikus ülésmátrix-generálás):** Új előadás létrehozásakor a rendszer a kiválasztott `TheaterHall` sor- és oszlopszámából (`rowsCount × colsCount`) automatikusan legenerálja az összes `PerformanceSeat` rekordot `FREE` státusszal, a sorok harmadolása alapján kiosztva a `ZSOLLYE`, `ERKELY` és `PAHOLY` szektorokat (`PerformanceService.createPerformance`).
- **BR-16 (Teremütközés kizárása – kiterjesztési szabály):** Egy adott teremben azonos idősávban (figyelembe véve az `durationMinutes` időtartamot és az előkészítési időt) nem hirdethető meg két átfedő előadás.

### UC8: Értékesítési statisztikák megtekintése (Színházi Adminisztrátor)
- **BR-17 (Bevételszámítási szabály):** A statisztikákban megjelenő teljes bevétel (`totalRevenue`) és sikeres foglalásszám (`totalBookings`) kizárólag a `CONFIRMED` státuszú foglalásokból adódik össze; a `CANCELLED` foglalások nem számítanak bele a bevételbe. A kihasználtsági mutató (`overallOccupancyRate`) az összes eladott (`SOLD`) szék és az összes elérhető kapacitás hányadosa százalékban, 1 tizedesjegyre kerekítve.

### UC9: Online fizetés feldolgozása (Fizetési Rendszer / Payment Gateway)
- **BR-18 (Tranzakciós véglegesítés fizetési visszaigazolás alapján):** A foglalás csak sikeres fizetési művelet (bankkártya / SZÉP kártya vagy helyszíni fizetési ígérvény) után válik `CONFIRMED` státuszúvá; sikertelen fizetés esetén a tranzakció visszagörget, és a székek `FREE` állapotban maradnak.
