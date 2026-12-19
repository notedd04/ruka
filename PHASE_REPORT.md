# AIO v6 Phase & Verification Report

This report strictly separates **what is verified on the JVM / compiler** from **what awaits real Android 8.1 device capture**. No unmeasured numbers are estimated or invented.

## Automated Verification Results (Environment-Verified)

| Check | Result | Notes |
| --- | --- | --- |
| Debug Kotlin Compilation (`compile_applet`) | **PASS** | Compiled cleanly with zero errors |
| `AioV6ProtocolAndStabilityTest` (Robolectric `@Config(sdk = [36])`) | **PASS (11/11)** | Executed via `./gradlew :app:testDebugUnitTest --tests "com.example.AioV6ProtocolAndStabilityTest"` in 22s |
| Signed Release APK (`assembleRelease`) | **PASS (6.5 MB, V2 signed)** | SHA-256 `030b2e7acd33d318cf03397d214b3d52d45a6668e1b99ddf9c94113ce3756921`, exported identically to `safebuilds/aiov5.apk.txt`, `aiov5.apk.txt`, and `apk.txt` |

### Verified Unit Test Cases (11/11 Passed)
1. Secret redaction of cookies, `Bearer` tokens, `Authorization` headers, and API keys (`AioDiagnosticsLogger.redactSecrets`).
2. Bootstrap token extraction (`SNlM0e`, `cfb2h`, `FdrFJe`) from Gemini HTML fixture (`GeminiWebProtocol.extractBootstrapTokens`).
3. Sign-in and consent/region page detection (`GeminiWebProtocol.isSignInOrConsentPage`).
4. Cumulative stream frame delta diffing and remote ID (`c_`, `r_`, `rc_`) extraction across escaped `wrb.fr` payloads.
5. 9-code HTTP & frame error taxonomy (`AUTH_EXPIRED`, `TOKEN_STALE`, `RATE_LIMITED`, `BUSY`, `NETWORK`, `CONSENT_OR_REGION`, `PROTOCOL_CHANGED`, `CAPABILITY_UNAVAILABLE`, `CANCELLED`).
6. Usage snapshot parsing without inventing missing values (`UsageSnapshotParser`).
7. Pollinations HTTP 402 payment block and clear behavior (`PollinationsRequestCoordinator`).
8. Intent classification keeping casual chat, punctuation (`".."`), and artifact inquiries (`"the artifact?"`) out of Build mode (`IntentAndSpeechRouter`).
9. Empty backtick rejection (`"``"`), machine tag stripping, and speech cleaning (`"I put the code in the chat."`).
10. Streaming-safe CommonMark parsing (dividers, GFM tables, unclosed fence staying plain while streaming and closing cleanly).
11. Dusk compiler placeholder rejection, exact JS brace-balance line reporting, unchanged-hash retry block, and local CSS/JS preview bundling.

## Phase-by-Phase Status

| Phase | Scope | Status | Verification Type |
| --- | --- | --- | --- |
| A | Codebase audit & fixes | **Implemented & documented** | Static audit + JVM unit tests (`AUDIT_REPORT.md`) |
| 0 | Protocol codec & diagnostics logger | **Implemented; live capture pending** | Fixture-tested on JVM; real `StreamGenerate` capture awaits Android 8.1 device |
| 1 | Keystore AES-GCM vault & 3-method sign-in | **Implemented; device login pending** | Code compiled; real WebView login on Chrome 101 awaits device |
| 2 | Foreground turn service, request journal, no silent failover | **Implemented** | Code compiled; pause card & 402 block verified on JVM |
| 3–5 | Media streaming proxy (`127.0.0.1` HTTP `206` Range), audio/image cards | **Implemented; live media capture pending** | Awaits live cookie-authenticated media URLs on device |
| 6–7 | Real usage meter polling, capabilities discovery, sync worker | **Implemented; endpoint verification pending** | Parser verified on JVM; live usage page endpoint awaits device capture |
| 8 | Chat integrity, Dusk compiler, dependency fetcher, delete sync | **Implemented & JVM-verified** | Compiler, router, and redaction passed 11/11 tests |
| 9 | Voice speech cleaning & 4-form `FloatingCallTray` | **Implemented; latency benchmark pending** | Speech cleaning verified on JVM; 20-turn latency & barge-in await device |
| 10 | Calm Stone-Indigo design system, grouped Settings, CommonMark renderer | **Implemented; light/dark screenshots pending** | Compiled cleanly; 130% font-scale visual audit awaits real device screenshots |

## Honest Real-Device Capture Checklist (Android 8.1 / WebView Chrome 101)
- [ ] Run **Diagnostics → Raw frame logger (redacted)** during one live Gemini Web Session turn and verify live `StreamGenerate` response shape & usage endpoint.
- [ ] Test **WebView sign-in** across two accounts to confirm zero cookie bleed and fallback to pasted header / manual entry if Google blocks embedded WebView.
- [ ] Verify **background turn survival** by leaving the app for 2 minutes mid-reply and force-stopping once to confirm `RequestJournal` recovery.
- [ ] Capture **light & dark screenshots at 130% font scale** for Settings, Chat, Summary Sheet, and `FloatingCallTray` (Dot / Pill / Peek).
- [ ] Record 20-turn voice first-audio stage timings and confirm barge-in stops speech within ~200 ms.
