# AI Interview Agent

A personal AI-powered interview preparation app for Android.

It reads your resume and GitHub projects, runs realistic voice mock interviews based on your own
experience, gives a detailed report after each one, and tracks your weak topics over time.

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
android/       Android app (Kotlin + Jetpack Compose)        — coming in Phase 1
backend/       API + background workers (Python, FastAPI)    — coming in Phase 2
voice-agent/   Real-time voice interviewer (LiveKit Agents)  — coming later
```

## Tech
- **Android:** Kotlin, Jetpack Compose, MVVM, Hilt, Retrofit, Room
- **Backend:** FastAPI, Postgres + pgvector, Redis, background workers
- **Voice:** LiveKit (WebRTC), streaming speech-to-text → LLM → text-to-speech

## Development setup
Requirements: Android Studio (latest stable), Android SDK, Docker Desktop, Python 3.12, Git.

Backend virtual environment (Windows):
```
py -3.12 -m venv backend/.venv
backend\.venv\Scripts\activate
```
