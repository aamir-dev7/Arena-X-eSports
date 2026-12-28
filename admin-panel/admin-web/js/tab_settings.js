const TabSettings = {
  settingsData: null,
  _busy: false,

  _num(v) {
    const n = Number(v);
    return Number.isFinite(n) ? n : 0;
  },

  _list(v) {
    return Array.isArray(v) ? v : [];
  },

  _money(n) {
    return '₹' + (Number(n) || 0).toLocaleString('en-IN');
  },

  _setText(id, text) {
    const el = document.getElementById(id);
    if (el) el.textContent = text;
  },

  _stamp() {
    return new Date().toLocaleTimeString('en-GB', { hour12: false });
  },

  _setEngine(mode) {
    const el = document.getElementById('st-engine-live');
    const state = document.getElementById('st-engine-state');
    if (!el) return;
    el.classList.toggle('is-offline', mode === 'error');
    el.classList.toggle('is-syncing', mode === 'sync');
    if (state) {
      state.textContent = mode === 'error'
        ? 'ENGINE LINK LOST'
        : mode === 'sync'
          ? 'SYNCING CONFIG'
          : 'CONFIG LIVE';
    }
  },

  _emptyBlock(code, title, hint, isError) {
    return `
      <div class="st-empty${isError ? ' st-empty--error' : ''}">
        <span class="st-empty-code mono">${esc(code)}</span>
        <span class="st-empty-title">${esc(title)}</span>
        <span class="st-empty-hint mono">${esc(hint)}</span>
      </div>
    `;
  },

  _setListsError(message) {
    const hint = 'Failed to load settings (' + message + '). Click the Settings tab to retry.';
    const banners = document.getElementById('banners-list-container');
    const promos = document.getElementById('promos-list-container');
    if (banners) banners.innerHTML = this._emptyBlock('CFG/BANNERS-ERR', 'ENGINE LINK LOST', hint, true);
    if (promos) promos.innerHTML = this._emptyBlock('CFG/PROMOS-ERR', 'ENGINE LINK LOST', hint, true);
  },

  _setSummaryUnavailable() {
    ['st-sum-maint', 'st-sum-banners', 'st-sum-promos', 'st-sum-notifs'].forEach(id => {
      this._setText(id, '--');
    });
    ['st-sum-maint-foot', 'st-sum-banners-foot', 'st-sum-promos-foot', 'st-sum-notifs-foot'].forEach(id => {
      this._setText(id, 'FEED UNAVAILABLE');
    });
    ['st-maint-meta', 'st-upi-meta', 'st-notif-meta', 'st-banners-meta', 'st-promos-meta'].forEach(id => {
      this._setText(id, 'FEED UNAVAILABLE');
    });
    this._setText('st-maint-state', 'UNKNOWN');
    const card = document.getElementById('st-sum-maint-card');
    if (card) card.classList.remove('is-active');
    this._setText('st-last-sync', '--:--:--');
  },

  async load() {
    const seq = ArenaCore.beginLoad('settings');
    this._setEngine('sync');
    try {
      const res = await ArenaCore.api('/settings');
      if (!ArenaCore.isCurrentLoad('settings', seq)) return;
      if (res && res.success) {
        this.settingsData = {
          system_config: (res.system_config && typeof res.system_config === 'object') ? res.system_config : {},
          banners: this._list(res.banners),
          promos: this._list(res.promos),
          notifications: this._list(res.notifications),
        };
        this._setEngine('live');
        this.render();
      } else {
        const message = (res && (res.error || res.message)) || 'request rejected';
        this._setEngine('error');
        ArenaCore.toast('Failed loading settings: ' + message, 'error');
        this._setSummaryUnavailable();
        this._setListsError(message);
      }
    } catch (err) {
      if (!ArenaCore.isCurrentLoad('settings', seq)) return;
      const message = err && err.message ? err.message : 'unknown error';
      this._setEngine('error');
      ArenaCore.toast('Failed loading settings: ' + message, 'error');
      this._setSummaryUnavailable();
      this._setListsError(message);
    }
  },

  bindSettingsActions() {
    const bannersList = document.getElementById('banners-list-container');
    if (!bannersList || bannersList._settingsActionsBound) return;
    bannersList._settingsActionsBound = true;
    bannersList.addEventListener('click', (e) => {
      const btn = e.target.closest('button[data-action]');
      if (!btn || !bannersList.contains(btn)) return;
      if (btn.dataset.action === 'delete-banner') this.deleteBanner(btn.dataset.id);
    });
  },

  _syncMaintVisual(isMaintenance) {
    const stateEl = document.getElementById('st-maint-state');
    const card = document.getElementById('st-sum-maint-card');
    const mSwitch = document.getElementById('switch-maintenance');
    if (stateEl) stateEl.textContent = isMaintenance ? 'ACTIVE' : 'INACTIVE';
    if (card) card.classList.toggle('is-active', !!isMaintenance);
    if (mSwitch) mSwitch.checked = !!isMaintenance;
  },

  renderSummary() {
    if (!this.settingsData) return;
    const cfg = this.settingsData.system_config || {};
    const banners = this._list(this.settingsData.banners);
    const promos = this._list(this.settingsData.promos);
    const notifications = this._list(this.settingsData.notifications);

    const maint = cfg.maintenance === true;
    this._setText('st-sum-maint', maint ? 'ACTIVE' : 'INACTIVE');
    this._setText('st-sum-maint-foot', maint ? 'APP ACCESS RESTRICTED' : 'APP ACCESS OPEN');
    this._setText('st-maint-meta', maint ? 'ARMED // GLOBAL BLOCK' : 'DISARMED // NORMAL OPERATION');
    this._syncMaintVisual(maint);

    const bannersWithUrl = banners.filter(b => b && b.imageUrl).length;
    this._setText('st-sum-banners', String(banners.length));
    this._setText(
      'st-sum-banners-foot',
      bannersWithUrl + ' WITH IMAGE URL // ' + (banners.length - bannersWithUrl) + ' MISSING'
    );
    this._setText('st-banners-meta', banners.length + ' REGISTERED // HOME SURFACE');

    let activePromos = 0;
    let usedTotal = 0;
    let maxTotal = 0;
    promos.forEach(p => {
      if (!p) return;
      if (p.active !== false) activePromos += 1;
      usedTotal += this._num(p.usedCount);
      maxTotal += this._num(p.maxUses);
    });
    this._setText('st-sum-promos', String(promos.length));
    this._setText(
      'st-sum-promos-foot',
      activePromos + ' ACTIVE // ' + usedTotal + ' / ' + maxTotal + ' REDEEMED'
    );
    this._setText('st-promos-meta', promos.length + ' ISSUED // ' + activePromos + ' ACTIVE');

    let lastDispatch = 0;
    notifications.forEach(n => {
      const ts = this._num(n && n.dispatchedAt);
      if (ts > lastDispatch) lastDispatch = ts;
    });
    const lastDispatchLabel = lastDispatch > 0
      ? new Date(lastDispatch).toLocaleString('en-GB', { hour12: false })
      : 'NO DISPATCH ON RECORD';
    this._setText('st-sum-notifs', String(notifications.length));
    this._setText(
      'st-sum-notifs-foot',
      notifications.length > 0 ? 'LATEST ' + lastDispatchLabel : 'NO BROADCASTS LOGGED'
    );
    this._setText(
      'st-notif-meta',
      notifications.length > 0 ? notifications.length + ' LOGGED // LATEST ' + lastDispatchLabel : 'NO BROADCASTS LOGGED'
    );

    const upiId = cfg.upiId || '';
    const engineUrl = cfg.engineUrl || cfg.youpiServerUrl || '';
    const upiConfigured = !!(String(upiId).trim() && String(cfg.payeeName || '').trim());
    this._setText(
      'st-upi-meta',
      (upiConfigured ? 'UPI CONFIGURED' : 'UPI NOT CONFIGURED') + ' // ' + (engineUrl ? 'ENGINE LINK SET' : 'ENGINE LINK MISSING')
    );
  },

  render() {
    if (!this.settingsData) return;
    this.bindSettingsActions();
    const cfg = this.settingsData.system_config || {};

    const mSwitch = document.getElementById('switch-maintenance');
    if (mSwitch) mSwitch.checked = cfg.maintenance === true;

    const upiIdInput = document.getElementById('setting-upi-id');
    const payeeNameInput = document.getElementById('setting-payee-name');
    if (upiIdInput) upiIdInput.value = cfg.upiId || '';
    if (payeeNameInput) payeeNameInput.value = cfg.payeeName || '';
    const engineUrlInput = document.getElementById('setting-engine-url');
    if (engineUrlInput) engineUrlInput.value = cfg.engineUrl || cfg.youpiServerUrl || '';

    this.renderSummary();
    this.renderBanners();
    this.renderPromos();
    this._setText('st-last-sync', this._stamp());
  },

  renderBanners() {
    const el = document.getElementById('banners-list-container');
    if (!el) return;
    const banners = this._list(this.settingsData && this.settingsData.banners);
    if (banners.length === 0) {
      el.innerHTML = this._emptyBlock(
        'BANNERS/00',
        'NO ACTIVE HOME BANNERS',
        'Add a banner with title and image URL to populate the app home screen.'
      );
      return;
    }

    el.innerHTML = banners.map((b, idx) => {
      const banner = b || {};
      const id = banner.id || '';
      const title = banner.title || 'Untitled banner';
      const imageUrl = banner.imageUrl || '';
      const route = banner.actionRoute || '';
      const created = this._num(banner.createdAt);
      const createdLabel = created > 0
        ? new Date(created).toLocaleString('en-GB', { hour12: false })
        : 'NO TIMESTAMP';

      return `
        <div class="st-row">
          <div class="st-row-main">
            <div class="st-row-top">
              <span class="st-row-index mono">${esc(String(idx + 1).padStart(2, '0'))}</span>
              <span class="st-row-title">${esc(title)}</span>
              ${route ? `<span class="st-row-tag mono">${esc(route)}</span>` : ''}
            </div>
            <div class="st-row-sub mono" title="${esc(imageUrl)}">${esc(imageUrl || 'NO IMAGE URL')}</div>
            <div class="st-row-meta mono">CREATED ${esc(createdLabel)}</div>
          </div>
          ${id
            ? `<button type="button" class="st-act st-act--crimson" data-action="delete-banner" data-id="${esc(id)}" title="Delete banner ${esc(title)}">DELETE</button>`
            : '<span class="st-closed mono">NO ID</span>'}
        </div>
      `;
    }).join('');
  },

  renderPromos() {
    const el = document.getElementById('promos-list-container');
    if (!el) return;
    const promos = this._list(this.settingsData && this.settingsData.promos);
    if (promos.length === 0) {
      el.innerHTML = this._emptyBlock(
        'PROMOS/00',
        'NO PROMO CODES ISSUED',
        'Activate a bonus code to make it redeemable in the app.'
      );
      return;
    }

    el.innerHTML = promos.map((p, idx) => {
      const promo = p || {};
      const code = promo.code || promo.id || '';
      const active = promo.active !== false;
      const bonus = this._num(promo.bonusAmount);
      const used = Math.max(0, this._num(promo.usedCount));
      const max = Math.max(0, this._num(promo.maxUses));
      const pct = max > 0 ? Math.min(100, Math.round((used / max) * 100)) : 0;
      const exhausted = max > 0 && used >= max;
      const statusLabel = !active ? 'PAUSED' : exhausted ? 'EXHAUSTED' : 'ACTIVE';
      const statusTone = !active ? 'dim' : exhausted ? 'amber' : 'mint';

      return `
        <div class="st-row">
          <div class="st-row-main">
            <div class="st-row-top">
              <span class="st-row-index mono">${esc(String(idx + 1).padStart(2, '0'))}</span>
              <span class="st-row-title mono">${esc(code || 'NO CODE')}</span>
              <span class="st-row-bonus mono">+${esc(this._money(bonus))}</span>
              <span class="st-mark st-mark--${statusTone}"><i aria-hidden="true"></i>${statusLabel}</span>
            </div>
            <div class="st-meter" role="img" aria-label="${esc(used + ' of ' + max + ' uses redeemed')}"><span style="width:${pct}%"></span></div>
            <div class="st-row-meta mono">USED ${esc(used)} / ${esc(max)} // ${pct}% REDEEMED</div>
          </div>
        </div>
      `;
    }).join('');
  },

  async handleMaintenanceToggle(e) {
    const checkbox = e.target;
    const isMaintenance = checkbox.checked;
    if (this._busy) {
      checkbox.checked = !isMaintenance;
      this._syncMaintVisual(this.settingsData && this.settingsData.system_config && this.settingsData.system_config.maintenance === true);
      return;
    }
    if (isMaintenance && !confirm('Enable MAINTENANCE MODE?\n\nThe entire Arena X app will be blocked for all players (logins and match joining fail) until maintenance is turned off.')) {
      checkbox.checked = false;
      this._syncMaintVisual(this.settingsData && this.settingsData.system_config && this.settingsData.system_config.maintenance === true);
      return;
    }
    const previous = this.settingsData && this.settingsData.system_config && this.settingsData.system_config.maintenance === true;
    this._busy = true;
    checkbox.disabled = true;
    try {
      const res = await ArenaCore.api('/settings/maintenance', {
        method: 'POST',
        body: JSON.stringify({ maintenance: isMaintenance }),
      });
      if (res && res.success) {
        if (this.settingsData) {
          this.settingsData.system_config = this.settingsData.system_config || {};
          this.settingsData.system_config.maintenance = isMaintenance;
          this.renderSummary();
        } else {
          this._syncMaintVisual(isMaintenance);
        }
        ArenaCore.toast(res.message, isMaintenance ? 'warning' : 'success');
      } else {
        this._syncMaintVisual(previous);
      }
    } catch (err) {
      ArenaCore.toast('Failed: ' + err.message, 'error');
      this._syncMaintVisual(previous);
    } finally {
      this._busy = false;
      checkbox.disabled = false;
    }
  },

  async handleUpiSubmit(e) {
    e.preventDefault();
    if (this._busy) return;
    const upiId = document.getElementById('setting-upi-id').value.trim();
    const payeeName = document.getElementById('setting-payee-name').value.trim();
    const engineUrlEl = document.getElementById('setting-engine-url');
    const engineUrl = engineUrlEl ? engineUrlEl.value.trim() : '';

    this._busy = true;
    try {
      const res = await ArenaCore.api('/settings/upi', {
        method: 'POST',
        body: JSON.stringify({ upi_id: upiId, payee_name: payeeName, engineUrl }),
      });
      if (res && res.success) {
        if (this.settingsData) {
          this.settingsData.system_config = this.settingsData.system_config || {};
          this.settingsData.system_config.upiId = upiId;
          this.settingsData.system_config.payeeName = payeeName;
          if (engineUrl) this.settingsData.system_config.engineUrl = engineUrl;
          this.renderSummary();
        }
        ArenaCore.toast('Merchant UPI settings saved and synced!', 'success');
      }
    } catch (err) {
      ArenaCore.toast('Failed: ' + err.message, 'error');
    } finally {
      this._busy = false;
    }
  },

  async handleAddBanner(e) {
    e.preventDefault();
    if (this._busy) return;
    const title = document.getElementById('banner-title').value.trim();
    const imageUrl = document.getElementById('banner-url').value.trim();
    if (!title || !imageUrl) return;

    this._busy = true;
    try {
      const res = await ArenaCore.api('/settings/banners', {
        method: 'POST',
        body: JSON.stringify({ title, image_url: imageUrl }),
      });
      if (res && res.success) {
        ArenaCore.toast('Banner added!', 'success');
        document.getElementById('form-add-banner').reset();
        this.load();
      }
    } catch (err) {
      ArenaCore.toast('Failed: ' + err.message, 'error');
    } finally {
      this._busy = false;
    }
  },

  async deleteBanner(id) {
    if (this._busy || !id) return;
    if (!confirm('Delete this banner?')) return;
    this._busy = true;
    try {
      const res = await ArenaCore.api(`/settings/banners/${encodeURIComponent(id)}`, { method: 'DELETE' });
      if (res && res.success) {
        ArenaCore.toast('Banner deleted', 'info');
        this.load();
      }
    } catch (err) {
      ArenaCore.toast('Failed: ' + err.message, 'error');
    } finally {
      this._busy = false;
    }
  },

  async handleCreatePromo(e) {
    e.preventDefault();
    if (this._busy) return;
    const code = document.getElementById('promo-code').value.trim();
    const bonus = parseFloat(document.getElementById('promo-bonus').value) || 0;
    const maxUses = parseInt(document.getElementById('promo-max-uses').value) || 100;

    if (!code || bonus <= 0) {
      ArenaCore.toast('Invalid promo parameters', 'warning');
      return;
    }

    this._busy = true;
    try {
      const res = await ArenaCore.api('/settings/promos', {
        method: 'POST',
        body: JSON.stringify({ code, bonus_amount: bonus, max_uses: maxUses }),
      });
      if (res && res.success) {
        ArenaCore.toast(`Promo code ${code} activated!`, 'success');
        document.getElementById('form-create-promo').reset();
        this.load();
      }
    } catch (err) {
      ArenaCore.toast('Failed: ' + err.message, 'error');
    } finally {
      this._busy = false;
    }
  },

  applyTemplate(key) {
    const templates = {
      creds: {
        title: "Room ID & Password Available Soon",
        body: "Room ID & Password will be released in 15 minutes! Please launch Free Fire and prepare your squad."
      },
      mega: {
        title: "Mega Esports Tournament Live!",
        body: "High-stakes Battle Royale matches are kicking off tonight with massive cash prize pools. Reserve your slot now!"
      },
      maint: {
        title: "Scheduled Server Maintenance",
        body: "Arena X servers will undergo a brief 10-minute performance upgrade. Match scores and balances remain 100% safe."
      },
      cashback: {
        title: "100% Deposit Cashback Active!",
        body: "Add ₹50 or more to your wallet today and receive instant bonus cash credited directly to your account balance."
      },
      anticheat: {
        title: "Anti-Cheat & Fair Play Notice",
        body: "Hackers and script users are permanently banned with all funds forfeited. Play fair and respect the arena."
      },
      payout: {
        title: "Instant UPI Payouts Completed",
        body: "All pending tournament winnings and withdrawal requests have been verified and processed directly to UPI accounts."
      }
    };

    const tmpl = templates[key];
    if (tmpl) {
      document.getElementById('notif-title').value = tmpl.title;
      document.getElementById('notif-body').value = tmpl.body;
      ArenaCore.toast(`Loaded '${tmpl.title}' template!`, 'info');
    }
  },

  async handleBroadcastSubmit(e) {
    e.preventDefault();
    if (this._busy) return;
    const title = document.getElementById('notif-title').value.trim();
    const body = document.getElementById('notif-body').value.trim();
    const target = document.getElementById('notif-target').value.trim() || 'ALL';

    if (!title || !body) {
      ArenaCore.toast('Please provide notification title and body', 'warning');
      return;
    }

    this._busy = true;
    try {
      const res = await ArenaCore.api('/settings/notifications', {
        method: 'POST',
        body: JSON.stringify({ title, body, target }),
      });
      if (res && res.success) {
        ArenaCore.toast('In-app notification broadcasted to all active players!', 'success');
        document.getElementById('form-broadcast-notif').reset();
        if (this.settingsData && res.notification) {
          this.settingsData.notifications = this._list(this.settingsData.notifications).concat([res.notification]);
          this.renderSummary();
          this._setText('st-last-sync', this._stamp());
        } else {
          this.load();
        }
      }
    } catch (err) {
      ArenaCore.toast('Failed: ' + err.message, 'error');
    } finally {
      this._busy = false;
    }
  }
};

window.addEventListener('DOMContentLoaded', () => {
  const mSwitch = document.getElementById('switch-maintenance');
  if (mSwitch) mSwitch.onchange = (e) => TabSettings.handleMaintenanceToggle(e);

  const upiForm = document.getElementById('form-upi-config');
  if (upiForm) upiForm.onsubmit = (e) => TabSettings.handleUpiSubmit(e);

  const bannerForm = document.getElementById('form-add-banner');
  if (bannerForm) bannerForm.onsubmit = (e) => TabSettings.handleAddBanner(e);

  const promoForm = document.getElementById('form-create-promo');
  if (promoForm) promoForm.onsubmit = (e) => TabSettings.handleCreatePromo(e);

  const notifForm = document.getElementById('form-broadcast-notif');
  if (notifForm) notifForm.onsubmit = (e) => TabSettings.handleBroadcastSubmit(e);
});

window.TabSettings = TabSettings;
