<div align="center">

# 📊 CLV & Churn Prevention Strategy — Android Executive App

**Turn 12-Month Customer Lifetime Value (BG/NBD + Gamma-Gamma) and Deep Churn Risk Predictions into Interactive Retention ROI Decisions on Mobile.**

[![Kotlin](https://img.shields.io/badge/Kotlin-AGP%209.5.3-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Min SDK](https://img.shields.io/badge/Min%20SDK-24-3DDC84?logo=android&logoColor=white)](https://developer.android.com/about/versions/nougat)
[![Target SDK](https://img.shields.io/badge/Target%20SDK-37-0F9D58?logo=android&logoColor=white)](https://developer.android.com/about)
[![Tests](https://img.shields.io/badge/Unit%20Tests-5%20Passed-success)](#testing--verification)

*Companion Android executive decision-support app for [`1.-Customer-Lifetime-Value--CLV----Churn-Prevention-Strategy`](https://github.com/neavdak/1.-Customer-Lifetime-Value--CLV----Churn-Prevention-Strategy).*

</div>

---

## 🎯 Business Problem

Acquiring a new customer costs **5× more** than retaining an existing one. Leadership and CRM teams need instant, actionable answers to three operational questions:

1. **Who is likely to churn next month?** *(Calibrated next-month churn probabilities)*
2. **How much 12-month revenue is at risk?** *(BG/NBD + Gamma-Gamma 12M CLV × Churn Probability)*
3. **Who is worth offering a retention discount—and at what depth?** *(2×2 Prioritization Matrix & 5%–50% ROI Sensitivity Curve)*

This app brings that entire analytics pipeline onto Android with real-time on-device recalculation, interactive Compose Canvas charts, per-customer **What-If Retention Offer Simulation**, and **SHAP Explainability**.

---

## ✨ Key Features

### 1. Executive ROI Dashboard (`ExecutiveScreen`)
- **Dual-Dataset Switcher**:
  - **IBM Telco Churn (`7,043` Real Accounts)**: Loaded directly from bundled `assets/telco_customer_churn.csv` with ground-truth churn labels and billing/service attributes.
  - **KKBox Behavioral Cohort (`2,500` Accounts)**: Deterministic 30-day multi-channel music streaming sequence cohort mirroring `user_logs_v2.csv`, `transactions_v2.csv`, and `members_v3.csv`.
- **Currency Switcher (`$` ↔ `₹`)**: Instant portfolio-wide conversion across CLV, Revenue at Risk, Discount Cost, and Net Saved KPIs.
- **Interactive 2×2 Prioritization Matrix**: Custom Compose `Canvas` scatter plot with median CLV & Churn Risk crosshairs, 4 strategic quadrants (*VIP At-Risk*, *Core Loyal*, *Low-Value Risk*, *Stable Base*), quadrant filtering, and tap-to-inspect customer dots.
- **ROI Sensitivity Curve (`5%`–`50%`)**: Plots Gross Revenue Saved, Retention Discount Cost, and Net Revenue Saved across targeting depths, automatically highlighting the **Optimal Peak Target %**.
- **Live Strategy Calibration Levers**: Sliders for **Targeting Depth (`5%–50%`)**, **Retention Discount Rate (`5%–35%`)**, and **Expected Retention Lift (`10%–70%`)** recalculate all 7,043 accounts on-device in milliseconds.

### 2. Priority Targets & What-If Simulator (`TargetsScreen` + `CustomerDetailSheet`)
- Search by Customer ID, contract type, or payment method; filter by Quadrant or **Top Target Priority %**; sort by *Revenue at Risk*, *Churn Risk %*, or *12M CLV*.
- **Customer 360 Bottom Sheet**:
  - BG/NBD + Gamma-Gamma RFM breakdown (`frequency`, `recency`, `Pred 12M Tx`, `12M CLV`).
  - **30-Day Behavioral Signal Sparkline** (`D-29 → D-0`).
  - **Local SHAP Force Breakdown** showing exact positive risk drivers and protective retention factors.
  - **What-If Retention Offer Simulator**: Toggle *Annual Contract Upgrade*, *Auto-Pay Enrollment*, *Online Security & Tech Support Bundle*, and *Retention Discount* to see real-time Before/After Churn Risk, Quadrant shift, and Net Value Protected.

### 3. Dual-Input Explainability & Model Ablation (`ExplainabilityScreen`)
- **Top Tabular Churn Triggers (SHAP)**: Ranked global `mean |SHAP|` impact bar chart distinguishing churn-increasing vs. retention-protecting features.
- **30-Day Temporal Churn Heatmap**: Interactive `Channels × 30 Days` (`D-29` to `D-0`) heatmap—tap any cell to inspect temporal feature attribution.
- **Model Ablation & Calibration**: Interactive **ROC** and **Precision-Recall (PR)** curves + full metric table (`ROC-AUC`, `PR-AUC`, `Precision@Top10%`, `F1 @ 0.50`, `Log Loss`, `Brier Score`) comparing **Hybrid `Conv1D + BiGRU + Self-Attention + Tabular ResNet`** against **Baseline Tabular ResNet**.

### 4. Live Scoring Sandbox & Executive Brief Export (`PipelineLabScreen`)
- Interactive **Custom Scenario Scoring Lab** to configure tenure, monthly spend, 30-day activity drop, contract type, payment method, and add-ons and watch the Hybrid Churn + CLV engine classify the profile live.
- **One-Tap Executive Brief Export**: Generates a formatted summary report (portfolio exposure, campaign ROI, optimal depth, and top 5 priority targets) via the native Android Sharesheet.

---

## 🧮 Core Analytics & Financial Formulas

Mirrored directly from [`src/clv_model.py`](https://github.com/neavdak/1.-Customer-Lifetime-Value--CLV----Churn-Prevention-Strategy/blob/main/src/clv_model.py) and [`src/prioritization_matrix.py`](https://github.com/neavdak/1.-Customer-Lifetime-Value--CLV----Churn-Prevention-Strategy/blob/main/src/prioritization_matrix.py):

```text
Expected Revenue at Risk   = Calibrated_Churn_Prob × Predicted_12M_CLV
Retention Discount Cost    = Σ (Predicted_12M_CLV × Retention_Discount_Rate)
Gross Revenue Saved        = Σ (Expected_Revenue_at_Risk) × Expected_Retention_Lift
Net Revenue Saved          = Gross_Revenue_Saved − Retention_Discount_Cost
```

| Quadrant | Cutoff Logic | Recommended Playbook |
|---|---|---|
| 🔴 **High CLV / High Churn Risk** | `CLV ≥ Median` & `Risk ≥ Median` | **Immediate Retention Offer** (VIP Save) |
| 🟢 **High CLV / Low Churn Risk** | `CLV ≥ Median` & `Risk < Median` | **Loyalty & Cross-Sell** (Protect Margin) |
| 🟠 **Low CLV / High Churn Risk** | `CLV < Median` & `Risk ≥ Median` | **Automated Digital Nudge** (Cost-Capped) |
| ⚪ **Low CLV / Low Churn Risk** | `CLV < Median` & `Risk < Median` | **Standard Monitoring** |

---

## 🏗️ Project Architecture

```text
app/src/main/
├── assets/
│   └── telco_customer_churn.csv         # 7,043 real Telco customer records
└── java/com/example/mbaanalysis/
    ├── MainActivity.kt                  # Edge-to-edge Material 3 Scaffold & 4-tab navigation
    ├── model/
    │   └── AnalyticsModels.kt           # Domain models, quadrants, SHAP, ROI & ablation DTOs
    ├── engine/
    │   ├── ChurnClvEngine.kt            # CSV loader, KKBox cohort, BG/NBD CLV, SHAP & ROI engine
    │   └── Formatters.kt                # Compact currency, percentage & metric formatters
    └── ui/
        ├── MainViewModel.kt             # Coroutine state management & instant strategy recompute
        ├── Previews.kt                  # Compose @Preview definitions
        ├── theme/Theme.kt               # Light & Dark executive Material 3 color system
        ├── components/
        │   ├── CommonComponents.kt      # SectionCard, KpiTile, QuadrantBadge
        │   └── Charts.kt                # Custom Canvas Matrix, ROI Curve, SHAP, Heatmap, ROC/PR
        └── screens/
            ├── ExecutiveScreen.kt       # Hero ROI, 2x2 Matrix, ROI Sensitivity Curve & Levers
            ├── TargetsScreen.kt         # Searchable & sortable target account directory
            ├── CustomerDetailSheet.kt   # Customer 360 + What-If Retention Offer Simulator
            ├── ExplainabilityScreen.kt  # Global SHAP, 30-Day Heatmap & Model Ablation
            └── PipelineLabScreen.kt     # Live custom scoring sandbox & DGX pipeline brief
```

---

## 🛠️ Tech Stack

- **Language & Build**: Kotlin (AGP `9.5.3`), Gradle Version Catalog (`libs.versions.toml`), Gradle `9.6.0`
- **UI**: Jetpack Compose (`compose-bom:2026.06.00`), Material 3, Material Icons Extended, Edge-to-Edge (`enableEdgeToEdge()`)
- **Architecture**: Unidirectional Data Flow (`StateFlow` + `AndroidViewModel` + Coroutines `Dispatchers.IO` / `Dispatchers.Default`)
- **Visualizations**: Pure Jetpack Compose `Canvas` (zero third-party charting dependencies)

---

## 🚀 Getting Started

### Prerequisites
- **Android Studio** (Ladybug / Meerkat or newer supporting AGP `9.5.3` and JDK `11+`)
- **Android Device or Emulator** running **API 24+** (Android 7.0+)

### Build & Run
1. Clone the repository:
   ```bash
   git clone https://github.com/neavdak/mbaanalysis.git
   cd mbaanalysis
   ```
2. Open the folder in **Android Studio**, let Gradle sync, and click **Run** (`app`).
   Or build from the CLI:
   ```bash
   ./gradlew :app:assembleDebug
   ```

---

## 🧪 Testing & Verification

Unit tests in [`ChurnClvEngineTest.kt`](app/src/test/java/com/example/mbaanalysis/ChurnClvEngineTest.kt) verify:
- Parsing and scoring all **7,043** real records in `telco_customer_churn.csv`
- Hybrid Churn model achieving higher **ROC-AUC** than the Baseline ResNet ablation
- Generating **2,500** KKBox behavioral accounts and the `7 × 30` temporal SHAP heatmap
- `What-If` retention intervention risk reduction and custom scenario scoring

Run the unit test suite:
```bash
./gradlew :app:testDebugUnitTest
```

---

<div align="center">
<sub>Built with Jetpack Compose & Material 3 • Powered by on-device BG/NBD CLV & Churn Risk Analytics</sub>
</div>
