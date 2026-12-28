const ArenaAuth = {
  portal: null,
  errorEl: null,
  form: null,

  init() {
    this.portal = document.getElementById('login-portal');
    this.errorEl = document.getElementById('login-error');
    this.form = document.getElementById('login-form');

    if (this.form) {
      this.form.addEventListener('submit', (e) => this.handleSubmit(e));
    }

    this.bindDelegatedActions();

    const lockBtn = document.getElementById('btn-lock');
    if (lockBtn) {
      lockBtn.addEventListener('click', () => this.handleLock());
    }

    const togglePwd = document.getElementById('toggle-password');
    const pwdInput = document.getElementById('login-password');
    if (togglePwd && pwdInput) {
      togglePwd.addEventListener('click', () => {
        const show = pwdInput.type === 'password';
        pwdInput.type = show ? 'text' : 'password';
        togglePwd.setAttribute('aria-label', show ? 'Hide password' : 'Show password');
      });
    }

    // Check if token exists and is valid
    if (ArenaCore.token) {
      this.verifyToken();
    } else {
      this.showLogin();
    }
  },

  // CSP (`script-src 'self'`) blocks inline onclick/onchange attributes, so the
  // markup declares data-action/data-* and these delegated listeners dispatch it.
  bindDelegatedActions() {
    document.addEventListener('click', (e) => {
      const el = e.target instanceof Element ? e.target.closest('[data-action]') : null;
      if (!el) return;
      if (el.dataset.action === 'apply-template') {
        // TabSettings is defined by tab_settings.js, which loads after auth.js,
        // so resolve it at click time instead of binding directly.
        window.TabSettings?.applyTemplate(el.dataset.template);
      }
    });

    document.addEventListener('change', (e) => {
      const el = e.target instanceof Element ? e.target.closest('[data-action]') : null;
      if (!el) return;
      if (el.dataset.action === 'sync-ban-reason') {
        const reasonInput = document.getElementById('ban-reason');
        if (reasonInput) reasonInput.value = el.value;
      }
    });
  },

  async verifyToken() {
    try {
      const data = await ArenaCore.api('/auth/verify');
      if (data.success) {
        const emailLabel = document.getElementById('admin-email-label');
        if (emailLabel && data.email) emailLabel.textContent = data.email;
        this.hideLogin();
        ArenaCore.switchTab(ArenaCore.activeTab || 'analytics');
      } else {
        this.showLogin();
      }
    } catch {
      this.showLogin();
    }
  },

  async handleSubmit(e) {
    e.preventDefault();
    const email = document.getElementById('login-email').value.trim();
    const password = document.getElementById('login-password').value;

    if (!email || !password) {
      this.showError('Please fill in both fields.');
      return;
    }

    const submitBtn = document.getElementById('btn-login-submit');
    submitBtn.disabled = true;
    submitBtn.textContent = 'Authenticating...';
    this.hideError();

    try {
      const res = await fetch('/api/auth/login', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email, password, totp: (document.getElementById('login-totp')?.value || '').trim() }),
      });

      const data = await res.json();
      if (res.ok && data.success && data.token) {
        ArenaCore.token = data.token;
        sessionStorage.setItem('arena_admin_token', data.token);
        const emailLabel = document.getElementById('admin-email-label');
        if (emailLabel) emailLabel.textContent = data.email || email;
        this.hideLogin();
        ArenaCore.toast('Welcome, Master Admin', 'success');
        ArenaCore.switchTab('analytics');
      } else {
        this.showError(data.error || 'Authentication rejected');
        // Same treatment as the password: never keep submitted secrets in the DOM
        // after a rejected attempt (a stale 2FA code is useless anyway).
        const pwdInput = document.getElementById('login-password');
        if (pwdInput) pwdInput.value = '';
        const totpInput = document.getElementById('login-totp');
        if (totpInput) totpInput.value = '';
      }
    } catch {
      this.showError('Connection error to Rust Engine.');
    } finally {
      submitBtn.disabled = false;
      submitBtn.textContent = 'Sign In';
    }
  },

  async handleLock() {
    try {
      await ArenaCore.api('/auth/logout', { method: 'POST' });
    } catch (_) {}

    ArenaCore.token = '';
    sessionStorage.removeItem('arena_admin_token');
    const emailLabel = document.getElementById('admin-email-label');
    if (emailLabel) emailLabel.textContent = 'Signed out';
    this.showLogin();
    ArenaCore.toast('Admin session locked', 'info');
  },

  showLogin() {
    if (this.portal) {
      this.portal.classList.remove('hidden');
    }
    const pwdInput = document.getElementById('login-password');
    if (pwdInput) pwdInput.value = '';
    const totpInput = document.getElementById('login-totp');
    if (totpInput) totpInput.value = '';
  },

  hideLogin() {
    if (this.portal) {
      this.portal.classList.add('hidden');
    }
  },

  showError(msg) {
    if (this.errorEl) {
      this.errorEl.textContent = msg;
      this.errorEl.style.display = 'block';
    }
  },

  hideError() {
    if (this.errorEl) {
      this.errorEl.style.display = 'none';
    }
  }
};

window.ArenaAuth = ArenaAuth;
