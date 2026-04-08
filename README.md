# AI-Powered API Testing 🔐

> **A Burp Suite extension that records two user journeys, builds a persistent pentest memory store, and uses OpenAI GPT-4o to automatically generate and execute BOLA/IDOR authorization test cases.**

[![Build](https://github.com/zalakamal08/AI-powered-API-Testing/actions/workflows/build.yml/badge.svg)](https://github.com/zalakamal08/AI-powered-API-Testing/actions)
[![Java 17](https://img.shields.io/badge/Java-17-orange)](https://openjdk.org/projects/jdk/17/)
[![Burp Suite](https://img.shields.io/badge/Burp%20Suite-Montoya%20API-red)](https://portswigger.net/burp)

---

## ✨ What It Does

This extension turns Burp Suite into an AI-powered authorization testing machine:

1. **Record** — Browse the app as User 1 (e.g., a regular user). Stop. Browse as User 2 (another user). Stop.
2. **Memory** — The extension extracts and stores all discovered API endpoints, auth tokens, user IDs, and resource IDs into a **persistent pentest memory** (`pentest_memory.json`) — like a real pentester's notes that survive across sessions.
3. **Analyze** — Click "Analyze & Generate Tests". The extension sends the enriched memory context to **OpenAI GPT-4o**, which maps ownership (User 1 owns IDs X, User 2 owns IDs Y), identifies endpoint combinations where cross-user access is possible, and generates test cases.
4. **Execute** — Every generated test case (e.g., "User 1 token + User 2 resource ID") is automatically replayed via Burp's HTTP engine. Results appear in real-time.
5. **Report** — Export a professional Markdown pentest report with CRITICAL findings highlighted.

### Vulnerabilities Tested

| Type | Description |
|---|---|
| **BOLA** | Broken Object Level Authorization |
| **IDOR** | Insecure Direct Object Reference |
| **HORIZONTAL_PRIV_ESC** | User A accessing User B's resources |
| **VERTICAL_PRIV_ESC** | Non-admin accessing admin endpoints |
| **UNAUTH** | Unauthenticated access to protected endpoints |

---

## 📦 Installation

### Option A: Download Pre-built JAR
1. Go to [Releases](https://github.com/zalakamal08/AI-powered-API-Testing/releases/latest)
2. Download `ai-api-testing-1.0.jar`
3. Open Burp Suite → **Extensions** → **Installed** → **Add**
4. Set **Extension type**: Java → Browse to the JAR → **Next**
5. The **"AI API Testing"** tab appears in Burp's top navigation

### Option B: Build from Source
```bash
git clone https://github.com/zalakamal08/AI-powered-API-Testing.git
cd AI-powered-API-Testing
mvn clean package -DskipTests
# Output: target/ai-api-testing-1.0.jar
```
Requires: **JDK 17+** and **Maven 3.8+**

---

## ⚙️ Configuration

### Step 1: Enter Your OpenAI API Key

In the **AI API Testing** tab, enter your OpenAI API key in the **API Key** field.

The key is stored **system-wide** (not per Burp project) at:
- **Windows**: `%APPDATA%\ai-api-testing\config.json`
- **Linux/macOS**: `~/.config/ai-api-testing/config.json`

You only need to enter it once.

### Step 2: Configure Burp Scope

The extension **only captures in-scope requests** to avoid noise. Before recording:
1. In Burp, go to **Target** → **Scope**
2. Add your target URL (e.g., `https://api.example.com`)

> **Tip**: The more precise your scope, the cleaner the AI context and the better the test cases.

---

## 🚀 Step-by-Step Usage Guide

### 1. Set scope in Burp
Target → Scope → Add your API host.

### 2. Record User 1
- Log in as **User 1** in your browser (with Burp proxy active)
- Click **"▶ Record User 1"** in the extension tab
- Browse the application as User 1: view your profile, your orders, your documents
- Click **"⏹ Stop Recording User 1"**
- The extension shows: `✓ N requests captured`

### 3. Record User 2
- Log in as a **different user** (User 2) — same or different browser/session
- Click **"▶ Record User 2"**
- Browse the same features
- Click **"⏹ Stop Recording User 2"**

> After each recording stops, the session is **merged into Pentest Memory** automatically. The 🧠 **Pentest Memory** tree on the right updates in real time.

### 4. Analyze & Generate Tests
- Click **"🔍 Analyze & Generate Tests"**
- The extension sends your accumulated memory context (endpoints, tokens, IDs) to **GPT-4o**
- Wait ~15-30 seconds for the AI analysis
- Test cases populate the results table as **⋯ PENDING** and immediately begin executing

### 5. Review Results
| Verdict | Meaning |
|---|---|
| 🚨 **CRITICAL** | Confirmed vulnerability — expected 403, got 200 |
| ❌ FAIL | Status mismatch — investigate manually |
| ✅ PASS | Correctly denied — no vulnerability |

Double-click any row to see full request headers and body.

### 6. Export Report
Click **"📄 Export Report"** to save a structured Markdown report to your machine.

---

## 🧠 Pentest Memory System

Unlike typical tools that forget context between sessions, this extension maintains a **persistent knowledge base**:

```
%APPDATA%\ai-api-testing\
├── config.json            ← API key and preferences
└── pentest_memory.json    ← Accumulated API intelligence
```

The memory stores (and accumulates across sessions):
- ✅ All discovered API endpoint templates
- ✅ Auth tokens for each user (most recent)
- ✅ User identifiers (numeric IDs, UUIDs)
- ✅ Resource ownership maps
- ✅ Full test history (to avoid duplicate tests in future runs)

Each new session **merges into** existing memory. The AI receives:
- The full endpoint surface map
- Who owns which IDs
- What's already been tested (to avoid repeats)
- What's new in this session

Use **"🗑 Clear Memory"** to start fresh for a new engagement.

---

## 🏗️ Architecture

```
Browser (User 1/2)
    ↓ HTTPS through Burp
SessionRecorder [in-scope filter]
    ↓ CapturedRequest objects
MetadataExtractor
    ↓ SessionMetadata (tokens, IDs, endpoints)
MemoryManager ←→ pentest_memory.json
    ↓ buildAiContext() — compact JSON
AiAnalysisClient → OpenAI GPT-4o
    ↓ List<TestCase> JSON
TestExecutor → Burp HTTP engine
    ↓ Verdict (PASS / FAIL / CRITICAL)
ResultsTable + MemoryPanel + LogPanel
    ↓
ReportExporter → Markdown report
```

---

## 🤝 Contributing

Pull requests are welcome! Built on the same foundation as [Postman2Burp](https://github.com/zalakamal08/Postman2burp).

---

## 📄 License

Open-source. See LICENSE for details.
