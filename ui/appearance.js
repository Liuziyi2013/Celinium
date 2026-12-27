'use strict';
// Resolve the two local display preferences before painting the first frame.
const Appearance = (() => {
  const root = document.documentElement;
  const dark = matchMedia('(prefers-color-scheme: dark)');
  const reduce = matchMedia('(prefers-reduced-motion: reduce)');
  function read(key) {
    try { return localStorage.getItem('celinium.' + key); } catch { return null; }
  }
  function save(key, value) {
    try { localStorage.setItem('celinium.' + key, value); } catch { /* session only */ }
  }
  const options = ['system', 'light', 'dark'];
  let theme = read('theme');
  if (!options.includes(theme)) theme = 'system';
  let paused = read('motion') === 'off';
  function apply() {
    root.dataset.theme = theme === 'system' ? (dark.matches ? 'dark' : 'light') : theme;
    root.dataset.motion = paused || reduce.matches ? 'off' : 'on';
    root.style.colorScheme = root.dataset.theme;
    document.dispatchEvent(new Event('appearancechange'));
  }
  dark.addEventListener('change', apply);
  reduce.addEventListener('change', apply);
  apply();
  return {
    get theme() { return theme; },
    get isDark() { return root.dataset.theme === 'dark'; },
    get playing() { return root.dataset.motion === 'on'; },
    get reduced() { return reduce.matches; },
    setTheme(choice) {
      if (!options.includes(choice)) return;
      theme = choice;
      save('theme', choice);
      apply();
    },
    toggleMotion() {
      if (reduce.matches) return;
      paused = !paused;
      save('motion', paused ? 'off' : 'on');
      apply();
    }
  };
})();
