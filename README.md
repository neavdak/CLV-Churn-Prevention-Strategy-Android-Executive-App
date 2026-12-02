<div align="center">

# 📊 CLV & Churn Prevention Strategy — Android Executive App

**Turn 12-Month Customer Lifetime Value (BG/NBD + Gamma-Gamma) and Trained Churn Predictions into Interactive Retention ROI Decisions on Android.**

[![Android CI](https://github.com/neavdak/CLV-Churn-Prevention-Strategy-Android-Executive-App/actions/workflows/android-ci.yml/badge.svg)](https://github.com/neavdak/CLV-Churn-Prevention-Strategy-Android-Executive-App/actions/workflows/android-ci.yml)
[![Release APK](https://img.shields.io/github/v/release/neavdak/CLV-Churn-Prevention-Strategy-Android-Executive-App?label=Download%20APK&color=059669)](https://github.com/neavdak/CLV-Churn-Prevention-Strategy-Android-Executive-App/releases/latest)
[![Kotlin](https://img.shields.io/badge/Kotlin-AGP%209.5.3-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Hilt + Room](https://img.shields.io/badge/Architecture-Hilt%20%2B%20Room%20%2B%20DataStore-0D9488)](#project-architecture)
[![Tests](https://img.shields.io/badge/Unit%20Tests-8%20Passed-success)](#testing--verification)

*Companion Android executive decision-support app for [`1.-Customer-Lifetime-Value--CLV----Churn-Prevention-Strategy`](https://github.com/neavdak/1.-Customer-Lifetime-Value--CLV----Churn-Prevention-Strategy).*

</div>

---

## 📱 Screenshots

<div align="center">

| Executive Dashboard (Light) | Executive Dashboard (Dark) | SHAP & Explainability | First-Run Onboarding |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/executive_light.png" width="200" alt="Executive Light" /> | <img src="docs/screenshots/executive_dark.png" width="200" alt="Executive Dark" /> | <img src="docs/screenshots/explainability_shap.png" width="200" alt="Explainability SHAP" /> | <img src="docs/screenshots/onboarding.png" width="200" alt="Onboarding" /> |

### Adaptive Tablet & Foldable Two-Pane Layout (Campaign Tracker + Customer 360)
<img src="docs/screenshots/targets_tablet_two_pane.png" width="760" alt="Tablet Two-Pane Layout" />

</div>

---

## 🎯 Business Problem

Acquiring a new customer costs **5× more** than retaining an existing one. Leadership and CRM teams need instant, actionable answers to three operational questions:

1. **Who is likely to churn next month?** *(Real trained L2-regularized Telco model weights + DGX precomputed CSV support)*
2. **How much 12-month revenue is at risk?** *(BG/NBD + Gamma-Gamma 12M CLV × Calibrated Churn Probability)*
3. **Who is worth offering a retention discount—and at what depth?** *(2×2 Prioritization Matrix, Segment-Scoped What-If Simulator & 5%–50% ROI Sensitivity Curve)*

---

## ✨ Key Features

### 1. Real Trained Model & Bring-Your-Own CSV (`TrainedModelScorer` + `ChurnClvEngine`)
- **Trained Telco L2 Model (`assets/telco_trained_model.json`)**: Fitted on a stratified **80/20 split** (`5,634` train / `1,409` holdout) of the real `7,043`-row IBM Telco dataset (**Holdout Hybrid ROC-AUC `0.8651`** vs Baseline `0.8525`), providing exact standardized SHAP attributions.
- **Upload Your Own CSV (`Import CSV`)**: Import any CRM/SaaS customer CSV **or** precomputed predictions CSV from the Python DGX TensorFlow pipeline (`calibrated_churn_prob`, `predicted_clv_12m`). Imported files persist locally in **Room**.
- **KKBox Behavioral Cohort (`2,500` Accounts)**: Deterministic 30-day multi-channel music streaming sequence cohort mirroring `user_logs_v2.csv`, `transactions_v2.csv`, and `members_v3.csv`.

### 2. Executive ROI Dashboard & Portfolio What-If Simulator (`ExecutiveScreen`)
- **Animated 2×2 Prioritization Matrix**: Custom Compose `Canvas` scatter plot with median CLV & Churn Risk crosshairs, animated entrance & quadrant highlighting, and tap-to-inspect dots.
- **Animated ROI Sensitivity Curve (`5%–50%`)**: Plots Gross Revenue Saved, Discount Cost, and Net Saved across targeting depths, automatically highlighting the **Optimal Peak Depth**.
- **Portfolio What-If Simulator**: Filter offers to **All Accounts**, **VIP At-Risk Only**, or **All High-Risk**, tune Targeting Depth, Discount Rate, and Retention Lift, view live **ROI % & Delta vs. Default**, and **Save Scenarios** to Room history.
- **Instant Currency Switcher (`$` ↔ `₹`)**.

### 3. Priority Targets, Campaign Tracker & Customer 360 (`TargetsScreen` + `CustomerDetailSheet`)
- **Live Campaign Tracker (Room-Persisted)**: Mark any account as `Uncontacted`, `Contacted`, `Retained`, or `Lost` and track **Observed Save Rate %** vs. your predicted lift plus **Realized CLV Retained**.
- **Search, Multi-Filter & Sort**: Filter by Quadrant, Top Priority %, Contract Type, or Campaign Status; sort by Revenue at Risk, Churn Risk %, or 12M CLV.
- **Interactive 30-Day Customer Timeline**: Scrub across `D-29 → D-0` to inspect daily engagement decay alongside estimated churn risk spikes.
- **Per-Customer What-If Offer Simulator**: Toggle Annual Contract Upgrade, Auto-Pay, Security/Support Bundle, and Retention Discount to preview before/after risk, quadrant shift, and net value protected.

### 4. Dual-Input Explainability & Model Ablation (`ExplainabilityScreen`)
- **Model Provenance Card** showing active weights, split sizes, and holdout ROC-AUC.
- **Animated Global SHAP Churn Triggers** distinguishing churn-increasing vs. retention-protecting features.
- **Interactive 30-Day Temporal Churn Heatmap** (`Channels × 30 Days`) with tap-to-inspect cells.
- **Animated ROC & Precision-Recall Ablation Curves** + full metrics table (`ROC-AUC`, `PR-AUC`, `Prec@Top10%`, `F1`, `Log Loss`, `Brier Score`).

### 5. Export, Adaptive UI & Personalization
- **One-Tap Exports (`ExportManager` + `FileProvider`)**:
  - **Executive PDF Brief** (A4 formatted `PdfDocument` with KPIs, 4-quadrant table, campaign tracker & top 15 accounts)
  - **Target List CSV** (filtered priority accounts ready for CRM upload)
  - **Plain Text Executive Summary**
- **Adaptive Phone / Tablet / Foldable UI**: Automatically switches from bottom `NavigationBar` to side `NavigationRail` (`≥ 600dp`), 2-column executive charts (`≥ 720dp`), and a **Two-Pane List-Detail Targets View** (`≥ 840dp`).
- **Dark Mode, Material You Dynamic Color & First-Run Onboarding**: Persisted in Jetpack **DataStore**.

---

## 🧮 Core Financial Formulas

```text
Expected Revenue at Risk   = Calibrated_Churn_Prob × Predicted_12M_CLV
Retention Discount Cost    = Σ (Predicted_12M_CLV × Retention_Discount_Rate)
Gross Revenue Saved        = Σ (Expected_Revenue_at_Risk) × Expected_Retention_Lift
Net Revenue Saved          = Gross_Revenue_Saved − Retention_Discount_Cost
Campaign ROI %             = (Net_Revenue_Saved / Retention_Discount_Cost) × 100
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
│   ├── telco_customer_churn.csv         # 7,043 real Telco customer records
│   └── telco_trained_model.json         # Trained 80/20 L2 logistic weights + holdout metrics
└── java/com/example/mbaanalysis/
    ├── MbaAnalysisApp.kt                # @HiltAndroidApp entry point
    ├── MainActivity.kt                  # @AndroidEntryPoint, adaptive NavigationRail/Bar, SAF CSV import
    ├── di/AppModule.kt                  # Hilt SingletonComponent (Room DB + DAO)
    ├── data/
    │   ├── local/AppDatabase.kt         # Room DB: CampaignAction, AnalysisRun, ImportedDataset
    │   ├── preferences/UserPreferencesRepository.kt  # DataStore: Theme, Material You, Onboarding, Assumptions
    │   ├── export/ExportManager.kt      # PdfDocument executive brief & FileProvider CSV exporter
    │   └── repository/AnalyticsRepository.kt         # Single source of truth repository
    ├── model/AnalyticsModels.kt         # Domain models, quadrants, campaign tracker & metadata DTOs
    ├── engine/
    │   ├── TrainedModelScorer.kt        # Pure-Kotlin inference + exact linear SHAP attributions
    │   ├── ChurnClvEngine.kt            # Flexible CSV / DGX loader, BG/NBD CLV, ROI & ablation engine
    │   └── Formatters.kt                # Compact currency, percentage & metric formatters
    └── ui/
        ├── MainViewModel.kt             # @HiltViewModel StateFlow UDF + persistence
        ├── Previews.kt                  # Light, Dark, Tablet Two-Pane, Explainability & Onboarding previews
        ├── theme/Theme.kt               # Light / Dark / System + Android 12+ Material You Dynamic Color
        ├── components/
        │   ├── CommonComponents.kt      # SectionCard, KpiTile, QuadrantBadge
        │   └── Charts.kt                # Animated Canvas Matrix, ROI Curve, SHAP, Heatmap, ROC/PR, 30d Timeline
        └── screens/
            ├── OnboardingScreen.kt      # 3-slide HorizontalPager executive walkthrough
            ├── ExecutiveScreen.kt       # Hero ROI, 2x2 Matrix, ROI Curve & Portfolio What-If Simulator
            ├── TargetsScreen.kt         # Campaign Tracker, Multi-Filters & Adaptive Two-Pane Directory
            ├── CustomerDetailSheet.kt   # Customer 360 + Interactive 30d Timeline + What-If Simulator
            ├── ExplainabilityScreen.kt  # Model Provenance, Global SHAP, Temporal Heatmap & Ablation
            ├── PipelineLabScreen.kt     # Live custom scoring sandbox & PDF/CSV export hub
            └── SettingsAndExportSheets.kt # Theme, Material You, Saved Run History & Export Picker
```

---

## 🛠️ Tech Stack

- **Language & Build**: Kotlin (AGP `9.5.3`), KSP `2.3.14`, Gradle Version Catalog (`libs.versions.toml`)
- **UI**: Jetpack Compose (`compose-bom:2026.06.00`), Material 3, Dynamic Color, Edge-to-Edge, Pure Compose `Canvas` animations
- **Architecture & DI**: **Hilt** (`2.60.1`), Repository Pattern, Unidirectional Data Flow (`StateFlow` + Coroutines)
- **Persistence**: **Room** (`2.8.5`) for Campaign Tracker, Saved Runs & Uploaded CSVs; **DataStore Preferences** (`1.3.0`) for settings
- **CI/CD**: GitHub Actions (`.github/workflows/android-ci.yml`) running unit tests, Compose UI test compilation, and APK artifact builds on every push

---

## 🚀 Getting Started

### Download Prebuilt APK
Grab the latest installable APK directly from [**GitHub Releases**](https://github.com/neavdak/CLV-Churn-Prevention-Strategy-Android-Executive-App/releases/latest).

### Build from Source
```bash
git clone https://github.com/neavdak/CLV-Churn-Prevention-Strategy-Android-Executive-App.git
cd mbaanalysis
./gradlew :app:assembleDebug
```

---

## 🧪 Testing & Verification

- **JVM Unit Tests** ([`ChurnClvEngineTest.kt`](app/src/test/java/com/example/mbaanalysis/ChurnClvEngineTest.kt) — **8/8 passing**):
  - Loads trained `telco_trained_model.json` and verifies all 7,043 Telco records beat the baseline model
  - Verifies custom CSV & precomputed DGX predictions CSV ingestion
  - Verifies VIP-only segment What-If filtering, Campaign Tracker lift math, KKBox 30-day heatmap, and custom scenario scoring
- **Compose UI Tests** ([`ClvChurnUiTest.kt`](app/src/androidTest/java/com/example/mbaanalysis/ClvChurnUiTest.kt)):
  - Verifies Onboarding skip flow and Executive Dashboard `Import CSV` action

```bash
./gradlew :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin
```

---

<div align="center">
<sub>Built with Jetpack Compose, Material 3, Hilt & Room • Powered by On-Device Trained Churn Weights & BG/NBD CLV Analytics</sub>
</div>
