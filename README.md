# Trivio

**An AI interview coach for Android that prepares you from your own resume and code.**

Trivio reads your resume and public GitHub projects, then runs realistic spoken mock interviews.
An AI interviewer asks the questions out loud, listens to your answers and asks follow-ups. After
every interview you get a detailed report. Your scores are tracked topic by topic, so you can see
what you're getting better at and what to practise next.

---

## Contents
1. [Features](#features)
2. [How it works](#how-it-works)
3. [Tech stack](#tech-stack)
4. [Repository layout](#repository-layout)
5. [Requirements](#requirements)
6. [First-time setup (laptop)](#first-time-setup-laptop)
7. [Starting Trivio (every time)](#starting-trivio-every-time)
8. [Running on an Android phone](#running-on-an-android-phone)
9. [Running on the emulator](#running-on-the-emulator)
10. [Demo walkthrough](#demo-walkthrough)
11. [Configuration](#configuration)
12. [AI models and cost](#ai-models-and-cost)
13. [Troubleshooting](#troubleshooting)
14. [Development](#development)
15. [Privacy](#privacy)
16. [Roadmap](#roadmap)

---

## Features

| Feature | What it does |
|---|---|
| **Resume analysis** | Upload a PDF. Skills, projects, experience, education and achievements are pulled out in about 15 seconds. Contact details are deliberately left out. |
| **GitHub analysis** | Enter a GitHub username. Trivio reads up to 6 relevant public repositories (resume projects first, forks skipped) and notes their architecture and key decisions. |
| **Personalised question bank** | 50 questions across 5 interview types, written from your own projects and code: Projects, DSA, System Design, Software Architecture and Behavioral. |
| **Live voice interviews** | The interviewer speaks each question with a natural AI voice, and the caption appears as it is spoken. You answer out loud (live transcript) or by typing. |
| **Rounds per topic** | Each topic offers its own rounds, e.g. DSA: Warm-up (easy), Coding round (medium), Hard round. The level sets how hard the questions are. Interviewers: Senior Engineer, Hiring Manager, HR and Internship Interviewer, each with its own voice. |
| **Hints** | Stuck? Tap **Hint** for one nudge per question (never the answer). The report notes where you used one. |
| **Job match** | Paste a job description and get up to 5 exact edits to your resume (current line → suggested line → why), your fit before and after, and honest gaps. Nothing is invented. |
| **Natural follow-ups** | Up to 5 main questions per interview, each with at most one follow-up, and never more than 10 questions in total. When to follow up depends on the question's difficulty. |
| **Fresh questions** | Later interviews pick questions you haven't been asked yet, with an easy-to-hard mix, until the bank is used up. |
| **Detailed report** | Overall score and verdict, scores by area, strengths, what to improve, and for every question what you missed and a stronger answer. Ready about 30 seconds after the interview. |
| **Progress tracker** | Every topic you're asked about is scored across interviews, with trends. **Practise** jumps straight to your weakest area. |

---

## How it works

```
 Android app (Kotlin, Compose)                 Laptop / server
┌──────────────────────────────┐          ┌──────────────────────────────────────┐
│ Speech-to-text (on phone)    │  HTTP    │ FastAPI API ──── PostgreSQL          │
│ Interview screen, reports,   │ ───────► │     │                                │
│ progress, profile            │          │     └─ Redis queue ── RQ worker      │
│ Plays the interviewer voice  │ ◄─────── │          (resume, GitHub, questions, │
└──────────────────────────────┘  MP3     │           reports)                   │
                                          │ OpenAI: language models + voice      │
                                          └──────────────────────────────────────┘
```

1. **Preparation (background):** your resume and GitHub repositories are analysed and the question bank
   is built by the worker. Nothing here makes you wait during an interview.
2. **Interview (live):** each turn sends your answer to the API. A fast model decides whether to follow
   up or move on (about 0.5s), and the reply is spoken with streamed text-to-speech (about 2s to first sound).
3. **Report (background):** when the interview ends, a stronger model writes the report and the scores
   feed the progress tracker.

---

## Tech stack

| Layer | Technology |
|---|---|
| Android | Kotlin, Jetpack Compose, MVVM, Hilt, Retrofit + kotlinx.serialization, Room, type-safe Navigation |
| Voice | Android `SpeechRecognizer` for your answers; OpenAI `gpt-4o-mini-tts` for the interviewer (phone voice as fallback) |
| Backend | Python 3.12, FastAPI, SQLAlchemy 2 + Alembic, PostgreSQL 17 (pgvector image), Redis 7 + RQ |
| AI | OpenAI by default (`gpt-6.2-sol`, `gpt-6-luna`); Claude supported via `LLM_PROVIDER=claude` |
| Local services | Docker Compose |

---

## Repository layout

```
android/              Android app (open this folder in Android Studio)
  app/src/main/java/com/priyanshu/trivio/
    core/             design system, networking, voice (player + speech listener)
    data/             models and repositories
    feature/          screens: home, setup, interview, report, interviews, progress, profile
backend/              API and background worker
  app/                FastAPI app, interview engine, AI layer, jobs
  alembic/            database migrations
  tests/              pytest suite
scripts/
  dev-start.ps1       starts databases, migrations, API and worker
  dev-connect.ps1     connects phone/emulator to the laptop's API over USB
docker-compose.yml    PostgreSQL (port 5433) and Redis (port 6379)
```

---

## Requirements

| Tool | Notes |
|---|---|
| Windows 10/11 laptop | The scripts are PowerShell. The backend itself is cross-platform. |
| [Android Studio](https://developer.android.com/studio) | With Android SDK platform 37 (Android Studio prompts to install it). |
| [Docker Desktop](https://www.docker.com/products/docker-desktop/) | Runs PostgreSQL and Redis. |
| [Python 3.12](https://www.python.org/downloads/) | For the backend. |
| Git | To clone the repository. |
| OpenAI API key | From [platform.openai.com](https://platform.openai.com) → API keys. A few dollars of credit is plenty for testing. |
| Android phone (Android 8.0+) | Or the Android Studio emulator. A phone is needed to answer by voice. |

---

## First-time setup (laptop)

Do this once. Run the commands in **PowerShell** from the repository folder.

**1. Get the code**
```powershell
git clone https://github.com/priyanshujaiz/Watcher.git
cd Watcher
```

**2. Create the Python environment and install the backend**
```powershell
py -3.12 -m venv backend\.venv
backend\.venv\Scripts\pip install -r backend\requirements.txt
```

**3. Add your API key**
```powershell
copy backend\.env.example backend\.env
notepad backend\.env
```
Set `OPENAI_API_KEY=sk-...` and save. `backend\.env` is git-ignored, so the key is never committed.
Optionally add a `GITHUB_TOKEN` (see [Configuration](#configuration)).

**4. Open the Android project once**
Open Android Studio → **Open** → select the `android` folder. Wait for the Gradle sync to finish and
install anything it asks for (SDK platform 37).

---

## Starting Trivio (every time)

**Step 1: Start Docker Desktop** and wait until it shows *Engine running*.

**Step 2: Start the backend**
```powershell
powershell -ExecutionPolicy Bypass -File scripts\dev-start.ps1
```
This starts PostgreSQL and Redis, updates the database, and opens two windows:
- **API**: http://localhost:8000. Open http://localhost:8000/docs to check it's running.
- **Worker**: processes resumes, GitHub analysis, question banks and reports.

Keep both windows open while you use the app. Close them to stop the backend.

**Step 3: Connect your device and open the app.** Follow the phone or emulator steps below.

> **Quick check:** in the app, open **Profile → Server**. It should say *Connected. AI ready (openai, …)*.

---

## Running on an Android phone

### One-time phone setup
1. **Developer options:** Settings → About phone → tap **Build number** 7 times.
2. **USB debugging:** Settings → System → Developer options → turn on **USB debugging**.
3. **Brand-specific settings** (in Developer options):
   - **OnePlus / OPPO / realme (ColorOS):** turn **off** *Verify apps over USB*, and turn on *Install via USB* if shown.
     Without this, installs fail with `INSTALL_FAILED_VERIFICATION_FAILURE`.
   - **Xiaomi / Redmi / POCO:** turn on *Install via USB* and *USB debugging (Security settings)*.
4. Plug the phone into the laptop with a **data** USB cable and tap **Allow** on the *Allow USB debugging?* prompt
   (tick *Always allow from this computer*).

### Every time
1. Start the backend ([Starting Trivio](#starting-trivio-every-time)).
2. Plug in the phone and connect it to the backend:
   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts\dev-connect.ps1
   ```
   It should print `Connected <device-id> -> laptop:8000`. **Run this again whenever you re-plug the phone.**
3. **First time, or after code changes:** in Android Studio, choose your phone in the device menu at the top
   and press **Run ▶**. Otherwise just open **Trivio** on the phone.
4. When your first interview opens, tap **While using the app** on the microphone prompt.

The phone reaches the laptop through the USB cable, so keep it plugged in while you use Trivio.

### Optional: use Wi-Fi instead of USB
1. Find the laptop's IP address with `ipconfig` (for example `192.168.1.20`).
2. Add this line to `android/local.properties`: `trivio.baseUrl=http://192.168.1.20:8000/`
3. Rebuild and run the app from Android Studio.
4. Allow Python through Windows Firewall on **private** networks when prompted.
5. The phone and laptop must be on the same Wi-Fi network.

---

## Running on the emulator

1. In Android Studio: **Device Manager → Create device** (any Pixel phone, latest system image), then start it.
2. Start the backend, then run `scripts\dev-connect.ps1`.
3. Press **Run ▶** with the emulator selected.

The emulator usually has no working microphone input, so use **Type** to answer there.

---

## Demo walkthrough

About 5 minutes, once the backend is running and the phone is connected:

1. Open Trivio and tap **Get started**.
2. **Profile → Upload resume (PDF).** About 15 seconds later your skills, projects, experience and achievements appear.
3. **Profile → GitHub → Connect** and enter your username. Analysis takes about 15 seconds, then the
   questions are prepared over about 40 seconds (Home shows *Preparing your questions… x of 5*).
4. **Home → Start mock interview.** Pick a topic and an interviewer. The interviewer greets you and asks the
   first question, with the caption appearing as it speaks.
5. Answer out loud (or tap **Type**), then tap **Done**. The interviewer asks a follow-up or moves on.
   Tap **Skip** to interrupt the interviewer, and **End** to finish early.
6. The **report** opens about 30 seconds later: score, areas, strengths, what to improve, and a review of every question.
7. **Progress** shows each topic's score and trend. **Practise** starts an interview in your weakest area.
8. **Job match** (middle tab): paste a job description, tap **Check my resume**, and about 30 seconds later
   you get up to 5 edits with a Copy button for each.

---

## Configuration

All settings live in `backend\.env`, which you created from `backend\.env.example`. Restart the backend after changing it.

| Variable | Default | Purpose |
|---|---|---|
| `LLM_PROVIDER` | `openai` | `openai` or `claude` |
| `OPENAI_API_KEY` | (none) | Required when using OpenAI |
| `OPENAI_MODEL` | `gpt-6.2-sol` | Question bank and reports |
| `OPENAI_LIVE_MODEL` | `gpt-6-luna` | Live interview turns, resume and GitHub analysis |
| `ANTHROPIC_API_KEY` | (none) | Required when `LLM_PROVIDER=claude` |
| `GITHUB_TOKEN` | (none) | Optional. Without it GitHub allows about 2 full analyses per hour. Create a read-only fine-grained token at github.com → Settings → Developer settings. |
| `DATABASE_URL` | `postgresql+psycopg://trivio:trivio@127.0.0.1:5433/trivio` | Matches `docker-compose.yml` |
| `REDIS_URL` | `redis://127.0.0.1:6379/0` | Matches `docker-compose.yml` |

On the Android side, `trivio.baseUrl` in `android/local.properties` changes the server address
(default `http://127.0.0.1:8000/`, which works with `dev-connect.ps1`).

---

## AI models and cost

| Task | Model | Why |
|---|---|---|
| Live interview turns | `gpt-6-luna` (no reasoning) | About 0.5s to respond, keeps the conversation natural |
| Resume and GitHub analysis | `gpt-6-luna` | Fast and accurate for extraction |
| Question bank and reports | `gpt-6.2-sol` | Higher-quality writing and judgement; runs in the background |
| Interviewer voice | `gpt-4o-mini-tts` | Natural voice, streamed so playback starts in about 2s |

A full run (resume, GitHub analysis, question bank, one interview and its report) costs roughly
**$0.10–0.30**. Each additional interview with its report costs a few cents.

---

## Troubleshooting

| Problem | Fix |
|---|---|
| **Profile → Server** says it can't connect | Check the API window is open and http://localhost:8000/docs loads on the laptop. Run `scripts\dev-connect.ps1` again (needed after every re-plug). |
| `No devices found` from `dev-connect.ps1` | Re-plug the cable, unlock the phone and accept *Allow USB debugging*. Make sure the cable supports data. |
| `INSTALL_FAILED_VERIFICATION_FAILURE` | Turn off *Verify apps over USB* in Developer options (ColorOS). |
| The interviewer asks but never hears you | Microphone access is off. Tap **Speak** in the interview to allow it, or Settings → Apps → Trivio → Permissions → Microphone → Allow. |
| "I didn't catch anything yet" | Speak closer to the phone, or tap **Type**. Speech recognition needs the Google app / Speech Services installed. |
| `Docker failed` in `dev-start.ps1` | Start Docker Desktop and wait for *Engine running*. |
| Port 5432 already in use | Already handled: Trivio's database uses port **5433**. |
| GitHub analysis fails with a rate limit | Wait an hour or add a `GITHUB_TOKEN` to `backend\.env`. |
| Questions say "not ready" | Upload a resume first. The question bank takes about 40 seconds after analysis finishes. |
| AI calls fail | Check `OPENAI_API_KEY` in `backend\.env` and that your OpenAI account has credit. |

---

## Development

**Backend tests**
```powershell
cd backend
.venv\Scripts\python -m pytest -q
```
Run them from the `backend` folder. The database and Redis must be running.

**New database migration**
```powershell
cd backend
.venv\Scripts\python -m alembic revision -m "describe change"
.venv\Scripts\python -m alembic upgrade head
```

**API documentation:** http://localhost:8000/docs (interactive, generated by FastAPI).

**Android build from the command line**
```powershell
cd android
.\gradlew.bat :app:assembleDebug
```

---

## Privacy

- Your resume is used only to prepare your interviews. Phone numbers and email addresses are not extracted or stored in the parsed profile.
- Data stays in your local database. The only outside services called are the AI provider (OpenAI or Anthropic) and GitHub's public API.
- API keys live in `backend\.env`, which is excluded from git.
- There is no sign-in yet: the app runs as a single local demo user.

---

## Roadmap

- [x] Resume and GitHub analysis, personalised question bank
- [x] Live voice interviews with personas, follow-ups and live captions
- [x] Detailed reports and a topic-level progress tracker
- [ ] Adaptive question bank that learns from your reports (new questions on weak topics, difficulty that follows your level)
- [x] Job match: resume edits for a job description (without inventing qualifications)
- [x] Rounds per topic with real difficulty levels, and hints during interviews
- [ ] Job openings feed from company career pages
- [ ] Accounts and cloud hosting, so the phone works without the laptop
