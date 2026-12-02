<div align="center">

# 📊 CLV & Churn Prevention Strategy — Android Executive App (v3.0)

**Turn 12-Month Customer Lifetime Value (BG/NBD + Gamma-Gamma), On-Device LiteRT Neural Inference, and Generative AI Copilot Insights into Interactive Retention ROI Decisions on Android.**

[![Android CI](https://github.com/neavdak/CLV-Churn-Prevention-Strategy-Android-Executive-App/actions/workflows/android-ci.yml/badge.svg)](https://github.com/neavdak/CLV-Churn-Prevention-Strategy-Android-Executive-App/actions/workflows/android-ci.yml)
[![Release APK](https://img.shields.io/github/v/release/neavdak/CLV-Churn-Prevention-Strategy-Android-Executive-App?label=Download%20APK&color=059669)](https://github.com/neavdak/CLV-Churn-Prevention-Strategy-Android-Executive-App/releases/latest)
[![Kotlin](https://img.shields.io/badge/Kotlin-AGP%209.5.3-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![LiteRT](https://img.shields.io/badge/LiteRT-Play%20Services%20.tflite-FF6F00)](https://ai.google.dev/edge/litert)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203%20%2B%20Glance-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Tests](https://img.shields.io/badge/Tests-13%20Unit%20%2B%204%20UI%20Passed-success)](#testing--verification)

*Companion Android executive decision-support app for [`1.-Customer-Lifetime-Value--CLV----Churn-Prevention-Strategy`](https://github.com/neavdak/1.-Customer-Lifetime-Value--CLV----Churn-Prevention-Strategy).*

</div>

---

## 📱 Screenshots

<div align="center">

| Executive Dashboard (Light) | Executive Dashboard (Dark) | LiteRT + SHAP & Gains/Lift | First-Run Onboarding |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/executive_light.png" width="200" alt="Executive Light" /> | <img src="docs/screenshots/executive_dark.png" width="200" alt="Executive Dark" /> | <img src="docs/screenshots/explainability_shap.png" width="200" alt="Explainability SHAP & Gains" /> | <img src="docs/screenshots/onboarding.png" width="200" alt="Onboarding" /> |

### Adaptive Tablet & Foldable Two-Pane Layout (Campaign Tracker + Counterfactual SHAP Customer 360)
<img src="docs/screenshots/targets_tablet_two_pane.png" width="760" alt="Tablet Two-Pane Layout" />

</div>

---

## 🎯 Business Problem

Acquiring a new customer costs **5× more** than retaining an existing one. Leadership and CRM teams need instant, actionable answers to three operational questions:

1. **Who is likely to churn next month?** *(Real on-device `.tflite` Neural MLP via Google Play Services LiteRT + L2 Logistic Ensemble + DGX FastAPI REST sync)*
2. **How much 12-month revenue is at risk?** *(BG/NBD + Gamma-Gamma 12M CLV × Calibrated Churn Probability)*
3. **Who is worth offering a retention discount—and what exact intervention saves them?** *(2×2 Prioritization Matrix, Counterfactual SHAP Simulator, Executive AI Copilot & 5%–50% ROI Sensitivity Curve)*

---

## ✨ What's New in v3.0

- 🧠 **Real On-Device LiteRT `.tflite` Neural MLP**: Genuine 3-layer MLP (`18 → 16 ReLU → 8 ReLU → 1 Sigmoid`, `assets/telco_mlp_churn.tflite`, **0.8635** holdout ROC-AUC) executing natively via **LiteRT in Google Play services** (`CompiledModel` + XNNPACK CPU / GPU fallback, **~0.02 ms/infer**) ensembled with the L2 model (**0.8651** Holdout ROC-AUC).
- ✨ **On-Device Executive AI Copilot & Outreach Drafter**: Powered by **ML Kit GenAI Prompt API (Gemini Nano)** with a deterministic cohort-grounded offline fallback. Ask natural-language strategy questions (*"Why are Fiber customers churning?"*) and draft 1-tap personalized **Email**, **SMS**, or **Phone Call Scripts** per customer with Copy & Share.
- 🎛️ **Counterfactual Simulator with Live SHAP Recalculation**: Inside Customer 360, test `Keep / 1-Year / 2-Year` contracts, `Auto-Pay`, `Online Security`, `Tech Support`, and a `5%–30%` discount slider—watching churn probability, 12M CLV, quadrant migration, and **individual SHAP driver bars recalculate live**.
- ⚖️ **Side-by-Side Saved Scenario Comparison**: Pick any two Room-persisted strategy runs (**Run A vs. Run B**) in Settings & History to compare Net Saved, ROI %, Cost, Depth, and the winning delta side by side.
- 📄 **Visual 2-Page Boardroom PDF Report**: Exports an A4 vector-drawn `PdfDocument` featuring **Page 1** (Executive Banner, Hero ROI Card, 2×2 Prioritization Matrix scatter plot, Top SHAP horizontal bar chart) and **Page 2** (ROI Sensitivity Curve with Peak Depth, 4-Quadrant Summary Table, Campaign Tracker & Top 15 VIP Accounts).
- 📈 **Cumulative Gains/Lift, Calibration Reliability & Kaplan–Meier Survival Curves**: Full ML governance suite inside `SHAP & ML` reporting **Top 10% Lift**, **Expected Calibration Error (ECE)**, and **24-month cohort survival curves** by contract type.
- 🗂️ **Interactive CSV Column Mapper**: Upload any custom CRM CSV and map arbitrary headers (`Customer ID`, `Tenure`, `Monthly Spend`, `Contract`, `Payment`, optional `Churn Prob` & `12M CLV`) with live row previews before importing to Room.
- 🧩 **Jetpack Glance Home Screen KPI Widget**: Responsive Material 3 widget showing live **Net Revenue Saved**, **ROI %**, **VIP At-Risk Count**, and **Optimal Depth**—with 1-tap Refresh and deep-link straight into the filtered **VIP At-Risk** queue.
- 🔔 **Smart Retention Alerts (WorkManager)**: Daily high-risk VIP digest notifications with an inline **"Mark Contacted"** quick action that updates the Room Campaign Tracker without opening the app.
- 🌐 **Live FastAPI / DGX Backend REST Connector**: Configure any scoring endpoint (`GET /health`, `POST /score`) via OkHttp with graceful offline fallback.
- ⚡ **R8 Full-Mode Release Optimization & CI v5**: Enabled `isMinifyEnabled = true` and `isShrinkResources = true` (cutting APK size **74%**, from `32 MB` Debug to `8.3 MB` Release) with verified Glance & WorkManager keep rules and GitHub Actions v5 workflows.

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
│   ├── telco_trained_model.json         # 80/20 L2 logistic + MLP fallback weights & holdout metrics
│   └── telco_mlp_churn.tflite           # Real trained 18→16→8→1 MLP FlatBuffer (TFL3)
└── java/com/example/mbaanalysis/
    ├── MbaAnalysisApp.kt                # @HiltAndroidApp + WorkManager retention alert scheduling
    ├── MainActivity.kt                  # @AndroidEntryPoint, adaptive Rail/Bar, deep-links, SAF CSV
    ├── di/AppModule.kt                  # Hilt SingletonComponent (Room, LiteRT, Copilot, OkHttp)
    ├── data/
    │   ├── local/AppDatabase.kt         # Room DB: CampaignAction, AnalysisRun, ImportedDataset
    │   ├── preferences/UserPreferencesRepository.kt  # DataStore: Theme, Widget KPI Cache, Alerts, Backend URL
    │   ├── remote/BackendScoringClient.kt            # OkHttp FastAPI / DGX /health & /score connector
    │   ├── export/ExportManager.kt      # Visual 2-page vector-chart PDF & FileProvider CSV exporter
    │   └── repository/AnalyticsRepository.kt         # Single source of truth + Glance widget sync
    ├── model/AnalyticsModels.kt         # Domain models, counterfactuals, Gains/ECE/Survival, Copilot DTOs
    ├── engine/
    │   ├── LiteRtChurnScorer.kt         # Play Services LiteRT CompiledModel (GPU→CPU fallback, warm-up)
    │   ├── TrainedModelScorer.kt        # Ensemble scorer + exact standardized SHAP + Kotlin MLP fallback
    │   ├── ExecutiveCopilotEngine.kt    # ML Kit GenAI Prompt API (Gemini Nano) + grounded offline fallback
    │   ├── ChurnClvEngine.kt            # Flexible CSV mapper, BG/NBD CLV, ROI, Gains/Lift, ECE & Survival
    │   └── Formatters.kt                # Compact currency, percentage & metric formatters
    ├── widget/
    │   └── ExecutiveKpiWidget.kt        # Jetpack Glance responsive M3 KPI widget + deep-link
    ├── worker/
    │   ├── RetentionAlertWorker.kt      # Daily WorkManager VIP At-Risk digest scheduler
    │   └── RetentionAlertActionReceiver.kt # Inline notification "Mark Contacted" Room action
    └── ui/
        ├── MainViewModel.kt             # @HiltViewModel StateFlow UDF + Copilot, Mapper & Backend sync
        ├── Previews.kt                  # Light, Dark, Tablet Two-Pane, Explainability & Onboarding previews
        ├── theme/Theme.kt               # Light / Dark / System + Android 12+ Material You Dynamic Color
        ├── components/
        │   ├── CommonComponents.kt      # SectionCard, KpiTile, QuadrantBadge
        │   └── Charts.kt                # Matrix, ROI Curve, SHAP, Gains/Lift, Calibration, Survival, Heatmap, ROC/PR
        └── screens/
            ├── OnboardingScreen.kt      # 3-slide HorizontalPager executive walkthrough
            ├── ExecutiveScreen.kt       # Hero ROI, 2x2 Matrix, ROI Curve & Portfolio What-If Simulator
            ├── TargetsScreen.kt         # Campaign Tracker, Multi-Filters & Adaptive Two-Pane Directory
            ├── CustomerDetailSheet.kt   # Customer 360 + 30d Timeline + Counterfactual SHAP + Outreach Drafter
            ├── CopilotSheet.kt          # On-Device Executive AI Copilot Q&A bottom sheet
            ├── CsvColumnMapperSheet.kt  # Interactive CSV header-to-feature mapping dialog
            ├── ExplainabilityScreen.kt  # LiteRT Telemetry, SHAP, Gains/Lift, Calibration, Survival & Ablation
            ├── PipelineLabScreen.kt     # Live custom scoring sandbox & PDF/CSV export hub
            └── SettingsAndExportSheets.kt # Theme, Run A vs B Comparison, Alerts, Backend URL & Export Picker
```

---

## 🛠️ Tech Stack

- **Language & Build**: Kotlin (`2.4.21`), AGP `9.5.3`, KSP `2.3.14`, R8 Full Mode (`minifyEnabled` + `shrinkResources`), `minSdk 26` / `targetSdk 37`
- **On-Device ML & GenAI**: **LiteRT in Google Play services** (`play-services-litert:17.0.0`, `CompiledModel` + XNNPACK CPU/GPU), **ML Kit GenAI Prompt API** (`genai-prompt:1.0.0-beta5` / Gemini Nano)
- **UI & Widgets**: Jetpack Compose (`compose-bom:2026.06.00`), Material 3, Dynamic Color, Edge-to-Edge, Pure Compose `Canvas` animations, **Jetpack Glance** (`1.2.0`)
- **Architecture, Sync & Persistence**: **Hilt** (`2.60.1`), **Room** (`2.8.5`), **DataStore** (`1.3.0`), **WorkManager** (`2.12.0`), **OkHttp** (`5.5.1`)
- **CI/CD**: GitHub Actions v5 (`.github/workflows/android-ci.yml`) verifying JVM unit tests, Compose UI test compilation, Debug APK, and R8-shrunk Release APK

---

## 🚀 Getting Started

### Download Prebuilt APK
Grab the latest installable APK directly from [**GitHub Releases**](https://github.com/neavdak/CLV-Churn-Prevention-Strategy-Android-Executive-App/releases/latest).

### Build from Source
```bash
git clone https://github.com/neavdak/CLV-Churn-Prevention-Strategy-Android-Executive-App.git
cd mbaanalysis
./gradlew :app:assembleDebug :app:assembleRelease
```

---

## 🧪 Testing & Verification

- **JVM Unit Tests** ([`ChurnClvEngineTest.kt`](app/src/test/java/com/example/mbaanalysis/ChurnClvEngineTest.kt) — **13/13 passing**):
  - Loads trained `telco_trained_model.json` & verifies `.tflite` MLP weights (`0.8635` AUC) + L2 Ensemble (`0.8651` AUC) beat baseline (`0.8525`)
  - Verifies counterfactual SHAP recalculation, Gains/Lift monotonicity, Calibration ECE, Kaplan–Meier survival curves, custom CSV column mapping, VIP-only segment What-If filtering, Campaign Tracker lift math, KKBox 30-day heatmap, and custom scenario scoring
- **Instrumented Compose UI Tests** ([`ClvChurnUiTest.kt`](app/src/androidTest/java/com/example/mbaanalysis/ClvChurnUiTest.kt) — **4/4 passing on API 37**):
  - Verifies Onboarding skip flow, Executive Dashboard `Import CSV` action, Explainability LiteRT + SHAP + Gains/Lift rendering, and app context

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:connectedDebugAndroidTest
```

---

<div align="center">
<sub>Built with Jetpack Compose, Material 3, Glance, Hilt, Room, WorkManager, LiteRT & ML Kit GenAI</sub>
</div>
