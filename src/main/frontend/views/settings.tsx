import { ViewConfig } from '@vaadin/hilla-file-router/types.js';
import { useEffect, useMemo, useState } from 'react';
import { ConfigEndpoint } from 'Frontend/generated/endpoints';
import type ConfigEntry from 'Frontend/generated/com/github/laplusijns/config/ConfigEntry';
import type ConfigResult from 'Frontend/generated/com/github/laplusijns/config/ConfigResult';
import Section from 'Frontend/generated/com/github/laplusijns/config/ConfigKey/Section';
import type ConfigValueType from 'Frontend/generated/com/github/laplusijns/config/ConfigKey/ConfigValueType';
import { Button, Card, IntegerField, NumberField, Notification, Select, Switch } from '@vaadin/react-components';
import { key, translate } from '@vaadin/hilla-react-i18n';

export const config: ViewConfig = {
  menu: { order: 3, icon: 'line-awesome/svg/cogs-solid.svg', title: key`page.settings.title` },
  title: key`page.settings.title`,
};

/** 分組顯示順序：每個過期策略一組，最後是縮圖、上傳上限與 AI OCR。 */
const SECTION_ORDER: Section[] = [
  Section.TEXT,
  Section.IMAGE,
  Section.TEMP_FILE,
  Section.THUMBNAIL,
  Section.UPLOAD,
  Section.OCR,
];

/** 同一組內的欄位順序：數值 → 單位 → 上限，和設定檔的寫法一致。 */
const KEY_ORDER = [
  'text-timeout.value',
  'text-timeout.unit',
  'text-timeout.max-size',
  'max-text-length',
  'image-timeout.value',
  'image-timeout.unit',
  'image-timeout.max-size',
  'temp-file-timeout.value',
  'temp-file-timeout.unit',
  'temp-file-timeout.max-size',
  'enable-thumbnail',
  'size-thumbnail',
  'max-upload-size',
  'ocr.timeout-seconds',
  'ocr.max-retries',
];

/** 只在重啟後才完全套用的分組（client 建立後無法熱替換），在卡片上額外標示。 */
const RESTART_REQUIRED_SECTIONS = new Set<Section>([Section.OCR]);

/** 以 bytes 顯示的欄位，額外顯示人類可讀的大小。 */
const BYTE_FIELDS = new Set(['max-upload-size']);

/** 各過期策略的「數值 / 單位」欄位名稱，用於顯示換算後的保留時間。 */
const TTL_FIELDS: Partial<Record<Section, { value: string; unit: string }>> = {
  [Section.TEXT]: { value: 'text-timeout.value', unit: 'text-timeout.unit' },
  [Section.IMAGE]: { value: 'image-timeout.value', unit: 'image-timeout.unit' },
  [Section.TEMP_FILE]: { value: 'temp-file-timeout.value', unit: 'temp-file-timeout.unit' },
};

const UNIT_MILLIS: Record<string, number> = {
  MILLISECONDS: 1,
  SECONDS: 1000,
  MINUTES: 60_000,
  HOURS: 3_600_000,
  DAYS: 86_400_000,
};

/** i18n key 是動態組出來的，用這個小工具包一層型別轉換。 */
function tr(i18nKey: string): string {
  return translate(i18nKey as never) as string;
}

/** 翻譯存在時回傳翻譯，否則回傳 undefined（Hilla 找不到 key 時會原樣回傳 key）。 */
function trOptional(i18nKey: string): string | undefined {
  const value = tr(i18nKey);
  return value === i18nKey ? undefined : value;
}

function unitLabel(unit: string): string {
  return trOptional(`settings.unit.${unit}`) ?? unit;
}

function sectionTitle(section: Section): string {
  return trOptional(`settings.section.${section}`) ?? section;
}

function sectionHint(section: Section): string | undefined {
  return trOptional(`settings.section.${section}.hint`);
}

function fieldLabel(entry: ConfigEntry): string {
  return trOptional(`settings.field.${entry.key}`) ?? entry.propertyName ?? entry.key ?? '';
}

function fieldHint(entry: ConfigEntry): string | undefined {
  return trOptional(`settings.field.${entry.key}.hint`);
}

/** 把毫秒轉成人看得懂的時間，例如「20 分鐘」。 */
function formatDuration(ms: number): string {
  if (!Number.isFinite(ms) || ms <= 0) return '—';
  const units: [string, number][] = [
    ['DAYS', 86_400_000],
    ['HOURS', 3_600_000],
    ['MINUTES', 60_000],
    ['SECONDS', 1000],
  ];
  for (const [unit, size] of units) {
    if (ms >= size && ms % size === 0) {
      return `${ms / size} ${unitLabel(unit)}`;
    }
  }
  return `${ms} ${unitLabel('MILLISECONDS')}`;
}

/** 把 bytes 轉成人看得懂的大小，例如「10 MB」。 */
function formatBytes(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return '—';
  const units: [string, number][] = [
    ['GB', 1024 ** 3],
    ['MB', 1024 ** 2],
    ['KB', 1024],
  ];
  for (const [unit, size] of units) {
    if (bytes >= size) {
      const value = bytes / size;
      return `${Number.isInteger(value) ? value : value.toFixed(1)} ${unit}`;
    }
  }
  return `${bytes} B`;
}

/** 是否與啟動值不同（record 的 modified() 不會傳到前端，這裡自己算）。 */
function isModified(entry: ConfigEntry): boolean {
  return entry.value !== entry.startupValue;
}

type Draft = Record<string, string>;

export default function SettingsView() {
  const [entries, setEntries] = useState<ConfigEntry[]>([]);
  const [draft, setDraft] = useState<Draft>({});
  const [saving, setSaving] = useState(false);
  const [loading, setLoading] = useState(true);
  const [overrideFile, setOverrideFile] = useState('');
  const [persistenceEnabled, setPersistenceEnabled] = useState(true);

  const load = () => {
    setLoading(true);
    ConfigEndpoint.configs()
      .then((list) => {
        setEntries((list ?? []).filter((e): e is ConfigEntry => !!e));
        setDraft({});
      })
      .catch((err) => {
        console.error(err);
        Notification.show(tr('settings.notify.load.fail'), {
          duration: 3000,
          theme: 'error',
          position: 'top-center',
        });
      })
      .finally(() => setLoading(false));
  };

  useEffect(() => {
    load();
    ConfigEndpoint.overrideFile()
      .then(setOverrideFile)
      .catch(() => setOverrideFile(''));
    ConfigEndpoint.persistenceEnabled()
      .then(setPersistenceEnabled)
      .catch(() => setPersistenceEnabled(true));
  }, []);

  /** 畫面上顯示的值：有草稿用草稿，否則用後端回報的生效值。 */
  const valueOf = (entry: ConfigEntry) => draft[entry.key!] ?? entry.value ?? '';

  const setValue = (entry: ConfigEntry, value: string) => {
    setDraft((prev) => {
      const next = { ...prev, [entry.key!]: value };
      // 改回原本的值就不算草稿，避免「未變更」也被標成已修改
      if (value === entry.value) {
        delete next[entry.key!];
      }
      return next;
    });
  };

  const dirtyKeys = useMemo(() => Object.keys(draft), [draft]);
  const isDirty = dirtyKeys.length > 0;

  const byKey = useMemo(() => {
    const map = new Map<string, ConfigEntry>();
    entries.forEach((e) => e.key && map.set(e.key, e));
    return map;
  }, [entries]);

  /** 依目前（含未儲存草稿）的數值與單位算出保留時間，送出前就能看到實際效果。 */
  const effectiveTtl = (section: Section): string => {
    const fields = TTL_FIELDS[section];
    if (!fields) return '—';
    const valueEntry = byKey.get(fields.value);
    const unitEntry = byKey.get(fields.unit);
    if (!valueEntry || !unitEntry) return '—';
    const value = Number(valueOf(valueEntry));
    const unit = valueOf(unitEntry);
    if (!Number.isFinite(value) || !UNIT_MILLIS[unit]) return '—';
    return formatDuration(value * UNIT_MILLIS[unit]);
  };

  const applyResult = (result: ConfigResult) => {
    const values = (result.values ?? []).filter((e): e is ConfigEntry => !!e);
    if (values.length > 0) {
      setEntries(values);
    }
    if (result.success) {
      setDraft({});
      const changed = (result.changed ?? []).filter(Boolean);
      Notification.show(
        changed.length > 0 ? `${tr('settings.notify.saved')} (${changed.length})` : tr('settings.notify.unchanged'),
        { duration: 2500, theme: 'success', position: 'top-center' },
      );
    } else {
      const errors = (result.errors ?? []).filter(Boolean);
      Notification.show(errors.length > 0 ? errors.join(' / ') : tr('settings.notify.save.fail'), {
        duration: 6000,
        theme: 'error',
        position: 'top-center',
      });
    }
  };

  const runAction = (action: () => Promise<ConfigResult>) => {
    setSaving(true);
    action()
      .then(applyResult)
      .catch((err) => {
        console.error(err);
        Notification.show(err?.message || tr('settings.notify.save.fail'), {
          duration: 4000,
          theme: 'error',
          position: 'top-center',
        });
      })
      .finally(() => setSaving(false));
  };

  const save = () => {
    if (!isDirty) return;
    runAction(() => ConfigEndpoint.updateConfigs(draft));
  };

  const resetAll = () => {
    if (!confirm(tr('settings.confirm.resetAll'))) return;
    runAction(() => ConfigEndpoint.resetConfigs(entries.map((e) => e.key!)));
  };

  const resetOne = (entry: ConfigEntry) => {
    runAction(() => ConfigEndpoint.resetConfigs([entry.key!]));
  };

  const renderField = (entry: ConfigEntry) => {
    const value = valueOf(entry);
    const type: ConfigValueType | undefined = entry.type;
    switch (type) {
      case 'BOOLEAN':
        return (
          <Switch
            checked={value === 'true'}
            onCheckedChanged={(e: CustomEvent<{ value: boolean }>) =>
              setValue(entry, e.detail.value ? 'true' : 'false')
            }
          />
        );
      case 'TIME_UNIT':
        return (
          <Select
            items={(entry.options ?? []).filter(Boolean).map((o) => ({ label: unitLabel(o!), value: o }))}
            value={value}
            onValueChanged={(e: CustomEvent<{ value: string }>) => setValue(entry, e.detail.value)}
            style={{ width: '100%', minWidth: 150 }}
          />
        );
      default: {
        const min = entry.min ? Number(entry.min) : undefined;
        const max = entry.max ? Number(entry.max) : undefined;
        const Field = type === 'INTEGER' ? IntegerField : NumberField;
        return (
          <Field
            value={value}
            min={min}
            max={max}
            stepButtonsVisible
            onValueChanged={(e: CustomEvent<{ value: string }>) => setValue(entry, `${e.detail.value ?? ''}`)}
            style={{ width: '100%', minWidth: 150 }}
          />
        );
      }
    }
  };

  const renderRow = (entry: ConfigEntry) => {
    const isDraft = draft[entry.key!] !== undefined;
    const hint = fieldHint(entry);
    const extra = BYTE_FIELDS.has(entry.key!) ? `= ${formatBytes(Number(valueOf(entry)))}` : undefined;
    return (
      <div
        key={entry.key}
        style={{
          display: 'grid',
          gridTemplateColumns: 'minmax(180px, 1fr) minmax(140px, 200px) auto',
          gap: 12,
          alignItems: 'center',
          padding: '10px 0',
          borderBottom: '1px solid var(--lumo-contrast-10pct)',
        }}>
        <div>
          <div className="font-bold" style={{ display: 'flex', alignItems: 'center', gap: 6, flexWrap: 'wrap' }}>
            {fieldLabel(entry)}
            {(isModified(entry) || isDraft) && (
              <span
                title={tr('settings.badge.modified.hint')}
                style={{
                  fontSize: '0.7em',
                  fontWeight: 500,
                  padding: '1px 6px',
                  borderRadius: 999,
                  background: 'var(--lumo-primary-color-10pct)',
                  color: 'var(--lumo-primary-text-color)',
                }}>
                {tr('settings.badge.modified')}
              </span>
            )}
          </div>
          <code style={{ fontSize: '0.75em', color: 'var(--lumo-secondary-text-color)' }}>{entry.propertyName}</code>
          {hint && (
            <div style={{ fontSize: '0.8em', color: 'var(--lumo-secondary-text-color)', marginTop: 2 }}>{hint}</div>
          )}
        </div>
        <div style={{ display: 'flex', flexDirection: 'column', gap: 2 }}>
          {renderField(entry)}
          {extra && (
            <span style={{ fontSize: '0.75em', color: 'var(--lumo-secondary-text-color)', textAlign: 'right' }}>
              {extra}
            </span>
          )}
        </div>
        <div style={{ minWidth: 64, textAlign: 'right' }}>
          {isModified(entry) && (
            <Button theme="tertiary small" disabled={saving} onClick={() => resetOne(entry)}>
              {tr('settings.btn.resetOne')}
            </Button>
          )}
        </div>
      </div>
    );
  };

  const sections = SECTION_ORDER.map((section) => ({
    section,
    items: entries
      .filter((e) => e.section === section)
      .sort((a, b) => KEY_ORDER.indexOf(a.key!) - KEY_ORDER.indexOf(b.key!)),
  })).filter((s) => s.items.length > 0);

  return (
    <div className="flex flex-col h-full p-m box-border" style={{ gap: 16, overflow: 'auto' }}>
      <Card theme="outlined">
        <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
          <p style={{ margin: 0 }}>{tr('settings.intro')}</p>
          <p style={{ margin: 0, fontSize: '0.85em', color: 'var(--lumo-secondary-text-color)' }}>
            {tr('settings.overrideFile')}: <code>{overrideFile || '—'}</code>
          </p>
          {!persistenceEnabled && (
            <p style={{ margin: 0, fontSize: '0.85em', color: 'var(--lumo-error-text-color)' }}>
              {tr('settings.persistence.disabled')}
            </p>
          )}
        </div>
      </Card>

      <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
        <Button theme="primary" disabled={!isDirty || saving} onClick={save}>
          {saving ? tr('settings.btn.saving') : tr('settings.btn.save')}
        </Button>
        <Button theme="secondary" disabled={!isDirty || saving} onClick={() => setDraft({})}>
          {tr('settings.btn.discard')}
        </Button>
        <Button theme="tertiary" disabled={saving || loading} onClick={load}>
          {tr('btn.refresh')}
        </Button>
        <Button theme="error tertiary" disabled={saving} onClick={resetAll}>
          {tr('settings.btn.resetAll')}
        </Button>
        {isDirty && (
          <span style={{ fontSize: '0.85em', color: 'var(--lumo-secondary-text-color)' }}>
            {tr('settings.dirty.hint')} ({dirtyKeys.length})
          </span>
        )}
      </div>

      {sections.map(({ section, items }) => (
        <Card key={section} theme="outlined">
          <div slot="title" className="font-bold">
            {sectionTitle(section)}
          </div>
          <div slot="subtitle" style={{ fontSize: '0.85em' }}>
            {sectionHint(section)}
          </div>
          <div>
            {items.map(renderRow)}
            {TTL_FIELDS[section] && (
              <div style={{ marginTop: 10, fontSize: '0.85em', color: 'var(--lumo-secondary-text-color)' }}>
                {tr('settings.effective.ttl')}: <b>{effectiveTtl(section)}</b>
              </div>
            )}
            {RESTART_REQUIRED_SECTIONS.has(section) && (
              <div
                style={{
                  marginTop: 10,
                  padding: '8px 10px',
                  borderRadius: 6,
                  fontSize: '0.85em',
                  background: 'var(--lumo-warning-color-10pct)',
                  color: 'var(--lumo-warning-text-color)',
                }}>
                {tr('settings.restart.required')}
              </div>
            )}
          </div>
        </Card>
      ))}

      {!loading && entries.length === 0 && <div>{tr('settings.notify.load.fail')}</div>}

      <div style={{ fontSize: '0.8em', color: 'var(--lumo-tertiary-text-color)' }}>{tr('settings.footnote')}</div>
    </div>
  );
}
