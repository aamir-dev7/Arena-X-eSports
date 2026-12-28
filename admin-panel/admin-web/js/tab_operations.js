const TabOperations = {
  tournaments: [],
  currentResultsTourId: null,
  currentRegistrations: [],

  pretty(s) {
    return String(s ?? '').replace(/_/g, ' ').trim().toLowerCase().replace(/(^|\s)\S/g, c => c.toUpperCase());
  },

  money(n) {
    return '₹' + (Number(n) || 0).toLocaleString('en-IN');
  },

  _pad(n) {
    return String(n).padStart(2, '0');
  },

  _num(v) {
    const n = Number(v);
    return Number.isFinite(n) ? n : 0;
  },

  _stamp() {
    return new Date().toLocaleTimeString('en-GB', { hour12: false });
  },

  _setText(id, text) {
    const el = document.getElementById(id);
    if (el) el.textContent = text;
  },

  _setErrorState(message) {
    const activeContainer = document.getElementById('tournaments-active-grid');
    const pendingContainer = document.getElementById('tournaments-pending-grid');
    const html = this._emptyState(
      'OPS/ERR',
      'ENGINE LINK LOST',
      'Failed to load tournaments (' + message + '). Click the Operations tab to retry.',
      true
    );
    if (activeContainer) activeContainer.innerHTML = html;
    if (pendingContainer) pendingContainer.innerHTML = html;
    this._setText('ops-count-active', '--');
    this._setText('ops-count-verifying', '--');
    this._setText('ops-count-archive', '--');
    this._setText('ops-active-meta', 'FEED UNAVAILABLE');
    this._setText('ops-pending-meta', 'FEED UNAVAILABLE');
    this._setText('ops-last-sync', '--:--:--');
  },

  async load() {
    const seq = ArenaCore.beginLoad('operations');
    try {
      const res = await ArenaCore.api('/tournaments');
      if (!ArenaCore.isCurrentLoad('operations', seq)) return;
      if (res.success) {
        this.tournaments = res.tournaments || [];
        this.render();
      } else {
        const message = res.error || res.message || 'request rejected';
        ArenaCore.toast('Failed loading operations: ' + message, 'error');
        this._setErrorState(message);
      }
    } catch (err) {
      if (!ArenaCore.isCurrentLoad('operations', seq)) return;
      ArenaCore.toast('Failed loading operations: ' + err.message, 'error');
      this._setErrorState(err && err.message ? err.message : 'unknown error');
    }
  },

  render() {
    const activeContainer = document.getElementById('tournaments-active-grid');
    const pendingContainer = document.getElementById('tournaments-pending-grid');

    if (!activeContainer || !pendingContainer) return;

    const activeList = this.tournaments.filter(t => t.status === 'UPCOMING' || t.status === 'REGISTRATION_CLOSED' || t.status === 'ROOM_READY' || t.status === 'LIVE');
    const pendingList = this.tournaments.filter(t => t.status === 'VERIFYING' || t.status === 'COMPLETED' || t.status === 'SUSPENDED' || t.status === 'CANCELLED');
    const verifyingList = pendingList.filter(t => t.status === 'VERIFYING');
    const archiveList = pendingList.filter(t => t.status !== 'VERIFYING');

    // Command strip counters — derived from the engine list only.
    this._setText('ops-count-active', this._pad(activeList.length));
    this._setText('ops-count-verifying', this._pad(verifyingList.length));
    this._setText('ops-count-archive', this._pad(archiveList.length));

    const filledSum = activeList.reduce((acc, t) => acc + this._num(t.slotsFilled), 0);
    const totalSum = activeList.reduce((acc, t) => acc + this._num(t.slotsTotal), 0);
    this._setText(
      'ops-active-meta',
      activeList.length
        ? this._pad(activeList.length) + ' ROOMS // ' + filledSum + ' / ' + totalSum + ' SLOTS FILLED'
        : 'NO ACTIVE ROOMS'
    );
    this._setText(
      'ops-pending-meta',
      verifyingList.length
        ? this._pad(verifyingList.length) + ' AWAITING RESULTS'
        : (pendingList.length ? 'NO RESULTS AWAITING' : 'NO ARCHIVE RECORDS')
    );
    this._setText('ops-last-sync', this._stamp());

    // 1. Render Active Tournaments
    if (activeList.length === 0) {
      activeContainer.innerHTML = this._emptyState(
        'OPS/01',
        'NO ACTIVE ROOMS',
        'Use BUILD TOURNAMENT to schedule the next room.'
      );
    } else {
      activeContainer.innerHTML = activeList.map((t, idx) => this.renderTournamentCard(t, idx)).join('');
    }

    // 2. Render Pending & Completed Results
    if (pendingList.length === 0) {
      pendingContainer.innerHTML = this._emptyState(
        'OPS/02',
        'NO PENDING RESULTS OR ARCHIVE',
        'Finalised matches land here for prize distribution.'
      );
    } else {
      pendingContainer.innerHTML = pendingList.map((t, idx) => this.renderPendingCard(t, idx)).join('');
    }

    this.bindCardActions();
  },

  _emptyState(code, title, hint, isError) {
    return `
      <div class="om-empty${isError ? ' om-empty--error' : ''}">
        <div class="om-empty-top mono">
          <span class="om-empty-code">${esc(code)}</span>
          <span class="om-empty-rule" aria-hidden="true"></span>
        </div>
        <div class="om-empty-title">${esc(title)}</div>
        <div class="om-empty-hint">${esc(hint)}</div>
      </div>
    `;
  },

  _activeStatusMark(status) {
    if (status === 'ROOM_READY') return '<span class="om-mark om-mark--mint"><i aria-hidden="true"></i>ROOM READY</span>';
    if (status === 'LIVE') return '<span class="om-mark om-mark--sky"><i aria-hidden="true"></i>LIVE</span>';
    if (status === 'REGISTRATION_CLOSED') return '<span class="om-mark om-mark--amber"><i aria-hidden="true"></i>REG CLOSED</span>';
    if (status === 'UPCOMING') return '<span class="om-mark om-mark--dim"><i aria-hidden="true"></i>UPCOMING</span>';
    return `<span class="om-mark om-mark--dim"><i aria-hidden="true"></i>${esc(String(status || 'UNKNOWN').replace(/_/g, ' '))}</span>`;
  },

  renderTournamentCard(t, idx) {
    // Credentials live in the private store, so the public document only has
    // them during the release window - the badge must not claim they are
    // missing before release.
    const hasCreds = !!(t.roomId && t.roomPassword);
    const credMark = hasCreds
      ? '<span class="om-mark om-mark--mint"><i aria-hidden="true"></i>CREDS RELEASED</span>'
      : '<span class="om-mark om-mark--dim"><i aria-hidden="true"></i>CREDS LOCKED</span>';

    const statusMark = this._activeStatusMark(t.status);
    const filled = this._num(t.slotsFilled);
    const total = this._num(t.slotsTotal);
    const pct = total > 0 ? Math.max(0, Math.min(100, (filled / total) * 100)) : 0;
    const order = this._pad(idx + 1);

    return `
      <article class="om-room om-rise" style="--i:${idx + 4}" data-id="${esc(t.id)}">
        <header class="om-room-head">
          <div class="om-room-id">
            <span class="om-room-index mono">${order}</span>
            <div class="om-room-titles">
              <h3 class="om-room-title">${esc(t.title || 'UNTITLED ROOM')}</h3>
              <div class="om-room-sub mono">${esc(this.pretty(t.mode))} / ${esc(this.pretty(t.format))} // MAP ${esc(this.pretty(t.mapName) || '—')}</div>
            </div>
          </div>
          <div class="om-marks">
            ${statusMark}
            ${credMark}
          </div>
        </header>

        <div class="om-room-body">
          <div class="om-slots">
            <div class="om-slots-top">
              <span class="om-micro">Slots filled</span>
              <span class="om-slots-num mono">${filled} / ${total}</span>
            </div>
            <div class="om-slots-bar" role="presentation"><span style="width:${pct.toFixed(1)}%"></span></div>
          </div>
          <dl class="om-metrics">
            <div class="om-metric">
              <dt class="om-micro">Entry fee</dt>
              <dd class="mono">${esc(t.entryFee || '—')}</dd>
            </div>
            <div class="om-metric">
              <dt class="om-micro">Prize pool</dt>
              <dd class="mono">${esc(t.prizePool || '—')}</dd>
            </div>
          </dl>
        </div>

        <div class="om-room-foot">
          <span class="om-sched mono"><span class="om-micro">SCHEDULED</span> <b>${esc(t.scheduledTime || '—')}</b></span>
          <span class="om-id mono" title="${esc(t.id)}">ID ${esc(t.id)}</span>
        </div>

        <!-- Single-Line Action Tray -->
        <div class="om-tray">
          <span class="om-tray-label mono">ACTIONS</span>
          <div class="om-tray-btns">
            <button type="button" class="om-act om-act--sky" data-action="creds" data-id="${esc(t.id)}">
              ${hasCreds ? 'EDIT PASS/UID' : 'SET PASS/UID'}
            </button>
            <button type="button" class="om-act om-act--crimson" data-action="suspend" data-id="${esc(t.id)}">
              SUSPEND
            </button>
            <button type="button" class="om-act om-act--mint" data-action="done" data-id="${esc(t.id)}">
              DONE / END
            </button>
          </div>
        </div>
      </article>
    `;
  },

  renderPendingCard(t, idx) {
    const isVerifying = t.status === 'VERIFYING';
    const isCompleted = t.status === 'COMPLETED';
    const order = this._pad(idx + 1);
    const filled = this._num(t.slotsFilled);
    const total = this._num(t.slotsTotal);

    const statusMark = isVerifying
      ? '<span class="om-mark om-mark--amber"><i aria-hidden="true"></i>RESULT PENDING</span>'
      : (isCompleted
        ? '<span class="om-mark om-mark--mint"><i aria-hidden="true"></i>COMPLETED</span>'
        : `<span class="om-mark om-mark--crimson"><i aria-hidden="true"></i>${esc(String(t.status || 'UNKNOWN').replace(/_/g, ' '))}</span>`);

    return `
      <article class="om-room om-room--pending${isVerifying ? ' is-verifying' : ''} om-rise" style="--i:${idx + 4}" data-id="${esc(t.id)}">
        <header class="om-room-head">
          <div class="om-room-id">
            <span class="om-room-index mono">${order}</span>
            <div class="om-room-titles">
              <h3 class="om-room-title">${esc(t.title || 'UNTITLED ROOM')}</h3>
              <div class="om-room-sub mono">${esc(this.pretty(t.mode))} / ${esc(this.pretty(t.format))} // SLOTS ${filled} / ${total}</div>
            </div>
          </div>
          <div class="om-marks">
            ${statusMark}
          </div>
        </header>

        <div class="om-room-foot om-room-foot--pending">
          <span class="om-sched mono"><span class="om-micro">SCHEDULED</span> <b>${esc(t.scheduledTime || '—')}</b></span>
          <span class="om-sched mono"><span class="om-micro">POOL</span> <b>${esc(t.prizePool || '—')}</b></span>
          <span class="om-sched mono"><span class="om-micro">PER KILL</span> <b>${esc(t.perKill || '—')}</b></span>
        </div>

        <div class="om-tray">
          <span class="om-id mono" title="${esc(t.id)}">ID ${esc(t.id)}</span>
          ${isVerifying ? `
            <button type="button" class="om-act om-act--primary" data-action="set-results" data-id="${esc(t.id)}">
              SET RESULTS / FULLSCREEN
            </button>
          ` : `
            <span class="om-final mono">RESULTS FINALIZED</span>
          `}
        </div>
      </article>
    `;
  },

  bindCardActions() {
    const containers = [
      document.getElementById('tournaments-active-grid'),
      document.getElementById('tournaments-pending-grid'),
    ];

    containers.forEach(container => {
      if (!container || container._operationsActionsBound) return;
      container._operationsActionsBound = true;
      container.addEventListener('click', (e) => {
        const btn = e.target.closest('button[data-action]');
        if (!btn || !container.contains(btn)) return;
        const id = btn.dataset.id;
        const action = btn.dataset.action;
        if (action === 'creds') this.openCredentialsModal(id);
        else if (action === 'suspend') this.openSuspendModal(id);
        else if (action === 'done') this.confirmDoneMatch(id);
        else if (action === 'set-results') this.openSetResultsModal(id);
      });
    });
  },

  // --------------------------------------------------------------------------
  // Tournament Creation Form & Dynamic Cascading Rules
  // --------------------------------------------------------------------------
  scheduleState: {
    isValid: false,
    timestamp: 0,
    timeStr: '',
  },

  initBuilder() {
    const modeSelect = document.getElementById('create-mode');
    const formatSelect = document.getElementById('create-format');
    const slotsInput = document.getElementById('create-slots');

    // Strict Mode to Format Cascading Matrix
    const updateFormats = () => {
      const mode = modeSelect.value;
      formatSelect.innerHTML = '';

      if (mode === 'SOLO_VS_SOLO') {
        formatSelect.innerHTML = `
          <option value="SOLO">Solo (1v1 Custom)</option>
          <option value="CS_BO1">1v1 Best of 1</option>
          <option value="CS_BO3">1v1 Best of 3</option>
        `;
        slotsInput.value = 2;
        slotsInput.disabled = true;
      } else if (mode === 'CLASH_SQUAD') {
        formatSelect.innerHTML = `
          <option value="FOUR_VS_FOUR">4 Vs 4 (8 Players)</option>
          <option value="DUO_VS_DUO">Duo Vs Duo (4 Players)</option>
          <option value="SIX_VS_SIX">6 Vs 6 (12 Players)</option>
          <option value="CS_BO3">Best of 3</option>
          <option value="CS_BO5">Best of 5</option>
        `;
        slotsInput.disabled = false;
        slotsInput.value = 8;
      } else {
        // BATTLE_ROYALE
        formatSelect.innerHTML = `
          <option value="SOLO">Solo (48 Players)</option>
          <option value="DUO">Duo (24 Teams)</option>
          <option value="SQUAD">Squad (12 Teams)</option>
        `;
        slotsInput.disabled = false;
        slotsInput.value = 48;
      }
    };

    if (modeSelect) modeSelect.onchange = updateFormats;
    updateFormats();

    // Map Select vs Custom Input
    const mapSelect = document.getElementById('create-map-select');
    const customMapInput = document.getElementById('create-map-custom');
    if (mapSelect && customMapInput) {
      mapSelect.onchange = () => {
        if (mapSelect.value === 'CUSTOM') {
          customMapInput.style.display = 'block';
        } else {
          customMapInput.style.display = 'none';
        }
      };
    }

    // Initialize 24-Hour & Current Month Schedule Picker
    this.initSchedulePicker();

    // Builder Form Submit
    const form = document.getElementById('form-create-tournament');
    if (form) {
      form.onsubmit = (e) => this.handleCreateSubmit(e);
    }
  },

  initSchedulePicker() {
    const daysContainer = document.getElementById('schedule-days-list');
    const hourSelect = document.getElementById('schedule-hour');
    const minuteSelect = document.getElementById('schedule-minute');
    if (!daysContainer || !hourSelect || !minuteSelect) return;

    // 1. Populate 24-Hour dropdown (00 to 23)
    hourSelect.innerHTML = '';
    for (let h = 0; h < 24; h++) {
      const val = String(h).padStart(2, '0');
      hourSelect.innerHTML += `<option value="${esc(h)}">${esc(val)}:00 (${esc(val)} hrs)</option>`;
    }

    // 2. Populate Minutes dropdown (5-min intervals: 00, 05, 10, ... 55)
    minuteSelect.innerHTML = '';
    for (let m = 0; m < 60; m += 5) {
      const val = String(m).padStart(2, '0');
      minuteSelect.innerHTML += `<option value="${esc(m)}">:${esc(val)}</option>`;
    }

    // 3. Populate Days: CURRENT MONTH ONLY, Today + Next 5 Days
    daysContainer.innerHTML = '';
    const now = new Date();
    const currentMonth = now.getMonth();
    const currentYear = now.getFullYear();

    const allowedDays = [];
    for (let i = 0; i <= 5; i++) {
      const d = new Date(currentYear, currentMonth, now.getDate() + i);
      // Strictly current month: "day only jo current month chal rha hai uska and agle 5 din dikhe"
      if (d.getMonth() === currentMonth) {
        allowedDays.push(d);
      }
    }

    allowedDays.forEach((d, idx) => {
      const isToday = idx === 0;
      const isTomorrow = idx === 1;
      const dayName = isToday ? 'Today' : (isTomorrow ? 'Tomorrow' : d.toLocaleDateString('en-US', { weekday: 'short' }));
      const dateSub = d.toLocaleDateString('en-IN', { day: 'numeric', month: 'short' });
      const dateKey = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;

      const chip = document.createElement('div');
      chip.className = `schedule-day-chip ${idx === 0 ? 'active' : ''}`;
      chip.dataset.date = dateKey;
      chip.dataset.year = d.getFullYear();
      chip.dataset.month = d.getMonth();
      chip.dataset.day = d.getDate();
      chip.innerHTML = `
        <span class="schedule-day-title">${esc(dayName)}</span>
        <span class="schedule-day-subtitle">${esc(dateSub)}</span>
      `;

      daysContainer.appendChild(chip);
    });

    if (!daysContainer._scheduleActionsBound) {
      daysContainer._scheduleActionsBound = true;
      daysContainer.addEventListener('click', (e) => {
        const chip = e.target.closest('.schedule-day-chip');
        if (!chip || !daysContainer.contains(chip)) return;
        daysContainer.querySelectorAll('.schedule-day-chip').forEach(c => c.classList.remove('active'));
        chip.classList.add('active');
        this.updateScheduleCalculation();
      });
    }

    // Default time: set to current time + 30 mins rounded to next 5 min
    const defaultTarget = new Date(Date.now() + 30 * 60 * 1000);
    const roundMin = Math.ceil(defaultTarget.getMinutes() / 5) * 5;
    if (roundMin >= 60) {
      defaultTarget.setHours(defaultTarget.getHours() + 1);
      defaultTarget.setMinutes(0);
    } else {
      defaultTarget.setMinutes(roundMin);
    }

    hourSelect.value = defaultTarget.getHours();
    minuteSelect.value = defaultTarget.getMinutes();

    hourSelect.onchange = () => this.updateScheduleCalculation();
    minuteSelect.onchange = () => this.updateScheduleCalculation();

    this.updateScheduleCalculation();
  },

  updateScheduleCalculation() {
    const activeChip = document.querySelector('.schedule-day-chip.active');
    const hourSelect = document.getElementById('schedule-hour');
    const minuteSelect = document.getElementById('schedule-minute');
    const badge = document.getElementById('schedule-valid-badge');
    const displayTime = document.getElementById('schedule-summary-display');
    const displayDate = document.getElementById('schedule-summary-subtext');
    const hiddenTimestamp = document.getElementById('create-schedule-timestamp');
    const hiddenTimeStr = document.getElementById('create-schedule-timestr');

    if (!activeChip || !hourSelect || !minuteSelect || !badge) return;

    const y = parseInt(activeChip.dataset.year);
    const m = parseInt(activeChip.dataset.month);
    const d = parseInt(activeChip.dataset.day);
    const hour = parseInt(hourSelect.value);
    const min = parseInt(minuteSelect.value);

    const targetDate = new Date(y, m, d, hour, min, 0, 0);
    const targetMs = targetDate.getTime();
    const nowMs = Date.now();
    const diffMs = targetMs - nowMs;

    const hourStr24 = String(hour).padStart(2, '0');
    const minStr = String(min).padStart(2, '0');
    const dayTitle = activeChip.querySelector('.schedule-day-title').textContent;
    const fullDateStr = targetDate.toLocaleDateString('en-IN', {
      day: 'numeric',
      month: 'short',
      year: 'numeric'
    });

    displayTime.textContent = `${hourStr24}:${minStr}`;
    displayDate.textContent = `${dayTitle} (${fullDateStr})`;

    const minAllowedMs = 20 * 60 * 1000;

    if (diffMs <= 0) {
      badge.className = 'om-badge om-badge--crimson';
      badge.textContent = 'PAST TIME (BLOCKED)';
      this.scheduleState.isValid = false;
    } else if (diffMs < minAllowedMs) {
      const diffMins = Math.max(1, Math.round(diffMs / 60000));
      badge.className = 'om-badge om-badge--amber';
      badge.textContent = `< 20m (${diffMins}m away, BLOCKED)`;
      this.scheduleState.isValid = false;
    } else {
      const totalHours = Math.floor(diffMs / 3600000);
      const totalMins = Math.floor((diffMs % 3600000) / 60000);
      badge.className = 'om-badge om-badge--mint';
      badge.textContent = `VALID (In ${totalHours > 0 ? totalHours + 'h ' : ''}${totalMins}m)`;
      this.scheduleState.isValid = true;
    }

    const friendlyScheduleStr = `${fullDateStr}, ${hourStr24}:${minStr}`;
    this.scheduleState.timestamp = targetMs;
    this.scheduleState.timeStr = friendlyScheduleStr;
    if (hiddenTimestamp) hiddenTimestamp.value = targetMs;
    if (hiddenTimeStr) hiddenTimeStr.value = friendlyScheduleStr;
  },

  async handleCreateSubmit(e) {
    e.preventDefault();

    this.updateScheduleCalculation();

    if (!this.scheduleState.isValid) {
      ArenaCore.toast('Schedule error: Matches must be scheduled at least 20 minutes in advance. Past time is blocked.', 'error');
      return;
    }

    const title = document.getElementById('create-title').value.trim();
    const mode = document.getElementById('create-mode').value;
    const format = document.getElementById('create-format').value;
    const mapSelect = document.getElementById('create-map-select').value;
    const customMap = document.getElementById('create-map-custom').value.trim();
    const mapName = (mapSelect === 'CUSTOM' && customMap) ? customMap : mapSelect;
    const slotsTotal = parseInt(document.getElementById('create-slots').value) || 48;
    const entryFee = document.getElementById('create-entry-fee').value.trim();
    const perKill = document.getElementById('create-per-kill').value.trim();
    const prizePool = document.getElementById('create-prize-pool').value.trim();
    const roomId = document.getElementById('create-room-id').value.trim();
    const roomPassword = document.getElementById('create-room-password').value.trim();

    const scheduledTimestamp = this.scheduleState.timestamp;
    const scheduledTimeStr = this.scheduleState.timeStr;

    const payload = {
      title,
      mode,
      format,
      mapName,
      slotsTotal,
      entryFee,
      perKill,
      prizePool,
      scheduledTimestamp,
      scheduledTimeStr,
      roomId,
      roomPassword,
    };

    try {
      const res = await ArenaCore.api('/tournaments/create', {
        method: 'POST',
        body: JSON.stringify(payload),
      });

      if (res.success) {
        ArenaCore.toast('Tournament room created and synced to Firebase!', 'success');
        ArenaCore.closeModal('modal-build-tournament');
        document.getElementById('form-create-tournament').reset();
        this.initSchedulePicker();
        this.load();
      }
    } catch (err) {
      ArenaCore.toast('Error: ' + err.message, 'error');
    }
  },

  // --------------------------------------------------------------------------
  // Credentials Modal (Set / Edit Room ID & Pass)
  // --------------------------------------------------------------------------
  async openCredentialsModal(tourId) {
    const tour = this.tournaments.find(t => t.id === tourId);
    if (!tour) return;

    const roomIdInput = document.getElementById('creds-room-id');
    const roomPassInput = document.getElementById('creds-room-pass');
    document.getElementById('creds-tour-id').value = tour.id;
    roomIdInput.value = '';
    roomPassInput.value = '';
    roomIdInput.placeholder = 'Enter Room ID';
    roomPassInput.placeholder = 'Enter Room Password';
    roomIdInput.required = true;
    roomPassInput.required = true;

    // Credentials never travel in the public tournaments list payload: they
    // are fetched from the authenticated secrets endpoint when the modal opens.
    try {
      const res = await ArenaCore.api(`/tournaments/${encodeURIComponent(tourId)}/secrets`);
      roomIdInput.value = res.roomId || '';
      roomPassInput.value = res.roomPassword || '';
    } catch (err) {
      // Blank inputs that keep the stored values when submitted empty.
      roomIdInput.placeholder = 'Leave blank to keep current';
      roomPassInput.placeholder = 'Leave blank to keep current';
      roomIdInput.required = false;
      roomPassInput.required = false;
    }

    ArenaCore.openModal('modal-credentials');
  },

  async handleCredentialsSubmit(e) {
    e.preventDefault();
    const tourId = document.getElementById('creds-tour-id').value;
    const roomId = document.getElementById('creds-room-id').value.trim();
    const roomPassword = document.getElementById('creds-room-pass').value.trim();

    try {
      const res = await ArenaCore.api(`/tournaments/${tourId}/credentials`, {
        method: 'POST',
        body: JSON.stringify({ room_id: roomId, room_password: roomPassword }),
      });

      if (res.success) {
        ArenaCore.toast('Room ID & Password saved safely in Rust engine.', 'success');
        ArenaCore.closeModal('modal-credentials');
        this.load();
      }
    } catch (err) {
      ArenaCore.toast('Failed: ' + err.message, 'error');
    }
  },

  // --------------------------------------------------------------------------
  // Suspend Modal (Reason + Refund Checkbox)
  // --------------------------------------------------------------------------
  openSuspendModal(tourId) {
    document.getElementById('suspend-tour-id').value = tourId;
    document.getElementById('suspend-reason').value = '';
    document.getElementById('suspend-refund-checkbox').checked = true;

    ArenaCore.openModal('modal-suspend');
  },

  async handleSuspendSubmit(e) {
    e.preventDefault();
    const tourId = document.getElementById('suspend-tour-id').value;
    const reason = document.getElementById('suspend-reason').value.trim();
    const issueRefund = document.getElementById('suspend-refund-checkbox').checked;

    if (!reason) {
      ArenaCore.toast('Suspend reason is mandatory for player notice', 'warning');
      return;
    }

    try {
      const res = await ArenaCore.api(`/tournaments/${tourId}/suspend`, {
        method: 'POST',
        body: JSON.stringify({ reason, issue_refund: issueRefund }),
      });

      if (res.success) {
        ArenaCore.toast(res.message, 'success');
        ArenaCore.closeModal('modal-suspend');
        this.load();
      }
    } catch (err) {
      ArenaCore.toast('Failed suspending: ' + err.message, 'error');
    }
  },

  // --------------------------------------------------------------------------
  // Done / End Match
  // --------------------------------------------------------------------------
  async confirmDoneMatch(tourId) {
    if (!confirm('End this match? The status will update to "Result Pending" and move to the results verification section.')) {
      return;
    }

    try {
      const res = await ArenaCore.api(`/tournaments/${tourId}/done`, { method: 'POST' });
      if (res.success) {
        ArenaCore.toast('Match marked Done. Moved to Pending Results.', 'success');
        this.load();
      }
    } catch (err) {
      ArenaCore.toast('Failed: ' + err.message, 'error');
    }
  },

  // --------------------------------------------------------------------------
  // Set Results Fullscreen Modal & Drag-and-Drop Rank Ordering
  // --------------------------------------------------------------------------
  async openSetResultsModal(tourId) {
    this.currentResultsTourId = tourId;
    this._prizesCalculated = false; // must run "Calculate" before "Publish"
    const tour = this.tournaments.find(t => t.id === tourId);
    if (!tour) return;

    document.getElementById('results-modal-title').textContent = `Set Results — ${tour.title} (${tour.entryFee} / Kill: ${tour.perKill})`;

    try {
      const res = await ArenaCore.api(`/tournaments/${tourId}/registrations`);
      if (res.success) {
        this.currentRegistrations = res.registrations || [];
        this.renderSetResultsList();
        ArenaCore.openModal('modal-set-results');
      }
    } catch (err) {
      ArenaCore.toast('Failed loading registrations: ' + err.message, 'error');
    }
  },

  renderSetResultsList() {
    const container = document.getElementById('results-players-list');
    if (!container) return;

    if (this.currentRegistrations.length === 0) {
      container.innerHTML = '<div class="om-results-empty mono">NO PLAYERS REGISTERED FOR THIS ROOM</div>';
      return;
    }

    container.innerHTML = this.currentRegistrations.map((r, idx) => `
      <div class="player-box" draggable="true" data-index="${esc(idx)}" data-uid="${esc(r.userId)}">
        <div class="player-rank-badge rank-indicator mono">${esc(idx + 1)}</div>
        <div class="player-info-cluster">
          <div class="player-name-row">
            <span class="om-player-ign">${esc(r.ign || 'Player')}</span>
            <span class="om-slot-tag mono">SLOT #${esc(r.slotNumber)}</span>
          </div>
          <div class="player-uid-sub mono"${(r.arenaUid || r.userId) ? ` title="${esc(r.arenaUid || r.userId)}"` : ''}>
            FF UID: ${esc(r.ffUid || '—')} // APP UID: ${esc(r.arenaUid || (r.userId || '').slice(0, 10) || '—')}
          </div>
        </div>
        <div class="om-player-right">
          <label class="om-kills-field">
            <span class="om-micro">KILLS</span>
            <input type="number" min="0" max="99" value="0" class="input-field player-kills-input mono" data-uid="${esc(r.userId)}" aria-label="Kills" />
          </label>
          <div class="om-payout">
            <span class="om-micro">PAYOUT</span>
            <span class="om-player-payout mono player-payout-preview" data-uid="${esc(r.userId)}">—</span>
          </div>
        </div>
      </div>
    `).join('');

    this.bindResultsDragAndDrop();
  },

  bindResultsDragAndDrop() {
    const list = document.getElementById('results-players-list');
    let draggedItem = null;

    list.querySelectorAll('.player-box').forEach(box => {
      box.addEventListener('dragstart', (e) => {
        draggedItem = box;
        box.classList.add('dragging');
      });

      box.addEventListener('dragend', () => {
        box.classList.remove('dragging');
        this.updateRankNumbers();
      });

      box.addEventListener('dragover', (e) => {
        e.preventDefault();
        const afterElement = getDragAfterElement(list, e.clientY);
        if (afterElement == null) {
          list.appendChild(draggedItem);
        } else {
          list.insertBefore(draggedItem, afterElement);
        }
      });
    });

    function getDragAfterElement(container, y) {
      const draggableElements = [...container.querySelectorAll('.player-box:not(.dragging)')];
      return draggableElements.reduce((closest, child) => {
        const box = child.getBoundingClientRect();
        const offset = y - box.top - box.height / 2;
        if (offset < 0 && offset > closest.offset) {
          return { offset: offset, element: child };
        } else {
          return closest;
        }
      }, { offset: Number.NEGATIVE_INFINITY }).element;
    }
  },

  updateRankNumbers() {
    const boxes = document.querySelectorAll('#results-players-list .player-box');
    boxes.forEach((box, idx) => {
      const badge = box.querySelector('.rank-indicator');
      if (badge) badge.textContent = (idx + 1);
    });
  },

  // --------------------------------------------------------------------------
  // Calculate & Publish
  // --------------------------------------------------------------------------
  calculatePrizes() {
    const tour = this.tournaments.find(t => t.id === this.currentResultsTourId);
    if (!tour) return;

    const perKillNum = parseFloat(String(tour.perKill || '').replace('₹', '').replace(',', '')) || 0;
    const poolNum = parseFloat(String(tour.prizePool || '').replace('₹', '').replace(',', '')) || 0;

    const boxes = document.querySelectorAll('#results-players-list .player-box');
    const totalPlayers = boxes.length;
    let totalComputedPrizes = 0;

    boxes.forEach((box, idx) => {
      const rank = idx + 1;
      const killInput = box.querySelector('.player-kills-input');
      const kills = parseInt(killInput.value) || 0;
      const previewSpan = box.querySelector('.player-payout-preview');

      // Placement reward curve (Booyah = top share)
      let placementPrize = 0;
      if (rank === 1) placementPrize = poolNum * 0.50; // 50% for 1st
      else if (rank === 2) placementPrize = poolNum * 0.25; // 25% for 2nd
      else if (rank === 3) placementPrize = poolNum * 0.15; // 15% for 3rd
      else if (rank <= 5) placementPrize = poolNum * 0.05; // 5% for 4th-5th

      const totalWin = (kills * perKillNum) + placementPrize;
      totalComputedPrizes += totalWin;

      previewSpan.textContent = this.money(totalWin);
      box.dataset.prize = totalWin;
      box.dataset.placement = rank;
      box.dataset.kills = kills;
    });

    this._prizesCalculated = true;
    ArenaCore.toast(`Prizes calculated! Total allocated: ${this.money(totalComputedPrizes)}`, 'success');
  },

  async publishResults() {
    if (!this._prizesCalculated) {
      ArenaCore.toast('Run "Calculate Payouts" first — otherwise every player would be published as rank #1.', 'warning');
      return;
    }
    if (!confirm('Are you ready to publish results? Player wallet balances will be credited instantly in Firebase!')) {
      return;
    }

    const boxes = document.querySelectorAll('#results-players-list .player-box');
    const results = [];

    boxes.forEach((box) => {
      const userId = box.dataset.uid;
      const placement = parseInt(box.dataset.placement) || 1;
      const kills = parseInt(box.dataset.kills) || 0;
      const prizeWon = parseFloat(box.dataset.prize) || 0.0;
      const reg = this.currentRegistrations.find(r => r.userId === userId);

      results.push({
        userId,
        ign: reg ? reg.ign : 'Player',
        ffUid: reg ? reg.ffUid : '',
        placement,
        kills,
        prizeWon,
      });
    });

    try {
      const res = await ArenaCore.api(`/tournaments/${encodeURIComponent(this.currentResultsTourId)}/publish-results`, {
        method: 'POST',
        body: JSON.stringify({ results }),
      });

      if (res.success) {
        ArenaCore.toast('Match Results published and player wallets credited!', 'success');
        ArenaCore.closeModal('modal-set-results');
        this.load();
      }
    } catch (err) {
      ArenaCore.toast('Error publishing results: ' + err.message, 'error');
    }
  }
};

window.addEventListener('DOMContentLoaded', () => {
  TabOperations.initBuilder();

  // Bind modal submit handlers
  const credsForm = document.getElementById('form-credentials');
  if (credsForm) credsForm.onsubmit = (e) => TabOperations.handleCredentialsSubmit(e);

  const suspendForm = document.getElementById('form-suspend');
  if (suspendForm) suspendForm.onsubmit = (e) => TabOperations.handleSuspendSubmit(e);

  const calcBtn = document.getElementById('btn-calculate-results');
  if (calcBtn) calcBtn.onclick = () => TabOperations.calculatePrizes();

  const pubBtn = document.getElementById('btn-publish-results');
  if (pubBtn) pubBtn.onclick = () => TabOperations.publishResults();

  const openBuildBtn = document.getElementById('btn-open-build-tournament');
  if (openBuildBtn) openBuildBtn.onclick = () => {
    TabOperations.initSchedulePicker();
    ArenaCore.openModal('modal-build-tournament');
  };
});

window.TabOperations = TabOperations;
