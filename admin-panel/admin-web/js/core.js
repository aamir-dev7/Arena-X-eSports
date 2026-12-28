function esc(value) {
  return String(value ?? '').replace(/[&<>"']/g, c => ({
    '&': '&amp;',
    '<': '&lt;',
    '>': '&gt;',
    '"': '&quot;',
    "'": '&#39;'
  }[c]));
}
window.esc = esc;

const ArenaCore = {
  token: sessionStorage.getItem('arena_admin_token') || '',
  activeTab: 'analytics',
  _loadSeq: {},

  beginLoad(tab) {
    this._loadSeq[tab] = (this._loadSeq[tab] || 0) + 1;
    return this._loadSeq[tab];
  },

  isCurrentLoad(tab, seq) {
    return this._loadSeq[tab] === seq;
  },

  async api(path, options = {}) {
    const headers = options.headers || {};
    if (this.token) {
      headers['Authorization'] = `Bearer ${this.token}`;
      headers['x-admin-token'] = this.token;
    }
    if (!(options.body instanceof FormData)) {
      headers['Content-Type'] = 'application/json';
    }

    try {
      const res = await fetch(`/api${path}`, {
        ...options,
        headers,
      });

      if (res.status === 401) {
        this.token = '';
        sessionStorage.removeItem('arena_admin_token');
        ArenaAuth.showLogin();
        throw new Error('Session expired or unauthorized');
      }

      const data = await res.json();
      if (!res.ok) {
        throw new Error(data.error || 'Request failed');
      }
      return data;
    } catch (err) {
      console.error(`[API Error ${path}]:`, err);
      throw err;
    }
  },

  toast(message, type = 'info') {
    const container = document.getElementById('toast-container');
    if (!container) return;

    const el = document.createElement('div');
    el.className = `toast toast-${type}`;
    const span = document.createElement('span');
    span.textContent = String(message ?? '');
    el.appendChild(span);
    container.appendChild(el);

    setTimeout(() => {
      el.style.opacity = '0';
      el.style.transform = 'translateY(10px) scale(0.95)';
      setTimeout(() => el.remove(), 250);
    }, 3500);
  },

  openModal(modalId) {
    const overlay = document.getElementById(modalId);
    if (overlay) {
      overlay.classList.add('active');
    }
  },

  closeModal(modalId) {
    const overlay = document.getElementById(modalId);
    if (overlay) {
      overlay.classList.remove('active');
    }
  },

  TAB_META: {
    analytics: { title: 'Analytics', subtitle: 'Live platform overview & cashflow' },
    operations: { title: 'Operations', subtitle: 'Tournaments, rooms & match results' },
    payments: { title: 'Payments', subtitle: 'Deposits, withdrawals & payouts' },
    users: { title: 'Users', subtitle: 'Player accounts & enforcement' },
    settings: { title: 'Settings', subtitle: 'Platform configuration & merchant details' }
  },

  syncChrome(tabName) {
    const meta = this.TAB_META[tabName];
    const title = document.getElementById('page-title');
    const sub = document.getElementById('page-subtitle');
    if (meta && title) title.textContent = meta.title;
    if (meta && sub) sub.textContent = meta.subtitle;
    document.title = meta ? `${meta.title} — Arena X Admin` : 'Arena X — Admin Command Center';
    this.closeDrawer();
  },

  openDrawer() {
    const sidebar = document.getElementById('sidebar');
    const backdrop = document.getElementById('drawer-backdrop');
    const btn = document.getElementById('btn-drawer');
    if (!sidebar) return;
    sidebar.classList.add('open');
    if (backdrop) { backdrop.hidden = false; requestAnimationFrame(() => backdrop.classList.add('show')); }
    if (btn) btn.setAttribute('aria-expanded', 'true');
    document.body.style.overflow = 'hidden';
  },

  closeDrawer() {
    const sidebar = document.getElementById('sidebar');
    const backdrop = document.getElementById('drawer-backdrop');
    const btn = document.getElementById('btn-drawer');
    if (sidebar) sidebar.classList.remove('open');
    if (backdrop) {
      backdrop.classList.remove('show');
      setTimeout(() => { backdrop.hidden = true; }, 220);
    }
    if (btn) btn.setAttribute('aria-expanded', 'false');
    document.body.style.overflow = '';
  },

  // Mirrors table headers into data-labels so rows can render as cards on phones.
  initTableCards() {
    const decorateRows = (table) => {
      const heads = Array.from(table.querySelectorAll('thead th')).map(th => (th.textContent || '').trim());
      if (!heads.length) return;
      table.querySelectorAll('tbody tr').forEach(tr => {
        const cells = Array.from(tr.children);
        if (cells.length === 1 && cells[0].hasAttribute('colspan')) {
          tr.classList.add('row-empty');
          return;
        }
        cells.forEach((td, i) => {
          if (td.tagName !== 'TD') return;
          if (!td.dataset.label) td.dataset.label = heads[i] || '';
        });
      });
    };
    const decorate = (table) => {
      if (!table) return;
      table.classList.add('cardified');
      decorateRows(table);
    };
    document.querySelectorAll('table.data-table').forEach(decorate);
    const observer = new MutationObserver((mutations) => {
      mutations.forEach(m => {
        const table = m.target.closest ? m.target.closest('table.data-table') : null;
        if (table) decorateRows(table);
      });
    });
    observer.observe(document.body, { childList: true, subtree: true });
  },
  initChrome() {
    document.getElementById('btn-drawer')?.addEventListener('click', () => this.openDrawer());
    document.getElementById('btn-drawer-close')?.addEventListener('click', () => this.closeDrawer());
    document.getElementById('drawer-backdrop')?.addEventListener('click', () => this.closeDrawer());

    document.getElementById('btn-refresh')?.addEventListener('click', (e) => {
      const btn = e.currentTarget;
      btn.style.transform = 'rotate(360deg)';
      btn.style.transition = 'transform .5s var(--ease-expo)';
      setTimeout(() => { btn.style.transition = 'none'; btn.style.transform = 'none'; }, 520);
      this.toast('Refreshing ' + (this.TAB_META[this.activeTab]?.title || 'data') + '…', 'info');
      this.switchTab(this.activeTab);
    });

    // Escape closes the drawer before any modal handling
    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape') this.closeDrawer();
    });

    // Keep charts crisp when the viewport changes
    let resizeTimer = null;
    window.addEventListener('resize', () => {
      clearTimeout(resizeTimer);
      resizeTimer = setTimeout(() => {
        if (this.activeTab === 'analytics' && typeof TabAnalytics !== 'undefined' && TabAnalytics.data) {
          TabAnalytics.renderCharts?.();
        }
      }, 180);
    });

    this.syncChrome(this.activeTab);
  },

  switchTab(tabName) {
    this.activeTab = tabName;
    this.syncChrome(tabName);
    document.querySelectorAll('.nav-tab-btn').forEach(btn => {
      btn.classList.toggle('active', btn.dataset.tab === tabName);
      if (btn.dataset.tab === tabName) btn.setAttribute('aria-current', 'page');
      else btn.removeAttribute('aria-current');
    });

    document.querySelectorAll('.tab-pane').forEach(pane => {
      pane.classList.remove('active');
    });

    const target = document.getElementById(`tab-${tabName}`);
    if (target) {
      target.classList.add('active');
    }

    // Trigger Tab lifecycle loads
    if (tabName === 'analytics' && typeof TabAnalytics !== 'undefined') TabAnalytics.load();
    if (tabName === 'operations' && typeof TabOperations !== 'undefined') TabOperations.load();
    if (tabName === 'payments' && typeof TabPayments !== 'undefined') TabPayments.load();
    if (tabName === 'users' && typeof TabUsers !== 'undefined') TabUsers.load();
    if (tabName === 'settings' && typeof TabSettings !== 'undefined') TabSettings.load();
  },

  init() {
    // Tab Button Handlers
    document.querySelectorAll('.nav-tab-btn').forEach(btn => {
      btn.addEventListener('click', () => {
        this.switchTab(btn.dataset.tab);
      });
    });

    // Close buttons on all modals
    document.querySelectorAll('.modal-close-btn').forEach(btn => {
      btn.addEventListener('click', (e) => {
        const modal = e.target.closest('.modal-overlay');
        if (modal) modal.classList.remove('active');
      });
    });

    // Close modal on clicking backdrop
    document.querySelectorAll('.modal-overlay').forEach(overlay => {
      overlay.addEventListener('click', (e) => {
        if (e.target === overlay) overlay.classList.remove('active');
      });
    });

    // Click-to-copy for operational identifiers (UIDs, order IDs, UTRs)
    document.addEventListener('click', (e) => {
        const cell = e.target.closest('.data-table .mono, .data-table td.mono');
        if (!cell || !window.getSelection || window.getSelection().toString()) return;
        const text = (cell.textContent || '').trim();
        if (!text || text.length < 4 || /[₹{}]/.test(text)) return;
        navigator.clipboard?.writeText(text).then(() => {
            ArenaCore.toast('Copied: ' + text.slice(0, 24), 'info');
        }).catch(() => {});
    });

    // Escape key closes the topmost active modal
    document.addEventListener('keydown', (e) => {
      if (e.key !== 'Escape') return;
      const active = document.querySelector('.modal-overlay.active');
      if (active) {
        active.classList.remove('active');
        const trigger = document.activeElement;
        if (trigger && typeof trigger.blur === 'function') trigger.blur();
      }
    });

    this.initChrome();
    this.initTableCards();

    // Verify Session or show Login
    ArenaAuth.init();
  }
};

window.addEventListener('DOMContentLoaded', () => {
  ArenaCore.init();
});

window.ArenaCore = ArenaCore;
