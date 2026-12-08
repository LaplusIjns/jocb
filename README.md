# Jocb — Hilla + Spring Boot 超實用剪貼板/圖片管理工具

## 專案簡介
Jocb 是一套基於 Java Spring Boot (後端) + Vaadin Hilla (全端 API 生成) + React (前端) 的現代化應用專案，提供「圖片上傳」和「文字剪貼板」管理功能。所有上傳圖片及文字暫存內容，僅存在記憶體中（未寫入硬碟或資料庫），重新啟動服務即會清除。適合用於臨時檔案暫存、跨平台剪貼板用途，或作為全端範例專案參考使用。支援主題深/淺色切換與多語系（可依需求擴充）。

<img width="1920" height="484" alt="image" src="https://github.com/user-attachments/assets/74d97fa0-b654-4180-b25f-cd32541c6e38" />


[wiki 查看圖片](https://github.com/LaplusIjns/jocb/wiki)
---

## 主要特色
- 🖼️ 支援拖拉貼上或選取圖片上傳，並即時產生預覽與大圖 Dialog 顯示
- 📋 可快速貼上、管理、儲存多段文字，自動同步、快取、複製、刪除
- 🔗 暫存檔案上傳：不落地、到期自動刪除，並產生可複製分享的下載連結
- 🌒 內建「淺色/深色」主題，可隨時切換
- 🌏 多語系架構，可快速切換語系（目前預設支援英文/繁中）
- 🧩 Spring Boot + Vaadin Hilla 全端架構，後端與前端 TypeScript 型態全自動同步

---

## 安裝與啟動
1. **快速啟動（需已安裝 JDK 25）**
   - 使用 Spring Boot 內建插件啟動（支援自動重載）：
     ```bash
     ./mvnw spring-boot:run    # Mac/Linux
     mvnw spring-boot:run      # Windows
     ```
   執行成功後，開啟瀏覽器前往 [http://localhost:8080](http://localhost:8080)

2. **專案打包（Production）**
   - Windows：
     ```bash
     mvnw clean package -Dvaadin.force.production.build=true
     ```
   - Mac/Linux：
     ```bash
     ./mvnw clean package -Dvaadin.force.production.build=true
     ```
   完成後執行：
   ```bash
   java -jar target/jocb-1.0-SNAPSHOT.jar
   ```

3. **IDE匯入**
   - 直接以 IntelliJ IDEA / Eclipse / VSCode 匯入為 Maven 專案即可

---

## 專案結構

```
├─ src
│  ├─ main
│  │  ├─ java/com/github/laplusijns     // Spring Boot 源碼，入口 Application.java
│  │  │   - TempFileEndpoint/TempFileCache  // 暫存檔案上傳與到期清除
│  │  │   - config/RuntimeConfigService     // 熱配置：設定頁面調整後即時生效
│  │  ├─ frontend                        // React 前端界面 + Route + 多語
│  │  │  ├─ index.html, themes, views
│  │  │  ├─ @layout.tsx, @index.tsx, textClip.tsx, tempFile.tsx, settings.tsx
│  │  │  │   - 主要畫面/元件（如圖片上傳、剪貼板、設定頁面）
│  │  └─ resources                       // 設定檔、國際化、靜態資源
│  └─ test                               // 測試
├─ config/runtime-config.properties      // 熱配置覆寫檔（執行期產生，不進版控）
├─ package.json, pom.xml                 // 前後端依賴/設定
├─ vite.config.ts                        // 前端打包設定
└─ README.md
```

---

## 功能亮點速覽
### 1. 圖片上傳
- 支援選取/貼上圖片，所有圖片會出現預覽，點擊可放大彈窗顯示。
- 圖片實際會傳送給後端 API 儲存（範例用法，請依實際需求擴充 Endpoints）。

### 2. 文字快取/剪貼板
- 可直接貼上多段文字（如大量暫存內容），支援複製/刪除/全部清除等功能。
- 內容會即時同步顯示，支援單條與全部內容一鍵複製。

### 3. 主題與語言切換
- 側邊欄可切換「深/淺色」主題
- 支援動態語系切換，並可用 localStorage 記憶

### 4. 暫存檔案上傳（TempFile）
上傳的檔案**不落地**：不寫入硬碟、不進資料庫，只暫存在 JVM 記憶體（Caffeine Cache），到期後自動刪除；暫存期間提供一組**可複製的下載連結**讓任何人取得檔案。適合「臨時把檔案傳給別人」的情境。

#### 操作流程
1. 側邊欄進入「上傳檔案」（`/tempFile`），頁面上方會顯示這台伺服器目前的保留時間（由 `jocb.temp-file-timeout` 決定）。
2. 透過 **拖放／點擊選取／直接 Ctrl+V 貼上** 上傳，Upload 設定為 `noAuto`，選好檔案後立即送出。
3. 上傳成功後清單最前面會出現一張卡片，顯示檔名、大小、MIME type、**剩餘時間倒數**與**到期時間**；同一時間清單只保留一份，重複上傳同一檔案也會建立新連結。
4. 按「複製 URL」即可把下載連結放進剪貼簿（含成功／失敗提示）；按「顯示連結」會用 Dialog 顯示完整連結，方便手動複製或貼到別的地方。
5. 需要時可按「下載」直接取得檔案，或按「刪除」提前移除（提前刪除後連結立即失效）。
6. 到期後卡片會變灰並標示「已過期」，複製與下載按鈕都會被停用，避免分享出無效連結。

#### 暫存與到期刪除機制
- **儲存**：`TempFileEndpoint.uploadTempFile` 讀出 bytes 後包成 `TempFileObject`（`bytes` 以 `@JsonIgnore` 標註，不會被 Hilla 序列化回前端）放入 `TempFileCache`。
- **TTL**：`TempFileCache` 以 Caffeine 的 `expireAfter` 為每個項目設定到期時間，**到期時間 = 建立時間 + `jocb.temp-file-timeout`**（預設 20 分鐘）。讀取（下載）不會延長期限，連結的有效期間從上傳那刻就固定。
- **三重清除**：
  1. Caffeine TTL 到期 → `removalListener` 收到 `EXPIRED` 並推送 `EXPIRE` 事件，前端即時把卡片標記為已過期。
  2. `@Scheduled(fixedDelay = 60s)` 的 `purgeExpired()` 定期掃描補清，避免沒有人讀取時記憶體較晚才釋放。
  3. `maximumSize`（`jocb.temp-file-timeout.max-size`，預設 64）作為記憶體保護上限，超出時淘汰最久未使用的檔案，並同樣以 `EXPIRE` 通知前端。
- **重啟即清空**：檔案只在記憶體，服務重啟後所有連結自然失效（與專案其他功能一致的取捨）。

設定方式（`application.properties` 或環境變數）：

| 設定 | 環境變數 | 預設 |
| --- | --- | --- |
| `jocb.temp-file-timeout.value` | `TEMP_FILE_TIMEOUT` | `20` |
| `jocb.temp-file-timeout.unit` | `TEMP_FILE_TIMEOUT_UNIT` | `MINUTES` |
| `jocb.temp-file-timeout.max-size` | `TEMP_FILE_MAX_SIZE` | `64` |
| `jocb.max-upload-size` | `MAX_UPLOAD_SIZE` | `10485760`（10 MB） |

#### 下載連結的產生與複製
- 連結格式：`{origin}{contextPath}/blob/temp/{id}`，例如 `http://localhost:8080/blob/temp/0f3c…`。
  - `id` 為上傳時產生的 UUID，與原始檔名脫鉤，避免檔名碰撞與資訊洩漏。
  - `contextPath` 由後端 `TempFileEndpoint.contextPath()` 提供，部署在子路徑時仍然正確；`origin` 取 `window.location.origin`。
- 後端由 `BlobController#downloadTempFile` 回應，成功時回 `200` + `Content-Disposition: attachment; filename*=UTF-8''…`（中文檔名可正常下載）與 `Cache-Control: no-store`，確保檔案到期後不會被瀏覽器／代理從快取取出。
- 前端「複製 URL」使用 `navigator.clipboard.writeText`；若在非 HTTPS 環境或權限被拒，會自動退回 `textarea + document.execCommand('copy')`，仍失敗則彈出 Dialog 顯示連結讓使用者手動複製，並提示複製失敗。

#### 逾時後的行為與錯誤處理
| 情境 | 前端行為 | 後端回應 |
| --- | --- | --- |
| 倒數歸零 | 卡片立即變灰、顯示「已過期」，按鈕停用，並跳出提示 | — |
| 到期瞬間（其他分頁／其他使用者） | 透過 `subscribeTempFileUpdates` 收到 `EXPIRE` 事件，同步更新 | Caffeine `removalListener` 推播 |
| 直接開啟已失效的連結 | 提示「此連結已過期」，不提供複製 | `410 Gone` + 純文字說明 |
| 伺服器已重啟 | 卡片刷新後消失 | `410 Gone` |
| 檔案超過上限 | 選檔後先在本地比對上限並提示「檔案太大（上限 10 MB）」，不送出請求；後端仍會再檢查一次 | `TempFileException(FILE_TOO_LARGE)`；Spring 端為 `413` |
| 空檔案 | 提示「檔案為空或未選擇」 | `TempFileException(EMPTY_FILE)` |
| 複製失敗 | 退回 execCommand，再失敗則開 Dialog 顯示連結 | — |
| 刪除失敗／載入失敗 | Notification 顯示失敗訊息 | 對應 `boolean` / 例外 |

> 安全性提醒：此頁面所有端點為 `@AnonymousAllowed`，任何拿到連結的人都能下載，屬「知道連結即可存取」的設計。若要公開部署，請自行加上驗證、限流，或改為一次性下載（下載後立即 `deleteTempFile`）。

### 5. 設定頁面（熱配置 / Hot Config）

側邊欄進入「設定」（`/settings`），可檢視並調整所有可執行期修改的設定，**按下「儲存並套用」後立即生效，不需要重啟或重新部署**。

#### 可調整的項目
依「每個過期策略一張卡片」分組，每組都可調「存活時間數值 + 時間單位 + 容量上限」：

| 分組 | 設定項目 |
| --- | --- |
| 文字剪貼板過期策略 | `jocb.text-timeout.value` / `.unit` / `.max-size` |
| 文字長度上限 | `jocb.max-text-length` |
| 圖片過期策略 | `jocb.image-timeout.value` / `.unit` / `.max-size` |
| 暫存檔案過期策略 | `jocb.temp-file-timeout.value` / `.unit` / `.max-size` |
| 縮圖 | `jocb.enable-thumbnail`、`jocb.size-thumbnail` |
| 上傳大小上限 | `jocb.max-upload-size` |
| AI OCR | `jocb.ocr.timeout-seconds`、`jocb.ocr.max-retries`（**需重啟**，見下） |

除了 AI OCR 之外，所有項目都是真正的熱配置：儲存後立即生效，不需要重啟或重新部署。

#### AI OCR 為什麼只能部分熱配置
`JocbLLMConfig` 在啟動時就依 `spring.ai.openai.*` 建好 `OpenAiChatModel`（含底層 `HttpClient` 的 timeout），client 一旦建立就無法熱替換。因此 `jocb.ocr.*` 在設定頁面可以調整、校驗並寫入覆寫檔，但**要重啟後才會完全生效**；畫面上會以「需重啟」標示並附上黃色提示。若之後真的需要熱切換，得改成每次呼叫時重建 client（或改用可動態設定的 `RestClient` 攔截器），屬於較大的重構。

#### 運作方式
- **生效值 vs 啟動值**：`JocbProperties` 仍負責在啟動時讀取 `application.properties` / 環境變數；`RuntimeConfigService` 在此之上維護一份「生效值」。所有使用端（`TextCache`、`ImageCache`、`TempFileCache`、`EndpointService`、`BlobController`）都改為**每次使用時才讀取**，不再於建構時快取，因此調整後立即反映在下一次上傳／下載／顯示。
- **TTL 熱調整**：Caffeine 的 `expireAfterWrite` 會把 TTL 固定在 builder 階段，這裡改用 `ConfigurableExpiry`（實作 `Expiry`）在**每次寫入時**才向 `RuntimeConfigService` 取當下 TTL。因此調整後：之後寫入的項目用新 TTL，已在快取中的項目維持原本到期時間，不會被提前清掉或意外續命。
- **容量上限熱調整**：`maximumSize` 同樣只能固定在建置時，改為每次寫入後依當下上限淘汰多餘項目（`trimToConfiguredSize()`），把上限調小也會立即生效。
- **持久化**：只有「與啟動值不同」的項目會寫入 `jocb.hot-config.file`（預設 `config/runtime-config.properties`，已列入 `.gitignore`）。檔案採「先寫暫存檔再原子搬移」，避免讀到半套設定；下次啟動時自動覆蓋設定檔的值，因此重啟後不會變回去。**`application.properties` 本身永遠不會被修改。**
- **外部變更偵測**：每 5 秒檢查覆寫檔的修改時間，若有人直接編輯（或由其他節點寫入）會自動重新載入，形成「設定頁面 ↔ 檔案」雙向同步。
- **校驗**：所有值都由後端校驗（型別、`1 ~ 525600` 的存活時間、`16 ~ 4096` 的縮圖尺寸、`1024 ~ 1073741824` 的上傳上限、`0 ~ 10` 的 OCR 重試次數、時間單位白名單等）。採「全部成功或全部不動」，只要有一項不合法就整批拒絕，不會只套用一半。
- **還原**：可單項還原，或「全部還原為啟動值」；還原後該項目會從覆寫檔移除。
- **與 multipart 的關係**：`jocb.max-upload-size` 熱調大之後，仍受 `spring.servlet.multipart.max-file-size`（預設 `1GB`）限制——後者是 Servlet 容器層級、只能在啟動時決定。若把上傳上限調到超過 1 GB，需同步調大該屬性並重啟。

相關端點：`ConfigEndpoint`（`configs` / `updateConfigs` / `resetConfigs` / `overrideFile` / `persistenceEnabled`），
核心實作在 `com.github.laplusijns.config`（`ConfigKey`、`RuntimeConfigService`、`ConfigEntry`、`ConfigResult`）。

> 本專案為內網使用，不考慮風控與越權問題，因此 `ConfigEndpoint` 未加上任何驗證或來源限制。

---

## 技術棧版本

| 元件 | 版本 | 說明 |
| --- | --- | --- |
| Java | 25 | `maven.compiler.release=25` |
| Spring Boot | 4.0.10 | parent POM |
| Spring AI | 2.1.0 | 底層改用官方 `openai-java` SDK（`OpenAiSetup`） |
| Vaadin / Hilla | 25.3.8 | 由 `vaadin-bom` 統一管理 |
| Node.js | ≥ 24 | Vaadin 25.3 要求；本機版本不足時會自動下載到 `~/.vaadin` |
| Vite | 8.x | 由 Vaadin 產生至 `package.json` |
| 建置工具 | Maven 3.8+ | 透過 `mvnw` 使用 |

> 升級 Vaadin 版本時，`package.json` 與 `package-lock.json` 會由 `vaadin-maven-plugin` 重新產生，請一併提交。
> `src/main/frontend/themes/<theme>/theme.json` 的 `lumoImports` 設定自 Vaadin 25 起已移除，Lumo 模組會自動載入；
> 若需要 utility class，請在 `AppShellConfigurator` 實作類上加入 `@StyleSheet(Lumo.UTILITY_STYLESHEET)`。

---

## 延伸閱讀 & 技術支援
- Vaadin 文件：[https://vaadin.com/docs/latest/](https://vaadin.com/docs/latest/)
- Vaadin 框架討論：[https://vaadin.com/forum](https://vaadin.com/forum)
- 若有 Bugs / 需求，請直接於專案 Issues 或 PR
---

[English README](./README-en.md)
