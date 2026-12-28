const TabUsers = {
  users: [],
  selectedUid: null,
  _query: '',
  _busy: false,
  _loaded: false,
  _failed: false,

  money(n) {
    return '₹' + (Number(n) || 0).toLocaleString('en-IN');
  },

  _num(v) {
    const n = Number(v);
    return Number.isFinite(n) ? n : 0;
  },

  _setText(id, text) {
    const el = document.getElementById(id);
    if (el) el.textContent = text;
  },

  _stamp() {
    return new Date().toLocaleTimeString('en-GB', { hour12: false });
  },

  _setEngine(mode) {
    const el = document.getElementById('ud-engine-live');
    const state = document.getElementById('ud-engine-state');
    if (!el) return;
    el.classList.toggle('is-offline', mode === 'error');
    el.classList.toggle('is-syncing', mode === 'sync');
    if (state) {
      state.textContent = mode === 'error'
        ? 'ENGINE LINK LOST'
        : mode === 'sync'
          ? 'SYNCING DIRECTORY'
          : 'DIRECTORY LIVE';
    }
  },

  _setSummaryUnavailable() {
    ['ud-sum-accounts', 'ud-sum-banned', 'ud-sum-verified', 'ud-sum-float'].forEach(id => {
      this._setText(id, '--');
    });
    ['ud-sum-accounts-foot', 'ud-sum-banned-foot', 'ud-sum-verified-foot', 'ud-sum-float-foot'].forEach(id => {
      this._setText(id, 'FEED UNAVAILABLE');
    });
    this._setText('ud-list-meta', 'FEED UNAVAILABLE');
    this._setText('ud-search-count', '-- / --');
    this._setText('ud-last-sync', '--:--:--');
  },

  _emptyRow(code, title, hint, isError) {
    return `
      <tr class="row-empty">
        <td colspan="7" class="ud-empty-cell">
          <div class="ud-empty${isError ? ' ud-empty--error' : ''}">
            <span class="ud-empty-code">${esc(code)}</span>
            <span class="ud-empty-title">${esc(title)}</span>
            <span class="ud-empty-hint">${esc(hint)}</span>
          </div>
        </td>
      </tr>
    `;
  },

  _setTableError(message) {
    const tbody = document.getElementById('users-table-body');
    if (!tbody) return;
    tbody.innerHTML = this._emptyRow(
      'DIR/ERR',
      'ENGINE LINK LOST',
      'Failed to load users (' + message + '). Click the Users tab to retry.',
      true
    );
  },

  async load() {
    const seq = ArenaCore.beginLoad('users');
    this._setEngine('sync');
    try {
      const res = await ArenaCore.api('/users');
      if (!ArenaCore.isCurrentLoad('users', seq)) return;
      if (res && res.success) {
        this.users = Array.isArray(res.users) ? res.users : [];
        this._loaded = true;
        this._failed = false;
        this._setEngine('live');
        this._setText('ud-last-sync', this._stamp());
        this.render();
      } else {
        const message = (res && (res.error || res.message)) || 'request rejected';
        this._failed = true;
        this._setEngine('error');
        ArenaCore.toast('Failed loading users: ' + message, 'error');
        this._setSummaryUnavailable();
        this._setTableError(message);
      }
    } catch (err) {
      if (!ArenaCore.isCurrentLoad('users', seq)) return;
      const message = err && err.message ? err.message : 'unknown error';
      this._failed = true;
      this._setEngine('error');
      ArenaCore.toast('Failed loading users: ' + message, 'error');
      this._setSummaryUnavailable();
      this._setTableError(message);
    }
  },

  bindUserActions() {
    const tbody = document.getElementById('users-table-body');
    if (!tbody || tbody._usersActionsBound) return;
    tbody._usersActionsBound = true;
    tbody.addEventListener('click', (e) => {
      const btn = e.target.closest('button[data-action]');
      if (!btn || !tbody.contains(btn)) return;
      const uid = btn.dataset.id;
      const action = btn.dataset.action;
      if (!uid) return;
      if (action === 'adjust-balance') this.openAdjustBalance(uid);
      else if (action === 'ban') this.handleBanClick(uid, btn.dataset.banned === 'true');
      else if (action === 'verify') this.toggleVerify(uid, btn.dataset.verified === 'true');
      else if (action === 'credentials') this.openCredentials(uid);
      else if (action === 'delete-user') this.deleteUser(uid);
    });
  },

  renderSummary() {
    const users = Array.isArray(this.users) ? this.users : [];
    let active = 0;
    let banned = 0;
    let permanent = 0;
    let verified = 0;
    let withEmail = 0;
    let usable = 0;
    let bonus = 0;

    users.forEach(u => {
      const user = u || {};
      const isBanned = user.isBanned === true;
      if (isBanned) {
        banned += 1;
        if (this._num(user.bannedUntil) <= 0) permanent += 1;
      } else {
        active += 1;
      }
      if (user.isVerified === true) verified += 1;
      if (user.email) withEmail += 1;
      usable += this._num(user.usableBalance);
      bonus += this._num(user.bonusBalance);
    });

    this._setText('ud-sum-accounts', String(users.length));
    this._setText('ud-sum-accounts-foot', active + ' ACTIVE // ' + withEmail + ' WITH EMAIL');
    this._setText('ud-sum-banned', String(banned));
    this._setText(
      'ud-sum-banned-foot',
      banned > 0 ? permanent + ' PERMANENT // ' + (banned - permanent) + ' TIMED' : 'NO ACTIVE BANS'
    );
    this._setText('ud-sum-verified', String(verified));
    this._setText('ud-sum-verified-foot', (users.length - verified) + ' UNVERIFIED');
    this._setText('ud-sum-float', this.money(usable + bonus));
    this._setText(
      'ud-sum-float-foot',
      'USABLE ' + this.money(usable) + ' // BONUS ' + this.money(bonus)
    );
  },

  render(filterText) {
    if (typeof filterText === 'string') this._query = filterText;
    const tbody = document.getElementById('users-table-body');
    if (!tbody) return;
    this.bindUserActions();
    if (!this._loaded || this._failed) return;
    const rawQuery = this._query.trim();
    const q = rawQuery.toLowerCase();

    let list = Array.isArray(this.users) ? this.users : [];
    if (q) {
      list = list.filter(u => {
        if (!u) return false;
        const fields = [u.ign, u.email, u.displayName, u.ffUid, u.arenaUid, u.uid, u.id];
        return fields.some(v => v != null && v !== '' && String(v).toLowerCase().includes(q));
      });
    }

    this.renderSummary();
    this._setText('ud-search-count', list.length + ' / ' + this.users.length);
    this._setText(
      'ud-list-meta',
      list.length + ' SHOWN // ' + this.users.length + ' REGISTERED' + (q ? ' // FILTER ACTIVE' : '')
    );

    if (this.users.length === 0) {
      tbody.innerHTML = this._emptyRow(
        'DIR/00',
        'DIRECTORY EMPTY',
        'No registered players found. New registrations appear here automatically.'
      );
      return;
    }

    if (list.length === 0) {
      tbody.innerHTML = this._emptyRow(
        'DIR/NO-MATCH',
        'NO PLAYERS MATCH QUERY',
        'No account matches "' + rawQuery + '". Adjust or clear the search query.'
      );
      return;
    }

    tbody.innerHTML = list.map(u => {
      const user = u || {};
      const isBanned = user.isBanned === true;
      const isVerified = user.isVerified === true;
      const uid = user.uid || user.id || '';
      const name = user.displayName || user.ign || 'Player';
      const ign = user.ign || '';
      const ffUid = user.ffUid || '';
      const email = user.email || '';
      const matches = this._num(user.matchesPlayed);
      const kills = this._num(user.totalKills);
      const booyahs = this._num(user.booyahCount);

      return `
        <tr>
          <td>
            <div class="ud-player">
              <span class="ud-player-name">${esc(name)}</span>
              <span class="ud-player-email">${esc(email || 'No Email')}</span>
              ${uid ? `<span class="ud-uidline"><span class="ud-uid-tag">UID</span><span class="mono ud-player-uid" title="${esc(uid)}">${esc(uid)}</span></span>` : ''}
            </div>
          </td>
          <td class="mono ud-ign"${ign ? ' title="Click to copy IGN"' : ''}>${esc(ign || 'N/A')}</td>
          <td class="mono ud-ffuid"${ffUid ? ` title="${esc(ffUid)}"` : ''}>${esc(ffUid || 'N/A')}</td>
          <td>
            <div class="ud-wallet">
              <span class="ud-wallet-usable mono">${esc(this.money(user.usableBalance || 0))}</span>
              <span class="ud-wallet-bonus mono">BONUS ${esc(this.money(user.bonusBalance || 0))}</span>
            </div>
          </td>
          <td>
            <div class="ud-marks">
              <span class="ud-mark ud-mark--${isVerified ? 'mint' : 'dim'}"><i aria-hidden="true"></i>${isVerified ? 'VERIFIED' : 'UNVERIFIED'}</span>
              <span class="ud-mark ud-mark--${isBanned ? 'crimson' : 'sky'}"><i aria-hidden="true"></i>${isBanned ? 'BANNED' : 'ACTIVE'}</span>
            </div>
          </td>
          <td>
            <div class="ud-stats">
              <span class="ud-stat"><b>${esc(matches)}</b><i>MATCHES</i></span>
              <span class="ud-stat"><b>${esc(kills)}</b><i>KILLS</i></span>
              <span class="ud-stat"><b>${esc(booyahs)}</b><i>BOOYAH</i></span>
            </div>
          </td>
          <td>
            <div class="ud-actions">
              <button type="button" class="ud-act ud-act--sky" data-action="adjust-balance" data-id="${esc(uid)}" title="Adjust usable or bonus balance">ADJUST</button>
              <button type="button" class="ud-act ${isBanned ? 'ud-act--mint' : 'ud-act--crimson'}" data-action="ban" data-id="${esc(uid)}" data-banned="${isBanned ? 'true' : 'false'}" title="${isBanned ? 'Lift ban and restore access' : 'Enforce timed or permanent ban'}">${isBanned ? 'UNBAN' : 'BAN'}</button>
              <button type="button" class="ud-act ${isVerified ? '' : 'ud-act--mint'}" data-action="verify" data-id="${esc(uid)}" data-verified="${isVerified ? 'true' : 'false'}" title="${isVerified ? 'Revoke verified status' : 'Grant verified status'}">${isVerified ? 'UNVERIFY' : 'VERIFY'}</button>
              <button type="button" class="ud-act" data-action="credentials" data-id="${esc(uid)}" title="Change account email or password">CREDS</button>
              <button type="button" class="ud-act ud-act--crimson" data-action="delete-user" data-id="${esc(uid)}" title="Permanently delete Auth account and purge records">PURGE</button>
            </div>
          </td>
        </tr>
      `;
    }).join('');
  },

  handleBanClick(uid, isBanned) {
    if (isBanned) {
      if (confirm('Unban this user and restore their Arena X access?')) {
        this.executeBan(uid, false, 0, '');
      }
    } else {
      this.selectedUid = uid;
      const user = this.users.find(u => (u.uid || u.id) === uid);
      const titleEl = document.getElementById('ban-user-title');
      if (titleEl) titleEl.textContent = `Enforce Ban: ${user?.ign || user?.email || uid}`;
      ArenaCore.openModal('modal-timed-ban');
    }
  },

  async handleTimedBanSubmit(e) {
    e.preventDefault();
    if (!this.selectedUid) return;
    const durationDays = parseInt(document.getElementById('ban-duration').value, 10);
    const reason = document.getElementById('ban-reason').value.trim();
    await this.executeBan(this.selectedUid, true, durationDays, reason);
    ArenaCore.closeModal('modal-timed-ban');
  },

  async executeBan(uid, ban, durationDays, reason) {
    if (this._busy) return;
    this._busy = true;
    try {
      const res = await ArenaCore.api(`/users/${encodeURIComponent(uid)}/ban`, {
        method: 'POST',
        body: JSON.stringify({
          ban: ban,
          duration_days: durationDays,
          reason: reason
        }),
      });
      if (res && res.success) {
        ArenaCore.toast(res.message, ban ? 'warning' : 'success');
        this.load();
      }
    } catch (err) {
      ArenaCore.toast('Failed: ' + err.message, 'error');
    } finally {
      this._busy = false;
    }
  },

  async toggleVerify(uid, isVerified) {
    if (this._busy) return;
    const next = !isVerified;
    this._busy = true;
    try {
      const res = await ArenaCore.api(`/users/${encodeURIComponent(uid)}/verify`, {
        method: 'POST',
        body: JSON.stringify({ verified: next }),
      });
      if (res && res.success) {
        ArenaCore.toast(res.message || (next ? 'Player verified.' : 'Verification revoked.'), next ? 'success' : 'info');
        this.load();
      }
    } catch (err) {
      ArenaCore.toast('Failed: ' + err.message, 'error');
    } finally {
      this._busy = false;
    }
  },

  openCredentials(uid) {
    this.selectedUid = uid;
    const user = this.users.find(u => (u.uid || u.id) === uid);
    const titleEl = document.getElementById('creds-user-title');
    if (titleEl) titleEl.textContent = `Update Credentials: ${user?.ign || user?.email || uid}`;
    document.getElementById('creds-email').value = user?.email || '';
    document.getElementById('creds-password').value = '';
    ArenaCore.openModal('modal-user-credentials');
  },

  async handleCredentialsSubmit(e) {
    e.preventDefault();
    if (!this.selectedUid || this._busy) return;
    const email = document.getElementById('creds-email').value.trim();
    const password = document.getElementById('creds-password').value.trim();

    if (!email && !password) {
      ArenaCore.toast('Please provide a new email or password to update.', 'warning');
      return;
    }

    this._busy = true;
    try {
      const res = await ArenaCore.api(`/users/${encodeURIComponent(this.selectedUid)}/credentials`, {
        method: 'POST',
        body: JSON.stringify({
          email: email || null,
          password: password || null,
        }),
      });
      if (res && res.success) {
        ArenaCore.toast('User credentials successfully updated in Arena X and Firebase Auth!', 'success');
        ArenaCore.closeModal('modal-user-credentials');
        this.load();
      }
    } catch (err) {
      ArenaCore.toast('Failed: ' + err.message, 'error');
    } finally {
      this._busy = false;
    }
  },

  async deleteUser(uid) {
    if (this._busy) return;
    const user = this.users.find(u => (u.uid || u.id) === uid);
    const identifier = user?.ign || user?.email || uid;
    if (!confirm(`PERMANENT DELETE WARNING:
Are you sure you want to completely PURGE account '${identifier}'?
- All Firestore records (profile, registrations, deposits, withdrawals, balance) will be wiped.
- The Firebase Auth account will be deleted.
- If this player registers again with this email, they will start as a completely 100% fresh account with ₹0 balance.

This action CANNOT be undone. Proceed?`)) {
      return;
    }

    this._busy = true;
    try {
      const res = await ArenaCore.api(`/users/${encodeURIComponent(uid)}`, {
        method: 'DELETE',
      });
      if (res && res.success) {
        ArenaCore.toast('Account permanently purged from database.', 'success');
        this.load();
      }
    } catch (err) {
      ArenaCore.toast('Delete failed: ' + err.message, 'error');
    } finally {
      this._busy = false;
    }
  },

  openAdjustBalance(uid) {
    this.selectedUid = uid;
    const user = this.users.find(u => (u.uid || u.id) === uid);
    if (!user) return;

    document.getElementById('adjust-user-title').textContent = `Adjust Balance: ${user.ign || user.email || uid}`;
    document.getElementById('adjust-amount').value = '50';
    document.getElementById('adjust-reason').value = 'Manual compensation';
    ArenaCore.openModal('modal-adjust-balance');
  },

  async handleAdjustSubmit(e) {
    e.preventDefault();
    if (!this.selectedUid || this._busy) return;

    const amount = parseFloat(document.getElementById('adjust-amount').value) || 0;
    const isCredit = document.getElementById('adjust-action').value === 'credit';
    const balanceType = document.getElementById('adjust-type').value;
    const reason = document.getElementById('adjust-reason').value.trim();

    if (amount <= 0) {
      ArenaCore.toast('Please enter a valid amount', 'warning');
      return;
    }

    this._busy = true;
    try {
      const res = await ArenaCore.api(`/users/${encodeURIComponent(this.selectedUid)}/adjust-balance`, {
        method: 'POST',
        body: JSON.stringify({
          amount,
          is_credit: isCredit,
          balance_type: balanceType,
          reason: reason || 'Admin Adjustment',
        }),
      });

      if (res && res.success) {
        ArenaCore.toast('Player balance adjusted and synced!', 'success');
        ArenaCore.closeModal('modal-adjust-balance');
        this.load();
      }
    } catch (err) {
      ArenaCore.toast('Failed: ' + err.message, 'error');
    } finally {
      this._busy = false;
    }
  }
};

window.addEventListener('DOMContentLoaded', () => {
  const searchInput = document.getElementById('users-search-input');
  if (searchInput) {
    searchInput.oninput = (e) => TabUsers.render(e.target.value.trim());
  }

  const adjustForm = document.getElementById('form-adjust-balance');
  if (adjustForm) {
    adjustForm.onsubmit = (e) => TabUsers.handleAdjustSubmit(e);
  }

  const banForm = document.getElementById('form-timed-ban');
  if (banForm) {
    banForm.onsubmit = (e) => TabUsers.handleTimedBanSubmit(e);
  }

  const credsForm = document.getElementById('form-user-credentials');
  if (credsForm) {
    credsForm.onsubmit = (e) => TabUsers.handleCredentialsSubmit(e);
  }
});

window.TabUsers = TabUsers;
