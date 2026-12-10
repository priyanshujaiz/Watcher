# Trivio

A personal AI-powered interview preparation app for Android.

Trivio reads your resume and GitHub projects, runs realistic voice mock interviews based on your
own experience, gives a detailed report after each one, and tracks your weak topics over time.

## Features (planned)
- Resume and GitHub analysis → personalised interview questions
- Live voice mock interviews (max 10 questions each) with follow-up questions
- Interviewer personas: Senior Engineer, HR, Internship Interviewer
- Categories: DSA, Project-Based, System Design, Software Architecture
- Detailed evaluation report after every interview
- Weakness tracker and targeted practice sessions
- Resume tailoring to a job description (without inventing qualifications)
- Job openings feed from company career pages

## Status
Early development (MVP in progress).

## Repo layout
```
android/            Android app (Kotlin + Jetpack Compose)
backend/            API + background worker (Python 3.12, FastAPI, RQ)
scripts/            Dev helpers (start backend, connect devices)
docker-compose.yml  Local Postgres (pgvector) + Redis
```

## Tech
- **Android:** Kotlin, Jetpack Compose, MVVM, Hilt, Retrofit, Room
- **Backend:** FastAPI, SQLAlchemy + Alembic, Postgres + pgvector, Redis + RQ
- **AI:** OpenAI (gpt-6.2-sol, gpt-6-luna) by default; Claude supported via `LLM_PROVIDER=claude`
- **Voice (later):** LiveKit (WebRTC), streaming speech-to-text → LLM → text-to-speech

---

## Run it locally (Windows)

Requirements: Android Studio, Docker Desktop, Python 3.12, Git.

### 1. One-time backend setup
```powershell
py -3.12 -m venv backend\.venv
backend\.venv\Scripts\pip install -r backend\requirements.txt
copy backend\.env.example backend\.env      # then put your API key in backend\.env
```
`backend\.env` is git-ignored. Set `OPENAI_API_KEY=sk-...` there (or `LLM_PROVIDER=claude` + `ANTHROPIC_API_KEY`).

### 2. Start the backend (every time)
With Docker Desktop running:
```powershell
powershell -ExecutionPolicy Bypass -File scripts\dev-start.ps1
```
This starts Postgres + Redis, applies migrations and opens two windows: the API
(http://localhost:8000/docs) and the background worker.

### 3. Connect your phone or emulator
```powershell
powershell -ExecutionPolicy Bypass -File scripts\dev-connect.ps1
```
The app talks to `http://127.0.0.1:8000`; this script tunnels that port from each connected device
to the laptop over USB (`adb reverse`). Run it again after you re-plug the phone or restart the emulator.

### 4. Run the app
Open `android/` in Android Studio, pick your device at the top, press **Run** ▶.
Check **Profile → Server**: it should say *Connected. AI ready (...)*.

---

## Running on a real Android phone

1. **Turn on Developer options:** Settings → About phone → tap *Build number* 7 times.
2. **Turn on USB debugging:** Settings → System → Developer options → *USB debugging*.
3. **OnePlus / OPPO / realme (ColorOS):** in Developer options turn off *Verify apps over USB*
   (and turn on *Install via USB* if your phone shows it). Without this, installs fail with
   `INSTALL_FAILED_VERIFICATION_FAILURE`.
4. **Xiaomi (MIUI/HyperOS):** turn on *Install via USB* and *USB debugging (Security settings)*.
5. Plug the phone in with a data USB cable and tap **Allow** on the "Allow USB debugging?" prompt.
6. Check it's visible: `adb devices` should list it as `device`.
7. Run `scripts\dev-connect.ps1`, then press **Run** in Android Studio with the phone selected.
8. When the first interview opens, tap **While using the app** on the microphone prompt. If you
   denied it, tap **Speak** in the interview: Trivio asks again or opens its settings page
   (Permissions → Microphone → Allow).

**Wi-Fi instead of USB (optional):** add `trivio.baseUrl=http://<laptop-ip>:8000/` to
`android/local.properties` (find the IP with `ipconfig`), rebuild, and allow Python through the
Windows firewall on private networks. Phone and laptop must be on the same Wi-Fi.

---

## Demo walkthrough (about 5 minutes)

1. Start the backend (`scripts\dev-start.ps1`), connect the phone (`scripts\dev-connect.ps1`), open Trivio.
2. **Get started** → **Profile** → **Upload resume (PDF)**: about 15s later your skills, projects,
   experience and achievements appear.
3. **GitHub → Connect** → your username: about 15s to analyse your repos, then the question bank fills
   in over about 40s (Home shows "Preparing your questions… x of 5").
4. **Home → Start mock interview** → pick a topic and an interviewer → the orb speaks the first question.
   Answer out loud (or tap **Type**), tap **Done**. The interviewer follows up or moves on, at most 10 questions.
5. Tap **End** any time, or finish all questions → the **report** is written in about 30s: score, areas,
   strengths, what to improve, and each question with what you missed and a stronger answer.
6. **Progress** tracks every topic across interviews; **Practise** jumps to your weakest area.

Costs per full run with OpenAI (resume + GitHub + bank + one interview + report): roughly $0.10–0.30.
