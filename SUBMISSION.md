**Submission Header:** Problem 1 – High-Precision Bond Pricing Engine

**Candidate Name:** Jeslyn Mathew

**Institution & Roll Identifier:** Vellore Institute of Technology | 23BCE10888

**GitHub Repository Link:** (https://github.com/JeslynMathew/High-Precision-Bond-Pricing-Engine.git)

**Target Commit Hash:** 290a0f8a3bbe542c2d0d38b5db36fd977e515ba1


## 1. Problem Definition
Build a deterministic, high-throughput engine turning a bond term sheet plus market data into prices and risk: day counts, coupon schedules, price-yield conversion, accrued interest, curve valuation, elasticity. "Price elasticity of demand" is under-specified, so I implement two stated readings: rate elasticity of price (−ModD·y) and demand elasticity from order data (log-log OLS).
 
## 2. Solution Approach with Use Case
A trader or upstream service:
1. Sends a term sheet (coupon, frequency, dates, day count, business-day rule) with a settlement date and either a yield or a clean price (`POST /price`, `/batch`, or CSV).
2. Receives clean/dirty price, accrued, yield, Macaulay/modified duration, convexity, DV01 and elasticity.
3. Optionally registers a zero curve (`PUT /curves/{id}`) and values at curve + spread.
4. Bad rows are rejected in place; the rest of the batch still prices (fixed pool, disjoint output slices, no locks).
 
Trade-offs: **BigDecimal (50 digits) over double:** exact reproducibility, at a large CPU cost. **Zero dependencies** (JDK HTTP server, in-repo JSON and test harness): reproducible builds, but more code than Spring Boot. **Regular coupons = face·rate/f**; day count drives accrued interest and stubs only.
 
## 3. User Interface Design
Headless: REST/JSON API plus a CLI demo that prices a CSV. Status 400 = malformed input; 422 = valid but un-priceable.
 
## 4. System Architecture & Technical Approach
With f coupons/year, x = 1+y/f, t_j = w+j, and w = 1 − accrued fraction:
Dirty = Σ CF_j·x^−t_j; Clean = Dirty − Accrued; dP/dy = −Σ PV_j t_j/(f·x); MacD = Σ PV_j(t_j/f)/Dirty; ModD = MacD/x; convexity = (d²P/dy²)/Dirty.
 
- **Schedules** are generated backwards from maturity, each date derived from maturity (no month-end drift), giving a short first-coupon stub.
- **Discounting** uses one `exp` per evaluation, then one multiplication per cash flow; `ln`/`exp` are implemented in BigDecimal (range reduction + series).
- **Yield solve:** Newton–Raphson with the analytic derivative inside a maintained bracket, bisecting when Newton escapes it, so it cannot diverge.
 
## 5. Invariants, Concurrency & Edge Conditions
Guaranteed and tested (47 tests):
- No `double` for money; rounding only at the API boundary.
- Excel `PRICE()` parity (94.63436162) and the textbook 92.5613 case.
- Par bond prices at 100 when yield = coupon (all frequencies, including month-end monthly).
- Price strictly decreasing in yield; yield↔price round trip < 1e-15 over 1,500 random bonds.
- Dirty = clean + accrued; convexity > 0; analytic duration/convexity/DV01 match finite differences.
- Identical results for 1/2/3/8/16 threads (stateless engine); errors isolated per row.
 
Edge cases: 30/360 US February rules, stubs, month-end maturities, holidays, settlement on a coupon date or a day before maturity, zero coupon, negative yields, distressed/unattainable prices, malformed JSON, oversize bodies.
 
## 6. Empirical Benchmarks
Environment: Windows 11 amd64, 12 logical CPUs, OpenJDK 23; 20,000 seeded synthetic bonds (all conventions, 6 months–30 years, all frequencies, stubs).
 
| Metric | Result |
|---|---|
| price-from-yield latency (1 thread) | p50 299 µs · p95 1.3 ms · p99 2.3 ms |
| yield-from-price latency | p50 2.1 ms · p95 9.7 ms · p99 17.9 ms |
| Throughput, 1 thread | ≈2,800 quotes/s |
| Throughput, 12 threads | ≈16,400 quotes/s (5.8× speedup) |
| Max round-trip yield error | 5.7e-21 |
| Result SHA-256, 1 vs 12 threads | identical (also identical on Linux/JDK 21) |
 
## 7. Trade-Off Analysis & Scalability Limits
At 10× load the bottleneck is BigDecimal CPU (≈2.8k quotes/s/core measured; 5.8× on 12 cores), then repeated schedule generation for the same bond. Remediation:
1. Cache schedules keyed by term sheet.
2. Solve in `double`, then polish with 1–2 BigDecimal Newton steps.
3. Shard batches across stateless nodes; Redis for curves, PostgreSQL for term sheets.
 
## 8. AI Assistance Audit Log
Tool: Claude (Anthropic) drafted code and tests; I reviewed and ran everything.
- **Flawed logic:** the generated scheduler computed every coupon as face·rate·DCF. Under 30/360 US a month-end monthly bond has a 28-day February, so that coupon shrank and the par-bond invariant failed (99.7458, not 100). Diagnosis: regular-period coupons are fixed at rate/f by the term sheet; day count only applies to stubs and accrued. Fix: `regular = accStart == refStart`, plus a regression test.
- **Incorrect assumptions in generated tests:** a −150% yield is valid at f = 2; price 140 on a 5% 10-year bond is still a positive yield; "102.9985" used simple-interest instead of compounded discounting. Each was checked by hand and corrected.
