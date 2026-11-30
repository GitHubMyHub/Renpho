# ⚖️ Body-composition calibration

> **Status:** ✅ calibrated (30 Nov 2026, `CALC_VERSION = 3`) for the reference profile (male, ~170 cm).
> 7 step-ons recorded by **both apps at the same time** showed that Renpho's body fat does **not**
> depend on impedance — see §2a. Women and other heights still use the impedance formula.

---

## 1. What the problem is

The original Renpho app calculates body composition in a **closed native library**
(`libyolanda_calc.so`) that cannot be ported. This app therefore uses published equations
(`app/src/main/java/com/omnitracker/renpho/domain/BodyCompositionCalculator.kt`) and
**calibrates** them against the numbers Renpho shows.

So far the calibration is based on **one weigh-in with an estimated impedance**, which is why the
values still drift apart:

| Weigh-in (22 Nov 2026) | This app (14:06, **507 Ω**) | Renpho (14:08, impedance unknown) |
|---|---|---|
| Weight | 61.05 kg | 61.05 kg |
| Body fat | **19.4 %** | **18.5 %** |
| Fat-free mass | 49.2 kg | 49.8 kg |
| Water | 58.2 % | 58.9 % |
| Skeletal muscle | 51.8 % | 52.7 % |
| Metabolic age | **49** | **32** |

Two separate step-ons were compared — impedance changes by ±10 Ω between step-ons, and in this
app's formula **11 Ω ≈ 1 % body fat**. That alone can explain the body-fat gap, but we cannot prove
it without knowing Renpho's impedance for the *same* step-on.

---

## 2. What we already know (from 612 Renpho weigh-ins)

The imported Renpho history (`Renpho-Max-…-data.csv`, 8 Apr 2024 – 23 Nov 2026) shows that
**almost every Renpho metric is a fixed function of fat-free mass (FFM)**:

| Renpho metric | Relationship | Fit quality (612 rows) | In this app |
|---|---|---|---|
| Fat-free mass | weight × (1 − body fat) | ± 0.03 kg | ✅ same |
| Body water | **0.722 × FFM** | ± 0.0004 | ✅ 0.7214 |
| Bone mass | **0.0501 × FFM** | ± 0.0000 | ✅ 0.050 |
| Muscle mass | FFM − bone | ± 0.05 kg | ✅ same |
| Protein | (FFM − water − bone) / weight | ± 0.07 pp | ✅ same |
| BMR | 370 + 21.6 × FFM (Katch–McArdle) | ± 0.8 kcal | ✅ same |
| **Skeletal muscle** | **0.6456 × FFM** (corr = 1.000) | ± 0.0004 | ❌ uses Janssen (impedance) × 1.0855 |
| **Subcutaneous fat** | **0.999 + 0.8548 × body fat %** | ± 0.2 pp | ❌ age-based visceral share |
| **Visceral fat** | staircase of **fat mass**, ~1.83 kg per step | exact bins below | ❌ age-based share / 0.25 kg |
| **Metabolic age** | rises with weight/BMI (29 … 39) | unknown formula | ❌ BMR vs Mifflin — far off |

Visceral-fat bins observed (male, 35–37 y):

| Rating | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 |
|---|---|---|---|---|---|---|---|---|---|
| Fat mass (kg) | 4.85 | 6.57–8.41 | 8.42–10.23 | 10.26–12.06 | 12.30–14.14 | 14.15–16.04 | 16.08–17.93 | 17.94–19.75 | 19.78–20.24 |

### 2a. Paired step-ons (24 – 30 Nov 2026): Renpho ignores impedance

Both apps received the **same** step-on (identical timestamps). Impedance varied 495 – 506 Ω, but
Renpho's body fat followed only the weight:

| Date | Weight | Impedance | Renpho BF | Old model BF | New model BF |
|---|---|---|---|---|---|
| 24 Nov 08:35 | 58.55 | 501 Ω | 16.7 % | 16.5 % | 16.7 % |
| 25 Nov 08:38 | 58.30 | 495 Ω | 16.5 % | 15.7 % | 16.5 % |
| 26 Nov 07:18 | 58.35 | 502 Ω | 16.5 % | 16.3 % | 16.5 % |
| 27 Nov 08:35 | 58.10 | 496 Ω | 16.3 % | 15.6 % | 16.3 % |
| 28 Nov 09:31 | 58.40 | 501 Ω | 16.5 % | 16.3 % | 16.5 % |
| 29 Nov 10:36 | 58.50 | 506 Ω | 16.6 % | 16.8 % | 16.6 % |
| 30 Nov 08:40 | 58.75 | 502 / 500 Ω | 16.8 % | 16.7 / 16.6 % | 16.8 % |

Over the whole history (617 rows, 50 – 76 kg, age 34 – 37) Renpho's fat-free mass is

```
FFM = 28.17144 + 0.38807 · weight − 0.05674 · age      (male, 170 cm)
```

which reproduces **every** body-fat value within ±0.2 pp (83 % exact after rounding to 0.1).
Metabolic age: `−127.44 + 3.1461·W − 4.6189·BF + 1.4511·age`, ±1 year for 97 % of rows
(Renpho's own value jumps around by a year). Visceral rating: fat-mass thresholds
6.565 / 8.415 / 10.245 / 12.18 / 14.145 / 16.06 / 17.935 / 19.765 kg for ratings 2 … 9
(100 % exact with Renpho's body fat), +1 per 1.85 kg above.

The formula has **no height or sex term** — it was fitted on one user — so it is used only for
men between 165 and 175 cm. Everyone else keeps Sun 2003 × 0.9396.

### ➜ Conclusion (before the paired step-ons)

There is really **only one unknown: how Renpho turns impedance into body fat / FFM.**
Once FFM matches, water, bone, muscle, protein, BMR and (after the fixes below) skeletal muscle,
subcutaneous and visceral fat will match automatically. Metabolic age needs its own model.

---

## 3. Fixes that can be applied right away (no new data needed)

- [x] Fat-free mass → Renpho weight + age model (male, 165 – 175 cm)
- [x] Skeletal muscle → `0.6456 × FFM` (male; women keep Janssen + factor)
- [x] Subcutaneous fat → `0.999 + 0.8548 × bodyFat%` (male)
- [x] Visceral fat → bins of fat mass from the table above (male)
- [x] Metabolic age → fitted on 617 rows (weight / body fat / age, reference profile)
- [x] Bump `CALC_VERSION` (2 → 3) so stored *scale* measurements are recalculated
      (imported Renpho measurements are never recalculated)

---

## 4. What to do at the next weigh-in 📋

Goal: get **Renpho's result and the raw impedance for the *same* step-on.**

1. Open **this app**, tap **Step on scale**, wait for *"Connected — step on the scale"*.
2. Open the **Renpho app** and let it connect as well (Android allows both at once).
3. Step on **barefoot, once**, and stand still until both apps show a result.
4. Write down Renpho's values (or screenshot the result screen).
5. Read the impedance this app received — phone connected via USB:

   ```bash
   adb logcat -d -s BleScale | grep "notify" | tail -3
   ```

   The stable packet looks like:

   ```
   10 0B FF 17 D9 01 01 F3 01 F6 F6
            └─┬─┘ │  └─┬─┘ └─┬─┘
         weight   │   R1     R2      weight = 0x17D9 / 100 = 61.05 kg
               stable    R1 = 0x01F3 = 499 Ω (used),  R2 = 0x01F6 = 502 Ω
   ```

6. Add a row to the table in §5.

**If Renpho cannot connect while this app is connected:** step on twice within a minute — first
with this app, then with Renpho — and note both times. Less exact, but still useful.

**Try to vary conditions** over several days — morning/evening, before/after drinking — so the
data covers different impedance and weight values. **4–6 paired weigh-ins** are enough to fit
`FFM = a + b·H²/R + c·W` instead of a single scale factor.

---

## 5. Reference weigh-ins

Profile: male, born 1989-06-16, 170 cm.

| # | Date & time | Weight (kg) | R1 (Ω) | R2 (Ω) | Renpho body fat | Renpho FFM | Renpho skeletal | Renpho visceral | Renpho metabolic age | This app body fat | Same step-on? |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | 2026-11-22 13:46 | 61.10 | ~496 (est.) | – | 18.5 % | 49.8 | 52.7 % | 4 | 32 | 18.4 % | ❌ |
| 2 | 2026-11-22 14:06 / 14:08 | 61.05 | 507 | – | 18.5 % | 49.8 | 52.7 % | 4 | – | 19.4 % | ❌ (2 min apart) |
| 3–9 | 2026-11-24 … 11-30 | 58.10 – 58.75 | 495 – 506 | – | 16.3 – 16.8 % | 48.6 – 48.9 | 53.8 – 54.0 % | 3 | 33 | 15.6 – 16.8 % (old) | ✅ (see §2a) |

---

## 6. Current model (for reference)

`BodyCompositionCalculator` (`CALC_VERSION = 3`). A valid impedance (150 – 1500 Ω) is still
required — it proves a barefoot step-on.

| Step | Male, 165 – 175 cm (Renpho model) | Everyone else |
|---|---|---|
| FFM | 28.17144 + 0.38807·W − 0.05674·age | Sun 2003 × `FFM_CALIBRATION` (0.9396) |
| Water / bone | FFM × 0.7214 / × 0.05 | same |
| Skeletal muscle | 0.6456 × FFM (all men) | women: Janssen 2000 × 1.0855 |
| Subcutaneous | 0.999 + 0.8548 × BF (all men) | women: literature visceral share × 0.71 |
| Visceral rating | fat-mass thresholds (all men) | women: visceral kg / 0.25 |
| BMR | 370 + 21.6 × FFM | same |
| Metabolic age | −127.44 + 3.1461·W − 4.6189·BF + 1.4511·age | (Mifflin without age − BMR) / 5 |

Sun 2003 (male): `FFM = −10.68 + 0.65·H²/R + 0.26·W + 0.02·R` (H in cm, R in Ω, W in kg).

---

## 7. How a new calibration is applied

1. Fit the constants with the paired data from §5.
2. Update `BodyCompositionCalculator` and add/adjust tests in `BodyCompositionCalculatorTest`
   (one test per reference weigh-in, expecting Renpho's values).
3. Increase `CALC_VERSION` → on the next app start `MeasurementRecalculator` recalculates all
   **scale** measurements from their stored weight + impedance. Imported and manual entries stay unchanged.
4. Re-check against the Renpho app on the next weigh-in.
