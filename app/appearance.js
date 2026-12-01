(() => {
  const modes = ['auto', 'light', 'dark'];
  function preference() {
    try { const mode = JSON.parse(localStorage.getItem('tg-theme')); return modes.includes(mode) ? mode : 'auto'; }
    catch { return 'auto'; }
  }
  function apply() {
    const mode = preference(), hour = new Date().getHours();
    const day = mode === 'light' || (mode === 'auto' && hour >= 6 && hour < 18);
    const root = document.documentElement;
    root.dataset.appearance = day ? 'light' : 'dark';
    root.style.colorScheme = root.dataset.appearance;
    if (document.body) {
      document.body.classList.toggle('light', day);
      document.body.classList.toggle('tg-light', day);
    }
    document.querySelector('meta[name="theme-color"]')?.setAttribute('content',day?'#fffcf0':'#17161a');
  }
  window.ToolGiAppearance = {
    set(mode) {
      if (!modes.includes(mode)) return;
      try {localStorage.setItem('tg-theme',JSON.stringify(mode));} catch {}
      apply();
    },
    choose() {
      if (window.ToolGiNavigate) { window.ToolGiNavigate('appearance'); return; }
      this.set(modes[(modes.indexOf(preference()) + 1) % modes.length]);
    }
  };
  apply();
  document.addEventListener('DOMContentLoaded',apply);
  window.addEventListener('pageshow',apply);
  window.addEventListener('storage',apply);
  setInterval(apply,60000);
})();
