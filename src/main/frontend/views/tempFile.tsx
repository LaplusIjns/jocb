import { ViewConfig } from '@vaadin/hilla-file-router/types.js';
import { useEffect, useRef, useState } from 'react';
import { TempFileEndpoint } from 'Frontend/generated/endpoints';
import { ActionOnLostSubscription } from '@vaadin/hilla-frontend';
import type TempFileObject from 'Frontend/generated/com/github/laplusijns/TempFileObject';
import type TempFileEvent from 'Frontend/generated/com/github/laplusijns/TempFileEvent';
import EventTypes from 'Frontend/generated/com/github/laplusijns/EventType';
import {
  Button,
  Card,
  Dialog,
  Notification,
  Upload,
  TextArea,
  type UploadElement,
  type UploadFile,
  type UploadRequestEvent,
} from '@vaadin/react-components';
import { key, translate } from '@vaadin/hilla-react-i18n';

export const config: ViewConfig = {
  menu: {
    order: 1,
    icon: 'line-awesome/svg/link-solid.svg',
    title: key`page.tempFile.title`,
  },
  title: key`page.tempFile.title`,
};

/** 檔案卡片狀態：暫存中 / 到期 / 已刪除 */
type FileState = 'active' | 'expired';

type TempFileRow = {
  id: string;
  originalFilename: string;
  size: number;
  contentType?: string;
  created: number;
  expired: number;
  /** 近期內被判定為已過期（本地倒數歸零或伺服器回報 410） */
  state: FileState;
};

/** 每 1 秒更新一次「現在時間」，供倒數計時使用 */
function useNow(interval = 1000) {
  const [now, setNow] = useState(Date.now());
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), interval);
    return () => clearInterval(timer);
  }, [interval]);
  return now;
}

function formatRemain(ms: number) {
  if (ms <= 0) return translate(key`tempfile.expired`);

  const totalSeconds = Math.floor(ms / 1000);
  const hours = Math.floor(totalSeconds / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);
  const seconds = totalSeconds % 60;

  if (hours > 0) return `${hours}h ${minutes}m ${seconds}s`;
  if (minutes > 0) return `${minutes}m ${seconds}s`;
  return `${seconds}s`;
}

function formatSize(bytes: number) {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / 1024 / 1024).toFixed(2)} MB`;
}

/** 把 bytes 轉成人看得懂的大小，用於「上限 10 MB」這類提示。 */
function formatLimit(bytes: number) {
  if (!Number.isFinite(bytes) || bytes <= 0) return '';
  if (bytes >= 1024 ** 3) {
    const value = bytes / 1024 ** 3;
    return `${Number.isInteger(value) ? value : value.toFixed(1)} GB`;
  }
  if (bytes >= 1024 ** 2) {
    const value = bytes / 1024 ** 2;
    return `${Number.isInteger(value) ? value : value.toFixed(1)} MB`;
  }
  if (bytes >= 1024) return `${Math.round(bytes / 1024)} KB`;
  return `${bytes} B`;
}

function formatDateTime(epoch: number) {
  const d = new Date(epoch);
  const pad = (n: number) => `${n}`.padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(
    d.getSeconds(),
  )}`;
}

/**
 * 從 Hilla 錯誤中取出「後端業務錯誤代碼」。
 * Hilla 會把 RuntimeException 的 message 原封不動丟回前端，這裡比對 TempFileError 的常數名稱。
 */
function extractErrorCode(error: unknown): string | undefined {
  if (typeof error === 'object' && error !== null) {
    const anyError = error as any;
    const candidates: unknown[] = [
      anyError.message,
      anyError.response?.statusText,
      anyError.cause?.message,
      anyError.response?.json,
    ];
    for (const candidate of candidates) {
      if (typeof candidate === 'string') {
        if (candidate.includes('FILE_TOO_LARGE')) return 'FILE_TOO_LARGE';
        if (candidate.includes('EMPTY_FILE')) return 'EMPTY_FILE';
      }
    }
    if (anyError.response?.status === 413) return 'FILE_TOO_LARGE';
  }
  return undefined;
}

export default function TempFileView() {
  const uploadRef = useRef<UploadElement>(null);
  const [files, setFiles] = useState<TempFileRow[]>([]);
  const [uploading, setUploading] = useState(false);
  const [contextPath, setContextPath] = useState('');
  const [ttlSeconds, setTtlSeconds] = useState(0);
  // 單檔大小上限（bytes）：由後端熱配置提供，調大調小都立即反映在提示文字上
  const [maxBytes, setMaxBytes] = useState(0);
  const [copiedId, setCopiedId] = useState<string | null>(null);
  // 下載連結 Dialog
  const [linkDialog, setLinkDialog] = useState<{ title: string; url: string } | null>(null);
  const now = useNow();
  const notifiedExpired = useRef<Set<string>>(new Set());

  const toRow = (f: TempFileObject | TempFileEvent): TempFileRow => ({
    id: f.id!,
    originalFilename: f.originalFilename!,
    size: f.size ?? 0,
    contentType: f.contentType ?? undefined,
    created: f.created ?? Date.now(),
    expired: f.expired ?? Date.now(),
    state: 'active',
  });

  /** 組出可分享的下載連結；用 window.location.origin 讓貼給別人時也是完整 URL */
  const buildUrl = (id: string) => `${globalThis.location.origin}${contextPath}/blob/temp/${encodeURIComponent(id)}`;

  /* ====== 初始化：抓 contextPath / TTL / 既有清單 / 訂閱即時更新 ====== */
  useEffect(() => {
    TempFileEndpoint.contextPath()
      .then(setContextPath)
      .catch(() => setContextPath(''));
    TempFileEndpoint.tempFileTtlSeconds()
      .then(setTtlSeconds)
      .catch(() => setTtlSeconds(0));
    TempFileEndpoint.maxFileSizeBytes()
      .then(setMaxBytes)
      .catch(() => setMaxBytes(0));
    TempFileEndpoint.tempFiles()
      .then((list) => {
        setFiles(list.filter((f) => !!f).map((f) => toRow(f)));
      })
      .catch((err) => {
        console.error(err);
        Notification.show(translate(key`notify.tempfile.load.fail`), {
          duration: 2500,
          theme: 'error',
          position: 'top-center',
        });
      });

    const subscription = TempFileEndpoint.subscribeTempFileUpdates()
      .onNext((updates: TempFileEvent[]) => {
        updates.forEach((update) => {
          if (!update) return;
          if (update.type === EventTypes.ADD) {
            const row = toRow(update);
            setFiles((prev) => (prev.some((f) => f.id === row.id) ? prev : [row, ...prev]));
            notifiedExpired.current.delete(row.id);
          } else if (update.type === EventTypes.DELETE) {
            setFiles((prev) => prev.filter((f) => f.id !== update.id));
          } else if (update.type === EventTypes.EXPIRE) {
            // 伺服器端 TTL 到期：保留卡片但標記為過期，讓使用者知道「剛剛那一份已失效」
            setFiles((prev) => prev.map((f) => (f.id === update.id ? { ...f, state: 'expired' } : f)));
          } else if (update.type === EventTypes.DELETE_ALL) {
            setFiles([]);
          }
        });
      })
      .onSubscriptionLost(() => ActionOnLostSubscription.RESUBSCRIBE);

    return () => subscription.cancel();
  }, []);

  /* ====== 支援直接貼上檔案（Ctrl+V）====== */
  useEffect(() => {
    const handlePaste = (event: ClipboardEvent) => {
      if (!event.clipboardData) return;
      const pastedFiles = Array.from(event.clipboardData.files);
      if (pastedFiles.length === 0) return;
      const upload = uploadRef.current;
      if (!upload) return;
      event.preventDefault();
      (upload as any)._addFiles(pastedFiles);
    };
    globalThis.addEventListener('paste', handlePaste);
    return () => globalThis.removeEventListener('paste', handlePaste);
  }, []);

  /* ====== 本地倒數歸零時自動把卡片標記為過期（伺服器端稍後才會推送 EXPIRE 事件）====== */
  useEffect(() => {
    const justExpired = files.filter((f) => f.state === 'active' && f.expired <= now);
    if (justExpired.length === 0) return;
    setFiles((prev) => prev.map((f) => (f.expired <= now ? { ...f, state: 'expired' } : f)));
    justExpired.forEach((f) => {
      if (notifiedExpired.current.has(f.id)) return;
      notifiedExpired.current.add(f.id);
      Notification.show(`${f.originalFilename} ${translate(key`tempfile.expired`)}`, {
        duration: 3000,
        theme: 'contrast',
        position: 'top-center',
      });
    });
  }, [now, files]);

  /* ====== 上傳 ====== */
  const tooLargeMessage = () =>
    translate(key`tempfile.error.tooLarge`).replace('{0}', maxBytes > 0 ? formatLimit(maxBytes) : '');

  const handleUploadRequest = async (e: UploadRequestEvent) => {
    e.preventDefault();
    const target = e.target as UploadElement;
    const file = e.detail.file as UploadFile;
    setUploading(true);

    // 選檔後先做一次本地檢查，避免把註定被拒絕的大檔案整個送上伺服器
    if (maxBytes > 0 && (file.size ?? 0) > maxBytes) {
      Notification.show(tooLargeMessage(), { duration: 3000, theme: 'error', position: 'top-center' });
      setUploading(false);
      target.files = [];
      return;
    }

    TempFileEndpoint.uploadTempFile(file)
      .then((result) => {
        if (result) {
          const row = toRow(result);
          setFiles((prev) => (prev.some((f) => f.id === row.id) ? prev : [row, ...prev]));
          notifiedExpired.current.delete(row.id);
        }
        Notification.show(translate(key`notify.tempfile.upload.success`), {
          duration: 2000,
          theme: 'success',
          position: 'top-center',
        });
      })
      .catch((err) => {
        console.error('暫存上傳失敗', err);
        const code = extractErrorCode(err);
        let message = translate(key`status.fail`);
        if (code === 'FILE_TOO_LARGE') message = tooLargeMessage();
        else if (code === 'EMPTY_FILE') message = translate(key`tempfile.error.empty`);
        else if (err instanceof Error && err.message) message = err.message;
        Notification.show(message, { duration: 3000, theme: 'error', position: 'top-center' });
      })
      .finally(() => {
        setUploading(false);
        // 清空 Upload 的檔案佇列，避免同一檔案再次上傳時因「相同檔案」被跳過
        target.files = [];
      });
  };

  /* ====== 複製下載連結（含 Clipboard API 不可用時的降級）====== */
  const copyToClipboard = async (text: string): Promise<boolean> => {
    try {
      await navigator.clipboard.writeText(text);
      return true;
    } catch {
      // 非 HTTPS 或權限被拒時，退回到 textarea + execCommand
      try {
        const textarea = document.createElement('textarea');
        textarea.value = text;
        textarea.style.position = 'fixed';
        textarea.style.opacity = '0';
        document.body.appendChild(textarea);
        textarea.select();
        const ok = document.execCommand('copy');
        document.body.removeChild(textarea);
        return ok;
      } catch {
        return false;
      }
    }
  };

  const copyDownloadUrl = async (row: TempFileRow) => {
    // 已過期的連結先提醒，避免對方點開才發現 410
    if (row.state === 'expired' || row.expired <= Date.now()) {
      Notification.show(translate(key`notify.tempfile.link.expired`), {
        duration: 2500,
        theme: 'error',
        position: 'top-center',
      });
      return;
    }
    const ok = await copyToClipboard(buildUrl(row.id));
    if (ok) {
      setCopiedId(row.id);
      setTimeout(() => setCopiedId((id) => (id === row.id ? null : id)), 1500);
      Notification.show(translate(key`notify.tempfile.copy.success`), {
        duration: 2000,
        theme: 'success',
        position: 'top-center',
      });
    } else {
      // 複製失敗時直接把連結顯示出來讓使用者手動複製
      setLinkDialog({ title: row.originalFilename, url: buildUrl(row.id) });
      Notification.show(translate(key`notify.tempfile.copy.fail`), {
        duration: 2500,
        theme: 'error',
        position: 'top-center',
      });
    }
  };

  /* ====== 下載（交給瀏覽器，等同一般連結）====== */
  const downloadFile = (row: TempFileRow) => {
    const url = buildUrl(row.id);
    const a = document.createElement('a');
    a.href = url;
    a.download = row.originalFilename;
    a.rel = 'noopener';
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    // 若檔案其實已過期，伺服器會回 410，稍後由 refresh 檢查時補上提示
  };

  /* ====== 手動刪除 ====== */
  const deleteFile = (row: TempFileRow) => {
    if (!confirm(translate(key`confirm.tempfile.delete`))) return;
    TempFileEndpoint.deleteTempFile(row.id)
      .then(() => {
        setFiles((prev) => prev.filter((f) => f.id !== row.id));
        Notification.show(translate(key`notify.delete.success`), {
          duration: 2000,
          theme: 'success',
          position: 'top-center',
        });
      })
      .catch((err) => {
        console.error(err);
        Notification.show(translate(key`notify.delete.fail`), {
          duration: 2500,
          theme: 'error',
          position: 'top-center',
        });
      });
  };

  const deleteAllFiles = () => {
    if (!confirm(translate(key`confirm.delete.all`))) return;
    TempFileEndpoint.deleteAllTempFiles()
      .then(() => {
        setFiles([]);
        Notification.show(translate(key`notify.delete.all.success`), {
          duration: 2000,
          theme: 'success',
          position: 'top-center',
        });
      })
      .catch((err) => {
        console.error(err);
        Notification.show(translate(key`notify.delete.all.fail`), {
          duration: 2500,
          theme: 'error',
          position: 'top-center',
        });
      });
  };

  const activeCount = files.filter((f) => f.state === 'active').length;

  return (
    <div className="flex flex-col h-full p-m box-border" style={{ gap: 16 }}>
      {/* 說明：存活時間 */}
      <Card theme="outlined">
        <div style={{ maxWidth: 640 }}>
          <p style={{ margin: 0 }}>
            {translate(key`tempfile.hint.prefix`)}{' '}
            <b>
              {ttlSeconds >= 60
                ? `${Math.round(ttlSeconds / 60)} ${translate(key`tempfile.minute`)}`
                : `${ttlSeconds} ${translate(key`tempfile.second`)}`}
            </b>{' '}
            {translate(key`tempfile.hint.suffix`)}
          </p>
          {maxBytes > 0 && (
            <p style={{ margin: '6px 0 0', fontSize: '0.85em', color: 'var(--lumo-secondary-text-color)' }}>
              {translate(key`tempfile.hint.maxsize`)} <b>{formatLimit(maxBytes)}</b>
            </p>
          )}
        </div>
      </Card>

      {/* 上傳區 */}
      <Upload
        ref={uploadRef}
        noAuto
        disabled={uploading}
        onUploadRequest={handleUploadRequest}
        className="w-full"
        style={{ cursor: 'pointer' }}
      />
      {uploading && <div className="font-bold">{translate(key`textarea.btn.uploading`)}</div>}

      <div className="flex flex-row" style={{ gap: 8, alignItems: 'center' }}>
        <span className="font-bold">
          {translate(key`tempfile.list.title`)} ({activeCount})
        </span>
        <Button theme="error primary" disabled={files.length === 0} onClick={deleteAllFiles}>
          {translate(key`btn.delete.all`)}
        </Button>
        <Button
          theme="tertiary"
          onClick={() => {
            // 手動重新整理一次，同步其他裝置/分頁的結果
            TempFileEndpoint.tempFiles()
              .then((list) => setFiles(list.filter((f) => !!f).map((f) => toRow(f))))
              .catch((err) => console.error(err));
          }}>
          {translate(key`btn.refresh`)}
        </Button>
      </div>

      {/* 檔案卡片列表 */}
      <div style={{ display: 'flex', gap: 16, flexWrap: 'wrap' }}>
        {files.length === 0 ? (
          <div>{translate(key`tempfile.list.empty`)}</div>
        ) : (
          files.map((f) => {
            const remainMs = f.expired - now;
            const isExpired = f.state === 'expired' || remainMs <= 0;
            return (
              <Card
                key={f.id}
                theme="outlined"
                style={{
                  width: 320,
                  maxWidth: '100%',
                  opacity: isExpired ? 0.55 : 1,
                  borderColor: isExpired ? 'var(--lumo-error-color)' : undefined,
                }}>
                <div
                  slot="title"
                  title={f.originalFilename}
                  style={{ wordBreak: 'break-all', lineHeight: 1.3, maxHeight: '2.6em', overflow: 'hidden' }}>
                  {f.originalFilename}
                </div>
                <div slot="subtitle" style={{ fontSize: '0.8em', wordBreak: 'break-all' }}>
                  {formatSize(f.size)}
                  {f.contentType ? ` · ${f.contentType}` : ''}
                </div>

                <div style={{ display: 'flex', flexDirection: 'column', gap: 4, fontSize: '0.85em' }}>
                  <span className={isExpired ? 'font-bold' : ''}>
                    {isExpired ? translate(key`tempfile.expired`) : formatRemain(remainMs)}
                  </span>
                  <span style={{ color: 'var(--lumo-secondary-text-color)' }}>
                    {isExpired
                      ? translate(key`tempfile.expired.hint`)
                      : `${translate(key`tempfile.expire.at`)} ${formatDateTime(f.expired)}`}
                  </span>
                </div>

                <div slot="footer" style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
                  <Button
                    theme={copiedId === f.id ? 'success' : 'primary'}
                    disabled={isExpired}
                    onClick={() => copyDownloadUrl(f)}>
                    {copiedId === f.id ? translate(key`tempfile.copied`) : translate(key`btn.copy.url`)}
                  </Button>
                  <Button
                    theme="secondary"
                    disabled={isExpired}
                    onClick={() => setLinkDialog({ title: f.originalFilename, url: buildUrl(f.id) })}>
                    {translate(key`tempfile.btn.showlink`)}
                  </Button>
                  <Button theme="tertiary" disabled={isExpired} onClick={() => downloadFile(f)}>
                    {translate(key`btn.download.image`)}
                  </Button>
                  <Button theme="error" onClick={() => deleteFile(f)}>
                    {translate(key`btn.copy.delete`)}
                  </Button>
                </div>
              </Card>
            );
          })
        )}
      </div>

      {/* 連結 Dialog：方便複製或貼到其他地方；Dialog 內再提供一次複製按鈕 */}
      <Dialog
        headerTitle={linkDialog?.title}
        opened={!!linkDialog}
        onOpenedChanged={(e: any) => {
          if (!e.detail.value) setLinkDialog(null);
        }}
        footer={
          <>
            <Button
              theme="primary"
              onClick={async () => {
                if (!linkDialog) return;
                const ok = await copyToClipboard(linkDialog.url);
                Notification.show(
                  ok ? translate(key`notify.tempfile.copy.success`) : translate(key`notify.tempfile.copy.fail`),
                  { duration: 2000, theme: ok ? 'success' : 'error', position: 'top-center' },
                );
              }}>
              {translate(key`btn.copy.text`)}
            </Button>
            <Button onClick={() => setLinkDialog(null)}>{translate(key`btn.close.text`)}</Button>
          </>
        }>
        <div style={{ width: 560, maxWidth: '85vw' }}>
          <p style={{ marginTop: 0, fontSize: '0.85em', color: 'var(--lumo-secondary-text-color)' }}>
            {translate(key`tempfile.dialog.hint`)}
          </p>
          <TextArea
            value={linkDialog?.url ?? ''}
            readonly
            className="font-bold"
            style={{ width: '100%', fontFamily: 'monospace' }}
          />
        </div>
      </Dialog>
    </div>
  );
}
