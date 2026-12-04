import React, { createContext, useContext, useState, useEffect } from 'react';

export type TTheme = 'light' | 'dark';
export type TThemePreference = 'light' | 'dark' | 'system';

interface IThemeContextType {
  theme: TTheme;
  themePreference: TThemePreference;
  toggleTheme: () => void;
  setTheme: (theme: TTheme) => void;
  setThemePreference: (pref: TThemePreference) => void;
}

const THEME_STORAGE_KEY = 'restaurantos_theme';
const ThemeContext = createContext<IThemeContextType | undefined>(undefined);

function getSystemTheme(): TTheme {
  if (typeof window === 'undefined' || !window.matchMedia) return 'light';
  return window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light';
}

function getInitialPreference(): TThemePreference {
  if (typeof window === 'undefined') return 'light';
  const saved = localStorage.getItem(THEME_STORAGE_KEY);
  if (saved === 'light' || saved === 'dark' || saved === 'system') {
    return saved;
  }
  return 'system';
}

export const ThemeProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [themePreference, setThemePrefState] = useState<TThemePreference>(getInitialPreference);
  const [systemTheme, setSystemTheme] = useState<TTheme>(getSystemTheme);

  const resolvedTheme: TTheme = themePreference === 'system' ? systemTheme : themePreference;

  useEffect(() => {
    if (typeof window === 'undefined' || !window.matchMedia) return;
    const media = window.matchMedia('(prefers-color-scheme: dark)');
    const handleChange = (e: MediaQueryListEvent) => {
      setSystemTheme(e.matches ? 'dark' : 'light');
    };
    media.addEventListener('change', handleChange);
    return () => media.removeEventListener('change', handleChange);
  }, []);

  useEffect(() => {
    const root = window.document.documentElement;
    root.classList.remove('light', 'dark');
    root.classList.add(resolvedTheme);
    root.setAttribute('data-theme', resolvedTheme);
    root.style.colorScheme = resolvedTheme;
    try {
      localStorage.setItem(THEME_STORAGE_KEY, themePreference);
    } catch (_) {}
  }, [resolvedTheme, themePreference]);

  const toggleTheme = () => {
    setThemePrefState(resolvedTheme === 'light' ? 'dark' : 'light');
  };

  const setTheme = (nextTheme: TTheme) => {
    setThemePrefState(nextTheme);
  };

  const setThemePreference = (pref: TThemePreference) => {
    setThemePrefState(pref);
  };

  return (
    <ThemeContext.Provider
      value={{
        theme: resolvedTheme,
        themePreference,
        toggleTheme,
        setTheme,
        setThemePreference,
      }}
    >
      {children}
    </ThemeContext.Provider>
  );
};

export const useTheme = () => {
  const context = useContext(ThemeContext);
  if (!context) {
    throw new Error('useTheme must be used within a ThemeProvider');
  }
  return context;
};
export default ThemeContext;
