package com.example.engine

/**
 * Infrastructure templates committed into the user's private `aio-workspace` repository.
 * Provides a bootstrapped devcontainer runner daemon (port 8765), Claude-style autonomous engineering
 * harness with Playwright headless verification, and a GitHub Actions fallback workflow so tasks
 * finish and verify even when the phone is locked or powered off.
 */
object WorkspaceTemplates {

    const val WORKSPACE_REPO_NAME = "aio-workspace"

    val DEVCONTAINER_JSON = """
{
  "name": "AIO Autonomous Cloud Studio",
  "image": "mcr.microsoft.com/devcontainers/python:1-3.12-bookworm",
  "features": {
    "ghcr.io/devcontainers/features/node:1": {
      "version": "22"
    }
  },
  "forwardPorts": [8765],
  "portsAttributes": {
    "8765": {
      "label": "AIO Autonomous Runner",
      "onAutoForward": "silent"
    }
  },
  "postCreateCommand": "pip install --no-cache-dir -r agent_runner/requirements.txt && python3 -m playwright install chromium --with-deps || python3 -m playwright install chromium",
  "postStartCommand": "nohup uvicorn agent_runner.server:app --host 0.0.0.0 --port 8765 >/tmp/aio-runner.log 2>&1 &",
  "remoteUser": "vscode"
}
""".trimStart()

    val REQUIREMENTS_TXT = """
fastapi>=0.115.0
uvicorn>=0.32.0
httpx>=0.27.0
pydantic>=2.9.0
playwright>=1.48.0
""".trimStart()

    val GITIGNORE = """
__pycache__/
*.pyc
.pytest_cache/
node_modules/
.env
*.tmp
""".trimStart()

    val README_MD = """
# AIO Private Cloud Workspace

Private autonomous workspace managed by **AIO Mobile**.

- `agent_runner/`: FastAPI Codespace daemon + autonomous engineering & verification harness.
- `.github/workflows/aio-autonomous-task.yml`: Resilient fallback runner triggered automatically if Codespace sleeps or your phone turns off.
- `tasks/<task_id>/`: Durable reasoning checkpoints (`reasoning.md`), delta JSON state (`state.json`), Playwright verification captures (`screenshots/`), and verified outputs (`dist/`).

Provider API keys are never stored in Git files; they are encrypted client-side using LibSodium sealed boxes into GitHub Codespaces & Actions Secrets.
""".trimStart()

    val WORKFLOW_YML = """
name: AIO Autonomous Task Runner

on:
  workflow_dispatch:
    inputs:
      task_id:
        description: "AIO Task ID inside tasks/<task_id>"
        required: true
        type: string
      resume_from_repo:
        description: "Resume from committed reasoning.md / state.json checkpoint"
        required: false
        default: "true"
        type: string

permissions:
  contents: write

jobs:
  run_autonomous_task:
    runs-on: ubuntu-latest
    timeout-minutes: 25
    env:
      OPENROUTER_API_KEY: ${'$'}{{ secrets.OPENROUTER_API_KEY }}
      GEMINI_API_KEY: ${'$'}{{ secrets.GEMINI_API_KEY }}
      ANTHROPIC_API_KEY: ${'$'}{{ secrets.ANTHROPIC_API_KEY }}
      OPENAI_API_KEY: ${'$'}{{ secrets.OPENAI_API_KEY }}
      GROQ_API_KEY: ${'$'}{{ secrets.GROQ_API_KEY }}
      DEEPSEEK_API_KEY: ${'$'}{{ secrets.DEEPSEEK_API_KEY }}
      CEREBRAS_API_KEY: ${'$'}{{ secrets.CEREBRAS_API_KEY }}
      XAI_API_KEY: ${'$'}{{ secrets.XAI_API_KEY }}
      GITHUB_WORKSPACE_PAT: ${'$'}{{ github.token }}
      AIO_RUNNER_MODE: "GITHUB_ACTIONS"
    steps:
      - name: Checkout aio-workspace
        uses: actions/checkout@v4
        with:
          fetch-depth: 1

      - name: Set up Python 3.12
        uses: actions/setup-python@v5
        with:
          python-version: "3.12"
          cache: "pip"
          cache-dependency-path: "agent_runner/requirements.txt"

      - name: Set up Node 22
        uses: actions/setup-node@v4
        with:
          node-version: "22"

      - name: Install agent runner and Playwright Chromium
        run: |
          python3 -m pip install --no-cache-dir -r agent_runner/requirements.txt
          python3 -m playwright install chromium

      - name: Execute autonomous task & verify outputs
        run: |
          python3 -m agent_runner.autonomous_worker --task-id "${'$'}{{ inputs.task_id }}"

      - name: Commit durable state, reasoning trace, screenshots & dist
        run: |
          git config user.name "AIO Cloud Runner"
          git config user.email "aio-runner@users.noreply.github.com"
          git pull --rebase origin main || true
          git add tasks/${'$'}{{ inputs.task_id }}
          if ! git diff --cached --quiet; then
            git commit -m "aio-task(${'$'}{{ inputs.task_id }}): autonomous checkpoint"
            git push origin main
          fi
""".trimStart()

    val ANDROID_BUILD_WORKFLOW_YML = """
name: AIO Dusk Android APK Build

on:
  workflow_dispatch:

permissions:
  contents: read

jobs:
  build_android_apk:
    runs-on: ubuntu-latest
    timeout-minutes: 25
    steps:
      - name: Checkout repository
        uses: actions/checkout@v4

      - name: Set up JDK 17
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: "17"

      - name: Set up Android SDK
        uses: android-actions/setup-android@v3

      - name: Set up Gradle
        uses: gradle/actions/setup-gradle@v4

      - name: Build Debug APK & Run Unit Tests
        run: |
          if [ -f ./gradlew ]; then
            chmod +x ./gradlew
            ./gradlew assembleDebug testDebugUnitTest --no-daemon --stacktrace
          else
            gradle assembleDebug testDebugUnitTest --no-daemon --stacktrace
          fi

      - name: Upload Built APK Artifact
        uses: actions/upload-artifact@v4
        with:
          name: dusk-android-debug-apk
          path: app/build/outputs/apk/debug/*.apk
          if-no-files-found: error
""".trimStart()

    val AUTONOMOUS_WORKER_PY = """
import argparse
import functools
import http.server
import json
import os
import re
import socketserver
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple


ROOT = Path(__file__).resolve().parent.parent


def utc_now() -> str:
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def read_json(path: Path, default: Any) -> Any:
    try:
        if path.exists():
            return json.loads(path.read_text(encoding="utf-8"))
    except Exception:
        pass
    return default


def write_json(path: Path, data: Any) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False), encoding="utf-8")


class StateJournal:
    def __init__(self, task_dir: Path, task_id: str, runner_mode: str):
        self.task_dir = task_dir
        self.task_id = task_id
        self.state_path = task_dir / "state.json"
        self.reasoning_path = task_dir / "reasoning.md"
        existing = read_json(self.state_path, {})
        self.state: Dict[str, Any] = {
            "taskId": task_id,
            "seq": int(existing.get("seq", 1)),
            "phase": existing.get("phase", "PLANNING"),
            "runnerMode": runner_mode,
            "reasoningSummary": existing.get("reasoningSummary", "Initializing autonomous environment..."),
            "steps": existing.get("steps", []),
            "activity": existing.get("activity", []),
            "screenshots": existing.get("screenshots", []),
            "verification": existing.get("verification", {
                "passed": False,
                "syntaxOk": False,
                "consoleErrors": [],
                "overlapIssues": [],
                "nonBlankCanvas": False,
                "summary": ""
            }),
            "artifactPath": existing.get("artifactPath", ""),
            "error": ""
        }
        if not self.reasoning_path.exists():
            self.reasoning_path.write_text(f"# AIO Autonomous Trace ({task_id})\n\n", encoding="utf-8")

    def append_reasoning(self, heading: str, body: str) -> None:
        with self.reasoning_path.open("a", encoding="utf-8") as f:
            f.write(f"## {heading} ({utc_now()})\n\n{body.strip()}\n\n")

    def commit_git_checkpoint(self, message: str) -> None:
        try:
            subprocess.run(["git", "add", str(self.task_dir)], cwd=ROOT, check=False, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            diff = subprocess.run(["git", "diff", "--cached", "--quiet"], cwd=ROOT)
            if diff.returncode != 0:
                subprocess.run(["git", "commit", "-m", message], cwd=ROOT, check=False, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                subprocess.run(["git", "pull", "--rebase", "--autostash", "origin", "HEAD"], cwd=ROOT, check=False, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                subprocess.run(["git", "push", "origin", "HEAD"], cwd=ROOT, check=False, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        except Exception:
            pass

    def advance(
        self,
        phase: Optional[str] = None,
        reasoning_summary: Optional[str] = None,
        steps: Optional[List[Dict[str, str]]] = None,
        activity_kind: Optional[str] = None,
        activity_summary: Optional[str] = None,
        artifact_path: Optional[str] = None,
        verification: Optional[Dict[str, Any]] = None,
        screenshots: Optional[List[str]] = None,
        error: Optional[str] = None,
        push_git: bool = False,
    ) -> None:
        self.state["seq"] = int(self.state.get("seq", 0)) + 1
        if phase:
            self.state["phase"] = phase
        if reasoning_summary:
            self.state["reasoningSummary"] = reasoning_summary
        if steps is not None:
            self.state["steps"] = steps
        if activity_summary:
            act = self.state.get("activity", [])
            act.append({
                "seq": self.state["seq"],
                "ts": utc_now(),
                "kind": activity_kind or "tool",
                "summary": activity_summary[:180],
            })
            self.state["activity"] = act[-24:]
        if artifact_path is not None:
            self.state["artifactPath"] = artifact_path
        if verification is not None:
            self.state["verification"] = verification
        if screenshots is not None:
            self.state["screenshots"] = screenshots
        if error is not None:
            self.state["error"] = error
        write_json(self.state_path, self.state)
        if push_git:
            self.commit_git_checkpoint(f"aio-task({self.task_id}): {self.state['phase']} seq={self.state['seq']}")


def _http_post_json(url: str, headers: Dict[str, str], payload: Dict[str, Any], timeout: int = 120) -> Dict[str, Any]:
    encoded = json.dumps(payload).encode("utf-8")
    last_exc: Optional[Exception] = None
    for attempt in range(3):
        req = urllib.request.Request(
            url,
            data=encoded,
            headers={**headers, "Content-Type": "application/json", "User-Agent": "AIO-Cloud-Runner/1.1"},
            method="POST",
        )
        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except urllib.error.HTTPError as err:
            last_exc = err
            if err.code in (429, 500, 502, 503, 504) and attempt < 2:
                time.sleep(1.5 * (2 ** attempt))
                continue
            raise
        except Exception as exc:
            last_exc = exc
            if attempt < 2:
                time.sleep(1.0 * (attempt + 1))
                continue
            raise
    if last_exc:
        raise last_exc
    raise RuntimeError("HTTP POST failed")


def _resolve_provider_chain(preferred_provider: str, preferred_model: str) -> List[Tuple[str, str, str]]:
    candidates: List[Tuple[str, str, str]] = []
    env_map = {
        "openrouter": ("OPENROUTER_API_KEY", preferred_model if "/" in preferred_model else "google/gemini-3.8-flash"),
        "gemini": ("GEMINI_API_KEY", preferred_model if preferred_model.startswith("gemini-") else "gemini-4-hydrogen"),
        "anthropic": ("ANTHROPIC_API_KEY", "claude-sonnet-4-20250514"),
        "openai": ("OPENAI_API_KEY", "gpt-4.1-mini"),
        "deepseek": ("DEEPSEEK_API_KEY", "deepseek-chat"),
        "groq": ("GROQ_API_KEY", "llama-3.3-70b-versatile"),
        "cerebras": ("CEREBRAS_API_KEY", "qwen-3-coder-480b"),
        "xai": ("XAI_API_KEY", "grok-3-mini"),
    }
    order = [preferred_provider.lower()] + [k for k in env_map.keys() if k != preferred_provider.lower()]
    for pid in order:
        if pid not in env_map:
            continue
        env_var, model = env_map[pid]
        key = os.environ.get(env_var, "").strip()
        if key:
            candidates.append((pid, key, model))
    return candidates


def call_llm(messages: List[Dict[str, str]], preferred_provider: str, preferred_model: str) -> str:
    chain = _resolve_provider_chain(preferred_provider, preferred_model)
    if not chain:
        raise RuntimeError("No provider API keys synced to Codespace/Actions Secrets. Sync keys in AIO Settings > Compute.")
    errors: List[str] = []
    for pid, api_key, model in chain:
        try:
            if pid == "gemini":
                contents = []
                system_parts = []
                for m in messages:
                    if m["role"] == "system":
                        system_parts.append({"text": m["content"]})
                    else:
                        role = "model" if m["role"] == "assistant" else "user"
                        contents.append({"role": role, "parts": [{"text": m["content"]}]})
                body: Dict[str, Any] = {"contents": contents, "generationConfig": {"temperature": 0.25}}
                if system_parts:
                    body["systemInstruction"] = {"parts": system_parts}
                data = _http_post_json(
                    f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent?key={api_key}",
                    {},
                    body,
                )
                parts = data.get("candidates", [{}])[0].get("content", {}).get("parts", [])
                text = "".join(p.get("text", "") for p in parts if not p.get("thought"))
                if text.strip():
                    return text
            elif pid == "anthropic":
                sys_txt = "\n\n".join(m["content"] for m in messages if m["role"] == "system")
                chat_msgs = [m for m in messages if m["role"] != "system"]
                data = _http_post_json(
                    "https://api.anthropic.com/v1/messages",
                    {"x-api-key": api_key, "anthropic-version": "2023-06-01"},
                    {"model": model, "max_tokens": 16384, "system": sys_txt, "messages": chat_msgs},
                )
                text = "".join(b.get("text", "") for b in data.get("content", []) if b.get("type") == "text")
                if text.strip():
                    return text
            else:
                endpoints = {
                    "openrouter": "https://openrouter.ai/api/v1/chat/completions",
                    "openai": "https://api.openai.com/v1/chat/completions",
                    "deepseek": "https://api.deepseek.com/chat/completions",
                    "groq": "https://api.groq.com/openai/v1/chat/completions",
                    "cerebras": "https://api.cerebras.ai/v1/chat/completions",
                    "xai": "https://api.x.ai/v1/chat/completions",
                }
                data = _http_post_json(
                    endpoints[pid],
                    {"Authorization": f"Bearer {api_key}"},
                    {"model": model, "messages": messages, "temperature": 0.25},
                )
                text = data.get("choices", [{}])[0].get("message", {}).get("content", "")
                if text.strip():
                    return text
        except Exception as exc:
            errors.append(f"{pid}: {exc}")
    raise RuntimeError("All synced cloud LLM providers failed -> " + "; ".join(errors))


def _extract_json_payload(raw: str) -> Dict[str, Any]:
    cleaned = raw.strip()
    fence = re.search(r"```(?:json)?\s*(\{[\s\S]*?\})\s*```", cleaned)
    if fence:
        cleaned = fence.group(1).strip()
    start = cleaned.find("{")
    end = cleaned.rfind("}")
    if start >= 0 and end > start:
        cleaned = cleaned[start:end + 1]
    return json.loads(cleaned)


def _check_js_syntax_and_safety(html: str) -> Tuple[bool, List[str]]:
    errors: List[str] = []
    if re.search(r"import\s+[^;]*from\s+['\"]three['\"]", html):
        errors.append("Bare module import 'three' is invalid without CDN/importmap.")
    scripts = re.findall(r"<script(?![^>]*src=)[^>]*>([\s\S]*?)</script>", html, flags=re.IGNORECASE)
    node_bin = subprocess.run(["which", "node"], capture_output=True, text=True).stdout.strip()
    if node_bin:
        for idx, js in enumerate(scripts):
            tmp = Path(f"/tmp/aio_check_{os.getpid()}_{idx}.js")
            tmp.write_text(js, encoding="utf-8")
            proc = subprocess.run([node_bin, "--check", str(tmp)], capture_output=True, text=True)
            tmp.unlink(missing_ok=True)
            if proc.returncode != 0:
                errors.append(f"JS syntax error in script#{idx + 1}: {proc.stderr.strip()[:260]}")
    return len(errors) == 0, errors


def run_playwright_audit(dist_dir: Path, entry_rel: str, screenshots_dir: Path) -> Tuple[Dict[str, Any], List[str]]:
    screenshots_dir.mkdir(parents=True, exist_ok=True)
    html_path = dist_dir / entry_rel
    html_text = html_path.read_text(encoding="utf-8", errors="ignore")
    syntax_ok, syntax_errors = _check_js_syntax_and_safety(html_text)
    console_errors: List[str] = list(syntax_errors)
    overlap_issues: List[str] = []
    non_blank = False
    shot_paths: List[str] = []

    try:
        from playwright.sync_api import sync_playwright
    except Exception as exc:
        return ({
            "passed": syntax_ok and len(console_errors) == 0,
            "syntaxOk": syntax_ok,
            "consoleErrors": console_errors,
            "overlapIssues": [],
            "nonBlankCanvas": syntax_ok,
            "summary": f"Syntax verified ({'OK' if syntax_ok else 'FAIL'}); Playwright unavailable: {exc}",
        }, [])

    handler = functools.partial(http.server.SimpleHTTPRequestHandler, directory=str(dist_dir))
    class QuietTCPServer(socketserver.TCPServer):
        allow_reuse_address = True
        def log_message(self, format, *args):
            pass

    with QuietTCPServer(("127.0.0.1", 0), handler) as httpd:
        port = httpd.server_address[1]
        thread = threading.Thread(target=httpd.serve_forever, daemon=True)
        thread.start()
        try:
            with sync_playwright() as p:
                browser = p.chromium.launch(headless=True, args=["--use-gl=angle", "--use-angle=swiftshader"])
                page = browser.new_page(viewport={"width": 412, "height": 915}, device_scale_factor=2)
                page.on("pageerror", lambda err: console_errors.append(f"pageerror: {err}"))
                page.on("console", lambda msg: console_errors.append(f"console.{msg.type}: {msg.text}") if msg.type == "error" else None)
                page.goto(f"http://127.0.0.1:{port}/{entry_rel}", wait_until="domcontentloaded", timeout=20000)
                page.wait_for_timeout(1400)

                shot1 = screenshots_dir / "frame_01_boot.png"
                page.screenshot(path=str(shot1))
                shot_paths.append(str(shot1.relative_to(dist_dir.parent)))

                audit = page.evaluate('''() => {
                    const textEls = Array.from(document.querySelectorAll('h1,h2,h3,p,button,a,span,.hud,.title,.btn'))
                        .filter(el => {
                            const r = el.getBoundingClientRect();
                            const st = getComputedStyle(el);
                            return r.width > 4 && r.height > 4 && st.visibility !== 'hidden' && st.display !== 'none';
                        });
                    const overlaps = [];
                    for (let i = 0; i < Math.min(textEls.length, 45); i++) {
                        for (let j = i + 1; j < Math.min(textEls.length, 45); j++) {
                            if (textEls[i].contains(textEls[j]) || textEls[j].contains(textEls[i])) continue;
                            const a = textEls[i].getBoundingClientRect();
                            const b = textEls[j].getBoundingClientRect();
                            const ix = Math.max(0, Math.min(a.right, b.right) - Math.max(a.left, b.left));
                            const iy = Math.max(0, Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top));
                            if (ix > 10 && iy > 10) {
                                overlaps.push(textEls[i].tagName + "('" + textEls[i].innerText.slice(0, 20) + "') overlaps " + textEls[j].tagName + "('" + textEls[j].innerText.slice(0, 20) + "')");
                            }
                        }
                    }
                    const canvases = Array.from(document.querySelectorAll('canvas'));
                    const canvasArea = canvases.reduce((s, c) => s + c.width * c.height, 0);
                    const overflowX = document.documentElement.scrollWidth > window.innerWidth + 4;
                    return { overlaps: overlaps.slice(0, 6), canvasCount: canvases.length, canvasArea, overflowX, bodyLen: (document.body?.innerText || '').length };
                }''')
                overlap_issues.extend(audit.get("overlaps", []))
                if audit.get("overflowX"):
                    overlap_issues.append("Horizontal viewport overflow detected at 412px mobile width.")
                non_blank = (audit.get("canvasArea", 0) > 1000) or (audit.get("bodyLen", 0) > 40)

                # Interact with primary Start/Play button if present and capture active frame
                try:
                    btn = page.locator("button, [role='button']").first
                    if btn.count() > 0 and btn.is_visible():
                        btn.click(timeout=1500)
                        page.wait_for_timeout(700)
                except Exception:
                    pass
                shot2 = screenshots_dir / "frame_02_active.png"
                page.screenshot(path=str(shot2))
                shot_paths.append(str(shot2.relative_to(dist_dir.parent)))
                browser.close()
        finally:
            httpd.shutdown()

    passed = syntax_ok and len(console_errors) == 0 and len(overlap_issues) == 0 and non_blank
    summary = (
        f"Playwright {'PASSED' if passed else 'FAILED'}: "
        f"syntax={'OK' if syntax_ok else 'ERR'}, "
        f"consoleErrors={len(console_errors)}, overlaps={len(overlap_issues)}, nonBlank={non_blank}"
    )
    return ({
        "passed": passed,
        "syntaxOk": syntax_ok,
        "consoleErrors": console_errors[:10],
        "overlapIssues": overlap_issues[:10],
        "nonBlankCanvas": non_blank,
        "summary": summary,
    }, shot_paths)


def run_task(task_id: str, runner_mode: str) -> int:
    task_dir = ROOT / "tasks" / task_id
    spec = read_json(task_dir / "spec.json", {})
    if not spec:
        raise FileNotFoundError(f"Missing spec.json for task {task_id}")

    journal = StateJournal(task_dir, task_id, runner_mode)
    prompt = spec.get("prompt", "")
    target_type = spec.get("targetType", "web_app")
    title = spec.get("title", "AIO Cloud Build")
    provider_id = spec.get("providerId", "openrouter")
    model_id = spec.get("modelId", "")

    steps = [
        {"id": "plan", "title": "Plan architecture & verify constraints", "status": "in_progress"},
        {"id": "build", "title": "Generate complete runnable source", "status": "pending"},
        {"id": "verify", "title": "Run real syntax & headless playtest", "status": "pending"},
        {"id": "deliver", "title": "Publish verified artifact & screenshots", "status": "pending"},
    ]
    journal.advance(
        phase="PLANNING",
        reasoning_summary=f"Designing complete architecture for '{title}' ({target_type})...",
        steps=steps,
        activity_kind="tool",
        activity_summary="Loaded spec.json and initialized journal",
        push_git=True,
    )

    dist_dir = task_dir / "dist"
    dist_dir.mkdir(parents=True, exist_ok=True)
    screenshots_dir = task_dir / "screenshots"

    is_python = target_type in ("python_ml", "transformer", "experiment")
    sys_prompt = (
        "You are AIO Autonomous Cloud Engineer executing inside a Linux container with Node 22, Python 3.12, and Playwright Chromium.\n"
        "Return ONLY valid JSON: {\"reasoningSummary\":\"...\", \"entryFile\":\"index.html|main.py\", \"files\":{\"filename\":\"content\"}}.\n"
        "CRITICAL REQUIREMENTS:\n"
        "- Zero placeholders, zero mock stubs, zero emojis in UI (use inline SVG icons instead).\n"
        "- For Web / 3D / Game HTML builds: bundle a single complete self-contained dist/index.html. "
        "NEVER use bare `import * as THREE from 'three'` without an importmap or CDN ES/UMD bundle; use https://cdn.jsdelivr.net/npm/three@0.170.0/build/three.min.js or complete inline ES module URLs with canvas fallback.\n"
        "- Respect mobile safe-area inset: top HUD >= max(16px, env(safe-area-inset-top)), responsive touch controls, zero overlapping text/buttons.\n"
        "- For Python / AI Transformer / ML experiments: write complete runnable PyTorch/NumPy/Python code in main.py with deterministic test assertions and metrics printed cleanly."
    )

    messages: List[Dict[str, str]] = [
        {"role": "system", "content": sys_prompt},
        {"role": "user", "content": f"Title: {title}\nTarget Type: {target_type}\nPrompt:\n{prompt}"},
    ]

    entry_file = "main.py" if is_python else "index.html"
    last_ver: Dict[str, Any] = {}
    shot_paths: List[str] = []

    for attempt in range(1, 4):
        steps[0]["status"] = "done"
        steps[1]["status"] = "in_progress"
        journal.advance(
            phase="BUILDING" if attempt == 1 else "REPAIRING",
            reasoning_summary=f"Generating & refining build (pass {attempt}/3)...",
            steps=steps,
            activity_kind="build",
            activity_summary=f"Invoking cloud LLM build pass {attempt}/3",
        )
        raw_reply = call_llm(messages, provider_id, model_id)
        parsed = _extract_json_payload(raw_reply)
        entry_file = parsed.get("entryFile", entry_file)
        files = parsed.get("files", {})
        if not files and "html" in parsed:
            files = {entry_file: parsed["html"]}
        for rel, content in files.items():
            safe_rel = Path(rel).name if ".." in rel else rel.lstrip("/")
            out_path = dist_dir / safe_rel
            out_path.parent.mkdir(parents=True, exist_ok=True)
            out_path.write_text(str(content), encoding="utf-8")

        journal.append_reasoning(f"Build Pass {attempt}", parsed.get("reasoningSummary", "Generated project files."))

        steps[1]["status"] = "done"
        steps[2]["status"] = "in_progress"
        journal.advance(
            phase="PLAYTESTING",
            reasoning_summary=f"Executing headless verification harness (pass {attempt}/3)...",
            steps=steps,
            activity_kind="verify",
            activity_summary=f"Running {'Python py_compile + test' if is_python else 'Node syntax + Playwright headless Chromium'}",
        )

        if is_python:
            py_path = dist_dir / entry_file
            compile_proc = subprocess.run([sys.executable, "-m", "py_compile", str(py_path)], capture_output=True, text=True)
            run_proc = subprocess.run([sys.executable, str(py_path)], cwd=dist_dir, capture_output=True, text=True, timeout=60) if compile_proc.returncode == 0 else None
            errs = []
            if compile_proc.returncode != 0:
                errs.append(compile_proc.stderr.strip()[:400])
            if run_proc and run_proc.returncode != 0:
                errs.append(run_proc.stderr.strip()[:400])
            passed = len(errs) == 0
            last_ver = {
                "passed": passed,
                "syntaxOk": compile_proc.returncode == 0,
                "consoleErrors": errs,
                "overlapIssues": [],
                "nonBlankCanvas": True,
                "summary": (run_proc.stdout.strip()[:300] if passed and run_proc else "; ".join(errs)),
            }
        else:
            last_ver, shot_paths = run_playwright_audit(dist_dir, entry_file, screenshots_dir)

        if last_ver.get("passed"):
            break

        feedback = json.dumps(last_ver, indent=2)
        journal.append_reasoning(f"Verification Failure (Pass {attempt})", feedback)
        messages.append({"role": "assistant", "content": raw_reply})
        messages.append({
            "role": "user",
            "content": f"Verification failed with these real errors/overlaps:\n{feedback}\nFix ALL issues and output the complete corrected JSON."
        })

    steps[2]["status"] = "done" if last_ver.get("passed") else "failed"
    steps[3]["status"] = "done" if last_ver.get("passed") else "failed"
    rel_artifact = f"tasks/{task_id}/dist/{entry_file}"
    rel_shots = [f"tasks/{task_id}/{p}" for p in shot_paths]
    final_phase = "VERIFIED" if last_ver.get("passed") else "FAILED"
    journal.advance(
        phase=final_phase,
        reasoning_summary=last_ver.get("summary", "Verification finished."),
        steps=steps,
        activity_kind="verify",
        activity_summary=last_ver.get("summary", final_phase),
        artifact_path=rel_artifact,
        verification=last_ver,
        screenshots=rel_shots,
        error="" if last_ver.get("passed") else "; ".join(last_ver.get("consoleErrors", []) + last_ver.get("overlapIssues", [])),
        push_git=True,
    )
    return 0 if last_ver.get("passed") else 1


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--task-id", required=True)
    args = parser.parse_args()
    mode = os.environ.get("AIO_RUNNER_MODE", "CODESPACE_DAEMON")
    sys.exit(run_task(args.task_id, mode))


if __name__ == "__main__":
    main()
""".trimStart()

    val SERVER_PY = """
import hmac
import json
import os
import re
import subprocess
import sys
import threading
from pathlib import Path
from typing import Any, Dict, Optional

from fastapi import Depends, FastAPI, Header, HTTPException, Query, Response
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from pydantic import BaseModel

from .autonomous_worker import ROOT, read_json, run_task, write_json

app = FastAPI(title="AIO Autonomous Codespace Runner", version="1.2.0")
app.add_middleware(CORSMiddleware, allow_origins=["*"], allow_methods=["*"], allow_headers=["*"])

_security = HTTPBearer(auto_error=False)
_EXPECTED_TOKEN = os.environ.get("AIO_DAEMON_TOKEN", "").strip()
_TASK_ID_PATTERN = re.compile(r"[A-Za-z0-9._-]{1,80}")


def require_daemon_auth(
    creds: Optional[HTTPAuthorizationCredentials] = Depends(_security),
) -> None:
    if not _EXPECTED_TOKEN:
        raise HTTPException(status_code=503, detail="AIO_DAEMON_TOKEN not configured on daemon")
    if creds is None or creds.scheme.lower() != "bearer":
        raise HTTPException(status_code=401, detail="Missing bearer token")
    ok = hmac.compare_digest(
        creds.credentials.encode("utf-8"),
        _EXPECTED_TOKEN.encode("utf-8"),
    )
    if not ok:
        raise HTTPException(status_code=401, detail="Invalid bearer token")


def _validate_task_id(task_id: str) -> str:
    clean = task_id.strip()
    if not _TASK_ID_PATTERN.fullmatch(clean) or ".." in clean:
        raise HTTPException(status_code=400, detail="Invalid task_id")
    return clean


class TaskLaunchRequest(BaseModel):
    taskId: str
    title: str
    prompt: str
    targetType: str = "web_app"
    providerId: str = "openrouter"
    modelId: str = ""


class BridgeRunRequest(BaseModel):
    task: str = "shell"
    payload: str = ""
    cwd: str = ""


class FileWriteRequest(BaseModel):
    path: str
    content: str


def _safe_workspace_path(rel_path: str) -> Path:
    candidate = (ROOT / rel_path.strip().lstrip("/")).resolve()
    root_resolved = ROOT.resolve()
    if candidate != root_resolved and root_resolved not in candidate.parents:
        raise HTTPException(status_code=400, detail="Path escapes workspace root")
    return candidate


@app.get("/health")
def health() -> Dict[str, Any]:
    return {"status": "ok", "runtime": "codespace_daemon"}


@app.get("/status", dependencies=[Depends(require_daemon_auth)])
def status() -> Dict[str, Any]:
    tasks_dir = ROOT / "tasks"
    active_tasks = []
    if tasks_dir.exists():
        for st_file in sorted(tasks_dir.glob("*/state.json"))[-10:]:
            data = read_json(st_file, {})
            if data:
                active_tasks.append({
                    "taskId": data.get("taskId", st_file.parent.name),
                    "phase": data.get("phase", "UNKNOWN"),
                    "seq": data.get("seq", 0),
                })
    return {
        "status": "ok",
        "runtime": "codespace_daemon",
        "workspace": str(ROOT),
        "python": sys.version.split()[0],
        "tasks": active_tasks,
    }


@app.get("/files/read", dependencies=[Depends(require_daemon_auth)])
def read_workspace_file(path: str = Query(...)) -> Dict[str, Any]:
    target = _safe_workspace_path(path)
    if not target.exists() or not target.is_file():
        raise HTTPException(status_code=404, detail="File not found")
    return {"path": str(target.relative_to(ROOT)), "content": target.read_text(encoding="utf-8", errors="ignore")[:32000]}


@app.post("/files/write", dependencies=[Depends(require_daemon_auth)])
def write_workspace_file(req: FileWriteRequest) -> Dict[str, Any]:
    target = _safe_workspace_path(req.path)
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(req.content, encoding="utf-8")
    return {"ok": True, "path": str(target.relative_to(ROOT)), "bytes": len(req.content.encode("utf-8"))}


@app.post("/run", dependencies=[Depends(require_daemon_auth)])
def run_command(req: BridgeRunRequest) -> Dict[str, Any]:
    target_cwd = _safe_workspace_path(req.cwd) if req.cwd.strip() else ROOT
    cmd = [sys.executable, "-c", req.payload] if req.task.strip().lower() == "python" else ["bash", "-lc", req.payload]
    proc = subprocess.run(cmd, cwd=target_cwd, capture_output=True, text=True, timeout=180)
    combined = ((proc.stdout or "") + ("\n" + proc.stderr if proc.stderr else "")).strip()
    return {
        "ok": proc.returncode == 0,
        "returncode": proc.returncode,
        "output": combined[:8000] if combined else f"Exited with code {proc.returncode}"
    }


@app.post("/tasks", dependencies=[Depends(require_daemon_auth)])
def start_task(req: TaskLaunchRequest) -> Dict[str, Any]:
    safe_task_id = _validate_task_id(req.taskId)
    task_dir = ROOT / "tasks" / safe_task_id
    write_json(task_dir / "spec.json", req.model_dump())
    state_path = task_dir / "state.json"
    if not state_path.exists():
        write_json(state_path, {
            "taskId": safe_task_id,
            "seq": 1,
            "phase": "QUEUED",
            "runnerMode": "CODESPACE_DAEMON",
            "reasoningSummary": "Task queued in warm Codespace daemon...",
            "steps": [],
            "activity": [],
            "screenshots": [],
            "verification": {"passed": False, "syntaxOk": False, "consoleErrors": [], "overlapIssues": [], "nonBlankCanvas": False, "summary": ""},
            "artifactPath": "",
            "error": "",
        })
    threading.Thread(target=run_task, args=(safe_task_id, "CODESPACE_DAEMON"), daemon=True).start()
    return {"accepted": True, "taskId": safe_task_id, "runnerMode": "CODESPACE_DAEMON"}


@app.get("/tasks/{task_id}/delta", dependencies=[Depends(require_daemon_auth)])
def get_delta(
    task_id: str,
    sinceSeq: int = Query(default=0),
    if_none_match: Optional[str] = Header(default=None),
) -> Any:
    safe_task_id = _validate_task_id(task_id)
    state_path = ROOT / "tasks" / safe_task_id / "state.json"
    state = read_json(state_path, None)
    if state is None:
        raise HTTPException(status_code=404, detail="Task not found")
    seq = int(state.get("seq", 0))
    etag = f'"{safe_task_id}-{seq}"'
    if (if_none_match and if_none_match.strip() == etag) or seq <= sinceSeq:
        return Response(status_code=304, headers={"ETag": etag})
    return Response(
        content=json.dumps(state),
        media_type="application/json",
        headers={"ETag": etag},
    )


@app.get("/tasks/{task_id}/screenshot/{name}", dependencies=[Depends(require_daemon_auth)])
def get_screenshot(task_id: str, name: str) -> FileResponse:
    safe_task_id = _validate_task_id(task_id)
    safe_name = Path(name).name
    path = ROOT / "tasks" / safe_task_id / "screenshots" / safe_name
    if not path.exists():
        raise HTTPException(status_code=404, detail="Screenshot not found")
    return FileResponse(path, media_type="image/png")


@app.get("/tasks/{task_id}/artifact", dependencies=[Depends(require_daemon_auth)])
def get_artifact(task_id: str, name: str = Query(default="")) -> FileResponse:
    safe_task_id = _validate_task_id(task_id)
    dist_dir = ROOT / "tasks" / safe_task_id / "dist"
    target = (dist_dir / Path(name).name) if name else next(dist_dir.glob("*"), None)
    if not target or not target.exists():
        raise HTTPException(status_code=404, detail="Artifact not found")
    return FileResponse(target)
""".trimStart()
}
