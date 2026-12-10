# Trivio

**An AI interview coach for Android, built from your own resume, code and goals.**

Trivio reads your resume and your public GitHub projects. It then runs spoken mock interviews in
which an AI interviewer asks about *your* work, follows up like a real interviewer and writes a
detailed report. Around the interviews it helps you prepare in other ways too:

- a daily quest that sends you exploring your own codebase
- a job-description checker that suggests honest resume edits
- an open-source tracker that alerts you to new issues in Google Summer of Code organisations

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
10. [Using the app](#using-the-app)
11. [Configuration](#configuration)
12. [AI models, speed and cost](#ai-models-speed-and-cost)
13. [API overview](#api-overview)
14. [Troubleshooting](#troubleshooting)
15. [Development](#development)
16. [Privacy](#privacy)
17. [Roadmap](#roadmap)

---

## Features

### Preparation
| Feature | What it does |
|---|---|
| **Resume analysis** | Upload a PDF. About 15 seconds later Trivio has your skills, projects, experience, education and achievements. Contact details are deliberately left out. |
| **GitHub analysis** | Enter a username. Trivio reads up to 6 relevant public repositories (resume projects first, forks skipped) and notes how each is built and why. |
| **Personalised question bank** | 60 questions across 6 interview modes, written from your own projects and code. One question asks one thing; easy, medium and hard are mixed. |

### Mock interviews
| Feature | What it does |
|---|---|
| **6 modes** | Projects, DSA, System Design, Architecture, Behavioral and **What-If**: live incident drills on your own projects, such as "the database goes down" or "traffic jumps 100×". |
| **Rounds with real levels** | Each mode offers its own rounds, e.g. DSA: *Warm-up* (easy), *Coding round*, *Hard round*. The level changes which questions you get. |
| **Interviewers** | Senior Engineer, Hiring Manager, HR, Internship Interviewer and On-call Lead. Each has its own style and natural voice. |
| **Voice conversation** | The interviewer speaks, and captions appear in step with the voice. You answer out loud (live two-line transcript) or by typing. Replies start in under a second. |
| **Natural follow-ups** | Up to 5 main questions, at most one follow-up each, never more than 10 in total. Repeat interviews use fresh questions. |
| **Hints** | Tap **Hint** for one nudge per question, never the answer. The report notes where you used one. |
| **Detailed report** | Overall score and verdict, scores by area, strengths, what to improve, and for each question what you missed plus a stronger answer. |
| **Progress tracker** | Every topic is scored across interviews, with trends. **Practise** starts a round in your weakest area. |

### Beyond interviews
| Feature | What it does |
|---|---|
| **Daily code quest** | Each day, a quest in one of your own repositories, e.g. *"Trace a chat request from the API to the first streamed event"*. You explain the implementation and Trivio grades it against the real code, then shows how it actually works. Completed days build a **streak** shown on Home. |
| **Job match** | Paste a job description and get up to 5 exact resume edits (current line → suggested line → why), your fit before and after, matched and missing skills, and honest gaps. Nothing is invented. |
| **Open source (GSoC)** | Browse this year's Google Summer of Code organisations, follow the ones you like, and see a feed of their new issues (with a *good first issue* filter). **Your phone notifies you when a new issue opens.** Each issue gets an AI brief: what it asks, where to look in the code, first steps, and a comment you could post. |

---

## How it works

```
 Android app (Kotlin, Compose)                    Laptop / server (Python)
┌───────────────────────────────┐   HTTP    ┌────────────────────────────────────────┐
│ Speech-to-text on the phone   │ ────────► │ FastAPI API ─────── PostgreSQL         │
│ Interview, reports, progress, │           │     │                                  │
│ job match, quests, open source│ ◄──────── │     └─ Redis queue ── RQ worker        │
│ ExoPlayer plays the AI voice  │   MP3     │          resume, GitHub, questions,    │
│ WorkManager: issue alerts     │           │          reports, job match, quests    │
└───────────────────────────────┘           │ OpenAI (language + voice) · GitHub ·   │
                                            │ GSoC organisation list                 │
                                            └────────────────────────────────────────┘
```

- **Background work** (resume, GitHub, question bank, reports, job match, quests) runs in the worker.
  The app polls until it's ready, so nothing blocks the screen.
- **A live interview turn:** your answer goes to the API. A fast model picks a short spoken
  acknowledgement first, and that acknowledgement is already recorded, so it plays at once.
  Meanwhile the model decides on a follow-up or the next question, which is voiced and streamed
  straight after it.
- **Voice caching:** greetings, questions, acknowledgements and closing lines are recorded once
  and cached on disk.
- **Open source alerts:** every 15 minutes, and shortly after the app opens, the phone asks the
  server for new issues in the organisations you follow, and posts a notification for each new one.

---

## Tech stack

| Layer | Technology |
|---|---|
| Android | Kotlin, Jetpack Compose, Material 3, MVVM, Hilt, Retrofit + kotlinx.serialization, Navigation (type-safe), Media3 ExoPlayer, Coil, WorkManager |
| Voice | Android `SpeechRecognizer` (on-device where available) for your answers; OpenAI `gpt-4o-mini-tts` for the interviewer |
| Backend | Python 3.12, FastAPI, SQLAlchemy 2 + Alembic, PostgreSQL 17 (pgvector image), Redis 7 + RQ |
| AI | OpenAI by default (`gpt-6.2-sol`, `gpt-6-luna`); Claude supported via `LLM_PROVIDER=claude` |
| Data sources | GitHub REST API, Google Summer of Code public organisation list |
| Local services | Docker Compose |

---

## Repository layout

```
android/                  Android app (open this folder in Android Studio)
  app/src/main/java/com/priyanshu/trivio/
    core/                 design system, networking, voice, notifications
    data/                 models and repositories
    feature/              home, setup, interview, report, interviews, progress, profile,
                          match (job match), quest (daily quest), opensource
backend/                  API and background worker
  app/                    FastAPI app, interview engine, AI layer, jobs
  alembic/                database migrations
  tests/                  pytest suite
scripts/
  dev-start.ps1           starts databases, migrations, API and worker
  dev-connect.ps1         connects phone/emulator to the laptop's API over USB
docker-compose.yml        PostgreSQL (port 5433) and Redis (port 6379)
```

---

## Requirements

| Tool | Notes |
|---|---|
| Windows 10/11 laptop | The scripts are PowerShell. The backend itself runs anywhere. |
| [Android Studio](https://developer.android.com/studio) | With Android SDK platform 37 (it offers to install it). |
| [Docker Desktop](https://www.docker.com/products/docker-desktop/) | Runs PostgreSQL and Redis. |
| [Python 3.12](https://www.python.org/downloads/) | For the backend. |
| Git | To clone the repository. |
| OpenAI API key | [platform.openai.com](https://platform.openai.com) → API keys. A few dollars of credit is plenty. |
| GitHub token (recommended) | Read-only, public repos. Raises GitHub's limit from 60 to 5,000 requests per hour (see [Configuration](#configuration)). |
| Android phone (Android 8.0+) | Or the emulator. A phone is needed to answer by voice and to get notifications. |

---

## First-time setup (laptop)

Run these in **PowerShell** from the repository folder. You only need to do this once.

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

**3. Add your keys**
```powershell
copy backend\.env.example backend\.env
notepad backend\.env
```
Set `OPENAI_API_KEY=sk-...`, and preferably `GITHUB_TOKEN=...`, then save.
`backend\.env` is git-ignored, so keys are never committed.

**4. Open the Android project once**
In Android Studio, choose **Open** → the `android` folder. Wait for Gradle to sync, and install
anything it asks for.

---

## Starting Trivio (every time)

1. **Plug in your phone** (or start the emulator).
2. **Run one command:**
   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts\dev-start.ps1
   ```
   It starts Docker Desktop if needed (waiting for it), starts PostgreSQL and Redis, applies migrations,
   and opens two windows: the **API** (http://localhost:8000/docs) and the **worker**. Keep both open.
   It also connects a plugged-in phone or emulator.
3. **Open Trivio** on the phone. **Profile → Server** should say *Connected. AI ready (openai, …)*.

## Stopping Trivio (frees all memory)

```powershell
powershell -ExecutionPolicy Bypass -File scripts\dev-stop.ps1
```
This stops the API and worker, the containers (your data is kept), the Gradle and Kotlin build daemons
(they hold several GB of RAM after an Android build), adb, Docker Desktop and its WSL virtual machine.
- Add `-KeepDocker` to leave Docker Desktop running.
- Add `-ShutdownWsl` to also stop your other WSL distros.

---

## Running on an Android phone

### One-time phone setup
1. **Developer options:** Settings → About phone → tap **Build number** 7 times.
2. **USB debugging:** Settings → System → Developer options → turn on **USB debugging**.
3. **Brand-specific** (also in Developer options):
   - **OnePlus / OPPO / realme (ColorOS):** turn **off** *Verify apps over USB*, and turn on *Install via USB* if shown.
   - **Xiaomi / Redmi / POCO:** turn on *Install via USB* and *USB debugging (Security settings)*.
4. Connect with a **data** USB cable and tap **Allow** on *Allow USB debugging?* (tick *Always allow*).

### Every time
1. Start the backend.
2. Plug in the phone and run:
   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts\dev-connect.ps1
   ```
   It prints `Connected <device> -> laptop:8000`. **Run it again after re-plugging the phone.**
3. **First time, or after code changes:** in Android Studio, pick the phone at the top and press **Run ▶**.
   Otherwise just open **Trivio**.
4. Allow the **microphone** when your first interview opens, and **notifications** when you first
   follow an organisation.

The phone reaches the laptop through the cable, so keep it connected while you use Trivio.

### Optional: Wi-Fi instead of USB
Add `trivio.baseUrl=http://<laptop-ip>:8000/` to `android/local.properties` (find the IP with `ipconfig`),
rebuild, and allow Python through Windows Firewall on **private** networks. Both devices must be on the
same Wi-Fi network.

---

## Running on the emulator

1. In Android Studio, open **Device Manager → Create device** (any Pixel), then start it.
2. Start the backend, then run `scripts\dev-connect.ps1`.
3. Press **Run ▶** with the emulator selected.

The emulator usually has no working microphone, so answer by typing (**Type**).

---

## Using the app

| Where | What to do |
|---|---|
| **Profile** | **Upload resume (PDF)** and connect **GitHub**. Your question bank (60 questions) is ready about a minute later. |
| **Home** | Readiness score and stats, **Start mock interview**, **Today's quest** (with your streak), and **Open source**. |
| **Start mock interview** | Pick a mode, swipe to a round (level + interviewer), tap **Start**. Speak, then tap **Done**. **Skip** cuts the interviewer short, **Hint** gives a nudge, **Type** switches to typing, and **End** finishes early. |
| **Report** | Opens about 20–30 seconds after the interview. |
| **Progress** | Topic scores and trends; **Practise** starts your weakest area. |
| **Job match** (middle tab) | Paste a job description, then tap **Check my resume**. Use **Copy** on each edit. |
| **Today's quest** | Read the task, open the repository, explain the implementation, then **Submit**. A new quest arrives each day. |
| **Open source** | **Browse organisations**, then **Follow**. Tap an issue for its brief and the comment to post. |

---

## Configuration

All settings live in `backend\.env` (copied from `backend\.env.example`). Restart the backend after
changing it.

| Variable | Default | Purpose |
|---|---|---|
| `LLM_PROVIDER` | `openai` | `openai` or `claude` |
| `OPENAI_API_KEY` | (none) | Required for OpenAI (also used for the interviewer voice) |
| `OPENAI_MODEL` | `gpt-6.2-sol` | Question bank, reports, job match, quests |
| `OPENAI_LIVE_MODEL` | `gpt-6-luna` | Live interview turns, hints, resume and GitHub analysis, issue briefs |
| `ANTHROPIC_API_KEY` | (none) | Required when `LLM_PROVIDER=claude` |
| `GITHUB_TOKEN` | (none) | Recommended. Without it GitHub allows 60 requests per hour, which is enough for about 2 analyses or a few issue checks. Create a read-only fine-grained token at github.com → Settings → Developer settings. |
| `DATABASE_URL` | `postgresql+psycopg://trivio:trivio@127.0.0.1:5433/trivio` | Matches `docker-compose.yml` |
| `REDIS_URL` | `redis://127.0.0.1:6379/0` | Matches `docker-compose.yml` |

On Android, `trivio.baseUrl` in `android/local.properties` changes the server address. The default,
`http://127.0.0.1:8000/`, works with `dev-connect.ps1`.

---

## AI models, speed and cost

| Task | Model | Typical time |
|---|---|---|
| Interviewer replies after you tap Done | `gpt-6-luna` + pre-recorded acknowledgement | voice starts in **~0.6–1 s** |
| First sentence of an interview | cached voice | **~0.7 s** |
| Hint | `gpt-6-luna` | ~2 s |
| Resume analysis | `gpt-6-luna` | ~15 s |
| GitHub analysis / question bank | `gpt-6-luna` / `gpt-6.2-sol` | ~15 s / ~45 s |
| Report | `gpt-6.2-sol` | ~20–30 s |
| Job match | `gpt-6.2-sol` | ~25 s |
| Daily quest (prepare / grade) | `gpt-6-luna` + `gpt-6.2-sol` | ~30 s / ~10 s |
| Issue brief | `gpt-6-luna` | ~5 s |
| Interviewer voice | `gpt-4o-mini-tts` | streamed |

A full first run costs roughly **$0.10–0.30**: resume, GitHub, question bank, one interview and
its report. After that, each interview, job match or quest costs a few cents. Recorded voice
clips are reused, so repeat interviews cost less.

---

## API overview

Interactive documentation: **http://localhost:8000/docs**

| Area | Endpoints |
|---|---|
| Profile | `GET /profile`, `POST /resume`, `POST/DELETE /github`, `GET /question-bank` |
| Interviews | `POST /interviews`, `POST /interviews/{id}/answer`, `POST /interviews/{id}/hint`, `POST /interviews/{id}/end`, `GET /interviews/{id}/turns/{n}/audio`, `GET /interviews`, `GET /interviews/{id}` |
| Progress | `GET /progress` |
| Job match | `POST /matches`, `GET /matches`, `GET/DELETE /matches/{id}` |
| Daily quest | `GET /quests/today`, `POST /quests/today/another`, `GET /quests/{id}`, `POST /quests/{id}/answer`, `GET /quests` |
| Open source | `GET /opensource/orgs`, `POST/DELETE /opensource/follow`, `GET /opensource/feed`, `POST /opensource/check`, `POST /opensource/seen`, `POST /opensource/issues/{id}/brief` |
| Health | `GET /health` |

---

## Troubleshooting

| Problem | Fix |
|---|---|
| **Profile → Server** can't connect | Check that the API window is open and http://localhost:8000/docs loads. Run `scripts\dev-connect.ps1` again. |
| `No devices found` | Re-plug the cable, unlock the phone and accept *Allow USB debugging*. Use a data cable. |
| `INSTALL_FAILED_VERIFICATION_FAILURE` | Turn off *Verify apps over USB* (ColorOS). |
| The interviewer can't hear you | Microphone access is off. Tap **Speak** in the interview, or go to Settings → Apps → Trivio → Permissions → Microphone. |
| "I didn't catch anything yet" | Speak closer to the phone, or tap **Type**. The Google app / Speech Services must be installed. |
| No issue notifications | Allow notifications (Settings → Apps → Trivio → Notifications). Keep the phone connected to the laptop. Checks run every 15 minutes. |
| GitHub analysis, quests or open source show a GitHub limit error | Add a `GITHUB_TOKEN` to `backend\.env`, or wait an hour. |
| Today's quest says to connect GitHub | Connect GitHub in Profile; quests come from your repositories. |
| `Docker failed` in `dev-start.ps1` | Start Docker Desktop and wait for *Engine running*. |
| AI calls fail | Check `OPENAI_API_KEY` and your OpenAI credit. |

---

## Development

```powershell
# Backend tests (from the backend folder; database and Redis running)
cd backend; .venv\Scripts\python -m pytest -q

# New database migration
.venv\Scripts\python -m alembic revision -m "describe change"
.venv\Scripts\python -m alembic upgrade head

# Android build from the command line
cd android; .\gradlew.bat :app:assembleDebug
```

The API reloads when code changes. **Restart the worker window** after changing job code.

---

## Privacy

- Your resume is used only to prepare your interviews, job matches and quests. Phone numbers and
  email addresses are not stored in the parsed profile.
- Data stays in your local database. Outside services called: the AI provider (OpenAI or
  Anthropic), GitHub's public API, and the public Google Summer of Code organisation list.
- API keys live in `backend\.env`, which is excluded from git.
- There is no sign-in yet: the app runs as a single local user.

---

## Roadmap

- [x] Resume and GitHub analysis, personalised question bank (6 modes)
- [x] Voice interviews with rounds, levels, personas, hints and live captions
- [x] Reports and topic-level progress tracking
- [x] Job match: resume edits for a job description
- [x] Daily codebase quests with streaks
- [x] GSoC open-source tracker with notifications and issue briefs
- [ ] Adaptive question bank that writes new questions for weak topics
- [ ] Accounts and cloud hosting, so the phone works without the laptop
- [ ] Push notifications from the server (instead of periodic checks)
