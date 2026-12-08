# Jocb — Hilla + Spring Boot Clipboard & Image Manager

## Project Overview
Jocb is a modern full-stack example built with Java Spring Boot (backend), Vaadin Hilla (type-safe API generator), and React (frontend). All uploaded images and text are kept in memory only (not persisted to disk or database): everything will be lost if the server restarts. This makes it suitable for temporary file storage, cross-device clipboard use, or as a practical end-to-end demo project. The app supports light/dark themes and multiple languages.

[wiki for snapshot](https://github.com/LaplusIjns/jocb/wiki)
---

## Features
- 🖼️ Drag & drop or paste images for upload, instant thumbnail preview, and large image dialog
- 📋 Quickly paste, manage, save, and organize multiple text blocks — instant sync, copy, and delete supported
- 🌒 Built-in light / dark theme toggle
- 🌏 Multilingual structure; switch UI language on the fly (currently English/Zh-TW by default)
- 🧩 End-to-end Spring Boot + Vaadin Hilla with automatic TypeScript type sync between backend and frontend

---

## Getting Started
1. **Quick Start (Requires JDK 25)**
   - Run using the built-in Spring Boot plugin (with live reload):
     ```bash
     ./mvnw spring-boot:run    # Mac/Linux
     mvnw spring-boot:run      # Windows
     ```
   Once running, open your browser to [http://localhost:8080](http://localhost:8080)

2. **Build for Production**
   - Windows:
     ```bash
     mvnw clean package -Dvaadin.force.production.build=true
     ```
   - Mac/Linux:
     ```bash
     ./mvnw clean package -Dvaadin.force.production.build=true
     ```
   When complete, run:
   ```bash
   java -jar target/jocb-1.0-SNAPSHOT.jar
   ```

3. **Import to IDE**
   - Import as a Maven project using IntelliJ IDEA, Eclipse, or VSCode.

---

## Project Structure
```
├─ src
│  ├─ main
│  │  ├─ java/com/github/laplusijns     // Spring Boot source, entry Application.java
│  │  ├─ frontend                        // React UI, routes, i18n
│  │  │  ├─ index.html, themes, views
│  │  │  ├─ @layout.tsx, @index.tsx, textClip.tsx (main UI components)
│  │  └─ resources                       // Configs, i18n, static assets
│  └─ test                               // Tests
├─ package.json, pom.xml                 // Project dependency & config
├─ vite.config.ts                        // Frontend build config
└─ README.md / README-en.md
```

---

## Feature Highlights
### 1. Image Upload
- Select, drag, or paste images; shows preview with click-to-enlarge dialog.
- Images are uploaded via backend API (endpoint demo; extend as needed).

### 2. Text Clipboard Manager
- Directly paste multiple text blocks, with copy/delete/clear-all options.
- Instantly synced, one-click copy for single or all items.

### 3. Theme & Language Switch
- Sidebar toggle for light/dark mode
- Dynamically switch languages, setting saved to localStorage

### 4. Settings Page (Hot Config)

Open **Settings** (`/settings`) from the sidebar to inspect and change every runtime-editable setting. Pressing **Save and apply** takes effect **immediately — no restart or redeploy**.

Each expiry strategy has its own card with "time to live + unit + max size":

| Section | Settings |
| --- | --- |
| Text clipboard expiry | `jocb.text-timeout.value` / `.unit` / `.max-size` |
| Max text length | `jocb.max-text-length` |
| Image expiry | `jocb.image-timeout.value` / `.unit` / `.max-size` |
| Temp file expiry | `jocb.temp-file-timeout.value` / `.unit` / `.max-size` |
| Thumbnails | `jocb.enable-thumbnail`, `jocb.size-thumbnail` |
| Upload limit | `jocb.max-upload-size` |
| AI OCR | `jocb.ocr.timeout-seconds`, `jocb.ocr.max-retries` (**restart required**, see below) |

Everything except AI OCR is genuinely hot: saving applies the value immediately, with no restart or redeploy.

Why AI OCR is only partly hot: `JocbLLMConfig` builds the `OpenAiChatModel` (and its HTTP client timeout) once at startup, and a client cannot be swapped at runtime. `jocb.ocr.*` can therefore be edited, validated and persisted from the settings page, but only takes full effect after a restart — the card is labelled accordingly. Making it truly hot would mean rebuilding the client per call or moving the timeout into a mutable request interceptor.

How it works:
- `JocbProperties` still loads `application.properties` / env vars at startup; `RuntimeConfigService` keeps an "effective value" layer on top. All consumers (`TextCache`, `ImageCache`, `TempFileCache`, `EndpointService`, `BlobController`) now read the value **on every use** instead of caching it in the constructor.
- TTL is applied through a custom `Expiry` (`ConfigurableExpiry`) that queries the current TTL on each write, so Caffeine's fixed `expireAfterWrite` limitation no longer applies. New entries use the new TTL; existing entries keep their original expiry.
- Capacity limits are enforced by `trimToConfiguredSize()` after each write, so lowering the limit also takes effect immediately.
- Only values that differ from startup values are written to `jocb.hot-config.file` (default `config/runtime-config.properties`, git-ignored), using an atomic temp-file + move. The override file is re-applied on the next startup, so changes survive a restart; `application.properties` is never modified.
- The override file is polled every 5 seconds, so editing it by hand (or from another node) is picked up automatically.
- All values are validated on the server (type, `1 ~ 525600` TTL, `16 ~ 4096` thumbnail size, `1024 ~ 1073741824` upload limit, `0 ~ 10` OCR retries, allowed time units). Validation is all-or-nothing: if any item is invalid the whole batch is rejected.
- Individual items or everything can be reset to the startup values.
- Raising `jocb.max-upload-size` is still bounded by `spring.servlet.multipart.max-file-size` (default `1GB`), which is a container-level setting fixed at startup.

> This project is meant for intranet use and does not consider risk-control concerns, so `ConfigEndpoint` deliberately has no authentication or origin restriction.

---

## Tech Stack Versions

| Component | Version | Notes |
| --- | --- | --- |
| Java | 25 | `maven.compiler.release=25` |
| Spring Boot | 4.0.10 | parent POM |
| Spring AI | 2.1.0 | Uses the official `openai-java` SDK via `OpenAiSetup` |
| Vaadin / Hilla | 25.3.8 | Managed by `vaadin-bom` |
| Node.js | ≥ 24 | Required by Vaadin 25.3; downloaded to `~/.vaadin` if the local version is too old |
| Vite | 8.x | Generated into `package.json` by Vaadin |
| Build tool | Maven 3.8+ | Use `mvnw` |

> When bumping Vaadin, `package.json` and `package-lock.json` are regenerated by `vaadin-maven-plugin` — commit them together.
> The `lumoImports` setting in `src/main/frontend/themes/<theme>/theme.json` was removed in Vaadin 25; Lumo modules load automatically.
> For utility classes, add `@StyleSheet(Lumo.UTILITY_STYLESHEET)` to the `AppShellConfigurator` implementor.

---

## Docs & Community
- Vaadin Documentation: [https://vaadin.com/docs/latest//](https://vaadin.com/docs/latest/)
- Vaadin Forum: [https://vaadin.com/forum](https://vaadin.com/forum)
- For bugs or feature requests, please use project issues or pull requests.

---

## License
This project is licensed under the terms of [LICENSE.md](./LICENSE.md).
