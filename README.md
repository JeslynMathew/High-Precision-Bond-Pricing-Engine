# Problem 1: High-Precision Bond Pricing Engine

A deterministic, thread-safe bond pricing engine in **Java 21 with zero third-party dependencies**
(BigDecimal arithmetic end to end, REST API on the JDK's built-in HTTP server).

## Run it (one command)

```bash
make run            # build -> 47 automated tests -> price the sample data -> benchmark   (~1 min)
```

Docker alternative (build runs the tests too; a failing invariant fails the image):

```bash
docker build -t yubi-bond . && docker run --rm yubi-bond
docker run --rm -p 8080:8080 yubi-bond serve          # REST API instead of the demo
```

On Windows without `make`: `powershell -ExecutionPolicy Bypass -File .\run.ps1`.

Requirements: JDK 21 + `make`. Nothing is downloaded at build time, so builds are reproducible by construction.
Outputs: `out/results.csv` (priced sample bonds) and `out/benchmark.json`.

## What it does

| Capability | Where |
|---|---|
| Day counts: 30/360 US (with Feb end-of-month rules), 30E/360, ACT/360, ACT/365F, ACT/ACT ISDA, ACT/ACT ICMA | `daycount/DayCount` |
| Schedules: 1/2/4/12 coupons per year, backward from maturity, short-first-coupon stubs, month-end rule, business-day adjustment (Following / Modified Following / Preceding, holiday calendars) | `schedule/ScheduleGenerator` |
| Price from yield, yield from price, accrued, clean/dirty, Macaulay & modified duration, convexity, DV01 | `engine/PricingEngine` |
| Market data: zero curve (linear interpolation) + spread pricing, thread-safe registry | `market/` |
| Price elasticity (two explicit readings, see below) | `analytics/Elasticity`, `Quote.yieldElasticity` |
| Parallel batch pricing, input-ordered, per-row error isolation | `batch/BatchPricer` |
| REST API | `api/ApiServer` |

### Pricing formulation (per 100 face, f coupons/yr, x = 1 + y/f)

```
Dirty(y) = Σ_j CF_j · x^-(w+j)      w = 1 − a,   a = DCF(periodStart, settle) / DCF(periodStart, periodEnd)
Clean    = Dirty − Accrued          Accrued = a · Coupon_current
dP/dy    = −Σ PV_j t_j /(f·x)       MacD = Σ PV_j (t_j/f) / Dirty,  ModD = MacD / x,  t_j = w + j
```
Validated against Excel `PRICE()` (94.63436162, exact to 10 dp) and the textbook 10y 5% @ 6% = 92.5613.
Yield solving is safeguarded Newton–Raphson (analytic derivative) inside a maintained bracket; it bisects whenever
Newton leaves the bracket, so it cannot diverge. Round-trip error on 20,000 random bonds: **< 1e-20**.

### Design decisions you should know
* **`BigDecimal` at 50 significant digits, never `double`.** `ln`/`exp` are implemented in `math/BigMath`.
  Discount factors cost one `exp` per evaluation, then one multiplication per cash flow.
* **Rounding happens only at the API boundary** (prices 6 dp, yields 10 dp, HALF_EVEN) — never inside the engine.
* **Regular coupons are `face × rate / f`; day count drives accrued interest and stub periods only.**
  (A 28-day Feb period under 30/360 US must not shrink a coupon — found by the par-bond invariant test.)
* **Payment dates are business-day adjusted; discounting uses unadjusted period timing** (street convention).
* **Elasticity** — the brief is ambiguous, so both readings are implemented:
  (1) rate elasticity of price ε = (dP/dy)(y/P) = −ModD·y, returned with every quote;
  (2) demand elasticity: OLS slope of ln Q on ln P over observed (price, quantity) pairs (`POST /elasticity/demand`).
* The engine is a pure function of its input → trivially thread-safe and bit-identical across thread counts.

## REST API

```bash
make serve    # http://localhost:8080
curl -s -X POST localhost:8080/price -d '{
  "bond": {"id":"XL","couponRate":0.0575,"frequency":2,"issueDate":"2007-11-15",
           "maturityDate":"2017-11-15","dayCount":"30/360","businessDayConvention":"NONE"},
  "settlement":"2008-02-15", "yield":0.065 }'
```

| Endpoint | Purpose |
|---|---|
| `POST /price` | `yield` → price, or `cleanPrice` → yield, plus risk measures |
| `POST /batch` | `{"requests":[...]}` priced in parallel; bad rows return `error` in their own slot |
| `POST /cashflows` | full coupon schedule |
| `PUT /curves/{id}` then `POST /price/curve` | zero-curve registry and curve + spread valuation |
| `POST /elasticity/demand` | log-log demand elasticity from observations |
| `GET /health` | liveness |

Bond fields: `couponRate` (required), `issueDate`, `maturityDate` (required), `frequency` (1/2/4/12, default 2),
`dayCount` (default `30/360`), `businessDayConvention` (default `FOLLOWING`), `face` (default 100), `redemptionPct` (default 100).
Status codes: 400 malformed input, 422 well-formed but un-priceable, 404/405 routing, 413 oversize.

## Tests (`tests/`, 47 cases, ~15 s)

`make test` — unit tests for every day count (incl. Feb end-of-month), schedules (stubs, month-ends, holidays),
Excel parity, closed-form zero-coupon and par-bond checks, finite-difference checks of duration/convexity/DV01,
solver edge cases (negative yields, distressed prices, unattainable prices), **seeded randomized invariants over
1,500 bonds** (monotonic price in yield, yield↔price round trip < 1e-15, dirty = clean + accrued, convexity > 0, …),
**concurrency** (identical results for 1/2/3/8/16 threads, 12-thread hammering, error isolation) and full HTTP tests.
The suite uses a tiny in-repo harness (`tests/com/yubi/testkit`) instead of JUnit so the build needs no downloads.

## Layout

```
README.md  SUBMISSION.md  Dockerfile  Makefile
src/com/yubi/pricing/{math,daycount,calendar,model,schedule,engine,market,analytics,batch,api,data,bench}
tests/com/yubi/{testkit,pricing}     data/sample_bonds.csv     scripts/     .github/workflows/ci.yml
```

## Known limits

Flat/zero-coupon/fixed-rate bullet bonds only (no amortising, callable, floating or ex-coupon periods).
Holiday calendars are supplied as explicit date sets. See SUBMISSION.md §7 for scalability analysis.