import { createMenuItems, useViewConfig } from '@vaadin/hilla-file-router/runtime.js';
import { effect, signal } from '@vaadin/hilla-react-signals';
import { AppLayout, DrawerToggle, Icon, SideNav, SideNavItem, Button, Select } from '@vaadin/react-components';
import { Suspense, useEffect, useState } from 'react';
import { Outlet, useLocation, useNavigate } from 'react-router';
import { EndpointService } from 'Frontend/generated/endpoints';
import type LocaleInfo from 'Frontend/generated/com/github/laplusijns/LocaleInfo.js';
import { i18n, key, translate } from '@vaadin/hilla-react-i18n';
// Document title signal
const documentTitleSignal = signal('');
const LOCALE_STORAGE_KEY = 'language';

/**
 * 把任意語系代號收斂到本專案實際提供的兩種（en / zh_TW）。
 *
 * 專案只有 translations_en 與 translations_zh_TW 兩份翻譯，一旦傳入 zh、zh-CN
 * 這類沒有對應檔案的代號，Hilla 查不到任何字串，整頁會顯示成「!zh: <key>」。
 */
function normalizeLocale(raw: string | null | undefined): string {
  const value = (raw ?? '').toLowerCase();
  if (value.startsWith('zh')) return 'zh_TW';
  return 'en';
}

// 在第一次畫面渲染前就把語系定好，避免先閃一下「!zh: <key>」再被修正。
i18n.setLanguage(normalizeLocale(localStorage.getItem(LOCALE_STORAGE_KEY) || navigator.language));

const savedTheme = localStorage.getItem('darkMode');
const darkModeSignal = signal(savedTheme === 'true');
effect(() => {
  document.title = i18n.translateDynamic(documentTitleSignal.value).value;
  document.documentElement.setAttribute('theme', darkModeSignal.value ? 'dark' : 'light');
  localStorage.setItem('darkMode', darkModeSignal.value ? 'true' : 'false');
});
(globalThis as any).Vaadin.documentTitleSignal = documentTitleSignal;

export default function MainLayout() {
  const currentTitle = useViewConfig()?.title;
  const navigate = useNavigate();
  const location = useLocation();

  const [localeItems, setLocaleItems] = useState<{ label: string; value: string }[]>([]);
  const [selectedLocale, setSelectedLocale] = useState<string>();

  // 初始化主題，優先使用 localStorage
  useEffect(() => {
    const savedTheme = localStorage.getItem('darkMode');
    darkModeSignal.value = savedTheme === 'true';

    const savedLocale = localStorage.getItem(LOCALE_STORAGE_KEY) ?? '';

    EndpointService.locales().then((localInfos: LocaleInfo[]) => {
      const items = localInfos.map((locale) => ({
        label: locale.name, // 顯示名稱
        value: locale.code, // 代號
      }));
      setLocaleItems(items);
      // 預設語系：優先用使用者上次選的，其次跟隨瀏覽器語系，最後才退回後端提供的第一個。
      // 先經過 normalizeLocale，讓舊版殘留的 zh / 空字串也能自我修正。
      const preferred = normalizeLocale(savedLocale || navigator.language);
      const defaultLocale = items.find((i) => i.value === preferred)?.value ?? items[0]?.value ?? 'en';
      setSelectedLocale(defaultLocale);
      document.documentElement.lang = defaultLocale;
      // 一定要主動設定：不設定的話 Hilla 會回落到瀏覽器語系（例如 zh），
      // 而專案沒有對應的翻譯檔，整頁就會變成「!zh: <key>」
      i18n.setLanguage(defaultLocale);
      localStorage.setItem(LOCALE_STORAGE_KEY, defaultLocale);
    });
  }, []);

  // 更新 document title
  useEffect(() => {
    if (currentTitle) {
      documentTitleSignal.value = currentTitle;
    }
  }, [currentTitle]);

  const toggleDarkMode = () => {
    darkModeSignal.value = !darkModeSignal.value;
  };
  const onLocaleChange = (e: CustomEvent) => {
    const raw = e.detail.value as string | undefined;
    // Select 第一次渲染會先拋一次空值事件，那不是使用者的選擇，忽略它，
    // 否則會把初始化算好的語系覆蓋掉
    if (!raw) return;

    const value = normalizeLocale(raw);

    setSelectedLocale(value);
    i18n.setLanguage(value);
    document.documentElement.lang = value;
    localStorage.setItem(LOCALE_STORAGE_KEY, value);
  };

  return (
    <AppLayout primarySection="drawer">
      {/* Drawer */}
      <div slot="drawer" className="flex flex-col justify-between h-full p-m">
        <header className="flex flex-col gap-m">
          <span className="font-semibold text-l">jocb</span>
          <div>
            <Button theme="contrast" onClick={toggleDarkMode}>
              <Icon src={darkModeSignal.value ? 'line-awesome/svg/sun-solid.svg' : 'line-awesome/svg/moon-solid.svg'} />
              {darkModeSignal.value ? translate(key`btn.swtich.light`) : translate(key`btn.swtich.dark`)}
            </Button>
            <Select label="Language" items={localeItems} onValueChanged={onLocaleChange} value={selectedLocale} />
          </div>
          <SideNav onNavigate={({ path }) => navigate(path!)} location={location}>
            {createMenuItems().map(({ to, title, icon }) => (
              <SideNavItem path={to.substring(1)} key={to}>
                {icon ? <Icon src={icon} slot="prefix" /> : <></>}
                {i18n.translateDynamic(title)}
              </SideNavItem>
            ))}
          </SideNav>
        </header>
      </div>

      {/* Navbar */}
      <DrawerToggle slot="navbar" aria-label="Menu toggle"></DrawerToggle>
      <h1 slot="navbar" className="text-l m-0">
        {i18n.translateDynamic(documentTitleSignal.value)}
      </h1>

      {/* Main content */}
      <Suspense>
        <Outlet />
      </Suspense>
    </AppLayout>
  );
}
