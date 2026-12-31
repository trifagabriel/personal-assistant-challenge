# Voice memo sync for Android

Android prototype of a reliable, offline-first audio recording and transcription sync flow. You can record memos without a connection. When there is one, each memo is uploaded, transcribed and updated in the list. The API fails on purpose, and the app is built around that.

## Setup and run

You need Android SDK 37 and JDK 17 or newer. The app runs on Android 8.0 (API 26) and up.

```
./gradlew assembleDebug              # build
./gradlew test                       # 42 JVM tests
./gradlew installDebug               # install on a connected device or emulator
./gradlew connectedDebugAndroidTest  # 5 device tests, removes the app afterwards
```

There are no keys or accounts to set up.

## Architecture

One module with three layers. `ui` and `data` depend on `domain`. `domain` is plain Kotlin with no Android imports.

| Package | What is in it |
|---|---|
| `domain` | State machine, sync engine, retry policy, saving a recording, and the interfaces the other layers implement |
| `data/local` | Room. The single source of truth |
| `data/remote` | Retrofit. Turns HTTP failures into domain errors |
| `data/audio` | MediaRecorder, M4A/AAC |
| `data/connectivity` | Tells the UI when the device is offline |
| `data/sync` | WorkManager. Decides when sync may run, not what it does |
| `ui/memos` | One Compose screen and its ViewModel |

`AppContainer` connects them by hand.

How a memo moves through the app:

1. `MemoRecorder` saves the finished file as a memo, queues it and schedules a sync.
2. WorkManager starts `MemoSyncEngine` when there is a network.
3. The engine reads the saved state, does the work for that state and reports an event.
4. `MemoStateMachine` decides the next state, and Room saves it in the same transaction.
5. The UI observes Room and redraws.

Good places to start reading: `MemoStateMachine.kt`, `MemoSyncEngine.kt` and `MemoSyncEngineTest.kt`.

## State machine

| From | Event | To |
|---|---|---|
| Recorded | Enqueue | Queued |
| Queued | UploadStarted | Uploading |
| Uploading | UploadSucceeded | Processing, with the remote id |
| Uploading | UploadFailed, retryable, attempts left | Queued, one more failed attempt |
| Uploading | UploadFailed, retryable, none left | Failed, can be retried |
| Uploading | UploadFailed, terminal | Failed, final |
| Uploading | Interrupted, found on restart | Queued, attempts unchanged |
| Processing | TranscriptReady | Transcribed |
| Processing | ProcessingFailed, attempts left | Queued, remote id dropped |
| Processing | ProcessingFailed, none left | Failed, can be retried |
| Processing | StatusRejected, terminal error | Failed, final |
| Processing | PollingExhausted | Failed, can be retried, remote id kept |
| Failed, can be retried | UserRetry | Processing if there is a remote id, otherwise Queued |

Everything else is rejected and nothing is saved. States carry their own data, so a memo cannot be Processing without a remote id. One test checks sample states against every event, so an accidental new transition fails the build.

## Failure handling

| API behaviour | Published rate | What the app does |
|---|---|---|
| Upload failure (503) | 20% | Retries with backoff |
| Upload timeout (504) | 15% | Retries with backoff |
| Status timeout (504) | 15% | Stays in Processing and polls again. Never uploads again |
| Processing failure | 15% | Uploads again, within the same attempt limit |
| Slow response, 1 to 3 s | 20% | Fits inside the timeouts |

- **Backoff:** 2, 4, 8 and 16 seconds, capped at 30, with jitter that removes up to half.
- **Attempts:** 5 per memo, shared by upload and processing failures. If the published failures are independent, roughly 2% of memos use all 5 and need a tap on "Try again".
- **What counts as an attempt:** failures, not starts. An upload cut off because the app was killed or WorkManager stopped it costs nothing. If the connection breaks before WorkManager reacts, it counts as a network error and uses one attempt.
- **Error types:** network errors, 5xx, 408 and 429 are retryable. Other 4xx codes and a missing audio file are final.
- **Polling:** every 2 seconds, up to 60 times per run.
- **Timeouts:** a 504 took about 35 seconds to arrive when I measured it. Uploads wait up to 45 seconds to get that real answer. Status calls give up after 10, because repeating them is cheap.
- **Process death:** the remote id is saved before the first poll, so a restarted app continues polling instead of uploading again.

I checked these on an emulator against the real API: recording in airplane mode, killing the app during transcription, losing the network during transcription, rotating and leaving the app while recording, and eight memos in a row.

## Key decisions and tradeoffs

- **Retry logic is in the engine, not in WorkManager.** It is visible and can be tested on virtual time. The cost is that a backoff wait starts again if the app is killed during it.
- **API failures are values, not exceptions.** A 503 is normal here, so the engine has to deal with it. Only cancellation is thrown.
- **Manual dependency injection.** Enough for this size. With more screens and workers I would move to Hilt.
- **Interfaces live in `domain`.** This differs from Now in Android, where the domain layer depends on the data layer. It keeps the core free of Android.
- **Retrofit instead of Ktor.** Familiar and quick to set up. It stays inside `data/remote`, so it can be replaced.
- **Recordings use a temporary file that is renamed when complete.** A half-written file never becomes a memo, but a recording does not reach the list if the app is killed while recording.

## Known gaps

- **Possible duplicates on the server.** After a dropped connection or a 504 the server may already have the file. The API documents no idempotency key. I send the memo's UUID as metadata and as the file name, but the server does not promise to use it. The app always shows one memo.
- **The processing failure status is assumed to be `failed`.** I saw `queued`, `processing` and `completed`, but never a processing failure. An unknown status is logged and polled until the limit.

## Left out because of the timebox

- Playing, renaming and deleting memos. Titles come from the date.
- Recording in the background. Leaving the app stops and saves the memo.
- UI tests and design polish.
- Room schema export and migrations.
- The optional Kotlin Multiplatform module.

## Next steps for production

1. Foreground service, so recording continues in the background.
2. Resumable, chunked upload. WorkManager stops a run after about 10 minutes, and an interrupted upload starts from zero today.
3. Idempotency key agreed with the backend, which closes the duplicate gap.
4. Encryption at rest for audio and transcripts. They are already kept out of device backups.
5. KMP shared module for `domain`, with Ktor and SQLDelight behind the existing interfaces.
6. Push instead of polling, crash reporting and sync metrics.
7. Room schema export with migration tests, R8 and baseline profiles.

## Time invested

About 1 hour and 45 minutes.

## How it was built

Built with an AI coding agent under my direction. I set the architecture and constraints, reviewed every file, and can walk through each decision.
