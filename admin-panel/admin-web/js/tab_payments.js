const TabPayments = {
  deposits: [],
  withdrawals: [],
  _busy: false,

  money(n) {
    return '₹' + (Number(n) || 0).toLocaleString('en-IN');
  },

  _num(v) {
    const n = Number(v);
    return Number.isFinite(n) ? n : 0;
  },

  _pad(n) {
    return String(n).padStart(2, '0');
  },

  _setText(id, text) {
    const el = document.getElementById(id);
    if (el) el.textContent = text;
  },

  _stamp() {
    return new Date().toLocaleTimeString('en-GB', { hour12: false });
  },

  _setEngine(mode) {
    const el = document.getElementById('pm-engine-live');
    const state = document.getElementById('pm-engine-state');
    if (!el) return;
    el.classList.toggle('is-offline', mode === 'error');
    el.classList.toggle('is-syncing', mode === 'sync');
    if (state) {
      state.textContent = mode === 'error' ? 'ENGINE LINK LOST' : mode === 'sync' ? 'SYNCING LEDGER' : 'LEDGER LIVE';
    }
  },

  _depositState(d) {
    const st = String(d && d.status ? d.status : '').toUpperCase();
    if (st === 'APPROVED' || st === 'SUCCESS') return 'approved';
    if (st === 'REJECTED') return 'rejected';
    return 'pending';
  },

  _withdrawalState(w) {
    const st = String(w && w.status ? w.status : '').toUpperCase();
    if (st === 'PAID' || st === 'SUCCESS' || st === 'APPROVED' || st === 'COMPLETED') return 'paid';
    if (st === 'REJECTED') return 'rejected';
    return 'pending';
  },

  _utrCounts(deposits) {
    const counts = {};
    deposits.forEach(d => {
      if (d && d.utr && d.utr.length > 4) {
        counts[d.utr] = (counts[d.utr] || 0) + 1;
      }
    });
    return counts;
  },

  _setSummaryUnavailable() {
    const ids = [
      'pm-dep-pending-count', 'pm-dep-pending-foot',
      'pm-dep-settled-total', 'pm-dep-settled-foot',
      'pm-wd-pending-count', 'pm-wd-pending-foot',
      'pm-wd-paid-total', 'pm-wd-paid-foot',
    ];
    ids.forEach(id => this._setText(id, '--'));
    this._setText('pm-dep-pending-foot', 'FEED UNAVAILABLE');
    this._setText('pm-dep-settled-foot', 'FEED UNAVAILABLE');
    this._setText('pm-wd-pending-foot', 'FEED UNAVAILABLE');
    this._setText('pm-wd-paid-foot', 'FEED UNAVAILABLE');
    this._setText('pm-dep-meta', 'FEED UNAVAILABLE');
    this._setText('pm-wd-meta', 'FEED UNAVAILABLE');
    this._setText('pm-last-sync', '--:--:--');
  },

  _emptyRow(code, title, hint, isError) {
    return `
      <tr class="row-empty">
        <td colspan="7" class="pm-empty-cell">
          <div class="pm-empty${isError ? ' pm-empty--error' : ''}">
            <span class="pm-empty-code mono">${esc(code)}</span>
            <span class="pm-empty-title">${esc(title)}</span>
            <span class="pm-empty-hint mono">${esc(hint)}</span>
          </div>
        </td>
      </tr>
    `;
  },

  _setLedgerError(message) {
    const depBody = document.getElementById('deposits-table-body');
    const wdBody = document.getElementById('withdrawals-table-body');
    const hint = 'Failed to load payments (' + message + '). Click the Payments tab to retry.';
    if (depBody) depBody.innerHTML = this._emptyRow('LEDGER/ERR', 'ENGINE LINK LOST', hint, true);
    if (wdBody) wdBody.innerHTML = this._emptyRow('LEDGER/ERR', 'ENGINE LINK LOST', hint, true);
  },

  async load() {
    const seq = ArenaCore.beginLoad('payments');
    this._setEngine('sync');
    try {
      const res = await ArenaCore.api('/payments');
      if (!ArenaCore.isCurrentLoad('payments', seq)) return;
      if (res.success) {
        this.deposits = res.deposits || [];
        this.withdrawals = res.withdrawals || [];
        this._setEngine('live');
        this.render();
      } else {
        const message = res.error || res.message || 'request rejected';
        this._setEngine('error');
        ArenaCore.toast('Failed loading payments: ' + message, 'error');
        this._setSummaryUnavailable();
        this._setLedgerError(message);
      }
    } catch (err) {
      if (!ArenaCore.isCurrentLoad('payments', seq)) return;
      this._setEngine('error');
      ArenaCore.toast('Failed loading payments: ' + err.message, 'error');
      this._setSummaryUnavailable();
      this._setLedgerError(err && err.message ? err.message : 'unknown error');
    }
  },

  render() {
    this.renderSummary();
    this.renderDeposits();
    this.renderWithdrawals();
    this._setText('pm-last-sync', this._stamp());
  },

  renderSummary() {
    const utrCounts = this._utrCounts(this.deposits);
    let depPendingCount = 0;
    let depPendingTotal = 0;
    let depSettledCount = 0;
    let depSettledTotal = 0;
    let depRejectedCount = 0;
    let dupRows = 0;

    this.deposits.forEach(d => {
      const amt = this._num(d.amount);
      const state = this._depositState(d);
      if (state === 'approved') {
        depSettledCount += 1;
        depSettledTotal += amt;
      } else if (state === 'rejected') {
        depRejectedCount += 1;
      } else {
        depPendingCount += 1;
        depPendingTotal += amt;
      }
      if (d.utr && utrCounts[d.utr] > 1) dupRows += 1;
    });

    let wdPendingCount = 0;
    let wdPendingTotal = 0;
    let wdPaidCount = 0;
    let wdPaidTotal = 0;
    let wdRejectedCount = 0;

    this.withdrawals.forEach(w => {
      const amt = this._num(w.amount);
      const state = this._withdrawalState(w);
      if (state === 'paid') {
        wdPaidCount += 1;
        wdPaidTotal += amt;
      } else if (state === 'rejected') {
        wdRejectedCount += 1;
      } else {
        wdPendingCount += 1;
        wdPendingTotal += amt;
      }
    });

    this._setText('pm-dep-pending-count', this._pad(depPendingCount));
    this._setText(
      'pm-dep-pending-foot',
      depPendingCount > 0 ? 'TOTAL ' + this.money(depPendingTotal) + ' // AWAITING REVIEW' : 'NO PENDING DEPOSITS'
    );
    this._setText('pm-dep-settled-total', this.money(depSettledTotal));
    this._setText('pm-dep-settled-foot', depSettledCount + ' CLEARED ORDERS');
    this._setText(
      'pm-dep-meta',
      this._pad(this.deposits.length) + ' ROWS // ' + this._pad(depPendingCount) + ' PENDING // ' +
        (depRejectedCount > 0 ? this._pad(depRejectedCount) + ' REJECTED // ' : '') +
        (dupRows > 0 ? this._pad(dupRows) + ' DUP UTR FLAG' + (dupRows > 1 ? 'S' : '') : 'NO DUP UTR')
    );

    this._setText('pm-wd-pending-count', this._pad(wdPendingCount));
    this._setText(
      'pm-wd-pending-foot',
      wdPendingCount > 0 ? 'TOTAL ' + this.money(wdPendingTotal) + ' // QUEUED FOR PAYOUT' : 'NO PENDING WITHDRAWALS'
    );
    this._setText('pm-wd-paid-total', this.money(wdPaidTotal));
    this._setText('pm-wd-paid-foot', wdPaidCount + ' PAID ORDERS');
    this._setText(
      'pm-wd-meta',
      this._pad(this.withdrawals.length) + ' ROWS // ' + this._pad(wdPendingCount) + ' PENDING // ' +
        this._pad(wdPaidCount) + ' PAID' +
        (wdRejectedCount > 0 ? ' // ' + this._pad(wdRejectedCount) + ' REJECTED' : '')
    );
  },

  _statusMark(kind, label) {
    const tone = kind === 'approved' || kind === 'paid'
      ? 'mint'
      : (kind === 'rejected' ? 'crimson' : 'amber');
    return `<span class="pm-mark pm-mark--${tone}"><i aria-hidden="true"></i>${esc(label)}</span>`;
  },

  bindDepositActions() {
    const tbody = document.getElementById('deposits-table-body');
    if (!tbody || tbody._paymentsActionsBound) return;
    tbody._paymentsActionsBound = true;
    tbody.addEventListener('click', (e) => {
      const btn = e.target.closest('button[data-action]');
      if (!btn || !tbody.contains(btn)) return;
      const id = btn.dataset.id;
      if (btn.dataset.action === 'approve-deposit') this.approveDeposit(id);
      else if (btn.dataset.action === 'reject-deposit') this.rejectDeposit(id);
    });
  },

  renderDeposits() {
    const tbody = document.getElementById('deposits-table-body');
    if (!tbody) return;
    this.bindDepositActions();

    if (this.deposits.length === 0) {
      tbody.innerHTML = this._emptyRow(
        'LEDGER/01',
        'NO DEPOSITS IN LEDGER',
        'Player deposits appear here the moment they are initiated.'
      );
      return;
    }

    const utrCounts = this._utrCounts(this.deposits);

    tbody.innerHTML = this.deposits.map(d => {
      const state = this._depositState(d);
      const isPending = state === 'pending';
      const isDuplicateUtr = !!(d.utr && utrCounts[d.utr] > 1);
      const label = state === 'approved' ? 'APPROVED' : (state === 'rejected' ? 'REJECTED' : 'PENDING');
      const mark = this._statusMark(state, label);
      const orderId = d.orderId || d.id;

      return `
        <tr>
          <td class="mono pm-id">${esc(orderId)}</td>
          <td class="mono pm-uid"${d.userId ? ` title="${esc(d.userId)}"` : ''}>${esc(d.userId ? d.userId.slice(0, 10) + '...' : 'N/A')}</td>
          <td class="mono pm-amount pm-amount--in">${esc(this.money(d.amount || 0))}</td>
          <td><span class="pm-tag">${esc(d.method || 'UPI')}</span></td>
          <td class="mono pm-utr${isDuplicateUtr ? ' is-dup' : ''}">
            ${esc(d.utr || 'N/A')}${isDuplicateUtr ? '<span class="pm-flag">DUP UTR</span>' : ''}
          </td>
          <td>${mark}</td>
          <td>
            ${isPending ? `
              <div class="pm-actions">
                <button type="button" class="pm-act pm-act--mint" data-action="approve-deposit" data-id="${esc(orderId)}">
                  APPROVE &amp; CREDIT
                </button>
                <button type="button" class="pm-act pm-act--crimson" data-action="reject-deposit" data-id="${esc(orderId)}">
                  REJECT
                </button>
              </div>
            ` : `<span class="pm-closed mono">PROCESSED</span>`}
          </td>
        </tr>
      `;
    }).join('');
  },

  bindWithdrawalActions() {
    const tbody = document.getElementById('withdrawals-table-body');
    if (!tbody || tbody._paymentsActionsBound) return;
    tbody._paymentsActionsBound = true;
    tbody.addEventListener('click', (e) => {
      const btn = e.target.closest('button[data-action]');
      if (!btn || !tbody.contains(btn)) return;
      const id = btn.dataset.id;
      if (btn.dataset.action === 'approve-withdrawal') this.approveWithdrawal(id);
      else if (btn.dataset.action === 'reject-withdrawal') this.rejectWithdrawal(id);
    });
  },

  renderWithdrawals() {
    const tbody = document.getElementById('withdrawals-table-body');
    if (!tbody) return;
    this.bindWithdrawalActions();

    if (this.withdrawals.length === 0) {
      tbody.innerHTML = this._emptyRow(
        'LEDGER/02',
        'NO WITHDRAWALS IN LEDGER',
        'Payout requests appear here automatically.'
      );
      return;
    }

    tbody.innerHTML = this.withdrawals.map(w => {
      const state = this._withdrawalState(w);
      const isPending = state === 'pending';
      const label = state === 'paid' ? 'PAID' : (state === 'rejected' ? 'REJECTED' : 'PENDING');
      const mark = this._statusMark(state, label);

      // Engine writes `isUpi`; legacy rows carried `method`.
      const method = w.method || (w.isUpi === false ? 'BANK' : 'UPI');
      const destPlain = (method === 'BANK')
        ? `A/C: ${w.accountNumber || w.destination || ''} (${w.ifscCode || ''})`
        : `VPA: ${w.destination || w.upiId || 'N/A'}`;
      const dest = esc(destPlain);

      return `
        <tr>
          <td class="mono pm-id">${esc(w.id ? w.id.slice(0, 12) : 'N/A')}</td>
          <td class="mono pm-uid"${w.userId ? ` title="${esc(w.userId)}"` : ''}>${esc(w.userId ? w.userId.slice(0, 10) + '...' : 'N/A')}</td>
          <td class="mono pm-amount pm-amount--out">${esc(this.money(w.amount || 0))}</td>
          <td><span class="pm-tag">${esc(method)}</span></td>
          <td class="mono pm-dest" title="${esc(destPlain)}">${dest}</td>
          <td>${mark}</td>
          <td>
            ${isPending ? `
              <div class="pm-actions">
                <button type="button" class="pm-act pm-act--mint" data-action="approve-withdrawal" data-id="${esc(w.id)}">
                  MARK PAID
                </button>
                <button type="button" class="pm-act pm-act--crimson" data-action="reject-withdrawal" data-id="${esc(w.id)}">
                  REJECT &amp; REFUND
                </button>
              </div>
            ` : `<span class="pm-closed mono">${w.payoutRef ? 'REF: ' + esc(w.payoutRef) : 'CLOSED'}</span>`}
          </td>
        </tr>
      `;
    }).join('');
  },

  async approveDeposit(orderId) {
    if (this._busy) return;
    if (!confirm(`Approve deposit ${orderId}? The user's usable wallet balance will be credited instantly.`)) {
      return;
    }
    this._busy = true;
    try {
      const res = await ArenaCore.api(`/deposits/${encodeURIComponent(orderId)}/approve`, { method: 'POST' });
      if (res.success) {
        ArenaCore.toast('Deposit approved and player wallet balance credited!', 'success');
        this.load();
      }
    } catch (err) {
      ArenaCore.toast('Failed: ' + err.message, 'error');
    } finally {
      this._busy = false;
    }
  },

  async rejectDeposit(orderId) {
    if (this._busy) return;
    if (!confirm(`Reject deposit ${orderId}?`)) return;
    this._busy = true;
    try {
      const res = await ArenaCore.api(`/deposits/${encodeURIComponent(orderId)}/reject`, { method: 'POST' });
      if (res.success) {
        ArenaCore.toast('Deposit marked rejected.', 'info');
        this.load();
      }
    } catch (err) {
      ArenaCore.toast('Failed: ' + err.message, 'error');
    } finally {
      this._busy = false;
    }
  },

  async approveWithdrawal(id) {
    if (this._busy) return;
    const payoutRef = (prompt('Enter Bank / UPI Transaction Reference (UTR):') || '').trim();
    if (!payoutRef) {
      if (payoutRef === '') ArenaCore.toast('Payout reference (UTR) is required to mark a withdrawal paid.', 'warning');
      return;
    }
    this._busy = true;
    try {
      const res = await ArenaCore.api(`/withdrawals/${encodeURIComponent(id)}/approve`, {
        method: 'POST',
        body: JSON.stringify({ payout_ref: payoutRef }),
      });

      if (res.success) {
        ArenaCore.toast('Withdrawal marked as paid!', 'success');
        this.load();
      }
    } catch (err) {
      ArenaCore.toast('Failed: ' + err.message, 'error');
    } finally {
      this._busy = false;
    }
  },

  async rejectWithdrawal(id) {
    if (this._busy) return;
    const reason = prompt('Enter rejection reason (Funds will be refunded back to player wallet):');
    if (reason === null) return;
    this._busy = true;
    try {
      const res = await ArenaCore.api(`/withdrawals/${encodeURIComponent(id)}/reject`, {
        method: 'POST',
        body: JSON.stringify({ reject_reason: reason.trim() || 'Invalid details' }),
      });

      if (res.success) {
        ArenaCore.toast('Withdrawal rejected and refunded back to user wallet!', 'info');
        this.load();
      }
    } catch (err) {
      ArenaCore.toast('Failed: ' + err.message, 'error');
    } finally {
      this._busy = false;
    }
  }
};

window.TabPayments = TabPayments;
